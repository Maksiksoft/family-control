package ru.family.control.core.pairing

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PairingRepository @Inject constructor(
    private val firestore: FirebaseFirestore
) {
    private val requestStates = MutableStateFlow<PairingState>(PairingState.Idle)

    val state: Flow<PairingState> = requestStates

    /** Child creates a short-lived, public-enough pairing request. Rules reject stale requests. */
    suspend fun createChildPairingRequest(payload: PairingPayload, childUid: String) {
        if (System.currentTimeMillis() > payload.expiresAtMillis) {
            throw IllegalArgumentException("Pairing QR expired")
        }
        val doc = hashMapOf(
            "deviceId" to payload.deviceId,
            "pairingCode" to payload.pairingCode,
            "childUid" to childUid,
            "status" to "waiting",
            "createdAtMillis" to payload.createdAtMillis,
            "expiresAtMillis" to payload.expiresAtMillis
        )
        firestore.collection("pairingRequests").document(payload.deviceId).set(doc).await()
        requestStates.value = PairingState.Waiting
    }

    /** Parent verifies the scanned code and binds the child under the authenticated parent UID. */
    suspend fun bindFromParent(payload: PairingPayload, parentUid: String): String {
        if (System.currentTimeMillis() > payload.expiresAtMillis) {
            throw IllegalArgumentException("Pairing QR expired")
        }
        val ref = firestore.collection("pairingRequests").document(payload.deviceId)
        firestore.runTransaction { tx ->
            val snap = tx.get(ref)
            if (!snap.exists()) throw IllegalStateException("Pairing request not found")
            val storedCode = snap.getString("pairingCode")
            val expiresAt = snap.getLong("expiresAtMillis") ?: 0L
            val childUid = snap.getString("childUid")
            if (storedCode != payload.pairingCode) throw IllegalArgumentException("Invalid pairing code")
            if (System.currentTimeMillis() > expiresAt) throw IllegalArgumentException("Pairing QR expired")
            if (childUid.isNullOrBlank()) throw IllegalStateException("Child is not signed in")

            val deviceRef = firestore.collection("parents").document(parentUid)
                .collection("children").document(payload.deviceId)
            tx.set(deviceRef, mapOf(
                "deviceId" to payload.deviceId,
                "childUid" to childUid,
                "pairedAtMillis" to System.currentTimeMillis(),
                "ownerUid" to parentUid
            ))
            tx.set(
                firestore.collection("devices").document(payload.deviceId),
                mapOf(
                    "deviceId" to payload.deviceId,
                    "childUid" to childUid,
                    "parentUid" to parentUid,
                    "status" to "paired"
                )
            )
            tx.update(ref, "status", "paired", "parentUid", parentUid)
            childUid
        }.await()
        requestStates.value = PairingState.Paired
        return payload.deviceId
    }

    fun observePairing(deviceId: String): Flow<PairingState> = callbackFlow {
        val ref = firestore.collection("pairingRequests").document(deviceId)
        var registration: ListenerRegistration? = null
        registration = ref.addSnapshotListener { snapshot, error ->
            if (error != null) {
                trySend(PairingState.Error(error.message ?: "Firestore listener error"))
                return@addSnapshotListener
            }
            if (snapshot?.exists() == false) {
                trySend(PairingState.Idle)
            } else when (snapshot?.getString("status")) {
                "paired" -> trySend(PairingState.Paired)
                "waiting" -> trySend(PairingState.Waiting)
            }
        }
        awaitClose { registration?.remove() }
    }
}

sealed interface PairingState {
    data object Idle : PairingState
    data object Waiting : PairingState
    data object Paired : PairingState
    data class Error(val message: String) : PairingState
}
