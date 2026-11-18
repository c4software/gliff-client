package io.github.c4software.gliff.data.session

import io.github.c4software.gliff.data.security.AndroidIdentity
import io.github.c4software.gliff.data.tunnel.LoopbackSocketFactory
import io.github.c4software.gliff.data.tunnel.TunnelSessions
import io.github.c4software.gliff.domain.machine.Machine
import io.github.c4software.gliff.domain.tunnel.TunnelDialException
import io.github.c4software.gliff.domain.tunnel.TunnelRepository
import io.github.c4software.gliff.transport.Ssh
import io.github.c4software.gliff.transport.SshTarget
import io.github.c4software.gliff.transport.Transport
import io.github.c4software.gliff.transport.TransportException
import kotlinx.coroutines.runBlocking

/**
 * ssh with sshj, signing with the device's key. A Machine with a Tunnel runs
 * ssh over a connection its node dials inside the tailnet, so the name in
 * `Machine.host` resolves there, and the host key is checked against that name
 * as for a Direct Machine.
 */
class SshConnector(
    private val identity: AndroidIdentity,
    private val tunnels: TunnelRepository,
    /** Keeps the node of a Tunnel up for a session, and dials through it. */
    private val nodes: TunnelSessions,
) : Connector {
    override fun connect(machine: Machine): Transport = Ssh.connectPinned(
        SshTarget(machine.host, machine.user, machine.port, machine.serverBin, machine.serverArgs),
        identity.keyPair(),
        machine.hostKey,
        log = { android.util.Log.i("gliff-server", it) },
        socketFactory = socketFactory(machine),
    )

    /** Null for a Direct Machine. */
    private fun socketFactory(machine: Machine): LoopbackSocketFactory? {
        val id = machine.tunnelId ?: return null
        val tunnel = tunnels.find(id) ?: throw TunnelDialException.TunnelRemoved()
        // Blocks this connecting thread, which is what a connect does anyway; an
        // interrupt of the thread ends the wait. Closing the session releases its
        // node, which aborts the dial itself.
        // Failures the user can act on pass as they are; the session says why and offers the fix.
        // There is no fallback to a Direct connection: a Tunnel Machine reaches its host only through it.
        val port = try {
            runBlocking { nodes.dial(tunnel, machine.host, machine.port) }
        } catch (e: TunnelDialException) {
            throw e
        } catch (e: Exception) {
            throw TransportException(e.message ?: e.toString())
        }
        return LoopbackSocketFactory(port)
    }
}
