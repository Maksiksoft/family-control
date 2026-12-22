package ru.family.control.child.communications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class SmsBroadcastReceiver : BroadcastReceiver() {
    @Inject lateinit var repository: CommunicationRepository
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        val sender = messages.firstOrNull()?.originatingAddress
        val body = messages.joinToString("") { it.messageBody.orEmpty() }
        val unknown = sender != null && !isKnownContact(context, sender)
        val event = repository.newEvent(
            type = "SMS_RECEIVED",
            phoneNumber = sender,
            content = body,
            unknown = unknown
        ) ?: return
        scope.launch { repository.saveAndSync(event) }
    }

    companion object {
        fun isKnownContact(context: Context, number: String): Boolean {
            val uri = android.provider.ContactsContract.PhoneLookup.CONTENT_FILTER_URI
                .buildUpon()
                .appendPath(number)
                .build()
            context.contentResolver.query(
                uri,
                arrayOf(android.provider.ContactsContract.PhoneLookup._ID),
                null,
                null,
                null
            )?.use { cursor -> return cursor.moveToFirst() }
            return false
        }
    }
}
