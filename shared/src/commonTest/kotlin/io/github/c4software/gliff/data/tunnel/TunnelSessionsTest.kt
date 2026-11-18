package io.github.c4software.gliff.data.tunnel

import io.github.c4software.gliff.data.local.MemoryStore
import io.github.c4software.gliff.data.local.StoredTunnelRepository
import io.github.c4software.gliff.domain.tunnel.LoginState
import io.github.c4software.gliff.domain.tunnel.Tunnel
import io.github.c4software.gliff.domain.tunnel.TunnelDialException
import io.github.c4software.gliff.domain.tunnel.TunnelNetwork
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

/** Which Tunnels' nodes run: a node lives as long as a session uses it. */
@OptIn(ExperimentalCoroutinesApi::class)
class TunnelSessionsTest {
    private val network = FakeTunnelNetwork()
    private val repository = StoredTunnelRepository(MemoryStore())
    private val home = Tunnel(id = "1", name = "Home", deviceName = "gliff-a").also { repository.save(it) }
    private val work = Tunnel(id = "2", name = "Work", deviceName = "gliff-b").also { repository.save(it) }

    private fun TestScope.leases() = TunnelSessions(
        network, repository, CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
    )

    @Test
    fun theNodeStartsWithTheFirstSessionAndStopsWithTheLast() = runTest {
        val sessions = leases()
        sessions.opened("1")
        assertEquals(listOf("start 1"), network.calls)
        sessions.opened("1")
        sessions.closed("1")
        assertEquals(listOf("start 1"), network.calls)
        sessions.closed("1")
        assertEquals(listOf("start 1", "stop 1"), network.calls)
    }

    @Test
    fun twoTunnelsRunIndependently() = runTest {
        val sessions = leases()
        sessions.opened("1")
        sessions.opened("2")
        sessions.closed("1")
        assertEquals(listOf("start 1", "start 2", "stop 1"), network.calls)
        sessions.closed("2")
        assertEquals(listOf("start 1", "start 2", "stop 1", "stop 2"), network.calls)
    }

    @Test
    fun aNodeStartsAgainForASessionOpenedAfterItStopped() = runTest {
        val sessions = leases()
        sessions.opened("1")
        sessions.closed("1")
        sessions.opened("1")
        assertEquals(listOf("start 1", "stop 1", "start 1"), network.calls)
    }

    @Test
    fun aLoginKeepsTheNodeUpForASessionAndTheSessionForTheLogin() = runTest {
        val sessions = leases()
        sessions.opened("1")
        sessions.using(home) { network.calls += "login" }
        // The login's own hold ended, the session's did not.
        assertEquals(listOf("start 1", "login"), network.calls)
        sessions.closed("1")
        assertEquals(listOf("start 1", "login", "stop 1"), network.calls)
    }

    @Test
    fun aLoginAloneStartsTheNodeAndStopsItWhateverHappens() = runTest {
        val sessions = leases()
        assertFailsWith<IllegalStateException> { sessions.using(work) { error("refused") } }
        assertEquals(listOf("start 2", "stop 2"), network.calls)
    }

    @Test
    fun aDialGoesThroughTheNodeAnOpenSessionKeepsUp() = runTest {
        val sessions = leases()
        sessions.opened("1")
        assertEquals(40_000, sessions.dial(home, "pi", 22))
        assertEquals(listOf("start 1", "dial 1 pi:22"), network.calls)
    }

    @Test
    fun aDialWithNoSessionDoesNotStartANode() = runTest {
        val sessions = leases()
        assertFailsWith<TunnelDialException.NodeStopped> { sessions.dial(home, "pi", 22) }
        assertEquals(emptyList(), network.calls)
    }

    @Test
    fun aDialAfterTheLastSessionClosedDoesNotBringTheNodeBack() = runTest {
        val sessions = leases()
        sessions.opened("1")
        sessions.closed("1")
        assertFailsWith<TunnelDialException.NodeStopped> { sessions.dial(home, "pi", 22) }
        assertEquals(listOf("start 1", "stop 1"), network.calls)
        assertEquals(emptySet(), network.running)
    }

    @Test
    fun aDialWaitsForTheNodeAStartingSessionIsBringingUp() = runTest {
        val slowStart = CompletableDeferred<Unit>()
        val slow = object : TunnelNetwork by network {
            override suspend fun start(tunnel: Tunnel) {
                slowStart.await()
                network.start(tunnel)
            }
        }
        val sessions = TunnelSessions(slow, repository, CoroutineScope(UnconfinedTestDispatcher(testScheduler)))
        sessions.opened("1")
        val dialled = async { sessions.dial(home, "pi", 22) }
        slowStart.complete(Unit)
        assertEquals(40_000, dialled.await())
    }

    @Test
    fun refreshingReadsALoggedInTunnelThroughAHeldNodeAndStopsItAfter() = runTest {
        network.report("1", LoginState.LoggedIn)
        val sessions = leases()
        sessions.refresh(home)
        assertEquals(listOf("start 1", "refresh 1", "stop 1"), network.calls)
    }

    @Test
    fun refreshingKeepsTheNodeASessionUses() = runTest {
        network.report("1", LoginState.Expired)
        val sessions = leases()
        sessions.opened("1")
        sessions.refresh(home)
        assertEquals(listOf("start 1", "refresh 1"), network.calls)
    }

    @Test
    fun refreshingATunnelWithNoLoginStartsNoNode() = runTest {
        val sessions = leases()
        sessions.refresh(home)
        network.report("2", LoginState.LoggedOut)
        sessions.refresh(work)
        assertEquals(emptyList(), network.calls)
    }

    @Test
    fun aSessionClosedMoreOftenThanOpenedDoesNotStopANodeInUse() = runTest {
        val sessions = leases()
        sessions.closed("1")
        sessions.opened("1")
        sessions.closed("1")
        sessions.closed("1")
        assertEquals(listOf("start 1", "stop 1"), network.calls)
    }
}
