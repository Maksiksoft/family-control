package ru.family.control.child.policy

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import ru.family.control.core.crypto.SecureStorage
import ru.family.control.core.policy.AppPolicyDao
import ru.family.control.core.policy.AppPolicyEntity
import ru.family.control.core.policy.ControlScheduleDao
import ru.family.control.core.policy.ControlScheduleEntity
import ru.family.control.core.usage.AppUsageDao
import ru.family.control.core.usage.AppUsageEntity
import java.util.Calendar
import java.util.TimeZone
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ScreenTimeRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val secureStorage: SecureStorage,
    private val usageDao: AppUsageDao,
    private val policyDao: AppPolicyDao,
    private val scheduleDao: ControlScheduleDao
) {
    private val usageManager =
        context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager

    fun deviceId(): String? = secureStorage.getEncrypted("deviceId")

    suspend fun collectAndStoreUsage() {
        val deviceId = deviceId() ?: return
        val calendar = Calendar.getInstance()
        calendar.set(Calendar.HOUR_OF_DAY, 0)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        val dayStart = calendar.timeInMillis
        val dayMillis = dayStart
        val now = System.currentTimeMillis()
        val events = usageManager.queryEvents(dayStart, now)
        val active = mutableMapOf<String, Long>()
        val totals = mutableMapOf<String, Long>()
        val launches = mutableMapOf<String, Int>()
        var event = UsageEvents.Event()

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val packageName = event.packageName ?: continue
            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED,
                UsageEvents.Event.MOVE_TO_FOREGROUND -> active[packageName] = event.timeStamp
                UsageEvents.Event.ACTIVITY_PAUSED,
                UsageEvents.Event.MOVE_TO_BACKGROUND -> {
                    val started = active.remove(packageName)
                    if (started != null) {
                        totals[packageName] =
                            totals.getOrDefault(packageName, 0L) + (event.timeStamp - started).coerceAtLeast(0L)
                    }
                }
            }
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
            ) {
                launches[packageName] = launches.getOrDefault(packageName, 0) + 1
            }
        }
        active.forEach { (packageName, started) ->
            totals[packageName] =
                totals.getOrDefault(packageName, 0L) + (now - started).coerceAtLeast(0L)
        }

        val items = totals.map { (packageName, millis) ->
            AppUsageEntity(
                deviceId = deviceId,
                packageName = packageName,
                dayMillis = dayMillis,
                foregroundMillis = millis,
                launchCount = launches.getOrDefault(packageName, 0),
                updatedAtMillis = now
            )
        }
        usageDao.replaceAll(items)
        val uid = auth.currentUser?.uid
        if (uid != null) {
            items.forEach { item ->
                runCatching {
                    firestore.collection("devices").document(deviceId)
                        .collection("usage").document("${dayMillis}_${item.packageName}")
                        .set(
                            mapOf(
                                "packageName" to item.packageName,
                                "foregroundMillis" to item.foregroundMillis,
                                "launchCount" to item.launchCount,
                                "dayMillis" to dayMillis,
                                "updatedAtMillis" to now,
                                "childUid" to uid
                            )
                        ).await()
                }
            }
        }
    }

    fun getForegroundMillis(packageName: String): Long {
        val calendar = Calendar.getInstance()
        calendar.set(Calendar.HOUR_OF_DAY, 0)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        val events = usageManager.queryEvents(calendar.timeInMillis, System.currentTimeMillis())
        val active = mutableMapOf<String, Long>()
        var total = 0L
        var event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.packageName != packageName) continue
            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED,
                UsageEvents.Event.MOVE_TO_FOREGROUND -> active[packageName] = event.timeStamp
                UsageEvents.Event.ACTIVITY_PAUSED,
                UsageEvents.Event.MOVE_TO_BACKGROUND -> {
                    val started = active.remove(packageName)
                    if (started != null) total += (event.timeStamp - started).coerceAtLeast(0L)
                }
            }
        }
        val started = active[packageName]
        if (started != null) total += (System.currentTimeMillis() - started).coerceAtLeast(0L)
        return total
    }

    fun observePolicies() = callbackFlow<List<AppPolicyEntity>> {
        val deviceId = deviceId()
        var registration: ListenerRegistration? = null
        if (deviceId == null) {
            trySend(emptyList())
        } else {
            registration = firestore.collection("devices").document(deviceId)
                .collection("appPolicies")
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        trySend(emptyList())
                        return@addSnapshotListener
                    }
                    val items = snapshot?.documents?.mapNotNull { doc ->
                        val packageName = doc.getString("packageName") ?: doc.id
                        AppPolicyEntity(
                            packageName = packageName,
                            mode = doc.getString("mode") ?: "allow",
                            dailyLimitMillis =
                                (doc.getLong("dailyLimitMinutes") ?: 0L) * 60_000L,
                            extraMinutesAllowed =
                                (doc.getLong("extraMinutesAllowed") ?: 0L).toInt(),
                            updatedAtMillis =
                                doc.getLong("updatedAtMillis") ?: System.currentTimeMillis()
                        )
                    }.orEmpty()
                    trySend(items)
                }
        }
        awaitClose { registration?.remove() }
    }

    suspend fun replacePolicies(items: List<AppPolicyEntity>) {
        policyDao.clear()
        policyDao.insertAll(items)
    }

    fun observeSchedules() = callbackFlow {
        val deviceId = deviceId()
        var registration: ListenerRegistration? = null
        if (deviceId == null) {
            trySend(emptyList<ControlScheduleEntity>())
        } else {
            registration = firestore.collection("devices").document(deviceId)
                .collection("schedules")
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        trySend(emptyList<ControlScheduleEntity>())
                        return@addSnapshotListener
                    }
                    val items = snapshot?.documents?.map { doc ->
                        ControlScheduleEntity(
                            id = doc.id,
                            name = doc.getString("name") ?: doc.id,
                            startMinute = (doc.getLong("startMinute") ?: 0L).toInt(),
                            endMinute = (doc.getLong("endMinute") ?: 1439L).toInt(),
                            daysMask = (doc.getLong("daysMask") ?: 127L).toInt(),
                            mode = doc.getString("mode") ?: "block",
                            enabled = doc.getBoolean("enabled") ?: true
                        )
                    }.orEmpty()
                    trySend(items)
                }
        }
        awaitClose { registration?.remove() }
    }

    suspend fun replaceSchedules(items: List<ControlScheduleEntity>) {
        scheduleDao.clear()
        scheduleDao.insertAll(items)
    }

    suspend fun requestExtraTime(packageName: String, minutes: Int) {
        val deviceId = deviceId() ?: return
        val eventId = UUID.randomUUID().toString()
        firestore.collection("devices").document(deviceId)
            .collection("events").document(eventId)
            .set(
                mapOf(
                    "type" to "EXTRA_TIME_REQUEST",
                    "packageName" to packageName,
                    "minutes" to minutes,
                    "status" to "pending",
                    "createdAtMillis" to System.currentTimeMillis(),
                    "childUid" to auth.currentUser?.uid
                )
            ).await()
    }

    fun topLevelCurrentPackage(): String? =
        usageManager.queryUsageStats(
            UsageStatsManager.INTERVAL_DAILY,
            System.currentTimeMillis() - 10_000,
            System.currentTimeMillis()
        ).maxByOrNull { it.lastTimeUsed }?.packageName
}
