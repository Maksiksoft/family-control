package ru.family.control.child.commands

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import ru.family.control.child.MainActivity
import javax.inject.Inject

@AndroidEntryPoint
class ChildFirebaseMessagingService : FirebaseMessagingService() {
    @Inject lateinit var repository: RemoteCommandRepository
    @Inject lateinit var dispatcher: RemoteCommandDispatcher
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        scope.launch { runCatching { repository.registerFcmToken() } }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val commandId = message.data["commandId"] ?: return
        val deviceId = message.data["deviceId"] ?: return
        if (deviceId != repository.deviceId()) return

        scope.launch {
            val command = repository.verifyAndGetCommand(commandId)
            if (command == null) return@launch
            when (command.type) {
                "LOCK_SCREEN",
                "RING",
                "SHOW_LOCATION",
                "PAUSE_INTERNET",
                "REQUEST_CAMERA",
                "REQUEST_MICROPHONE" ->
                    dispatcher.execute(command)

                "SCREENSHOT",
                "SCREEN_STREAM" ->
                    showProjectionConsent(command)
            }
        }
    }

    private fun showProjectionConsent(command: RemoteCommand) {
        val intent = Intent(this, MediaProjectionConsentActivity::class.java)
            .setAction(MediaProjectionConsentActivity.ACTION_CONSENT)
            .putExtra(MediaProjectionConsentActivity.EXTRA_COMMAND_ID, command.id)
            .putExtra(MediaProjectionConsentActivity.EXTRA_TYPE, command.type)
            .putExtra(
                MediaProjectionConsentActivity.EXTRA_DURATION,
                command.durationSeconds
            )
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
