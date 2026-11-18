package io.github.c4software.gliff.domain.tunnel

import io.github.c4software.gliff.domain.machine.Machine
import io.github.c4software.gliff.domain.machine.MachineRepository

/**
 * Deleting a Tunnel: the Machines that used it turn Direct and lose their
 * trusted host key (the key was seen through the Tunnel, and a Direct route
 * may reach another host), then the Tunnel and its node's state are gone.
 */
class TunnelRemoval(
    private val machines: MachineRepository,
    private val tunnels: TunnelRepository,
    private val network: TunnelNetwork,
) {
    /** The Machines [remove] turns Direct, for a confirmation to list; nothing changes. */
    fun usedBy(tunnelId: String): List<Machine> = machines.machines.value.filter { it.tunnelId == tunnelId }

    suspend fun remove(tunnelId: String) {
        usedBy(tunnelId).forEach { machines.save(it.copy(tunnelId = null, hostKey = null)) }
        network.stop(tunnelId)
        network.forget(tunnelId)
        tunnels.remove(tunnelId)
    }
}
