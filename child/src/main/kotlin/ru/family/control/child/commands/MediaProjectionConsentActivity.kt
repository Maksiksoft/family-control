package ru.family.control.child.commands

import androidx.activity.ComponentActivity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MediaProjectionConsentActivity : ComponentActivity() {
    @Inject lateinit var repository: RemoteCommandRepository

    private lateinit var projectionManager: MediaProjectionManager
    private val requestConsent =
        registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { result ->
            val commandId = intent.getStringExtra(EXTRA_COMMAND_ID) ?: ""
            val type = intent.getStringExtra(EXTRA_TYPE) ?: "SCREENSHOT"
            val duration = intent.getIntExtra(EXTRA_DURATION, 15)
            if (result.resultCode == RESULT_OK && result.data != null) {
                val serviceIntent = Intent(this, ScreenCaptureService::class.java)
                    .putExtra(EXTRA_COMMAND_ID, commandId)
                    .putExtra(EXTRA_TYPE, type)
                    .putExtra(EXTRA_DURATION, duration)
                    .putExtra(EXTRA_PROJECTION_DATA, result.data)
                if (Build.VERSION.SDK_INT >= 26) {
                    startForegroundService(serviceIntent)
                } else {
                    startService(serviceIntent)
                }
            } else {
                // Report by command ID is done by the service-level repository helper.
            }
            finish()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        projectionManager =
            getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        requestConsent.launch(projectionManager.createScreenCaptureIntent())
    }

    companion object {
        const val ACTION_CONSENT = "ru.family.control.ACTION_SCREEN_CONSENT"
        const val EXTRA_COMMAND_ID = "command_id"
        const val EXTRA_TYPE = "command_type"
        const val EXTRA_DURATION = "duration"
        const val EXTRA_PROJECTION_DATA = "projection_data"
    }
}
