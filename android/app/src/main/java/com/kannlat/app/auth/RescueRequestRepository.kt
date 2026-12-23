package com.kannlat.app.auth

import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source

internal data class RescueRequest(
    val id: String,
    val description: String,
    val transcript: String?,
    val emergencyType: String?,
    val people: Long?,
    val groups: Map<String, Long>,
    val location: String?,
    val locationAddress: Map<String, String>,
    val gps: Map<String, Any>?,
    val status: String,
    val reviewStatus: String,
    val createdAt: Long,
    val assignedMemberUid: String?
)

internal data class RescueSummary(val pending: Int, val active: Int, val resolved: Int)

/** Rescue data always comes from the server through the separate staff app. */
class RescueRequestRepository(staffApp: FirebaseApp) {
    private val db = FirebaseFirestore.getInstance(staffApp)
    private val requests = db.collection("sosRequests")

    internal fun pending(): Task<List<RescueRequest>> = requests
        .whereEqualTo("status", "PENDING").get(Source.SERVER)
        .continueWith { task -> task.result.documents.map(::toRequest).sortedBy { it.createdAt } }

    internal fun assigned(organizationId: String): Task<List<RescueRequest>> = requests
        .whereEqualTo("assignedOrganizationId", organizationId).get(Source.SERVER)
        .continueWith { task -> task.result.documents.map(::toRequest).sortedByDescending { it.createdAt } }

    internal fun summary(organizationId: String): Task<RescueSummary> {
        val pending = pending()
        val assigned = assigned(organizationId)
        return Tasks.whenAll(pending, assigned).continueWith { completed ->
            completed.result
            val assignedRequests = assigned.result
            RescueSummary(pending.result.size,
                assignedRequests.count { it.status == "ACCEPTED" || it.status == "RESPONDING" },
                assignedRequests.count { it.status == "RESOLVED" })
        }
    }

    internal fun accept(id: String, member: RescueMember): Task<Boolean> =
        db.runTransaction { transaction ->
            val ref = requests.document(id)
            val current = transaction.get(ref)
            if (current.getString("status") != "PENDING") return@runTransaction false
            transaction.update(ref, mapOf(
                "status" to "ACCEPTED",
                "assignedOrganizationId" to member.organizationId,
                "assignedMemberUid" to member.uid,
                "acceptedAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ))
            true
        }

    internal fun advance(request: RescueRequest, member: RescueMember): Task<Boolean> =
        db.runTransaction { transaction ->
            val ref = requests.document(request.id)
            val current = transaction.get(ref)
            if (current.getString("assignedMemberUid") != member.uid ||
                current.getString("assignedOrganizationId") != member.organizationId ||
                current.getString("status") != request.status) return@runTransaction false
            val next = nextResponseStatus(request.status) ?: return@runTransaction false
            val transitionField = if (next == "RESPONDING") "respondingAt" else "resolvedAt"
            transaction.update(ref, mapOf("status" to next, transitionField to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()))
            true
        }

    internal fun flag(id: String, member: RescueMember, reason: String): Task<Boolean> =
        db.runTransaction { transaction ->
            val ref = requests.document(id)
            val current = transaction.get(ref)
            val review = current.getString("reviewStatus")
            if (current.getString("status") == "CANCELLED" ||
                review !in listOf("UNFLAGGED", "UNDER_REVIEW")) return@runTransaction false
            val flag = ref.collection("flags").document(member.uid)
            if (transaction.get(flag).exists()) return@runTransaction false
            transaction.set(flag, mapOf(
                "flaggedBy" to member.uid,
                "organizationId" to member.organizationId,
                "reason" to reason.trim(),
                "createdAt" to FieldValue.serverTimestamp()
            ))
            if (review == "UNFLAGGED") transaction.update(ref, mapOf(
                "reviewStatus" to "UNDER_REVIEW", "updatedAt" to FieldValue.serverTimestamp()
            ))
            true
        }

    @Suppress("UNCHECKED_CAST")
    private fun toRequest(doc: DocumentSnapshot): RescueRequest = RescueRequest(
        doc.id, doc.getString("description").orEmpty(), doc.getString("originalTranscript"),
        doc.getString("emergencyType"), doc.getLong("peopleAffected"),
        (doc.get("peopleBreakdown") as? Map<*, *>).orEmpty().entries.mapNotNull { (key, value) ->
            if (key is String && value is Number) key to value.toLong() else null
        }.toMap(),
        doc.getString("locationDescription"),
        (doc.get("locationAddress") as? Map<*, *>).orEmpty().entries.mapNotNull { (key, value) ->
            if (key is String && value is String) key to value else null
        }.toMap(),
        doc.get("gps") as? Map<String, Any>,
        doc.getString("status").orEmpty(), doc.getString("reviewStatus") ?: "UNFLAGGED",
        doc.getTimestamp("createdAt")?.toDate()?.time ?: 0L,
        doc.getString("assignedMemberUid")
    )
}

internal fun nextResponseStatus(status: String): String? = when (status) {
    "ACCEPTED" -> "RESPONDING"
    "RESPONDING" -> "RESOLVED"
    else -> null
}
