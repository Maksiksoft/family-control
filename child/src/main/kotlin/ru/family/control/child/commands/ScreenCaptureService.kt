package ru.family.control.child.commands

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.google.firebase.storage.FirebaseStorage
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.tasks.await
import ru.family.control.child.MainActivity
import java.io.ByteArrayOutputStream
import java.util.UUID
import javax.inject.Inject
import kotlin.math.max

@AndroidEntryPoint
class ScreenCaptureService : Service() {
    @Inject lateinit var repository: RemoteCommandRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var commandId: String = ""
    private var captureType: String = "SCREENSHOT"
    private var durationSeconds: Int = 15
    private var captureStopped = false
    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            stopCapture(stopProjection = false)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        commandId = intent?.getStringExtra(MediaProjectionConsentActivity.EXTRA_COMMAND_ID).orEmpty()
        captureType =
            intent?.getStringExtra(MediaProjectionConsentActivity.EXTRA_TYPE) ?: "SCREENSHOT"
        durationSeconds =
            intent?.getIntExtra(MediaProjectionConsentActivity.EXTRA_DURATION, 15) ?: 15
        val projectionResultData =
            if (Build.VERSION.SDK_INT >= 33) {
                intent?.getParcelableExtra(
                    MediaProjectionConsentActivity.EXTRA_PROJECTION_DATA,
                    Intent::class.java
                )
            } else {
                @Suppress("DEPRECATION")
                intent?.getParcelableExtra(MediaProjectionConsentActivity.EXTRA_PROJECTION_DATA)
            }
        createChannel()
        startForegroundNotification()

        if (projectionResultData != null) {
            val manager =
                getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            mediaProjection = manager.getMediaProjection(
                android.app.Activity.RESULT_OK,
                projectionResultData
            )
            mediaProjection?.registerCallback(projectionCallback, Handler(Looper.getMainLooper()))
            startCapture()
        } else {
            scope.launch {
                repository.sendEvent("SCREEN_CAPTURE_DENIED", mapOf("commandId" to commandId))
                repository.reportResultById(commandId, "consent_denied")
            }
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun startCapture() {
        val metrics = resources.displayMetrics
        val width = max(320, metrics.widthPixels)
        val height = max(320, metrics.heightPixels)
        val density = metrics.densityDpi
        imageReader = ImageReader.newInstance(width, height, android.graphics.PixelFormat.RGBA_8888, 2)
        val reader = imageReader!!
        virtualDisplay = mediaProjection?.createVirtualDisplay(
            "FamilyControlScreenCapture",
            width,
            height,
            density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            null
        )

        scope.launch {
            val endMillis = System.currentTimeMillis() +
                (if (captureType == "SCREENSHOT") 1 else durationSeconds.coerceIn(5, 60)) * 1000L
            do {
                val bytes = captureReader(reader)
                if (bytes != null) uploadFrame(bytes)
                if (captureType == "SCREENSHOT") break
                delay(800)
            } while (System.currentTimeMillis() < endMillis)
            repository.sendEvent(
                if (captureType == "SCREENSHOT") "SCREENSHOT_COMPLETED"
                else "SCREEN_STREAM_COMPLETED",
                mapOf("commandId" to commandId)
            )
            stopCapture()
        }
    }

    private suspend fun captureReader(reader: ImageReader): ByteArray? =
        withContext(Dispatchers.Main.immediate) {
            val image: Image = reader.acquireLatestImage() ?: return@withContext null
            val planes = image.planes
            val buffer = planes[0].buffer
            val pixelStride = planes[0].pixelStride
            val rowStride = planes[0].rowStride
            val rowPadding = rowStride - pixelStride * reader.width
            val bitmap = Bitmap.createBitmap(
                reader.width + rowPadding / pixelStride,
                reader.height,
                Bitmap.Config.ARGB_8888
            )
            buffer.rewind()
            bitmap.copyPixelsFromBuffer(buffer)
            val cropped = Bitmap.createBitmap(
                bitmap,
                0,
                0,
                reader.width,
                reader.height
            )
            val stream = ByteArrayOutputStream()
            cropped.compress(Bitmap.CompressFormat.JPEG, 55, stream)
            bitmap.recycle()
            cropped.recycle()
            image.close()
            stream.toByteArray()
        }

    private suspend fun uploadFrame(bytes: ByteArray) {
        val deviceId = repository.deviceId() ?: return
        val frameId = UUID.randomUUID().toString()
        val ref = FirebaseStorage.getInstance().reference
            .child("devices/$deviceId/screen/$frameId.jpg")
        runCatching {
            ref.putBytes(bytes).await()
            repository.sendEvent(
                if (captureType == "SCREENSHOT") "SCREENSHOT_READY"
                else "SCREEN_FRAME_READY",
                mapOf(
                    "commandId" to commandId,
                    "storagePath" to ref.path,
                    "frameId" to frameId
                )
            )
        }
    }

    private fun stopCapture(stopProjection: Boolean = true) {
        if (captureStopped) return
        captureStopped = true
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null
        if (stopProjection) mediaProjection?.stop()
        mediaProjection = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Демонстрация экрана",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Экран доступен родителю только после подтверждения"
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
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("Телефон под родительским контролем")
            .setContentText("Экранное изображение передаётся родителю")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL_ID = "family_control_screen"
        const val NOTIFICATION_ID = 1006
    }
}
