package ru.family.control.child.location

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import ru.family.control.core.crypto.SecureStorage
import ru.family.control.core.location.GeofenceEntity
import ru.family.control.core.location.LocationPointEntity
import ru.family.control.core.location.LocationPointDao
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LocationRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val secureStorage: SecureStorage,
    private val locationPointDao: LocationPointDao
) {
    fun deviceId(): String? = secureStorage.getEncrypted("deviceId")

    suspend fun retryPendingLocations() {
        locationPointDao.pending().collect { pending ->
            pending.forEach { point ->
                runCatching {
                    val childUid = auth.currentUser?.uid ?: return@runCatching
                    firestore.collection("devices").document(point.deviceId)
                        .collection("locations").document(point.id)
                        .set(
                            mapOf(
                                "latitude" to point.latitude,
                                "longitude" to point.longitude,
                                "accuracyMeters" to point.accuracyMeters,
                                "batteryPercent" to point.batteryPercent,
                                "recordedAtMillis" to point.recordedAtMillis,
                                "childUid" to childUid
                            )
                        ).await()
                    locationPointDao.markUploaded(point.id)
                }
            }
        }
    }

    suspend fun saveAndSync(locationPoint: LocationPointEntity) {
        locationPointDao.insert(locationPoint)
        val deviceId = locationPoint.deviceId
        val childUid = auth.currentUser?.uid ?: return
        runCatching {
            firestore.collection("devices").document(deviceId)
                .collection("locations").document(locationPoint.id)
                .set(
                    mapOf(
                        "latitude" to locationPoint.latitude,
                        "longitude" to locationPoint.longitude,
                        "accuracyMeters" to locationPoint.accuracyMeters,
                        "batteryPercent" to locationPoint.batteryPercent,
                        "recordedAtMillis" to locationPoint.recordedAtMillis,
                        "childUid" to childUid
                    )
                ).await()
            locationPointDao.markUploaded(locationPoint.id)
        }
    }

    suspend fun sendSos(latitude: Double?, longitude: Double?, batteryPercent: Int) {
        val deviceId = deviceId() ?: return
        val id = UUID.randomUUID().toString()
        val event = mapOf(
            "type" to "SOS",
            "latitude" to latitude,
            "longitude" to longitude,
            "batteryPercent" to batteryPercent,
            "createdAtMillis" to System.currentTimeMillis(),
            "childUid" to auth.currentUser?.uid
        )
        firestore.collection("devices").document(deviceId)
            .collection("events").document(id).set(event).await()
    }

    suspend fun sendGeofenceEvent(
        geofenceId: String,
        name: String,
        transition: String,
        latitude: Double?,
        longitude: Double?,
        batteryPercent: Int
    ) {
        val deviceId = deviceId() ?: return
        val id = UUID.randomUUID().toString()
        val event = mapOf(
            "type" to "GEOFENCE_$transition",
            "geofenceId" to geofenceId,
            "name" to name,
            "latitude" to latitude,
            "longitude" to longitude,
            "batteryPercent" to batteryPercent,
            "createdAtMillis" to System.currentTimeMillis(),
            "childUid" to auth.currentUser?.uid
        )
        firestore.collection("devices").document(deviceId)
            .collection("events").document(id).set(event).await()
    }

    fun observeGeofences(): Flow<List<GeofenceEntity>> = callbackFlow {
        val deviceId = deviceId()
        var registration: ListenerRegistration? = null
        if (deviceId == null) {
            trySend(emptyList())
        } else {
            registration = firestore.collection("devices").document(deviceId)
                .collection("geofences")
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        trySend(emptyList())
                        return@addSnapshotListener
                    }
                    val items = snapshot?.documents?.mapNotNull { doc ->
                        val latitude = doc.getDouble("latitude") ?: return@mapNotNull null
                        val longitude = doc.getDouble("longitude") ?: return@mapNotNull null
                        val radius = (doc.getDouble("radiusMeters") ?: 150.0).toFloat()
                        GeofenceEntity(
                            id = doc.id,
                            name = doc.getString("name") ?: doc.id,
                            latitude = latitude,
                            longitude = longitude,
                            radiusMeters = radius,
                            enabled = doc.getBoolean("enabled") ?: true
                        )
                    }.orEmpty()
                    trySend(items)
                }
        }
        awaitClose { registration?.remove() }
    }
}
