package ru.family.control.child.commands

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.tasks.await
import ru.family.control.core.crypto.SecureStorage
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RemoteCommandRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val messaging: FirebaseMessaging,
    private val secureStorage: SecureStorage
) {
    fun deviceId(): String? = secureStorage.getEncrypted("deviceId")

    suspend fun registerFcmToken() {
        val deviceId = deviceId() ?: return
        val token = messaging.token.await()
        firestore.collection("devices").document(deviceId)
            .update(
                mapOf(
                    "fcmToken" to token,
                    "fcmUpdatedAtMillis" to System.currentTimeMillis(),
                    "childUid" to auth.currentUser?.uid
                )
            ).await()
    }

    suspend fun verifyAndGetCommand(commandId: String): RemoteCommand? {
        val deviceId = deviceId() ?: return null
        val document = firestore.collection("devices").document(deviceId)
            .collection("commands").document(commandId).get().await()
        if (!document.exists()) return null
        val status = document.getString("status")
        val targetDeviceId = document.getString("deviceId")
        val childUid = document.getString("childUid")
        val parentUid = document.getString("parentUid")
        if (status != "pending" || targetDeviceId != deviceId) return null
        if (childUid != null && childUid != auth.currentUser?.uid) return null
        if (parentUid.isNullOrBlank()) return null

        val device = firestore.collection("devices").document(deviceId).get().await()
        if (device.getString("parentUid") != parentUid ||
            device.getString("childUid") != auth.currentUser?.uid
        ) return null

        val command = RemoteCommand(
            id = commandId,
            type = document.getString("type") ?: return null,
            requestedAtMillis = document.getLong("requestedAtMillis")
                ?: System.currentTimeMillis(),
            durationSeconds = document.getLong("durationSeconds")?.toInt() ?: 15,
            nonce = document.getString("nonce")
        )
        document.reference.update(
            mapOf(
                "status" to "accepted",
                "acceptedAtMillis" to System.currentTimeMillis()
            )
        ).await()
        return command
    }

    suspend fun reportResult(command: RemoteCommand, result: String, details: String? = null) {
        val deviceId = deviceId() ?: return
        firestore.collection("devices").document(deviceId)
            .collection("commands").document(command.id)
            .update(
                mapOf(
                    "status" to "completed",
                    "result" to result,
                    "details" to details,
                    "completedAtMillis" to System.currentTimeMillis()
                )
            ).await()
    }

    suspend fun reportResultById(commandId: String, result: String, details: String? = null) {
        val deviceId = deviceId() ?: return
        firestore.collection("devices").document(deviceId)
            .collection("commands").document(commandId)
            .update(
                mapOf(
                    "status" to "completed",
                    "result" to result,
                    "details" to details,
                    "completedAtMillis" to System.currentTimeMillis()
                )
            ).await()
    }

    suspend fun sendEvent(type: String, details: Map<String, Any?> = emptyMap()) {
        val deviceId = deviceId() ?: return
        val event = details.toMutableMap()
        event["type"] = type
        event["createdAtMillis"] = System.currentTimeMillis()
        event["childUid"] = auth.currentUser?.uid
        firestore.collection("devices").document(deviceId)
            .collection("events").document(UUID.randomUUID().toString())
            .set(event).await()
    }
}

data class RemoteCommand(
    val id: String,
    val type: String,
    val requestedAtMillis: Long,
    val durationSeconds: Int,
    val nonce: String?
)
