package ru.family.control.child

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import com.google.zxing.common.BitMatrix
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import ru.family.control.core.crypto.SecureStorage
import ru.family.control.core.pairing.PairingPayload
import ru.family.control.core.pairing.PairingRepository
import ru.family.control.core.pairing.PairingState
import javax.inject.Inject

@HiltViewModel
class PairingViewModel @Inject constructor(
    private val auth: FirebaseAuth,
    private val pairingRepository: PairingRepository,
    private val secureStorage: SecureStorage
) : ViewModel() {
    private val _uiState = MutableStateFlow(PairingUiState())
    val uiState: StateFlow<PairingUiState> = _uiState.asStateFlow()

    init {
        ensureAnonymousAccount()
    }

    private fun ensureAnonymousAccount() {
        viewModelScope.launch {
            val user = auth.currentUser ?: runCatching {
                auth.signInAnonymously().await().user
            }.onFailure {
                _uiState.value = _uiState.value.copy(error = it.message)
            }.getOrNull()
            if (user == null) {
                _uiState.value = _uiState.value.copy(error = "Не удалось создать анонимную учётную запись")
                return@launch
            }
            val existingDeviceId = secureStorage.getEncrypted("deviceId")
            val payload = if (existingDeviceId != null) {
                PairingPayload(
                    existingDeviceId,
                    secureStorage.getEncrypted("pairingCode") ?: (100000..999999).random().toString(),
                    System.currentTimeMillis(),
                    System.currentTimeMillis() + 10 * 60 * 1000
                )
            } else {
                PairingPayload.create()
            }
            secureStorage.putEncrypted("deviceId", payload.deviceId)
            secureStorage.putEncrypted("pairingCode", payload.pairingCode)
            pairingRepository.createChildPairingRequest(payload, user.uid)
            _uiState.value = _uiState.value.copy(payload = payload)
            viewModelScope.launch {
                pairingRepository.observePairing(payload.deviceId).collect { state ->
                    _uiState.value = _uiState.value.copy(pairingState = state)
                }
            }
        }
    }
}
