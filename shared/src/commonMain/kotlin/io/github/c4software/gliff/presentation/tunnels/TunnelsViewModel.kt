package io.github.c4software.gliff.presentation.tunnels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.c4software.gliff.data.tunnel.TunnelSessions
import io.github.c4software.gliff.domain.machine.Machine
import io.github.c4software.gliff.domain.tunnel.LoginState
import io.github.c4software.gliff.domain.tunnel.Tunnel
import io.github.c4software.gliff.domain.tunnel.TunnelLoginException
import io.github.c4software.gliff.domain.tunnel.TunnelNetwork
import io.github.c4software.gliff.domain.tunnel.TunnelRemoval
import io.github.c4software.gliff.domain.tunnel.TunnelRepository
import io.github.c4software.gliff.presentation.UiStateSharing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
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

/** A login that did not work, for the Tunnel with this id; the screen words it. */
data class LoginFailure(val tunnelId: String, val error: TunnelLoginException)

data class TunnelsUiState(
    val tunnels: List<TunnelItem> = emptyList(),
    /** What the form for a new tunnel starts with. */
    val newTunnel: Tunnel,
    val deleting: TunnelDeletion? = null,
    /** The ids of the Tunnels with a login under way. */
    val loggingIn: Set<String> = emptySet(),
    val loginFailure: LoginFailure? = null,
    /** A login URL the app has yet to open in the browser. */
    val browserLogin: BrowserLogin? = null,
)

/** The URL to approve in a browser to log the Tunnel with this id in. */
data class BrowserLogin(val tunnelId: String, val url: String)

class TunnelsViewModel(
    private val tunnels: TunnelRepository,
    private val network: TunnelNetwork,
    private val removal: TunnelRemoval,
    /** Owns when nodes start and stop, so a login never stops a node a session uses. */
    private val nodes: TunnelSessions,
) : ViewModel() {
    private fun freshTunnel() = Tunnel(name = "", deviceName = Tunnel.defaultDeviceName(network.deviceModel))

    /** The form for a new tunnel: replaced once it is saved, so the next one gets an id of its own. */
    private val newTunnel = MutableStateFlow(freshTunnel())
    private val deleting = MutableStateFlow<TunnelDeletion?>(null)
    private val loggingIn = MutableStateFlow<Set<String>>(emptySet())
    private val loginFailure = MutableStateFlow<LoginFailure?>(null)
    private val browserLogin = MutableStateFlow<BrowserLogin?>(null)
    private val browserLogins = mutableMapOf<String, Job>()

    val uiState: StateFlow<TunnelsUiState> =
        combine(
            combine(tunnels.tunnels, network.loginStates, deleting, loggingIn, newTunnel) { all, states, pending, busy, form ->
                TunnelsUiState(
                    all.map { TunnelItem(it, states[it.id] ?: LoginState.NeedsLogin) },
                    newTunnel = form,
                    deleting = pending,
                    loggingIn = busy,
                )
            },
            loginFailure,
            browserLogin,
        ) { state, failure, browser -> state.copy(loginFailure = failure, browserLogin = browser) }.stateIn(
            viewModelScope,
            UiStateSharing,
            TunnelsUiState(newTunnel = newTunnel.value),
        )

    fun save(tunnel: Tunnel) {
        tunnels.save(tunnel)
        if (tunnel.id == newTunnel.value.id) newTunnel.value = freshTunnel()
    }

    /**
     * Run a login, logout or the like for `tunnel` with the node held, and
     * show what fails. The node stops after it, whatever the outcome, unless a
     * session is using it.
     */
    private fun launchLogin(tunnel: Tunnel, block: suspend () -> Unit): Job {
        loginFailure.value = null
        loggingIn.update { it + tunnel.id }
        return viewModelScope.launch {
            try {
                nodes.using(tunnel) { block() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                loginFailure.value = LoginFailure(tunnel.id, TunnelLoginException.of(e))
            } finally {
                loggingIn.update { it - tunnel.id }
            }
        }
    }

    /** Log `tunnel` in with an auth key. */
    fun loginWithKey(tunnel: Tunnel, authKey: String) {
        val key = authKey.trim()
        if (key.isEmpty() || tunnel.id in loggingIn.value) return
        launchLogin(tunnel) { network.loginWithKey(tunnel, key) }
    }

    /**
     * Log `tunnel` in by approving a URL in the browser. The URL shows in
     * [TunnelsUiState.browserLogin]; the node runs until the login is approved
     * or abandoned with [cancelBrowserLogin], and stops either way.
     */
    fun loginInBrowser(tunnel: Tunnel) {
        if (tunnel.id in loggingIn.value) return
        browserLogins[tunnel.id] = launchLogin(tunnel) {
            try {
                network.loginInBrowser(tunnel).collect { url -> browserLogin.value = BrowserLogin(tunnel.id, url) }
            } finally {
                browserLogins.remove(tunnel.id)
                if (browserLogin.value?.tunnelId == tunnel.id) browserLogin.value = null
            }
        }
    }

    /** [loginInBrowser] for the Tunnel with this id, if it still exists. */
    fun loginInBrowser(tunnelId: String) {
        tunnels.find(tunnelId)?.let(::loginInBrowser)
    }

    /** The app has opened the login URL; it need not be offered again. */
    fun browserLoginOpened() {
        browserLogin.value = null
    }

    /** Give up on the browser login of the Tunnel with this id. */
    fun cancelBrowserLogin(tunnelId: String) {
        browserLogins[tunnelId]?.cancel()
    }

    /** Remove this device from the tailnet of `tunnel`; the Tunnel then needs login. */
    fun logout(tunnel: Tunnel) {
        if (tunnel.id in loggingIn.value) return
        launchLogin(tunnel) { network.logout(tunnel) }
    }

    /** Read the live login state of every Tunnel, which shows an expired key. */
    fun refresh() {
        viewModelScope.launch {
            for (tunnel in tunnels.tunnels.value) {
                if (tunnel.id in loggingIn.value) continue
                try {
                    nodes.refresh(tunnel)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // The state stays what it was.
                }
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
