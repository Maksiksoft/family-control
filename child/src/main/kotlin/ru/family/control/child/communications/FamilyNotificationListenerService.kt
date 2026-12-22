package ru.family.control.child.communications

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

@AndroidEntryPoint
class FamilyNotificationListenerService : NotificationListenerService() {
    @Inject lateinit var repository: CommunicationRepository
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        scope.launch {
            val deviceId = repository.deviceId() ?: return@launch
            val config = runCatching {
                FirebaseFirestore.getInstance()
                    .collection("devices").document(deviceId)
                    .collection("settings").document("notifications").get().await()
            }.getOrNull()

            val allowed = config?.get("messengerPackages") as? List<*>
                ?: listOf(
                    "com.whatsapp",
                    "org.telegram.messenger",
                    "com.viber.voip",
                    "com.facebook.orca"
                )
            if (allowed.none { sbn.packageName.startsWith(it.toString()) }) return@launch

            val keywords = config?.get("keywords") as? List<*> ?: emptyList<Any>()
            val extras = sbn.notification.extras
            val title = extras.getCharSequence("android.title")?.toString()
            val text = extras.getCharSequence("android.text")?.toString()
            val matched = keywords
                .mapNotNull { it?.toString()?.trim()?.takeIf(String::isNotEmpty) }
                .firstOrNull { keyword ->
                    val haystack = "${title.orEmpty()} ${text.orEmpty()}".lowercase()
                    haystack.contains(keyword.lowercase())
                }

            val event = repository.newEvent(
                type = "MESSENGER_NOTIFICATION",
                packageName = sbn.packageName,
                title = title,
                content = text,
                keywordMatch = matched
            ) ?: return@launch
            repository.saveAndSync(event)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
