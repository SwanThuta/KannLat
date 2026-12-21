package com.kannlat.app.auth

import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Source

enum class MemberRole { RESCUE_MEMBER, ORGANIZATION_ADMIN }
enum class VerificationStatus { PENDING, APPROVED, REJECTED }
enum class OrganizationStatus { PENDING, VERIFIED, REJECTED }

data class RescueMember(
    val uid: String,
    val organizationId: String,
    val role: MemberRole,
    val verificationStatus: VerificationStatus,
    val isActive: Boolean
)

data class Organization(
    val id: String,
    val name: String,
    val verificationStatus: OrganizationStatus,
    val isActive: Boolean
)

data class PendingMember(val uid: String, val name: String, val email: String)

sealed class StaffAccess {
    data object NoMembership : StaffAccess()
    data object Pending : StaffAccess()
    data object OrganizationPending : StaffAccess()
    data object Denied : StaffAccess()
    data class Approved(val member: RescueMember, val organization: Organization) : StaffAccess()
    data object PlatformAdmin : StaffAccess()
}

/** Reads trusted role records using the staff session. Rules remain authoritative. */
class RoleRepository(staffApp: FirebaseApp) {
    private val db = FirebaseFirestore.getInstance(staffApp)

    fun listOrganizations(): Task<List<Organization>> = db.collection("organizations")
        .whereEqualTo("verificationStatus", "VERIFIED")
        .whereEqualTo("isActive", true)
        .get(Source.SERVER)
        .continueWith { result ->
            result.result.documents.mapNotNull { doc ->
                val name = doc.getString("name") ?: return@mapNotNull null
                Organization(doc.id, name, OrganizationStatus.VERIFIED, true)
            }.sortedBy { it.name }
        }

    fun requestMembership(uid: String, email: String, name: String, organizationId: String): Task<Void> {
        val data = mapOf(
            "name" to name.trim(),
            "email" to email,
            "organizationId" to organizationId,
            "role" to "RESCUE_MEMBER",
            "verificationStatus" to "PENDING",
            "isActive" to false,
            "createdAt" to FieldValue.serverTimestamp()
        )
        return db.collection("rescueMembers").document(uid).set(data)
    }

    fun requestOrganization(uid: String, email: String, requesterName: String, name: String): Task<Void> =
        db.collection("organizationRequests").document(uid).set(
            mapOf(
                "name" to name.trim(), "requesterName" to requesterName.trim(),
                "email" to email, "status" to "PENDING", "createdAt" to FieldValue.serverTimestamp()
            )
        )

    fun pendingMembers(organizationId: String): Task<List<PendingMember>> = db.collection("rescueMembers")
        .whereEqualTo("organizationId", organizationId)
        .whereEqualTo("verificationStatus", "PENDING")
        .get(Source.SERVER).continueWith { result ->
            result.result.documents.map { doc ->
                PendingMember(doc.id, doc.getString("name") ?: "", doc.getString("email") ?: "")
            }
        }

    fun reviewMember(actorUid: String, organizationId: String, uid: String, approve: Boolean): Task<Void> {
        val batch = db.batch()
        batch.update(db.collection("rescueMembers").document(uid), mapOf(
            "verificationStatus" to if (approve) "APPROVED" else "REJECTED",
            "isActive" to approve
        ))
        batch.set(db.collection("auditEvents").document("membership_$uid"), mapOf(
            "actorUid" to actorUid, "action" to if (approve) "MEMBER_APPROVED" else "MEMBER_REJECTED",
            "targetId" to uid, "organizationId" to organizationId, "createdAt" to FieldValue.serverTimestamp()
        ))
        return batch.commit()
    }

    fun loadAccess(uid: String): Task<StaffAccess> =
        db.collection("admins").document(uid).get(Source.SERVER).onSuccessTask { admin ->
            if (admin.exists() && admin.getString("role") == "PLATFORM_ADMIN" &&
                admin.getBoolean("isActive") == true
            ) {
                Tasks.forResult<StaffAccess>(StaffAccess.PlatformAdmin)
            } else {
                loadMember(uid)
            }
        }

    private fun loadMember(uid: String): Task<StaffAccess> =
        db.collection("rescueMembers").document(uid).get(Source.SERVER).onSuccessTask { doc ->
            if (!doc.exists()) return@onSuccessTask loadOrganizationRequest(uid)
            val role = runCatching { MemberRole.valueOf(doc.getString("role") ?: "") }.getOrNull()
            val status = runCatching {
                VerificationStatus.valueOf(doc.getString("verificationStatus") ?: "")
            }.getOrNull()
            val orgId = doc.getString("organizationId")
            val active = doc.getBoolean("isActive") == true
            when {
                role == null || status == null || orgId.isNullOrBlank() ->
                    Tasks.forResult<StaffAccess>(StaffAccess.Denied)
                status == VerificationStatus.PENDING -> Tasks.forResult<StaffAccess>(StaffAccess.Pending)
                !active || status != VerificationStatus.APPROVED ->
                    Tasks.forResult<StaffAccess>(StaffAccess.Denied)
                else -> {
                    val member = RescueMember(uid, orgId, role, status, active)
                    db.collection("organizations").document(orgId).get(Source.SERVER).onSuccessTask { org ->
                        val orgStatus = runCatching {
                            OrganizationStatus.valueOf(org.getString("verificationStatus") ?: "")
                        }.getOrNull()
                        if (!org.exists() || orgStatus != OrganizationStatus.VERIFIED ||
                            org.getBoolean("isActive") != true
                        ) Tasks.forResult<StaffAccess>(StaffAccess.Denied)
                        else Tasks.forResult<StaffAccess>(
                            StaffAccess.Approved(
                                member, Organization(org.id, org.getString("name") ?: "", orgStatus, true)
                            )
                        )
                    }
                }
            }
        }

    private fun loadOrganizationRequest(uid: String): Task<StaffAccess> =
        db.collection("organizationRequests").document(uid).get(Source.SERVER).continueWith { result ->
            val request = result.result
            when {
                !request.exists() -> StaffAccess.NoMembership
                request.getString("status") == "PENDING" -> StaffAccess.OrganizationPending
                else -> StaffAccess.Denied
            }
        }
}
