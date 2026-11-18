package io.github.c4software.gliff.data.session

import io.github.c4software.gliff.data.local.MemoryStore
import io.github.c4software.gliff.data.local.StoredMachineRepository
import io.github.c4software.gliff.data.local.StoredSettingsRepository
import io.github.c4software.gliff.data.local.StoredTunnelRepository
import io.github.c4software.gliff.data.tunnel.FakeTunnelNetwork
import io.github.c4software.gliff.data.tunnel.TunnelSessions
import io.github.c4software.gliff.domain.machine.Machine
import io.github.c4software.gliff.domain.session.SessionState
import io.github.c4software.gliff.domain.tunnel.Tunnel
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/** Sessions through Tunnels: the nodes live as long as the sessions that use them. */
class SessionsTunnelTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val store = MemoryStore()
    private val machines = StoredMachineRepository(store)
    private val tunnels = StoredTunnelRepository(store)
    private val network = FakeTunnelNetwork()
    private val home = Tunnel(id = "1", name = "Home", deviceName = "gliff-a").also { tunnels.save(it) }
    private val work = Tunnel(id = "2", name = "Work", deviceName = "gliff-b").also { tunnels.save(it) }
    private val pi = Machine(user = "val", host = "pi", tunnelId = "1").also { machines.save(it) }
    private val nas = Machine(user = "val", host = "nas", tunnelId = "1").also { machines.save(it) }
    private val server = Machine(user = "val", host = "srv", tunnelId = "2").also { machines.save(it) }
    private val direct = Machine(user = "val", host = "lan").also { machines.save(it) }
    private val sessions = Sessions(
        machines, StoredSettingsRepository(store), { Peer().transport }, scope, Dispatchers.IO,
        clock = { 4242 },
        decoders = { FakeDecoder() },
        tunnels = tunnels,
        tunnelSessions = TunnelSessions(network, tunnels, scope),
    )

    @AfterTest
    fun tearDown() {
        listOf(pi, nas, server, direct).forEach { sessions.endSession(it.id) }
        scope.cancel()
    }

    @Test
    fun theNodeRunsWhileASessionThroughItIsOpen() {
        sessions.session(pi.id)
        assertEquals(listOf("start 1"), network.calls)
        sessions.endSession(pi.id)
        assertEquals(listOf("start 1", "stop 1"), network.calls)
    }

    @Test
    fun theNodeStaysUpUntilTheLastSessionThroughItEnds() {
        sessions.session(pi.id)
        sessions.session(nas.id)
        sessions.endSession(pi.id)
        assertEquals(listOf("start 1"), network.calls)
        sessions.endSession(nas.id)
        assertEquals(listOf("start 1", "stop 1"), network.calls)
    }

    @Test
    fun aSessionAskedForTwiceCountsOnce() {
        sessions.session(pi.id)
        sessions.session(pi.id)
        sessions.endSession(pi.id)
        assertEquals(listOf("start 1", "stop 1"), network.calls)
    }

    @Test
    fun sessionsThroughDifferentTunnelsRunIndependently() {
        sessions.session(pi.id)
        sessions.session(server.id)
        sessions.endSession(pi.id)
        assertEquals(listOf("start 1", "start 2", "stop 1"), network.calls)
    }

    @Test
    fun aDirectSessionLeavesTheTunnelsAlone() {
        sessions.session(direct.id)
        sessions.endSession(direct.id)
        assertEquals(emptyList(), network.calls)
        assertEquals(SessionState.Connecting(), sessions.session(direct.id).state.value)
    }

    @Test
    fun theConnectingStateNamesTheTunnel() {
        assertEquals(SessionState.Connecting("Work"), sessions.session(server.id).state.value)
    }

    private fun waitFor(what: String, done: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5000
        while (!done() && System.currentTimeMillis() < deadline) Thread.sleep(10)
        check(done()) { "$what: ${network.calls}" }
    }

    @Test
    fun aMachineEditedToAnotherTunnelWhileOpenMovesItsHoldToTheNewTunnel() {
        sessions.session(pi.id)
        machines.save(pi.copy(tunnelId = "2"))
        // The new node is up before the old one stops, so a reconnect never dials an uncounted node.
        waitFor("moved") { network.calls == listOf("start 1", "start 2", "stop 1") }
        sessions.endSession(pi.id)
        waitFor("ended") { network.calls.last() == "stop 2" }
        assertEquals(listOf("start 1", "start 2", "stop 1", "stop 2"), network.calls)
    }

    @Test
    fun aMachineEditedToDirectWhileOpenReleasesItsTunnelAndEndingItStopsNothingMore() {
        sessions.session(pi.id)
        machines.save(pi.copy(tunnelId = null))
        waitFor("released") { network.calls == listOf("start 1", "stop 1") }
        sessions.endSession(pi.id)
        Thread.sleep(100)
        assertEquals(listOf("start 1", "stop 1"), network.calls)
    }

    @Test
    fun aMachineEditedFromDirectToATunnelWhileOpenHoldsThatTunnel() {
        sessions.session(direct.id)
        machines.save(direct.copy(tunnelId = "1"))
        waitFor("held") { network.calls == listOf("start 1") }
        sessions.endSession(direct.id)
        waitFor("ended") { network.calls == listOf("start 1", "stop 1") }
    }
}
