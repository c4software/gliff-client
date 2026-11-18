package io.github.c4software.gliff.presentation.tunnels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.c4software.gliff.data.tunnel.TunnelSessions
import io.github.c4software.gliff.domain.machine.Machine
import io.github.c4software.gliff.domain.tunnel.LoginState
import io.github.c4software.gliff.domain.tunnel.Tunnel
import io.github.c4software.gliff.domain.tunnel.TunnelNetwork
import io.github.c4software.gliff.domain.tunnel.TunnelRemoval
import io.github.c4software.gliff.domain.tunnel.TunnelRepository
import io.github.c4software.gliff.presentation.UiStateSharing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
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

/** A login that did not work: what the network said, for the Tunnel with this id. */
data class LoginFailure(val tunnelId: String, val detail: String)

data class TunnelsUiState(
    val tunnels: List<TunnelItem> = emptyList(),
    /** What the form for a new tunnel starts with. */
    val newTunnel: Tunnel,
    val deleting: TunnelDeletion? = null,
    /** The ids of the Tunnels with a login under way. */
    val loggingIn: Set<String> = emptySet(),
    val loginFailure: LoginFailure? = null,
)

class TunnelsViewModel(
    private val tunnels: TunnelRepository,
    private val network: TunnelNetwork,
    private val removal: TunnelRemoval,
    /** Owns when nodes start and stop, so a login never stops a node a session uses. */
    private val nodes: TunnelSessions,
) : ViewModel() {
    private val newTunnel = Tunnel(name = "", deviceName = Tunnel.defaultDeviceName(network.deviceModel))
    private val deleting = MutableStateFlow<TunnelDeletion?>(null)
    private val loggingIn = MutableStateFlow<Set<String>>(emptySet())
    private val loginFailure = MutableStateFlow<LoginFailure?>(null)

    val uiState: StateFlow<TunnelsUiState> =
        combine(tunnels.tunnels, network.loginStates, deleting, loggingIn, loginFailure) { all, states, pending, busy, failure ->
            TunnelsUiState(
                all.map { TunnelItem(it, states[it.id] ?: LoginState.NeedsLogin) },
                newTunnel,
                pending,
                busy,
                failure,
            )
        }.stateIn(
            viewModelScope,
            UiStateSharing,
            TunnelsUiState(newTunnel = newTunnel),
        )

    fun save(tunnel: Tunnel) = tunnels.save(tunnel)

    /**
     * Log `tunnel` in with an auth key. The node runs for the login and stops
     * after it, whatever the outcome, unless a session is using it.
     */
    fun loginWithKey(tunnel: Tunnel, authKey: String) {
        val key = authKey.trim()
        if (key.isEmpty() || tunnel.id in loggingIn.value) return
        loginFailure.value = null
        loggingIn.update { it + tunnel.id }
        viewModelScope.launch {
            try {
                nodes.using(tunnel) { network.loginWithKey(tunnel, key) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                loginFailure.value = LoginFailure(tunnel.id, e.message ?: e::class.simpleName.orEmpty())
            } finally {
                loggingIn.update { it - tunnel.id }
            }
        }
    }

    fun dismissLoginFailure() {
        loginFailure.value = null
    }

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
