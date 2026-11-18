package io.github.c4software.gliff.presentation.session

import io.github.c4software.gliff.data.local.MemoryStore
import io.github.c4software.gliff.data.local.StoredMachineRepository
import io.github.c4software.gliff.data.local.StoredSettingsRepository
import io.github.c4software.gliff.data.local.StoredTunnelRepository
import io.github.c4software.gliff.data.session.Connector
import io.github.c4software.gliff.data.session.FakeDecoder
import io.github.c4software.gliff.data.session.Peer
import io.github.c4software.gliff.data.session.Sessions
import io.github.c4software.gliff.data.tunnel.FakeTunnelNetwork
import io.github.c4software.gliff.data.tunnel.TunnelSessions
import io.github.c4software.gliff.domain.machine.Machine
import io.github.c4software.gliff.domain.session.SessionError
import io.github.c4software.gliff.domain.session.SessionState
import io.github.c4software.gliff.domain.tunnel.Tunnel
import io.github.c4software.gliff.domain.tunnel.TunnelDialException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** A session through a Tunnel that cannot be reached says why, and never goes Direct. */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionViewModelTunnelTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val store = MemoryStore()
    private val machines = StoredMachineRepository(store)
    private val settings = StoredSettingsRepository(store)
    private val tunnels = StoredTunnelRepository(store)
    private val network = FakeTunnelNetwork()
    private val home = Tunnel(id = "1", name = "Home", deviceName = "gliff-a").also { tunnels.save(it) }
    private val pi = Machine(user = "val", host = "pi", hostKey = "k", tunnelId = "1").also { machines.save(it) }

    /** Every machine the sessions tried to connect, in order. */
    private val attempts = mutableListOf<Machine>()

    // What the Android connector does: dial through the Tunnel, then speak ssh over the port.
    private val connector = Connector { machine ->
        attempts += machine
        val tunnel = tunnels.find(machine.tunnelId!!) ?: throw TunnelDialException.TunnelRemoved()
        runBlocking { tunnelSessions.dial(tunnel, machine.host, machine.port) }
        Peer().transport
    }
    private val tunnelSessions = TunnelSessions(network, tunnels, scope)
    private val sessions = Sessions(
        machines, settings, connector, scope, Dispatchers.IO,
        clock = { 4242 },
        decoders = { FakeDecoder() },
        tunnels = tunnels,
        tunnelSessions = tunnelSessions,
    )

    @BeforeTest
    fun setUp() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun tearDown() {
        sessions.endSession(pi.id)
        scope.cancel()
        Dispatchers.resetMain()
    }

    private fun failure(viewModel: SessionViewModel): SessionError {
        val deadline = System.currentTimeMillis() + 5000
        while (System.currentTimeMillis() < deadline) {
            (viewModel.sessionState.value as? SessionState.Failed)?.let { return it.error }
            Thread.sleep(10)
        }
        error("the session did not fail: ${viewModel.sessionState.value}")
    }

    @Test
    fun aLoggedOutTunnelFailsTheSessionWithALoginAction() {
        network.dialFailure = TunnelDialException.NeedsLogin("the node has no login")
        val viewModel = SessionViewModel(pi.id, sessions, settings, null)
        val watcher = CoroutineScope(Dispatchers.Unconfined)
        watcher.launch { viewModel.uiState.collect {} }
        try {
            assertEquals(SessionError.TunnelNeedsLogin("1", "Home"), failure(viewModel))
            assertEquals("1", viewModel.uiState.value.loginTunnelId)
        } finally {
            watcher.cancel()
        }
    }

    @Test
    fun anUnreachablePeerFailsTheSessionWithoutADirectAttempt() {
        network.dialFailure = TunnelDialException.PeerUnreachable("i/o timeout")
        val viewModel = SessionViewModel(pi.id, sessions, settings, null)
        assertEquals(SessionError.TunnelPeerUnreachable("Home", "pi", "i/o timeout"), failure(viewModel))
        // The one attempt went through the Tunnel, and the Machine still names it.
        assertEquals(listOf("1"), attempts.map { it.tunnelId })
        assertEquals(listOf("dial 1 pi:22"), network.calls.filter { it.startsWith("dial") })
    }

    @Test
    fun aNameTheTailnetDoesNotKnowFailsTheSessionWithThatName() {
        network.dialFailure = TunnelDialException.NameNotFound("no such host")
        val viewModel = SessionViewModel(pi.id, sessions, settings, null)
        assertEquals(SessionError.TunnelNameNotFound("Home", "pi"), failure(viewModel))
    }

    @Test
    fun aTunnelDeletedUnderAnOpenSessionFailsItWithoutNamingTheTunnelById() {
        val viewModel = SessionViewModel(pi.id, sessions, settings, null)
        tunnels.remove("1")
        network.dialFailure = TunnelDialException.NeedsLogin("x")
        viewModel.retry()
        assertEquals(SessionError.TunnelRemoved, failure(viewModel))
    }

    @Test
    fun retryingAfterLoggingInDialsThroughTheTunnelAgain() {
        network.dialFailure = TunnelDialException.NeedsLogin("the node has no login")
        val viewModel = SessionViewModel(pi.id, sessions, settings, null)
        failure(viewModel)
        network.dialFailure = null
        viewModel.retry()
        val deadline = System.currentTimeMillis() + 5000
        while (attempts.size < 2 && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertEquals(listOf("1", "1"), attempts.map { it.tunnelId })
    }
}
