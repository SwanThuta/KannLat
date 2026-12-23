package com.rescuelink.demo

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.kannlat.app.auth.KannLatAuthService
import org.json.JSONObject
import java.util.Date
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

internal object SosJobs {
    fun schedule(context: Context, id: String) {
        val request = OneTimeWorkRequestBuilder<SosUploadWorker>()
            .setInputData(workDataOf("id" to id))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("sos-upload-$id", ExistingWorkPolicy.KEEP, request)
    }

    fun resume(context: Context) {
        SosStore.get(context).all().filter { it.delivery in listOf(Delivery.QUEUED, Delivery.SENDING) }
            .forEach { report ->
                if (runCatching { schedule(context, report.id) }.isFailure) {
                    SosStore.get(context).setDelivery(report.id, Delivery.FAILED)
                }
            }
    }
}

/** Blocking methods run only on a worker thread. Firestore transactions require a server connection. */
internal class SosRemote(context: Context) {
    private val auth = KannLatAuthService(context)
    private val db = auth.publicFirestore

    private fun publicUid(): String = Tasks.await(auth.ensurePublicUser(), 60, TimeUnit.SECONDS).uid

    fun upload(store: SosStore, id: String) {
        val uid = publicUid()
        val report = store.bindOwner(id, uid) ?: return
        check(report.ownerUid == uid) { "Public identity changed." }
        val remoteId = checkNotNull(report.remoteId)
        val ref = db.collection("sosRequests").document(remoteId)
        val payload = report.draft.toPayload(uid)
        Tasks.await(db.runTransaction { transaction ->
            val existing = transaction.get(ref)
            if (existing.exists()) {
                // Compare only immutable submitted fields. Status may have advanced since an earlier upload.
                check(payload.all { (key, value) -> existing.get(key) == value }) { "Report ID conflict." }
            } else {
                transaction.set(ref, payload + mapOf(
                    "status" to "PENDING", "reviewStatus" to "UNFLAGGED",
                    "assignedOrganizationId" to null, "assignedMemberUid" to null,
                    "createdAt" to FieldValue.serverTimestamp(), "updatedAt" to FieldValue.serverTimestamp()
                ))
            }
            true
        }, 90, TimeUnit.SECONDS)
        val snapshot = Tasks.await(ref.get(Source.SERVER), 60, TimeUnit.SECONDS)
        check(snapshot.exists()) { "Confirmed report is missing." }
        store.mergeRemote(snapshot.id, uid, snapshot.toDraft(), snapshot.getString("status") ?: "PENDING",
            snapshot.getTimestamp("createdAt")?.toDate()?.time ?: report.createdAt,
            snapshot.getTimestamp("updatedAt")?.toDate()?.time ?: System.currentTimeMillis())
    }

    fun refresh(store: SosStore) {
        val uid = publicUid()
        val snapshot = Tasks.await(db.collection("sosRequests").whereEqualTo("ownerUid", uid)
            .get(Source.SERVER), 60, TimeUnit.SECONDS)
        snapshot.documents.filterNot { it.metadata.hasPendingWrites() }.forEach { doc ->
            val created = doc.getTimestamp("createdAt")?.toDate()?.time ?: return@forEach
            store.mergeRemote(doc.id, uid, doc.toDraft(), doc.getString("status") ?: return@forEach,
                created, doc.getTimestamp("updatedAt")?.toDate()?.time ?: created)
        }
    }

    fun cancel(report: LocalSos) {
        val uid = publicUid()
        check(report.ownerUid == uid)
        val ref = db.collection("sosRequests").document(checkNotNull(report.remoteId))
        Tasks.await(db.runTransaction { transaction ->
            val doc = transaction.get(ref)
            check(doc.getString("ownerUid") == uid && doc.getString("status") == "PENDING")
            transaction.update(ref, mapOf("status" to "CANCELLED", "cancelledAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()))
            true
        }, 90, TimeUnit.SECONDS)
    }
}

private fun PublicDraft.toPayload(uid: String): Map<String, Any?> = mapOf(
    "schemaVersion" to if (breakdown.fields().isEmpty()) 1L else 2L, "ownerUid" to uid,
    "originalTranscript" to originalTranscript.takeIf { it.isNotBlank() },
    "description" to description.trim(),
    "emergencyType" to emergencyType.takeIf { it.isNotBlank() },
    "peopleAffected" to people.toLongOrNull(),
    "locationDescription" to location.trim().takeIf { it.isNotBlank() },
    "locationAddress" to address.fields().takeIf { it.isNotEmpty() },
    "gps" to fix?.let { mapOf(
        "latitude" to it.latitude, "longitude" to it.longitude,
        "accuracyMeters" to it.accuracy.toDouble(), "capturedAt" to Timestamp(Date(it.capturedAt))
    ) }
) + if (breakdown.fields().isEmpty()) emptyMap() else
    mapOf("peopleBreakdown" to breakdown.fields().mapValues { it.value.toLong() })

private fun DocumentSnapshot.toDraft(): PublicDraft {
    val gps = get("gps") as? Map<*, *>
    val fix = gps?.let {
        val lat = (it["latitude"] as? Number)?.toDouble() ?: return@let null
        val lon = (it["longitude"] as? Number)?.toDouble() ?: return@let null
        val accuracy = (it["accuracyMeters"] as? Number)?.toFloat() ?: return@let null
        val time = (it["capturedAt"] as? Timestamp)?.toDate()?.time ?: return@let null
        LocationFix(lat, lon, accuracy, time)
    }
    return PublicDraft(getString("description").orEmpty(), getString("originalTranscript").orEmpty(),
        getString("locationDescription").orEmpty(), getString("emergencyType").orEmpty(),
        getLong("peopleAffected")?.toString().orEmpty(), fix,
        PeopleBreakdown.fromJson((get("peopleBreakdown") as? Map<*, *>)?.let { JSONObject(it) }),
        ReadableAddress.fromJson((get("locationAddress") as? Map<*, *>)?.let { JSONObject(it) }))
}

class SosUploadWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val id = inputData.getString("id") ?: return Result.failure()
        val store = SosStore.get(applicationContext)
        val report = store.find(id) ?: return Result.success()
        if (report.delivery == Delivery.SENT) return Result.success()
        store.setDelivery(id, Delivery.SENDING)
        return try {
            SosRemote(applicationContext).upload(store, id)
            Result.success()
        } catch (e: Exception) {
            val cause = if (e is ExecutionException) e.cause ?: e else e
            if (BuildConfig.DEBUG) {
                val code = when (cause) {
                    is FirebaseAuthException -> cause.errorCode
                    is FirebaseFirestoreException -> cause.code.name
                    else -> ""
                }
                val chain = generateSequence<Throwable>(cause) { it.cause }.take(6)
                    .joinToString(" -> ") { it.javaClass.simpleName }
                Log.w("KannLatSOS", "Upload retry or failure: $chain $code")
            }
            val permanent = cause is IllegalStateException ||
                (cause is FirebaseFirestoreException && cause.code in listOf(
                    FirebaseFirestoreException.Code.PERMISSION_DENIED,
                    FirebaseFirestoreException.Code.INVALID_ARGUMENT,
                    FirebaseFirestoreException.Code.FAILED_PRECONDITION))
            if (permanent) {
                store.setDelivery(id, Delivery.FAILED)
                Result.failure()
            } else {
                store.setDelivery(id, Delivery.QUEUED)
                Result.retry()
            }
        }
    }
}
