package com.kannlat.app.auth

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.AuthResult
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import com.rescuelink.demo.BuildConfig

/**
 * Public and staff sessions use separate Firebase apps. Signing staff out never
 * clears the anonymous identity that owns the user's SOS history.
 */
class KannLatAuthService(context: Context) {
    private val appContext = context.applicationContext
    private val publicApp = synchronized(appLock) {
        if (BuildConfig.USE_FIREBASE_EMULATORS) {
            FirebaseApp.getApps(appContext).firstOrNull { it.name == LOCAL_PUBLIC_APP }
                ?: FirebaseApp.initializeApp(appContext, FirebaseOptions.Builder()
                    .setApplicationId("1:123456789:android:demo")
                    .setApiKey("demo-key")
                    .setProjectId("demo-kannlat")
                    .build(), LOCAL_PUBLIC_APP)
        } else FirebaseApp.getInstance()
    }
    private val publicAuth = FirebaseAuth.getInstance(publicApp)
    private val staffApp = synchronized(appLock) {
        val name = if (BuildConfig.USE_FIREBASE_EMULATORS) LOCAL_STAFF_APP else STAFF_APP
        FirebaseApp.getApps(appContext).firstOrNull { it.name == name }
            ?: FirebaseApp.initializeApp(appContext, publicApp.options, name)
    }
    private val staffAuth = FirebaseAuth.getInstance(staffApp)
    val publicFirestore: FirebaseFirestore = FirebaseFirestore.getInstance(publicApp)
    init {
        if (BuildConfig.USE_FIREBASE_EMULATORS) synchronized(appLock) {
            if (!emulatorsConfigured) {
                publicAuth.useEmulator("10.0.2.2", 9099)
                staffAuth.useEmulator("10.0.2.2", 9099)
                publicFirestore.useEmulator("10.0.2.2", 8080)
                FirebaseFirestore.getInstance(staffApp).useEmulator("10.0.2.2", 8080)
                emulatorsConfigured = true
            }
        }
    }
    val roles = RoleRepository(staffApp)
    val rescueRequests = RescueRequestRepository(staffApp)
    val publicUser: FirebaseUser? get() = publicAuth.currentUser
    val staffUser: FirebaseUser? get() = staffAuth.currentUser

    fun ensurePublicUser(): Task<FirebaseUser> = synchronized(appLock) {
        publicAuth.currentUser?.let { user ->
            return@synchronized if (user.isAnonymous) Tasks.forResult(user)
            else Tasks.forException(IllegalStateException("Public session is not anonymous."))
        }
        pendingAnonymous?.let { if (!it.isComplete) return@synchronized it }
        val task = publicAuth.signInAnonymously().onSuccessTask { result ->
            val user = result.user ?: return@onSuccessTask Tasks.forException<FirebaseUser>(
                IllegalStateException("Anonymous sign-in returned no user."))
            Tasks.forResult(user)
        }
        pendingAnonymous = task
        task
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
        private const val LOCAL_STAFF_APP = "kannlat-local-staff"
        private const val LOCAL_PUBLIC_APP = "kannlat-local-public"
        private val appLock = Any()
        private var pendingAnonymous: Task<FirebaseUser>? = null
        private var emulatorsConfigured = false
    }
}
