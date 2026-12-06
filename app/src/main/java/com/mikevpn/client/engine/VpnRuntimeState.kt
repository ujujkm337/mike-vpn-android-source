package com.mikevpn.client.engine

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class VpnPhase { DISCONNECTED, CONNECTING, CONNECTED, ERROR }

internal data class VpnUiState(
    val phase: VpnPhase = VpnPhase.DISCONNECTED,
    val profileName: String? = null,
    val message: String? = null,
    val blockedDomainCount: Int? = null,
    val blocklistStale: Boolean? = null,
    val blocklistUpdatedAtMillis: Long? = null,
    val blocklistFromCache: Boolean? = null,
)

/** In-process service status observable by the Compose activity. Contains no profile URI or UUID. */
internal object VpnRuntimeState {
    private val mutableState = MutableStateFlow(VpnUiState())
    val state = mutableState.asStateFlow()

    fun publish(value: VpnUiState) {
        mutableState.value = value
    }
}
