package ru.family.control.child.communications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentResolver
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.provider.CallLog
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
import java.util.UUID
import javax.inject.Inject

@AndroidEntryPoint
class CommunicationForegroundService : Service() {
    @Inject lateinit var repository: CommunicationRepository
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        createChannel()
        scope.launch {
            while (true) {
                syncCallLog(contentResolver)
                syncSmsLog(contentResolver)
                repository.retryPending()
                delay(15 * 60 * 1000L)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_call)
            .setContentTitle("Телефон под родительским контролем")
            .setContentText("Журналы звонков и SMS синхронизируются")
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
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

    private suspend fun syncCallLog(resolver: ContentResolver) {
        val since = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
        resolver.query(
            CallLog.Calls.CONTENT_URI,
            arrayOf(
                CallLog.Calls._ID,
                CallLog.Calls.NUMBER,
                CallLog.Calls.TYPE,
                CallLog.Calls.DURATION,
                CallLog.Calls.DATE
            ),
            "${CallLog.Calls.DATE} >= ?",
            arrayOf(since.toString()),
            "${CallLog.Calls.DATE} DESC"
        )?.use { cursor ->
            val idIndex = cursor.getColumnIndexOrThrow(CallLog.Calls._ID)
            val numberIndex = cursor.getColumnIndexOrThrow(CallLog.Calls.NUMBER)
            val typeIndex = cursor.getColumnIndexOrThrow(CallLog.Calls.TYPE)
            val dateIndex = cursor.getColumnIndexOrThrow(CallLog.Calls.DATE)
            while (cursor.moveToNext()) {
                val number = cursor.getString(numberIndex)
                val unknown = !SmsBroadcastReceiver.isKnownContact(this, number)
                val event = repository.newEvent(
                    type = "CALL_${cursor.getInt(typeIndex)}",
                    phoneNumber = number,
                    unknown = unknown
                ) ?: continue
                repository.saveAndSync(event.copy(id = "call_${cursor.getString(idIndex)}"))
            }
        }
    }

    private suspend fun syncSmsLog(resolver: ContentResolver) {
        val since = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
        resolver.query(
            android.provider.Telephony.Sms.CONTENT_URI,
            arrayOf(
                android.provider.Telephony.Sms._ID,
                android.provider.Telephony.Sms.ADDRESS,
                android.provider.Telephony.Sms.BODY,
                android.provider.Telephony.Sms.DATE,
                android.provider.Telephony.Sms.TYPE
            ),
            "${android.provider.Telephony.Sms.DATE} >= ?",
            arrayOf(since.toString()),
            "${android.provider.Telephony.Sms.DATE} DESC"
        )?.use { cursor ->
            val idIndex = cursor.getColumnIndexOrThrow(android.provider.Telephony.Sms._ID)
            val addressIndex = cursor.getColumnIndexOrThrow(android.provider.Telephony.Sms.ADDRESS)
            val bodyIndex = cursor.getColumnIndexOrThrow(android.provider.Telephony.Sms.BODY)
            val typeIndex = cursor.getColumnIndexOrThrow(android.provider.Telephony.Sms.TYPE)
            while (cursor.moveToNext()) {
                val number = cursor.getString(addressIndex)
                val unknown = !SmsBroadcastReceiver.isKnownContact(this, number)
                val event = repository.newEvent(
                    type = "SMS_${cursor.getInt(typeIndex)}",
                    phoneNumber = number,
                    content = cursor.getString(bodyIndex),
                    unknown = unknown
                ) ?: continue
                repository.saveAndSync(event.copy(id = "sms_${cursor.getString(idIndex)}"))
            }
        }
    }

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Звонки и SMS",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Синхронизация журнала связи"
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
        const val CHANNEL_ID = "family_control_communications"
        const val NOTIFICATION_ID = 1004

        fun start(context: android.content.Context) {
            val intent = Intent(context, CommunicationForegroundService::class.java)
            if (Build.VERSION.SDK_INT >= 26) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}
