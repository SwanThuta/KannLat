package com.kannlat.app.auth

import com.google.android.gms.tasks.Task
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
    val gps: Map<String, Any>?,
    val status: String,
    val createdAt: Long,
    val assignedMemberUid: String?
)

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

    internal fun accept(id: String, member: RescueMember): Task<Boolean> =
        db.runTransaction { transaction ->
            val ref = requests.document(id)
            val current = transaction.get(ref)
            if (current.getString("status") != "PENDING") return@runTransaction false
            transaction.update(ref, mapOf(
                "status" to "ACCEPTED",
                "assignedOrganizationId" to member.organizationId,
                "assignedMemberUid" to member.uid,
                "updatedAt" to FieldValue.serverTimestamp()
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
        doc.getString("locationDescription"), doc.get("gps") as? Map<String, Any>,
        doc.getString("status").orEmpty(), doc.getTimestamp("createdAt")?.toDate()?.time ?: 0L,
        doc.getString("assignedMemberUid")
    )
}
