package io.github.c4software.gliff.data.tunnel

import io.github.c4software.gliff.data.local.MemoryStore
import io.github.c4software.gliff.data.local.StoredTunnelRepository
import io.github.c4software.gliff.domain.tunnel.Tunnel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.CoroutineScope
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
    fun aSessionClosedMoreOftenThanOpenedDoesNotStopANodeInUse() = runTest {
        val sessions = leases()
        sessions.closed("1")
        sessions.opened("1")
        sessions.closed("1")
        sessions.closed("1")
        assertEquals(listOf("start 1", "stop 1"), network.calls)
    }
}
