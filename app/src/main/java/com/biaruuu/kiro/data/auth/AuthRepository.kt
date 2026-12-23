package com.biaruuu.kiro.data.auth

import android.content.Context
import com.biaruuu.kiro.data.Household
import com.biaruuu.kiro.data.CloudSync
import com.biaruuu.kiro.data.ProfileRepository
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Where the user is in the sign-in flow. */
sealed interface AuthState {
    data object Loading : AuthState
    data object SignedOut : AuthState
    data class NeedsVerification(val email: String) : AuthState
    data class SignedIn(val email: String, val name: String, val google: Boolean, val uid: String = "") : AuthState
}

/**
 * Email + password accounts on Firebase Authentication. Every sign-up gets a verification email
 * and the app stays locked until the address is confirmed.
 *
 * Firebase only exists when the build had a google-services.json; [start] returns false
 * otherwise and the app simply skips sign-in.
 */
object AuthRepository {

    private val _state = MutableStateFlow<AuthState>(AuthState.Loading)
    val state: StateFlow<AuthState> = _state.asStateFlow()

    private var started = false
    private var appContext: Context? = null

    fun isConfigured(context: Context): Boolean = FirebaseApp.getApps(context.applicationContext).isNotEmpty()

    /** Starts listening to the signed-in user. Returns false when Firebase is not set up. */
    @Synchronized
    fun start(context: Context): Boolean {
        if (!isConfigured(context)) return false
        appContext = context.applicationContext
        if (!started) {
            started = true
            _guest.value = context.getSharedPreferences("kiro_session", 0).getBoolean("guest", false)
            FirebaseAuth.getInstance().addAuthStateListener { publish(it.currentUser) }
        }
        return true
    }

    private fun publish(user: FirebaseUser?) {
        if (user != null && _guest.value) requestLogin()
        val ctx = appContext
        if (ctx != null) {
            if (user != null && user.isEmailVerified) {
                ProfileRepository.start(ctx, user.uid)
                Household.start(ctx, user.uid)
            } else {
                ProfileRepository.stop()
                CloudSync.stop()
                Household.stop()
            }
        }
        _state.value = when {
            user == null -> AuthState.SignedOut
            !user.isEmailVerified -> AuthState.NeedsVerification(user.email.orEmpty())
            else -> {
                val email = user.email.orEmpty()
                val name = user.displayName?.takeIf { it.isNotBlank() } ?: email.substringBefore('@')
                AuthState.SignedIn(email, name, user.providerData.any { it.providerId == "google.com" }, user.uid)
            }
        }
    }

    /** [onDone] gets null on success, or a message that is safe to show. */
    fun signIn(email: String, password: String, onDone: (String?) -> Unit) {
        FirebaseAuth.getInstance().signInWithEmailAndPassword(email.trim(), password)
            .addOnCompleteListener { t -> onDone(if (t.isSuccessful) null else message(t.exception)) }
    }

    fun signUp(email: String, password: String, onDone: (String?) -> Unit) {
        val auth = FirebaseAuth.getInstance()
        auth.createUserWithEmailAndPassword(email.trim(), password).addOnCompleteListener { t ->
            val user = if (t.isSuccessful) t.result?.user else null
            if (user == null) {
                onDone(message(t.exception))
                return@addOnCompleteListener
            }
            verificationError.value = null
            user.sendEmailVerification().addOnFailureListener { error ->
                if (auth.currentUser?.uid == user.uid) verificationError.value = message(error)
            }
            // The state listener already moved us to the "verify your email" screen.
            onDone(null)
        }
    }

    val verificationError = MutableStateFlow<String?>(null)

    fun resendVerification(onDone: (String?) -> Unit) {
        val user = FirebaseAuth.getInstance().currentUser
        if (user == null) {
            onDone("You are signed out.")
            return
        }
        verificationError.value = null
        user.sendEmailVerification().addOnCompleteListener { t -> onDone(if (t.isSuccessful) null else message(t.exception)) }
    }

