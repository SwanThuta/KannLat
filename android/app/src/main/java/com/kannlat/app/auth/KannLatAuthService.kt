package com.kannlat.app.auth

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.AuthResult
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser

/**
 * Public and staff sessions use separate Firebase apps. Signing staff out never
 * clears the anonymous identity that owns the user's SOS history.
 */
class KannLatAuthService(context: Context) {
    private val appContext = context.applicationContext
    private val publicAuth = FirebaseAuth.getInstance()
    private val staffApp = synchronized(appLock) {
        FirebaseApp.getApps(appContext).firstOrNull { it.name == STAFF_APP }
            ?: FirebaseApp.initializeApp(appContext, FirebaseApp.getInstance().options, STAFF_APP)
    }
    private val staffAuth = FirebaseAuth.getInstance(staffApp)
    private var pendingAnonymous: Task<FirebaseUser>? = null

    val roles = RoleRepository(staffApp)
    val publicUser: FirebaseUser? get() = publicAuth.currentUser
    val staffUser: FirebaseUser? get() = staffAuth.currentUser

    @Synchronized
    fun ensurePublicUser(): Task<FirebaseUser> {
        publicAuth.currentUser?.let { user ->
            return if (user.isAnonymous) Tasks.forResult(user)
            else Tasks.forException(IllegalStateException("Public session is not anonymous."))
        }
        pendingAnonymous?.let { if (!it.isComplete) return it }
        val task = publicAuth.signInAnonymously().continueWith { result ->
            result.result.user ?: error("Anonymous sign-in returned no user.")
        }
        pendingAnonymous = task
        return task
    }

    fun signInStaff(email: String, password: String): Task<AuthResult> =
        staffAuth.signInWithEmailAndPassword(email.trim(), password)

    fun registerStaff(email: String, password: String): Task<AuthResult> =
        staffAuth.createUserWithEmailAndPassword(email.trim(), password)

    fun signOutStaff() {
        staffAuth.signOut()
    }

    companion object {
        private const val STAFF_APP = "kannlat-staff"
        private val appLock = Any()
    }
}
