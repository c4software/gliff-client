package io.github.c4software.gliff.data.tunnel

import android.content.Context
import android.os.Build
import io.github.c4software.gliff.domain.tunnel.LoginState
import io.github.c4software.gliff.domain.tunnel.Route
import io.github.c4software.gliff.domain.tunnel.Tunnel
import io.github.c4software.gliff.domain.tunnel.TunnelDialException
import io.github.c4software.gliff.domain.tunnel.TunnelLoginException
import io.github.c4software.gliff.domain.tunnel.TunnelNetwork
import io.github.c4software.gliff.tunnel.Node
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import io.github.c4software.gliff.tunnel.Tunnel as GoNames

/**
 * The Tunnels' Tailscale nodes: one embedded node (golib/tunnel, Go) per
 * Tunnel, in userspace networking mode. No VpnService is involved: a node
 * only carries what the app dials through it.
 *
 * This class runs nodes when told and never on its own: [start] and [stop]
 * are called by TunnelSessions, which owns how long each node lives. A node
 * that is not running is not started by [dial] or [refresh].
 */
class AndroidTunnelNetwork(
    private val context: Context,
    /** Where the blocking calls into the node run. */
    private val io: CoroutineDispatcher,
) : TunnelNetwork {
    /** Where the state of every Tunnel's node is kept: private, and out of backups like the identity. */
    private val root get() = File(context.noBackupFilesDir, "tunnels")

    /** Where the node of a Tunnel keeps its state. */
    private fun stateDir(tunnelId: String) = File(root, tunnelId)

    /** Present while a login holds: the node's own files cannot say so without starting it. */
    private fun loginMarker(tunnelId: String) = File(stateDir(tunnelId), LOGIN_MARKER)

    /** Present from the first login on, logout included: the tailnet has the device under its name. */
    private fun registeredMarker(tunnelId: String) = File(stateDir(tunnelId), REGISTERED_MARKER)

    /** The running nodes. Read and written with `lock` held. */
    private val nodes = mutableMapOf<String, Node>()
    private val lock = Mutex()

    /** Where a dial waits, so that cancelling it returns at once though the node's call does not. */
    private val calls = CoroutineScope(SupervisorJob() + io)

    override val deviceModel: String = Build.MODEL.orEmpty()

    private val states = MutableStateFlow(storedLogins())
    override val loginStates: StateFlow<Map<String, LoginState>> get() = states

    private fun storedLogins(): Map<String, LoginState> =
        root.listFiles().orEmpty().mapNotNull { dir ->
            when {
                File(dir, LOGIN_MARKER).exists() -> dir.name to LoginState.LoggedIn
                File(dir, REGISTERED_MARKER).exists() -> dir.name to LoginState.LoggedOut
                else -> null
            }
        }.toMap()

    private fun nodeOf(tunnel: Tunnel): Node = nodes.getOrPut(tunnel.id) {
        Node(stateDir(tunnel.id).absolutePath, tunnel.deviceName, tunnel.controlUrl)
    }

    override suspend fun start(tunnel: Tunnel) {
        lock.withLock {
            val node = nodeOf(tunnel)
            withContext(io) { node.start() }
        }
    }

    override suspend fun loginWithKey(tunnel: Tunnel, authKey: String) {
        val node = lock.withLock { nodes[tunnel.id] } ?: throw TunnelLoginException.Other("the node is not running")
        withContext(io) {
            try {
                node.loginWithKey(authKey)
            } catch (e: Exception) {
                throw TunnelLoginException.fromNode(e.message)
            }
        }
        recordLogin(tunnel.id)
    }

    /**
     * The login URL, and the end of the flow once the user has approved it.
     * Cancelling the collector abandons the login. The caller started the
     * node and stops it.
     */
    override fun loginInBrowser(tunnel: Tunnel): Flow<String> = callbackFlow {
        val node = lock.withLock { nodes[tunnel.id] }
        if (node == null) {
            close(TunnelLoginException.Other("the node is not running"))
            return@callbackFlow
        }
        val login = launch(io) {
            try {
                node.loginInBrowser { url -> trySend(url) }
                recordLogin(tunnel.id)
                close()
            } catch (e: Exception) {
                close(e)
            }
        }
        awaitClose {
            node.cancelLogin()
            login.cancel()
        }
    }

    override suspend fun logout(tunnel: Tunnel) {
        val node = lock.withLock { nodes[tunnel.id] } ?: throw TunnelLoginException.Other("the node is not running")
        withContext(io) {
            node.logout()
            loginMarker(tunnel.id).delete()
        }
        states.update { it + (tunnel.id to LoginState.LoggedOut) }
    }

    /**
     * Where the login of a running node stands: a key that ran out shows as
     * expired. Only a Tunnel that holds a login has anything to read.
     */
    override suspend fun refresh(tunnel: Tunnel) {
        if (!loginMarker(tunnel.id).exists()) return
        val node = lock.withLock { nodes[tunnel.id] } ?: return
        var reading = withContext(io) { node.loginState(true) }
        var polls = 1
        while (reading == GoNames.LoginUnknown && polls < REFRESH_POLLS) {
            delay(REFRESH_POLL_MS)
            reading = withContext(io) { node.loginState(true) }
            polls++
        }
        val state = when (reading) {
            GoNames.LoginLoggedIn -> LoginState.LoggedIn
            GoNames.LoginExpired -> LoginState.Expired
            GoNames.LoginNeedsLogin -> LoginState.NeedsLogin
            else -> null
        }
        if (state != null) states.update { it + (tunnel.id to state) }
    }

    private fun recordLogin(tunnelId: String) {
        stateDir(tunnelId).mkdirs()
        loginMarker(tunnelId).createNewFile()
        registeredMarker(tunnelId).createNewFile()
        states.update { it + (tunnelId to LoginState.LoggedIn) }
    }

    override suspend fun dial(tunnel: Tunnel, host: String, port: Int): Int {
        // Only fetching the node holds the lock: a dial can take a while, and
        // starting or stopping other nodes must not wait for it.
        val node = lock.withLock { nodes[tunnel.id] }
            ?: throw TunnelDialException.NodeStopped("the node is not running")
        val call = calls.async {
            try {
                node.dial(host, port.toLong()).toInt()
            } catch (e: Exception) {
                // The node tags the failures that have a cause of their own; anything else stays as it came.
                throw TunnelDialException.fromNode(e.message) ?: e
            }
        }
        // Cancelling the dial stops the wait; the node ends its own call when it is closed or times out.
        return call.await()
    }

    /** Polled: a node only reports a snapshot of its paths. A peer not talked to yet shows [Route.Unknown]. */
    override fun route(tunnel: Tunnel, host: String): Flow<Route> = flow {
        val node = lock.withLock { nodes[tunnel.id] } ?: return@flow
        while (true) {
            emit(withContext(io) { node.route(host) }.toRoute())
            delay(ROUTE_POLL_MS)
        }
    }.distinctUntilChanged()

    private fun String.toRoute() = when (this) {
        GoNames.RoutePeerToPeer -> Route.PeerToPeer
        GoNames.RouteRelayed -> Route.Relayed
        else -> Route.Unknown
    }

    override suspend fun stop(tunnelId: String) {
        // Closing waits for the node to wind down and aborts its dials; the lock is not held for that.
        val node = lock.withLock { nodes.remove(tunnelId) } ?: return
        withContext(io) { node.close() }
    }

    override suspend fun forget(tunnelId: String) {
        stop(tunnelId)
        withContext(io) { stateDir(tunnelId).deleteRecursively() }
        states.update { it - tunnelId }
    }

    private companion object {
        const val LOGIN_MARKER = "gliff-login"
        const val REGISTERED_MARKER = "gliff-registered"
        const val ROUTE_POLL_MS = 2000L
        const val REFRESH_POLLS = 8
        const val REFRESH_POLL_MS = 1000L
    }
}