    /** Refresh the ID token before attaching Firestore listeners for a newly verified user. */
    fun checkVerified(onDone: (String?) -> Unit) {
        val user = FirebaseAuth.getInstance().currentUser
        if (user == null) {
            onDone("You are signed out.")
            return
        }
        user.reload().addOnCompleteListener { task ->
            if (!task.isSuccessful) return@addOnCompleteListener onDone(message(task.exception))
            val fresh = FirebaseAuth.getInstance().currentUser
            if (fresh == null || fresh.uid != user.uid) return@addOnCompleteListener onDone("You are signed out.")
            if (!fresh.isEmailVerified) return@addOnCompleteListener onDone("Not verified yet. Open the link in the email first.")
            fresh.getIdToken(true).addOnCompleteListener { token ->
                if (token.isSuccessful && FirebaseAuth.getInstance().currentUser?.uid == fresh.uid) {
                    publish(fresh)
                    onDone(null)
                } else onDone(message(token.exception))
            }
        }
    }

    fun resetPassword(email: String, onDone: (String?) -> Unit) {
        FirebaseAuth.getInstance().sendPasswordResetEmail(email.trim()).addOnCompleteListener { t ->
            val e = t.exception
            // Don't reveal which addresses have an account.
            onDone(if (t.isSuccessful || e is FirebaseAuthInvalidUserException) null else message(e))
        }
    }

    /** Signs in with the ID token Google handed back (Google accounts are already verified). */
    fun signInWithGoogle(idToken: String, onDone: (String?) -> Unit) {
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        FirebaseAuth.getInstance().signInWithCredential(credential)
            .addOnCompleteListener { t -> onDone(if (t.isSuccessful) null else message(t.exception)) }
    }

    fun signOut() {
        // Stop syncing, then wipe this phone's copy so the next account starts clean.
        CloudSync.stop()
        Household.stop()
        appContext?.let { CloudSync.clearLocal(it) }
        verificationError.value = null
        requestLogin()
        FirebaseAuth.getInstance().signOut()
    }

    fun deleteAccount(reason: String, onDone: (String?) -> Unit) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return onDone("Sign in again.")
        com.biaruuu.kiro.data.EpisodeVotes.prepareForget { forgetVotes ->
            com.google.firebase.functions.FirebaseFunctions.getInstance().getHttpsCallable("kiroDelete")
                .call(mapOf("confirm" to true,"reason" to reason)).addOnCompleteListener { t ->
                    if (!t.isSuccessful) onDone("Deletion could not be confirmed. Verify your account again and retry.")
                    else {
                        forgetVotes()
                        appContext?.let { Household.cleanup(it,uid) }
                        if (FirebaseAuth.getInstance().currentUser?.uid == uid) signOut()
                        onDone(null)
                    }
                }
        }
    }

    private val _guest = MutableStateFlow(false)

    /** True while the user chose to look around without an account. */
    val guest: StateFlow<Boolean> = _guest.asStateFlow()

    fun continueAsGuest() {
        appContext?.getSharedPreferences("kiro_session", 0)?.edit()?.putBoolean("guest", true)?.apply()
        _guest.value = true
    }

    fun requestLogin() {
        appContext?.getSharedPreferences("kiro_session", 0)?.edit()?.remove("guest")?.apply()
        _guest.value = false
    }

    private fun message(e: Exception?): String = when (e) {
        is FirebaseAuthWeakPasswordException -> "Password is too weak. Use at least 6 characters."
        is FirebaseAuthInvalidUserException, is FirebaseAuthInvalidCredentialsException ->
            "Incorrect email or password."
        is FirebaseAuthUserCollisionException -> "An account with this email already exists."
        is FirebaseNetworkException -> "No internet connection."
        is FirebaseTooManyRequestsException -> "Too many attempts. Please try again later."
        is com.google.firebase.auth.FirebaseAuthException -> "Unable to sign in. Check your details and try again."
        else -> "Something went wrong. Please try again."
    }
}
