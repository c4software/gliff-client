package io.github.c4software.gliff.data.tunnel

import io.github.c4software.gliff.domain.tunnel.LoginState
import io.github.c4software.gliff.domain.tunnel.Route
import io.github.c4software.gliff.domain.tunnel.Tunnel
import io.github.c4software.gliff.domain.tunnel.TunnelDialException
import io.github.c4software.gliff.domain.tunnel.TunnelNetwork
import io.github.c4software.gliff.domain.tunnel.TunnelRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Owns the lifetime of the Tunnels' nodes: a node runs from the first thing
 * that uses it (a session, a login) to the end of the last, and stops then.
 * Every start and stop goes through here, in the order asked, so a screen
 * stopping a node after its login never cuts a session that uses it.
 *
 * `scope` is the application's.
 */
class TunnelSessions(
    private val network: TunnelNetwork,
    private val tunnels: TunnelRepository,
    private val scope: CoroutineScope,
    /** Told when a node fails to start for a session; the session itself then fails to connect. */
    private val onFailure: (Throwable) -> Unit = {},
) {
    /** The users of each node. Read and written with `lock` held. */
    private val users = mutableMapOf<String, Int>()

    /** Fair: starts and stops happen in the order they were asked. */
    private val lock = Mutex()

    /** A session through the Tunnel with this id is open. */
    fun opened(tunnelId: String) {
        // Undispatched: the request is in the lock's queue before this returns.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                acquire(tunnelId, tunnels.find(tunnelId))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onFailure(e)
            }
        }
    }

    /** A session through the Tunnel with this id is over. */
    fun closed(tunnelId: String) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { withContext(NonCancellable) { release(tunnelId) } }
    }

    /** Run `block` with the node of `tunnel` up, and leave it up if a session needs it after. */
    suspend fun <T> using(tunnel: Tunnel, block: suspend () -> T): T {
        try {
            acquire(tunnel.id, tunnel)
            return block()
        } finally {
            withContext(NonCancellable) { release(tunnel.id) }
        }
    }

    /**
     * Reach `host:port` through the node of `tunnel`, which an open session
     * must be keeping up: a dial never starts a node, so one the last session
     * stopped does not come back. Waits for the start the session asked for.
     * Closing the session stops the node, which aborts a dial under way.
     */
    suspend fun dial(tunnel: Tunnel, host: String, port: Int): Int {
        val held = lock.withLock { (users[tunnel.id] ?: 0) > 0 }
        if (!held) throw TunnelDialException.NodeStopped("no session keeps the node up")
        return network.dial(tunnel, host, port)
    }

    /**
     * Read where the login of `tunnel` stands, which shows an expired key.
     * The node is held for the read, and left up if a session needs it. A
     * Tunnel with no login to read starts no node.
     */
    suspend fun refresh(tunnel: Tunnel) {
        val state = network.loginStates.value[tunnel.id]
        if (state != LoginState.LoggedIn && state != LoginState.Expired) return
        using(tunnel) { network.refresh(tunnel) }
    }

    /** The route to `host` through `tunnel`, kept current while the flow is collected. */
    fun route(tunnel: Tunnel, host: String): Flow<Route> = network.route(tunnel, host)

    /** Counts the user even when the start fails: the caller releases it either way. */
    private suspend fun acquire(tunnelId: String, tunnel: Tunnel?) = lock.withLock {
        val count = users[tunnelId] ?: 0
        users[tunnelId] = count + 1
        if (count == 0 && tunnel != null) network.start(tunnel)
    }

    private suspend fun release(tunnelId: String) = lock.withLock {
        val count = users[tunnelId] ?: 0
        if (count == 0) return@withLock
        if (count > 1) {
            users[tunnelId] = count - 1
        } else {
            users.remove(tunnelId)
            network.stop(tunnelId)
        }
    }
}
