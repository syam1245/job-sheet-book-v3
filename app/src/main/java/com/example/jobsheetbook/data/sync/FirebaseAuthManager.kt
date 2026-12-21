package com.example.jobsheetbook.data.sync

import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Ensures the app holds a valid Firebase Auth session (Anonymous Auth)
 * before performing Firestore reads or writes.
 */
@Singleton
class FirebaseAuthManager @Inject constructor(
    private val firebaseAuth: FirebaseAuth
) {
    private val authMutex = Mutex()

    suspend fun ensureSignedIn(): String {
        firebaseAuth.currentUser?.uid?.let { return it }
        return authMutex.withLock {
            firebaseAuth.currentUser?.uid?.let { return@withLock it }
            try {
                val result = firebaseAuth.signInAnonymously().await()
                result.user?.uid
                    ?: throw IllegalStateException("Firebase anonymous sign-in returned no user")
            } catch (e: CancellationException) {
                throw e
            }
        }
    }
}
