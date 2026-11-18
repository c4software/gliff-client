package io.github.c4software.gliff.presentation.tunnels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.c4software.gliff.domain.machine.Machine
import io.github.c4software.gliff.domain.tunnel.LoginState
import io.github.c4software.gliff.domain.tunnel.Tunnel
import io.github.c4software.gliff.domain.tunnel.TunnelNetwork
import io.github.c4software.gliff.domain.tunnel.TunnelRemoval
import io.github.c4software.gliff.domain.tunnel.TunnelRepository
import io.github.c4software.gliff.presentation.UiStateSharing
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** A tunnel and where its login stands. */
data class TunnelItem(val tunnel: Tunnel, val login: LoginState) {
    /** The device name is the tailnet's record of this device once it has logged in. */
    val deviceNameEditable: Boolean get() = login == LoginState.NeedsLogin
}

/** A deletion waiting for the user's confirmation, with the Machines that would turn Direct. */
data class TunnelDeletion(val tunnel: Tunnel, val machines: List<Machine>)

data class TunnelsUiState(
    val tunnels: List<TunnelItem> = emptyList(),
    /** What the form for a new tunnel starts with. */
    val newTunnel: Tunnel,
    val deleting: TunnelDeletion? = null,
)

class TunnelsViewModel(
    private val tunnels: TunnelRepository,
    network: TunnelNetwork,
    private val removal: TunnelRemoval,
) : ViewModel() {
    private val newTunnel = Tunnel(name = "", deviceName = Tunnel.defaultDeviceName(network.deviceModel))
    private val deleting = MutableStateFlow<TunnelDeletion?>(null)

    val uiState: StateFlow<TunnelsUiState> =
        combine(tunnels.tunnels, network.loginStates, deleting) { all, states, pending ->
            TunnelsUiState(all.map { TunnelItem(it, states[it.id] ?: LoginState.NeedsLogin) }, newTunnel, pending)
        }.stateIn(
            viewModelScope,
            UiStateSharing,
            TunnelsUiState(newTunnel = newTunnel),
        )

    fun save(tunnel: Tunnel) = tunnels.save(tunnel)

    /** Ask for confirmation before deleting; nothing changes until [confirmDelete]. */
    fun askToDelete(tunnelId: String) {
        val tunnel = tunnels.find(tunnelId) ?: return
        deleting.value = TunnelDeletion(tunnel, removal.usedBy(tunnelId))
    }

    fun cancelDelete() {
        deleting.value = null
    }

    fun confirmDelete() {
        val pending = deleting.value ?: return
        deleting.value = null
        viewModelScope.launch { removal.remove(pending.tunnel.id) }
    }
}
