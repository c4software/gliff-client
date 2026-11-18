package io.github.c4software.gliff.presentation.session

import io.github.c4software.gliff.data.local.MemoryStore
import io.github.c4software.gliff.data.local.StoredMachineRepository
import io.github.c4software.gliff.data.local.StoredSettingsRepository
import io.github.c4software.gliff.data.local.StoredTunnelRepository
import io.github.c4software.gliff.data.session.FakeDecoder
import io.github.c4software.gliff.data.session.Peer
import io.github.c4software.gliff.data.session.Sessions
import io.github.c4software.gliff.data.tunnel.FakeTunnelNetwork
import io.github.c4software.gliff.data.tunnel.TunnelSessions
import io.github.c4software.gliff.domain.machine.Machine
import io.github.c4software.gliff.domain.tunnel.Route
import io.github.c4software.gliff.domain.tunnel.Tunnel
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** The route a session through a Tunnel shows, and that a Direct one shows none. */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionRouteTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val store = MemoryStore()
    private val machines = StoredMachineRepository(store)
    private val tunnels = StoredTunnelRepository(store)
    private val settings = StoredSettingsRepository(store)
    private val network = FakeTunnelNetwork()
    private val home = Tunnel(id = "1", name = "Home", deviceName = "gliff-a").also { tunnels.save(it) }
    private val pi = Machine(user = "val", host = "pi", tunnelId = "1").also { machines.save(it) }
    private val lan = Machine(user = "val", host = "lan").also { machines.save(it) }
    private val sessions = Sessions(
        machines, settings, { Peer().transport }, scope, Dispatchers.IO,
        clock = { 4242 },
        decoders = { FakeDecoder() },
        tunnels = tunnels,
        tunnelSessions = TunnelSessions(network, tunnels, scope),
    )

    @BeforeTest
    fun setUp() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun tearDown() {
        listOf(pi, lan).forEach { sessions.endSession(it.id) }
        scope.cancel()
        Dispatchers.resetMain()
    }

    @Test
    fun aTunnelSessionShowsTheRouteAndFollowsItFromRelayedToPeerToPeer() {
        val viewModel = SessionViewModel(pi.id, sessions, settings, null)
        val watcher = CoroutineScope(Dispatchers.Unconfined)
        watcher.launch { viewModel.uiState.collect {} }
        try {
            network.routes.value = Route.Relayed
            assertEquals(Route.Relayed, viewModel.uiState.value.route)
            network.routes.value = Route.PeerToPeer
            assertEquals(Route.PeerToPeer, viewModel.uiState.value.route)
        } finally {
            watcher.cancel()
        }
    }

    @Test
    fun theRouteIsAskedForThePeerTheMachineIsReachedAt() {
        val viewModel = SessionViewModel(pi.id, sessions, settings, null)
        val watcher = CoroutineScope(Dispatchers.Unconfined)
        watcher.launch { viewModel.uiState.collect {} }
        try {
            assertEquals(listOf("route 1 pi"), network.calls.filter { it.startsWith("route") })
        } finally {
            watcher.cancel()
        }
    }

    @Test
    fun aDirectSessionShowsNoRoute() {
        val viewModel = SessionViewModel(lan.id, sessions, settings, null)
        val watcher = CoroutineScope(Dispatchers.Unconfined)
        watcher.launch { viewModel.uiState.collect {} }
        try {
            network.routes.value = Route.Relayed
            assertNull(viewModel.uiState.value.route)
        } finally {
            watcher.cancel()
        }
    }
}
