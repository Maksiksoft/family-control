package ru.family.control.child.communications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.ContactsContract
import android.telephony.TelephonyManager
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class CallStateReceiver : BroadcastReceiver() {
    @Inject lateinit var repository: CommunicationRepository
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE)
        val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
        if (state != TelephonyManager.EXTRA_STATE_RINGING || number.isNullOrBlank()) return
        val unknown = !isKnownContact(context, number)
        val event = repository.newEvent(
            type = if (unknown) "UNKNOWN_CALL" else "CALL_RINGING",
            phoneNumber = number,
            unknown = unknown
        ) ?: return
        scope.launch { repository.saveAndSync(event) }
    }

    private fun isKnownContact(context: Context, number: String): Boolean =
        SmsBroadcastReceiver.isKnownContact(context, number)
}
