package io.github.c4software.gliff.data.tunnel

import android.content.Context
import android.os.Build
import io.github.c4software.gliff.domain.tunnel.LoginState
import io.github.c4software.gliff.domain.tunnel.Tunnel
import io.github.c4software.gliff.domain.tunnel.TunnelNetwork
import io.github.c4software.gliff.tunnel.Node
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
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
 * Browser login, logout and dialling through a node come with later tickets.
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

    override fun loginInBrowser(tunnel: Tunnel): Flow<String> =
        throw UnsupportedOperationException("browser login is not built in yet")

    override suspend fun logout(tunnel: Tunnel) =
        throw UnsupportedOperationException("logout is not built in yet")

    override suspend fun dial(tunnel: Tunnel, host: String, port: Int): Int {
        // Only fetching the node holds the lock: a dial can take a while, and
        // starting or stopping other nodes must not wait for it.
        val node = lock.withLock { nodeOf(tunnel) }
        return withContext(io) { node.dial(host, port.toLong()).toInt() }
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
    }
}
