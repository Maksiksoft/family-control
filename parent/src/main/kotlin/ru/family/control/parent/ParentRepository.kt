package ru.family.control.parent

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class ChildDevice(
    val deviceId: String,
    val childUid: String = "",
    val status: String = "paired"
)

data class LocationSample(
    val id: String,
    val latitude: Double,
    val longitude: Double,
    val batteryPercent: Int,
    val accuracyMeters: Float,
    val recordedAtMillis: Long
)

data class EventSample(
    val id: String,
    val type: String,
    val createdAtMillis: Long,
    val fields: Map<String, Any?>
)

data class UsageSample(
    val id: String,
    val packageName: String,
    val foregroundMillis: Long,
    val launchCount: Int
)

@Singleton
class ParentRepository @Inject constructor(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
    private val messaging: FirebaseMessaging,
    private val functions: FirebaseFunctions
) {
    fun observeChildren(): Flow<List<ChildDevice>> = callbackFlow {
        var childrenRegistration: ListenerRegistration? = null
        val authListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            childrenRegistration?.remove()
            val uid = firebaseAuth.currentUser?.uid
            if (uid == null) {
                trySend(emptyList())
            } else {
                childrenRegistration = firestore.collection("parents").document(uid)
                    .collection("children")
                    .addSnapshotListener { snapshot, error ->
                        if (error != null) {
                            trySend(emptyList())
                            return@addSnapshotListener
                        }
                        trySend(snapshot?.documents?.map { doc ->
                            ChildDevice(
                                deviceId = doc.id,
                                childUid = doc.getString("childUid").orEmpty(),
                                status = doc.getString("status") ?: "paired"
                            )
                        }.orEmpty())
                    }
            }
        }
        auth.addAuthStateListener(authListener)
        awaitClose {
            auth.removeAuthStateListener(authListener)
            childrenRegistration?.remove()
        }
    }

    fun observeLocations(deviceId: String): Flow<List<LocationSample>> = callbackFlow {
        val registration = firestore.collection("devices").document(deviceId)
            .collection("locations")
            .orderBy("recordedAtMillis", com.google.firebase.firestore.Query.Direction.DESCENDING)
            .limit(500)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                trySend(snapshot?.documents?.mapNotNull { doc ->
                    val latitude = doc.getDouble("latitude") ?: return@mapNotNull null
                    val longitude = doc.getDouble("longitude") ?: return@mapNotNull null
                    LocationSample(
                        id = doc.id,
                        latitude = latitude,
                        longitude = longitude,
                        batteryPercent = (doc.getLong("batteryPercent") ?: -1L).toInt(),
                        accuracyMeters = (doc.getDouble("accuracyMeters") ?: 0.0).toFloat(),
                        recordedAtMillis = doc.getLong("recordedAtMillis") ?: 0L
                    )
                }?.sortedBy { it.recordedAtMillis }.orEmpty())
            }
        awaitClose { registration.remove() }
    }

    fun observeUsage(deviceId: String): Flow<List<UsageSample>> = callbackFlow {
        val registration = firestore.collection("devices").document(deviceId)
            .collection("usage")
            .limit(100)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                trySend(snapshot?.documents?.map { doc ->
                    UsageSample(
                        id = doc.id,
                        packageName = doc.getString("packageName") ?: doc.id,
                        foregroundMillis = doc.getLong("foregroundMillis") ?: 0L,
                        launchCount = (doc.getLong("launchCount") ?: 0L).toInt()
                    )
                }?.sortedByDescending { it.foregroundMillis }.orEmpty())
            }
        awaitClose { registration.remove() }
    }

    fun observeEvents(deviceId: String): Flow<List<EventSample>> = callbackFlow {
        val registration = firestore.collection("devices").document(deviceId)
            .collection("events")
            .orderBy("createdAtMillis", com.google.firebase.firestore.Query.Direction.DESCENDING)
            .limit(100)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                trySend(snapshot?.documents?.map { doc ->
                    EventSample(
                        id = doc.id,
                        type = doc.getString("type") ?: "EVENT",
                        createdAtMillis = doc.getLong("createdAtMillis") ?: 0L,
                        fields = doc.data.orEmpty()
                    )
                }.orEmpty())
            }
        awaitClose { registration.remove() }
    }

    suspend fun registerParentToken() {
        val uid = auth.currentUser?.uid ?: return
        val token = messaging.token.await()
        firestore.collection("parents").document(uid)
            .set(mapOf("fcmToken" to token, "fcmUpdatedAtMillis" to System.currentTimeMillis()), com.google.firebase.firestore.SetOptions.merge()).await()
    }

    suspend fun setAppPolicy(
        deviceId: String,
        packageName: String,
        mode: String,
        dailyLimitMinutes: Int
    ) {
        require(packageName.matches(Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+"))) {
            "Enter a valid Android package name"
        }
        require(dailyLimitMinutes >= 0) { "Daily limit cannot be negative" }
        firestore.collection("devices").document(deviceId)
            .collection("appPolicies").document(packageName)
            .set(
                mapOf(
                    "packageName" to packageName,
                    "mode" to mode,
                    "dailyLimitMinutes" to dailyLimitMinutes,
                    "extraMinutesAllowed" to 0,
                    "updatedAtMillis" to System.currentTimeMillis()
                )
            ).await()
    }

    suspend fun setSchedule(
        deviceId: String,
        name: String,
        startMinute: Int,
        endMinute: Int,
        daysMask: Int,
        mode: String,
        enabled: Boolean
    ) {
        val id = name.lowercase().replace(Regex("[^a-z0-9а-я]+"), "_").trim('_')
            .ifBlank { UUID.randomUUID().toString() }
        firestore.collection("devices").document(deviceId)
            .collection("schedules").document(id)
            .set(
                mapOf(
                    "name" to name,
                    "startMinute" to startMinute,
                    "endMinute" to endMinute,
                    "daysMask" to daysMask,
                    "mode" to mode,
                    "enabled" to enabled
                )
            ).await()
    }

    suspend fun setDnsPolicy(deviceId: String, domain: String, mode: String, category: String?) {
        val normalizedDomain = domain.lowercase().trim().removePrefix("*.").trimEnd('.')
        require(normalizedDomain.matches(Regex("(?=.{1,253}$)([a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}"))) {
            "Enter a valid domain name"
        }
        firestore.collection("devices").document(deviceId)
            .collection("dnsPolicies").document(normalizedDomain)
            .set(
                mapOf(
                    "domain" to normalizedDomain,
                    "mode" to mode,
                    "category" to category,
                    "updatedAtMillis" to System.currentTimeMillis()
                )
            ).await()
    }

    suspend fun sendCommand(deviceId: String, type: String, durationSeconds: Int = 15) {
        val uid = auth.currentUser?.uid ?: throw IllegalStateException("Parent is not signed in")
        val device = firestore.collection("devices").document(deviceId).get().await()
        if (device.getString("parentUid") != uid) {
            throw SecurityException("Device does not belong to this parent")
        }
        val childUid = device.getString("childUid")
        val commandId = UUID.randomUUID().toString()
        val nonce = UUID.randomUUID().toString()
        firestore.collection("devices").document(deviceId)
            .collection("commands").document(commandId)
            .set(
                mapOf(
                    "deviceId" to deviceId,
                    "childUid" to childUid,
                    "parentUid" to uid,
                    "type" to type,
                    "durationSeconds" to durationSeconds,
                    "nonce" to nonce,
                    "status" to "pending",
                    "requestedAtMillis" to System.currentTimeMillis()
                )
            ).await()
        try {
            functions.getHttpsCallable("sendChildCommand")
                .call(mapOf("deviceId" to deviceId, "commandId" to commandId))
                .await()
        } catch (error: Exception) {
            firestore.collection("devices").document(deviceId)
                .collection("commands").document(commandId)
                .update("status", "failed", "result", error.message ?: "FCM send failed")
                .await()
            throw error
        }
    }

    suspend fun approveExtraTime(deviceId: String, eventId: String, packageName: String, minutes: Int) {
        val policyRef = firestore.collection("devices").document(deviceId)
            .collection("appPolicies").document(packageName)
        val policy = policyRef.get().await()
        val existingExtra = (policy.getLong("extraMinutesAllowed") ?: 0L).toInt()
        policyRef.set(
            mapOf(
                "packageName" to packageName,
                "mode" to (policy.getString("mode") ?: "limited"),
                "dailyLimitMinutes" to (policy.getLong("dailyLimitMinutes") ?: 0L),
                "extraMinutesAllowed" to existingExtra + minutes,
                "updatedAtMillis" to System.currentTimeMillis()
            ),
            com.google.firebase.firestore.SetOptions.merge()
        ).await()
        firestore.collection("devices").document(deviceId)
            .collection("events").document(eventId)
            .update(
                mapOf(
                    "status" to "approved",
                    "approvedMinutes" to minutes,
                    "approvedAtMillis" to System.currentTimeMillis()
                )
            ).await()
    }
}
