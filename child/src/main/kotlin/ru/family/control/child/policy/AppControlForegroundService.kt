package ru.family.control.child.policy

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.family.control.child.MainActivity
import ru.family.control.core.policy.AppPolicyDao
import ru.family.control.core.policy.ControlScheduleDao
import javax.inject.Inject

@AndroidEntryPoint
class AppControlForegroundService : Service() {
    @Inject lateinit var screenTimeRepository: ScreenTimeRepository
    @Inject lateinit var policyDao: AppPolicyDao
    @Inject lateinit var scheduleDao: ControlScheduleDao

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        createChannel()
        observeRemotePolicies()
        startPeriodicUsageSync()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        return START_STICKY
    }

    private fun observeRemotePolicies() {
        scope.launch {
            screenTimeRepository.observePolicies().collect { items ->
                screenTimeRepository.replacePolicies(items)
            }
        }
        scope.launch {
            screenTimeRepository.observeSchedules().collect { items ->
                screenTimeRepository.replaceSchedules(items)
            }
        }
    }

    private fun startPeriodicUsageSync() {
        scope.launch {
            while (true) {
                screenTimeRepository.collectAndStoreUsage()
                delay(15 * 60 * 1000L)
            }
        }
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("Телефон под родительским контролем")
            .setContentText("Экранное время и блокировка приложений активны")
            .setContentIntent(open)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
    }

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Экранное время",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Постоянный индикатор семейного контроля"
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL_ID = "family_control_screen_time"
        const val NOTIFICATION_ID = 1003

        fun start(context: Context) {
            val intent = Intent(context, AppControlForegroundService::class.java)
            if (Build.VERSION.SDK_INT >= 26) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}
