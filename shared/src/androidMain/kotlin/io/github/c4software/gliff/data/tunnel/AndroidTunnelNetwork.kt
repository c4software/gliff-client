package io.github.c4software.gliff.data.tunnel

import android.content.Context
import android.os.Build
import io.github.c4software.gliff.domain.tunnel.LoginState
import io.github.c4software.gliff.domain.tunnel.Route
import io.github.c4software.gliff.domain.tunnel.Tunnel
import io.github.c4software.gliff.domain.tunnel.TunnelDialException
import io.github.c4software.gliff.domain.tunnel.TunnelNetwork
import io.github.c4software.gliff.tunnel.Node
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The Tunnels' Tailscale nodes: one embedded node (golib/tunnel, Go) per
 * Tunnel, in userspace networking mode. No VpnService is involved: a node
 * only carries what the app dials through it.
 *
 * Dialling through a node comes with a later ticket.
 */
class AndroidTunnelNetwork(
    private val context: Context,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : TunnelNetwork {
    /** Where the node of a Tunnel keeps its state: private, and out of backups like the identity. */
    private fun stateDir(tunnelId: String) = File(File(context.noBackupFilesDir, "tunnels"), tunnelId)

    /** Present once a login has completed: the node's own files cannot say so without starting it. */
    private fun loginMarker(tunnelId: String) = File(stateDir(tunnelId), LOGIN_MARKER)

    private val nodes = mutableMapOf<String, Node>()
    private val lock = Mutex()

    override val deviceModel: String = Build.MODEL.orEmpty()

    private val states = MutableStateFlow(storedLogins())
    override val loginStates: StateFlow<Map<String, LoginState>> get() = states

    private fun storedLogins(): Map<String, LoginState> =
        File(context.noBackupFilesDir, "tunnels").listFiles().orEmpty()
            .filter { File(it, LOGIN_MARKER).exists() }
            .associate { it.name to LoginState.LoggedIn }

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
        lock.withLock {
            val node = nodeOf(tunnel)
            withContext(io) {
                node.loginWithKey(authKey)
                loginMarker(tunnel.id).apply { parentFile?.mkdirs() }.createNewFile()
            }
            states.update { it + (tunnel.id to LoginState.LoggedIn) }
        }
    }

    /**
     * The login URL, and the end of the flow once the user has approved it.
     * Cancelling the collector abandons the login. The caller started the
     * node and stops it.
     */
    override fun loginInBrowser(tunnel: Tunnel): Flow<String> = callbackFlow {
        val node = lock.withLock { nodeOf(tunnel) }
        val login = launch(io) {
            try {
                node.loginInBrowser { url -> trySend(url) }
                markLoggedIn(tunnel.id)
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
        lock.withLock {
            val node = nodeOf(tunnel)
            withContext(io) {
                node.logout()
                loginMarker(tunnel.id).delete()
            }
            states.update { it + (tunnel.id to LoginState.NeedsLogin) }
        }
    }

    /**
     * Asks a node that has logged in before where its login stands: a key that
     * ran out shows as expired. A Tunnel that never logged in needs no node
     * to say it needs login.
     */
    override suspend fun refresh(tunnel: Tunnel) {
        lock.withLock {
            if (!loginMarker(tunnel.id).exists()) return
            val node = nodeOf(tunnel)
            val wasRunning = withContext(io) { node.state() != "Stopped" }
            try {
                withContext(io) {
                    if (!wasRunning) node.start()
                    var reading = node.loginState(true)
                    var polls = 1
                    while (reading == "Unknown" && polls < REFRESH_POLLS) {
                        Thread.sleep(REFRESH_POLL_MS)
                        reading = node.loginState(true)
                        polls++
                    }
                    reading
                }.let { reading ->
                    val state = when (reading) {
                        "LoggedIn" -> LoginState.LoggedIn
                        "Expired" -> LoginState.Expired
                        "NeedsLogin" -> LoginState.NeedsLogin
                        else -> null
                    }
                    if (state != null) states.update { it + (tunnel.id to state) }
                }
            } finally {
                if (!wasRunning) withContext(NonCancellable + io) { node.close() }
            }
        }
    }

    private fun markLoggedIn(tunnelId: String) {
        loginMarker(tunnelId).apply { parentFile?.mkdirs() }.createNewFile()
        states.update { it + (tunnelId to LoginState.LoggedIn) }
    }

    override suspend fun dial(tunnel: Tunnel, host: String, port: Int): Int {
        // Only fetching the node holds the lock: a dial can take a while, and
        // starting or stopping other nodes must not wait for it.
        val node = lock.withLock { nodeOf(tunnel) }
        return try {
            withContext(io) { node.dial(host, port.toLong()).toInt() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The node tags the failures the user can act on; anything else stays as it came.
            throw TunnelDialException.fromNode(e.message) ?: e
        }
    }

    /** Polled: a node only reports a snapshot of its paths. A peer not talked to yet shows [Route.Unknown]. */
    override fun route(tunnel: Tunnel, host: String): Flow<Route> = flow {
        val node = lock.withLock { nodeOf(tunnel) }
        while (true) {
            emit(withContext(io) { node.route(host) }.toRoute())
            delay(ROUTE_POLL_MS)
        }
    }.distinctUntilChanged()

    private fun String.toRoute() = when (this) {
        "PeerToPeer" -> Route.PeerToPeer
        "Relayed" -> Route.Relayed
        else -> Route.Unknown
    }

    override suspend fun stop(tunnelId: String) {
        lock.withLock {
            val node = nodes.remove(tunnelId) ?: return
            withContext(io) { node.close() }
        }
    }

    override suspend fun forget(tunnelId: String) {
        stop(tunnelId)
        withContext(io) { stateDir(tunnelId).deleteRecursively() }
        states.update { it - tunnelId }
    }

    private companion object {
        const val LOGIN_MARKER = "gliff-login"
        const val ROUTE_POLL_MS = 2000L
        const val REFRESH_POLLS = 8
        const val REFRESH_POLL_MS = 1000L
    }
}
