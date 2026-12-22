package ru.family.control.parent

import android.app.Application
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class FamilyControlParentApp : Application() {
    override fun onCreate() {
        super.onCreate()
        if (FirebaseApp.initializeApp(this) == null) {
            Log.w(TAG, "Firebase config missing; initializing an offline placeholder.")
            FirebaseApp.initializeApp(
                this,
                FirebaseOptions.Builder()
                    .setApplicationId("1:000000000000:android:unconfigured")
                    .setApiKey("unconfigured")
                    .setProjectId("family-control-unconfigured")
                    .build()
            )
        }
    }

    companion object {
        private const val TAG = "FamilyControlParent"
    }
}
