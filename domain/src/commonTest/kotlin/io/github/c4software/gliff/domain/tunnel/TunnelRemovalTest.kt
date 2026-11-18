package io.github.c4software.gliff.domain.tunnel

import io.github.c4software.gliff.domain.machine.Machine
import io.github.c4software.gliff.domain.machine.MachineRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest

class TunnelRemovalTest {
    private val work = Tunnel(id = "w", name = "Work", deviceName = "gliff-a")
    private val home = Tunnel(id = "h", name = "Home", deviceName = "gliff-a")
    private val tunnels = ListTunnels(listOf(work, home))
    private val behindWork = Machine(id = "1", user = "me", host = "a", hostKey = "SHA256:a", tunnelId = "w")
    private val alsoBehindWork = Machine(id = "2", user = "me", host = "b", hostKey = "SHA256:b", tunnelId = "w")
    private val behindHome = Machine(id = "3", user = "me", host = "c", hostKey = "SHA256:c", tunnelId = "h")
    private val direct = Machine(id = "4", user = "me", host = "d", hostKey = "SHA256:d")
    private val machines = ListMachines(listOf(behindWork, behindHome, alsoBehindWork, direct))
    private val network = RecordingNetwork()
    private val removal = TunnelRemoval(machines, tunnels, network)

    @Test
    fun theMachinesThatWouldTurnDirectAreListedWithoutChangingAnything() {
        assertEquals(listOf(behindWork, alsoBehindWork), removal.usedBy("w"))
        assertEquals(listOf(work, home), tunnels.tunnels.value)
        assertEquals(listOf(behindWork, behindHome, alsoBehindWork, direct), machines.machines.value)
    }

    @Test
    fun removingATunnelTurnsItsMachinesDirectWithoutATrustedKey() = runTest {
        removal.remove("w")
        assertEquals(
            listOf(
                behindWork.copy(tunnelId = null, hostKey = null),
                behindHome,
                alsoBehindWork.copy(tunnelId = null, hostKey = null),
                direct,
            ),
            machines.machines.value,
        )
    }

    @Test
    fun removingATunnelLeavesTheOtherTunnelsAndMachinesAlone() = runTest {
        removal.remove("w")
        assertEquals(listOf(home), tunnels.tunnels.value)
        assertEquals("h", machines.find("3")?.tunnelId)
        assertEquals("SHA256:c", machines.find("3")?.hostKey)
        assertEquals("SHA256:d", machines.find("4")?.hostKey)
    }

    @Test
    fun removingATunnelStopsItsNodeThenForgetsItsState() = runTest {
        removal.remove("w")
        assertEquals(listOf("stop w", "forget w"), network.calls)
        assertNull(tunnels.find("w"))
    }
}

private class ListTunnels(initial: List<Tunnel>) : TunnelRepository {
    override val tunnels = MutableStateFlow(initial)
    override fun find(id: String) = tunnels.value.firstOrNull { it.id == id }
    override fun save(tunnel: Tunnel) {
        tunnels.value = tunnels.value.filter { it.id != tunnel.id } + tunnel
    }
    override fun remove(id: String) {
        tunnels.value = tunnels.value.filter { it.id != id }
    }
}

private class ListMachines(initial: List<Machine>) : MachineRepository {
    override val machines = MutableStateFlow(initial)
    override fun find(id: String) = machines.value.firstOrNull { it.id == id }
    override fun save(machine: Machine) {
        val at = machines.value.indexOfFirst { it.id == machine.id }
        machines.value = if (at < 0) machines.value + machine else machines.value.toMutableList().also { it[at] = machine }
    }
    override fun remove(id: String) {
        machines.value = machines.value.filter { it.id != id }
    }
}

private class RecordingNetwork : TunnelNetwork {
    val calls = mutableListOf<String>()
    override val deviceModel = ""
    override val loginStates: StateFlow<Map<String, LoginState>> = MutableStateFlow(emptyMap())
    override suspend fun start(tunnel: Tunnel) = Unit
    override suspend fun loginWithKey(tunnel: Tunnel, authKey: String) = Unit
    override fun loginInBrowser(tunnel: Tunnel): Flow<String> = emptyFlow()
    override suspend fun logout(tunnel: Tunnel) = Unit
    override suspend fun dial(tunnel: Tunnel, host: String, port: Int) = 0
    override fun route(tunnel: Tunnel, host: String): Flow<Route> = emptyFlow()
    override suspend fun stop(tunnelId: String) {
        calls += "stop $tunnelId"
    }
    override suspend fun forget(tunnelId: String) {
        calls += "forget $tunnelId"
    }
}
