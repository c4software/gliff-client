package io.github.c4software.gliff.data.tunnel

import io.github.c4software.gliff.domain.tunnel.LoginState
import io.github.c4software.gliff.domain.tunnel.Route
import io.github.c4software.gliff.domain.tunnel.Tunnel
import io.github.c4software.gliff.domain.tunnel.TunnelDialException
import io.github.c4software.gliff.domain.tunnel.TunnelNetwork
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update

/** A [TunnelNetwork] with no tailnet: a test says which Tunnel is logged in. */
class FakeTunnelNetwork(override val deviceModel: String = "Pixel 8") : TunnelNetwork {
    private val states = MutableStateFlow<Map<String, LoginState>>(emptyMap())
    override val loginStates: StateFlow<Map<String, LoginState>> get() = states

    val started = mutableListOf<String>()
    val stopped = mutableListOf<String>()
    var loginUrl = "https://login.tailscale.com/a/abc"

    fun report(tunnelId: String, state: LoginState) = states.update { it + (tunnelId to state) }

    /** What the network was asked, in order: "start 1", "key 1 tskey", "stop 1". */
    val calls = mutableListOf<String>()

    /** When set, the next login with a key fails with it. */
    var keyFailure: Throwable? = null

    /** The nodes running now. Like the real network, nothing but [start] starts one. */
    val running = mutableSetOf<String>()

    private fun requireRunning(tunnelId: String) {
        if (tunnelId !in running) throw TunnelDialException.NodeStopped("the node is not running")
    }

    override suspend fun start(tunnel: Tunnel) {
        started += tunnel.id
        running += tunnel.id
        calls += "start ${tunnel.id}"
    }

    override suspend fun loginWithKey(tunnel: Tunnel, authKey: String) {
        calls += "key ${tunnel.id} $authKey"
        keyFailure?.let { throw it }
        report(tunnel.id, LoginState.LoggedIn)
    }

    /** The browser login ends, as if the user approved the URL, once this completes. */
    var approval = CompletableDeferred<Unit>()

    override fun loginInBrowser(tunnel: Tunnel): Flow<String> = flow {
        calls += "browser ${tunnel.id}"
        emit(loginUrl)
        approval.await()
        report(tunnel.id, LoginState.LoggedIn)
    }

    override suspend fun logout(tunnel: Tunnel) {
        calls += "logout ${tunnel.id}"
        report(tunnel.id, LoginState.LoggedOut)
    }

    override suspend fun refresh(tunnel: Tunnel) {
        requireRunning(tunnel.id)
        calls += "refresh ${tunnel.id}"
    }

    /** What `dial` returns, and what it was asked: "dial 1 pi:22". */
    var dialPort = 40_000

    /** When set, `dial` fails with it. */
    var dialFailure: Throwable? = null

    override suspend fun dial(tunnel: Tunnel, host: String, port: Int): Int {
        requireRunning(tunnel.id)
        calls += "dial ${tunnel.id} $host:$port"
        dialFailure?.let { throw it }
        return dialPort
    }

    /** What `route` reports now; a test changes it as the path changes. */
    val routes = MutableStateFlow(Route.Unknown)

    override fun route(tunnel: Tunnel, host: String): Flow<Route> =
        routes.onStart { calls += "route ${tunnel.id} $host" }

    override suspend fun stop(tunnelId: String) {
        running -= tunnelId
        stopped += tunnelId
        calls += "stop $tunnelId"
    }

    val forgotten = mutableListOf<String>()

    override suspend fun forget(tunnelId: String) {
        forgotten += tunnelId
    }
}
