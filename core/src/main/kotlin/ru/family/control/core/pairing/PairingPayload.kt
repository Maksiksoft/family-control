package ru.family.control.core.pairing

import com.google.gson.Gson
import java.util.UUID

/** Data placed inside the QR. It contains no Firebase credentials or parent secrets. */
data class PairingPayload(
    val deviceId: String,
    val pairingCode: String,
    val createdAtMillis: Long,
    val expiresAtMillis: Long
) {
    fun encode(): String = "FC1:" + android.util.Base64.encodeToString(
        Gson().toJson(this).toByteArray(Charsets.UTF_8),
        android.util.Base64.NO_WRAP or android.util.Base64.URL_SAFE
    )

    companion object {
        fun decode(text: String): PairingPayload? = runCatching {
            require(text.startsWith("FC1:"))
            val json = String(
                android.util.Base64.decode(text.removePrefix("FC1:"), android.util.Base64.NO_WRAP or android.util.Base64.URL_SAFE),
                Charsets.UTF_8
            )
            Gson().fromJson(json, PairingPayload::class.java)
        }.getOrNull()

        fun create(): PairingPayload {
            val now = System.currentTimeMillis()
            val code = (100000..999999).random().toString()
            return PairingPayload(UUID.randomUUID().toString(), code, now, now + 10 * 60 * 1000)
        }
    }
}
