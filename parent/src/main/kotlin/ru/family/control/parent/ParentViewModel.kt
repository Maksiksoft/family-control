package ru.family.control.parent

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import ru.family.control.core.pairing.PairingPayload
import ru.family.control.core.pairing.PairingRepository
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import javax.inject.Inject

@HiltViewModel
class ParentViewModel @Inject constructor(
    private val auth: FirebaseAuth,
    private val pairingRepository: PairingRepository,
    private val parentRepository: ParentRepository
) : ViewModel() {
    private val _ui = MutableStateFlow(ParentUiState(auth.currentUser != null))
    val ui: StateFlow<ParentUiState> = _ui.asStateFlow()
    private val selectedDevice = MutableStateFlow<String?>(null)
    val children: StateFlow<List<ChildDevice>> =
        parentRepository.observeChildren()
            .let { flow ->
                flow.stateIn(
                    viewModelScope,
                    SharingStarted.WhileSubscribed(5_000),
                    emptyList()
                )
            }

    val locations: StateFlow<List<LocationSample>> =
        selectedDevice.flatMapLatest { id ->
            id?.let(parentRepository::observeLocations) ?: flowOf(emptyList())
        }.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5_000), emptyList())

    val usage: StateFlow<List<UsageSample>> =
        selectedDevice.flatMapLatest { id ->
            id?.let(parentRepository::observeUsage) ?: flowOf(emptyList())
        }.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5_000), emptyList())

    val events: StateFlow<List<EventSample>> =
        selectedDevice.flatMapLatest { id ->
            id?.let(parentRepository::observeEvents) ?: flowOf(emptyList())
        }.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        if (auth.currentUser != null) {
            viewModelScope.launch { runCatching { parentRepository.registerParentToken() } }
        }
    }

    fun selectDevice(deviceId: String) {
        selectedDevice.value = deviceId
    }

    fun signIn(email: String, password: String) {
        viewModelScope.launch {
            _ui.value = _ui.value.copy(loading = true, error = null)
            runCatching {
                auth.signInWithEmailAndPassword(email.trim(), password).await()
            }.onSuccess {
                _ui.value = _ui.value.copy(loading = false, signedIn = auth.currentUser != null)
                viewModelScope.launch { parentRepository.registerParentToken() }
            }.onFailure {
                _ui.value = _ui.value.copy(loading = false, error = it.message)
            }
        }
    }

    fun bind(payload: PairingPayload) {
        viewModelScope.launch {
            val parent = auth.currentUser
            if (parent == null) {
                _ui.value = _ui.value.copy(error = "Сначала войдите")
                return@launch
            }
            _ui.value = _ui.value.copy(loading = true, error = null)
            runCatching {
                pairingRepository.bindFromParent(payload, parent.uid)
            }.onSuccess { deviceId ->
                _ui.value = _ui.value.copy(
                    loading = false,
                    boundDeviceId = deviceId,
                    message = "Устройство привязано"
                )
            }.onFailure {
                _ui.value = _ui.value.copy(loading = false, error = it.message)
            }
        }
    }

    fun signOut() {
        auth.signOut()
        _ui.value = ParentUiState(signedIn = false)
    }

    fun invalidQr() {
        _ui.value = _ui.value.copy(error = "Недействительный QR-код")
    }

    fun setAppPolicy(deviceId: String, packageName: String, mode: String, minutes: Int) {
        viewModelScope.launch {
            runCatching {
                parentRepository.setAppPolicy(deviceId, packageName, mode, minutes)
            }.onSuccess {
                _ui.value = _ui.value.copy(message = "Лимит приложения обновлён")
            }.onFailure {
                _ui.value = _ui.value.copy(error = it.message)
            }
        }
    }

    fun setSchedule(
        deviceId: String,
        name: String,
        startMinute: Int,
        endMinute: Int,
        daysMask: Int,
        mode: String,
        enabled: Boolean
    ) {
        viewModelScope.launch {
            runCatching {
                parentRepository.setSchedule(
                    deviceId,
                    name,
                    startMinute,
                    endMinute,
                    daysMask,
                    mode,
                    enabled
                )
            }.onSuccess {
                _ui.value = _ui.value.copy(message = "Расписание обновлено")
            }.onFailure {
                _ui.value = _ui.value.copy(error = it.message)
            }
        }
    }

    fun setDnsPolicy(deviceId: String, domain: String, mode: String, category: String?) {
        viewModelScope.launch {
            runCatching {
                parentRepository.setDnsPolicy(deviceId, domain, mode, category)
            }.onSuccess {
                _ui.value = _ui.value.copy(message = "DNS-политика обновлена")
            }.onFailure {
                _ui.value = _ui.value.copy(error = it.message)
            }
        }
    }

    fun sendCommand(deviceId: String, type: String, durationSeconds: Int = 15) {
        viewModelScope.launch {
            runCatching {
                parentRepository.sendCommand(deviceId, type, durationSeconds)
            }.onSuccess {
                _ui.value = _ui.value.copy(message = "Команда $type отправлена")
            }.onFailure {
                _ui.value = _ui.value.copy(error = it.message)
            }
        }
    }

    fun approveExtraTime(deviceId: String, eventId: String, packageName: String, minutes: Int) {
        viewModelScope.launch {
            runCatching {
                parentRepository.approveExtraTime(deviceId, eventId, packageName, minutes)
            }.onSuccess {
                _ui.value = _ui.value.copy(message = "Дополнительное время подтверждено")
            }.onFailure {
                _ui.value = _ui.value.copy(error = it.message)
            }
        }
    }
}

data class ParentUiState(
    val signedIn: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val message: String? = null,
    val boundDeviceId: String? = null
)
