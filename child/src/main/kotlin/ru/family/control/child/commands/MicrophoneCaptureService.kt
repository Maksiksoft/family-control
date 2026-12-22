package ru.family.control.child.commands

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.google.firebase.storage.FirebaseStorage
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import ru.family.control.child.MainActivity
import java.io.File
import java.util.UUID
import javax.inject.Inject

@AndroidEntryPoint
class MicrophoneCaptureService : Service() {
    @Inject lateinit var repository: RemoteCommandRepository
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var recorder: MediaRecorder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val commandId = intent?.getStringExtra(EXTRA_COMMAND_ID).orEmpty()
        val duration = intent?.getIntExtra(EXTRA_DURATION, 15)?.coerceIn(5, 60) ?: 15
        createChannel()
        startForegroundNotification()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            report(commandId, "permission_denied")
            stopSelf()
            return START_NOT_STICKY
        }
        startRecording(commandId, duration)
        return START_NOT_STICKY
    }

    private fun startRecording(commandId: String, durationSeconds: Int) {
        val file = File(cacheDir, "family_control_audio_${UUID.randomUUID()}.m4a")
        try {
            recorder = if (Build.VERSION.SDK_INT >= 31) {
                MediaRecorder(this)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            scope.launch {
                delay(durationSeconds * 1000L)
                stopAndUpload(commandId, file)
            }
        } catch (error: Throwable) {
            report(commandId, "microphone_error", error.message)
            stopSelf()
        }
    }

    private suspend fun stopAndUpload(commandId: String, file: File) {
        try {
            recorder?.stop()
        } catch (_: Throwable) {
            // A short/failed recording can stop without an available final chunk.
        }
        recorder?.release()
        recorder = null

        val deviceId = repository.deviceId() ?: run {
            stopSelf()
            return
        }
        val clipId = UUID.randomUUID().toString()
        val ref = FirebaseStorage.getInstance().reference
            .child("devices/$deviceId/microphone/$clipId.m4a")
        runCatching {
            ref.putFile(android.net.Uri.fromFile(file)).await()
            repository.sendEvent(
                "MICROPHONE_CLIP_READY",
                mapOf(
                    "commandId" to commandId,
                    "storagePath" to ref.path,
                    "clipId" to clipId
                )
            )
            report(commandId, "clip_uploaded")
        }.onFailure {
            report(commandId, "microphone_error", it.message)
        }
        file.delete()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun report(commandId: String, result: String, details: String? = null) {
        scope.launch {
            val command =
                RemoteCommand(commandId, "REQUEST_MICROPHONE", System.currentTimeMillis(), 15, null)
            repository.reportResult(command, result, details)
        }
    }

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Микрофон",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Краткая запись после удалённой команды родителя"
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun startForegroundNotification() {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Телефон под родительским контролем")
            .setContentText("Микрофон запускается только после разрешения")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onDestroy() {
        recorder?.release()
        recorder = null
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val EXTRA_COMMAND_ID = "command_id"
        const val EXTRA_DURATION = "duration"
        const val CHANNEL_ID = "family_control_microphone"
        const val NOTIFICATION_ID = 1008
    }
}
