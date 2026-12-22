package ru.family.control.child.communications

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import ru.family.control.core.communications.CommunicationDao
import ru.family.control.core.communications.CommunicationEntity
import ru.family.control.core.crypto.SecureStorage
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CommunicationRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val secureStorage: SecureStorage,
    private val communicationDao: CommunicationDao
) {
    fun deviceId(): String? = secureStorage.getEncrypted("deviceId")

    suspend fun saveAndSync(event: CommunicationEntity) {
        communicationDao.insert(event)
        val deviceId = event.deviceId
        val childUid = auth.currentUser?.uid ?: return
        runCatching {
            firestore.collection("devices").document(deviceId)
                .collection("communications").document(event.id)
                .set(
                    mapOf(
                        "type" to event.type,
                        "packageName" to event.packageName,
                        "phoneNumberHash" to event.phoneNumberHash,
                        "title" to event.title,
                        "content" to event.content,
                        "isUnknownNumber" to event.isUnknownNumber,
                        "keywordMatch" to event.keywordMatch,
                        "createdAtMillis" to event.createdAtMillis,
                        "childUid" to childUid
                    )
                ).await()
            communicationDao.markUploaded(event.id)
        }
    }

    fun newEvent(
        type: String,
        packageName: String? = null,
        phoneNumber: String? = null,
        title: String? = null,
        content: String? = null,
        unknown: Boolean = false,
        keywordMatch: String? = null
    ): CommunicationEntity? {
        val deviceId = deviceId() ?: return null
        return CommunicationEntity(
            id = UUID.randomUUID().toString(),
            deviceId = deviceId,
            type = type,
            packageName = packageName,
            phoneNumberHash = phoneNumber?.let(::hash),
            title = title,
            content = content,
            isUnknownNumber = unknown,
            keywordMatch = keywordMatch,
            createdAtMillis = System.currentTimeMillis()
        )
    }

    suspend fun retryPending() {
        communicationDao.pending().collect { pending ->
            pending.forEach { event ->
                runCatching {
                    val childUid = auth.currentUser?.uid ?: return@runCatching
                    firestore.collection("devices").document(event.deviceId)
                        .collection("communications").document(event.id)
                        .set(
                            mapOf(
                                "type" to event.type,
                                "packageName" to event.packageName,
                                "phoneNumberHash" to event.phoneNumberHash,
                                "title" to event.title,
                                "content" to event.content,
                                "isUnknownNumber" to event.isUnknownNumber,
                                "keywordMatch" to event.keywordMatch,
                                "createdAtMillis" to event.createdAtMillis,
                                "childUid" to childUid
                            )
                        ).await()
                    communicationDao.markUploaded(event.id)
                }
            }
        }
    }

    fun hash(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
