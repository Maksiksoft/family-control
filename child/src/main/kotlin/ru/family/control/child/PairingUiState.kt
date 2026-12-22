package ru.family.control.child

import ru.family.control.core.pairing.PairingPayload
import ru.family.control.core.pairing.PairingState

data class PairingUiState(
    val payload: PairingPayload? = null,
    val pairingState: PairingState = PairingState.Idle,
    val error: String? = null
)
