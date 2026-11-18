package io.github.c4software.gliff.presentation.tunnels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.c4software.gliff.domain.tunnel.LoginState
import io.github.c4software.gliff.domain.tunnel.Tunnel
import io.github.c4software.gliff.domain.tunnel.TunnelNetwork
import io.github.c4software.gliff.domain.tunnel.TunnelRepository
import io.github.c4software.gliff.presentation.UiStateSharing
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** A tunnel and where its login stands. */
data class TunnelItem(val tunnel: Tunnel, val login: LoginState) {
    /** The device name is the tailnet's record of this device once it has logged in. */
    val deviceNameEditable: Boolean get() = login == LoginState.NeedsLogin
}

data class TunnelsUiState(
    val tunnels: List<TunnelItem> = emptyList(),
    /** What the form for a new tunnel starts with. */
    val newTunnel: Tunnel,
)

class TunnelsViewModel(
    private val tunnels: TunnelRepository,
    network: TunnelNetwork,
) : ViewModel() {
    private val newTunnel = Tunnel(name = "", deviceName = Tunnel.defaultDeviceName(network.deviceModel))

    val uiState: StateFlow<TunnelsUiState> =
        combine(tunnels.tunnels, network.loginStates) { all, states ->
            TunnelsUiState(all.map { TunnelItem(it, states[it.id] ?: LoginState.NeedsLogin) }, newTunnel)
        }.stateIn(
            viewModelScope,
            UiStateSharing,
            TunnelsUiState(newTunnel = newTunnel),
        )

    fun save(tunnel: Tunnel) = tunnels.save(tunnel)
}
