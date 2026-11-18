package io.github.c4software.gliff.presentation.tunnels

import io.github.c4software.gliff.data.local.MemoryStore
import io.github.c4software.gliff.data.local.StoredMachineRepository
import io.github.c4software.gliff.data.local.StoredTunnelRepository
import io.github.c4software.gliff.data.tunnel.FakeTunnelNetwork
import io.github.c4software.gliff.data.tunnel.TunnelSessions
import kotlinx.coroutines.CoroutineScope
import io.github.c4software.gliff.domain.machine.Machine
import io.github.c4software.gliff.domain.tunnel.LoginState
import io.github.c4software.gliff.domain.tunnel.Tunnel
import io.github.c4software.gliff.domain.tunnel.TunnelLoginException
import io.github.c4software.gliff.domain.tunnel.TunnelRemoval
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class TunnelsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val tunnels = StoredTunnelRepository(MemoryStore())
    private val machines = StoredMachineRepository(MemoryStore())
    private val network = FakeTunnelNetwork(deviceModel = "Pixel 8 Pro")

    private val nodes = TunnelSessions(network, tunnels, CoroutineScope(dispatcher))

    private fun TestScope.viewModel(): TunnelsViewModel {
        val viewModel = TunnelsViewModel(tunnels, network, TunnelRemoval(machines, tunnels, network), nodes)
        backgroundScope.launch(dispatcher) { viewModel.uiState.collect {} }
        return viewModel
    }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun theScreenListsTheTunnelsWithTheLoginStatesTheNetworkReports() = runTest(dispatcher) {
        val work = Tunnel(id = "1", name = "Work", deviceName = "gliff-a")
        val home = Tunnel(id = "2", name = "Home", deviceName = "gliff-b")
        val old = Tunnel(id = "3", name = "Old", deviceName = "gliff-c")
        val viewModel = viewModel()
        listOf(work, home, old).forEach(viewModel::save)
        network.report("1", LoginState.LoggedIn)
        network.report("3", LoginState.Expired)
        advanceUntilIdle()
        assertEquals(
            listOf(
                TunnelItem(work, LoginState.LoggedIn),
                // The network knows nothing of this one yet.
                TunnelItem(home, LoginState.NeedsLogin),
                TunnelItem(old, LoginState.Expired),
            ),
            viewModel.uiState.value.tunnels,
        )
    }

    @Test
    fun aLoginStateChangeShowsOnTheScreen() = runTest(dispatcher) {
        val work = Tunnel(id = "1", name = "Work", deviceName = "gliff-a")
        val viewModel = viewModel()
        viewModel.save(work)
        network.report("1", LoginState.LoggedIn)
        advanceUntilIdle()
        network.report("1", LoginState.Expired)
        advanceUntilIdle()
        assertEquals(listOf(TunnelItem(work, LoginState.Expired)), viewModel.uiState.value.tunnels)
    }

    @Test
    fun aNewTunnelStartsFromTheDeviceModelAndTailscaleCom() = runTest(dispatcher) {
        val viewModel = viewModel()
        advanceUntilIdle()
        val fresh = viewModel.uiState.value.newTunnel
        assertEquals("gliff-pixel-8-pro", fresh.deviceName)
        assertEquals("", fresh.controlUrl)
    }

    @Test
    fun theDeviceNameCanBeEditedUntilTheFirstLogin() = runTest(dispatcher) {
        val work = Tunnel(id = "1", name = "Work", deviceName = "gliff-a")
        val viewModel = viewModel()
        viewModel.save(work)
        advanceUntilIdle()
        assertEquals(true, viewModel.uiState.value.tunnels.single().deviceNameEditable)
        network.report("1", LoginState.LoggedIn)
        advanceUntilIdle()
        assertEquals(false, viewModel.uiState.value.tunnels.single().deviceNameEditable)
        network.report("1", LoginState.Expired)
        advanceUntilIdle()
        assertEquals(false, viewModel.uiState.value.tunnels.single().deviceNameEditable)
    }

    @Test
    fun deletingATunnelAsksFirstAndListsTheMachinesThatUseIt() = runTest(dispatcher) {
        val work = Tunnel(id = "w", name = "Work", deviceName = "gliff-a")
        val home = Tunnel(id = "h", name = "Home", deviceName = "gliff-a")
        val behindWork = Machine(id = "1", user = "me", host = "a", tunnelId = "w")
        val behindHome = Machine(id = "2", user = "me", host = "b", tunnelId = "h")
        val direct = Machine(id = "3", user = "me", host = "c")
        listOf(behindWork, behindHome, direct).forEach(machines::save)
        val viewModel = viewModel()
        listOf(work, home).forEach(viewModel::save)
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.deleting)
        viewModel.askToDelete("w")
        advanceUntilIdle()
        assertEquals(TunnelDeletion(work, listOf(behindWork)), viewModel.uiState.value.deleting)
        // Nothing has changed yet.
        assertEquals(2, tunnels.tunnels.value.size)
        assertEquals("w", machines.find("1")?.tunnelId)
    }

    @Test
    fun confirmingTheDeletionRemovesTheTunnelAndTurnsItsMachinesDirect() = runTest(dispatcher) {
        val work = Tunnel(id = "w", name = "Work", deviceName = "gliff-a")
        machines.save(Machine(id = "1", user = "me", host = "a", hostKey = "SHA256:a", tunnelId = "w"))
        val viewModel = viewModel()
        viewModel.save(work)
        viewModel.askToDelete("w")
        advanceUntilIdle()
        viewModel.confirmDelete()
        advanceUntilIdle()
        assertEquals(emptyList(), viewModel.uiState.value.tunnels)
        assertNull(viewModel.uiState.value.deleting)
        assertEquals(Machine(id = "1", user = "me", host = "a"), machines.find("1"))
        assertEquals(listOf("w"), network.forgotten)
    }

    @Test
    fun cancellingTheDeletionChangesNothing() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.save(Tunnel(id = "w", name = "Work", deviceName = "gliff-a"))
        viewModel.askToDelete("w")
        advanceUntilIdle()
        viewModel.cancelDelete()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.deleting)
        assertEquals(1, viewModel.uiState.value.tunnels.size)
        assertEquals(emptyList(), network.forgotten)
    }

    @Test
    fun anAuthKeyLogsTheTunnelInAndTheNodeStopsOnceLoginIsDone() = runTest(dispatcher) {
        val work = Tunnel(id = "1", name = "Work", deviceName = "gliff-a")
        val viewModel = viewModel()
        viewModel.save(work)
        viewModel.loginWithKey(work, "tskey-auth-abc")
        advanceUntilIdle()
        assertEquals(listOf("start 1", "key 1 tskey-auth-abc", "stop 1"), network.calls)
        assertEquals(LoginState.LoggedIn, viewModel.uiState.value.tunnels.single().login)
        assertNull(viewModel.uiState.value.loginFailure)
        assertEquals(emptySet(), viewModel.uiState.value.loggingIn)
    }

    @Test
    fun aLoginDoesNotStopANodeASessionIsUsing() = runTest(dispatcher) {
        val work = Tunnel(id = "1", name = "Work", deviceName = "gliff-a")
        val viewModel = viewModel()
        viewModel.save(work)
        nodes.opened("1")
        advanceUntilIdle()
        viewModel.loginWithKey(work, "tskey-auth-abc")
        advanceUntilIdle()
        assertEquals(listOf("start 1", "key 1 tskey-auth-abc"), network.calls)
        nodes.closed("1")
        advanceUntilIdle()
        assertEquals(listOf("start 1", "key 1 tskey-auth-abc", "stop 1"), network.calls)
    }

    @Test
    fun aRefusedAuthKeyIsReportedAndTheNodeStillStops() = runTest(dispatcher) {
        val work = Tunnel(id = "1", name = "Work", deviceName = "gliff-a")
        val viewModel = viewModel()
        viewModel.save(work)
        network.keyFailure = IllegalStateException("key expired")
        viewModel.loginWithKey(work, "tskey-auth-old")
        advanceUntilIdle()
        assertEquals(listOf("start 1", "key 1 tskey-auth-old", "stop 1"), network.calls)
        assertEquals(LoginState.NeedsLogin, viewModel.uiState.value.tunnels.single().login)
        val failure = viewModel.uiState.value.loginFailure
        assertEquals("1", failure?.tunnelId)
        assertEquals("key expired", assertIs<TunnelLoginException.Other>(failure?.error).message)
        viewModel.dismissLoginFailure()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.loginFailure)
    }

    @Test
    fun aBrowserLoginExposesTheUrlAndTheTunnelTurnsLoggedInOnceItIsApproved() = runTest(dispatcher) {
        val work = Tunnel(id = "1", name = "Work", deviceName = "gliff-a")
        val viewModel = viewModel()
        viewModel.save(work)
        viewModel.loginInBrowser(work)
        advanceUntilIdle()
        assertEquals(BrowserLogin("1", "https://login.tailscale.com/a/abc"), viewModel.uiState.value.browserLogin)
        assertEquals(setOf("1"), viewModel.uiState.value.loggingIn)
        assertEquals(LoginState.NeedsLogin, viewModel.uiState.value.tunnels.single().login)
        network.approval.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("start 1", "browser 1", "stop 1"), network.calls)
        assertEquals(LoginState.LoggedIn, viewModel.uiState.value.tunnels.single().login)
        assertNull(viewModel.uiState.value.browserLogin)
        assertEquals(emptySet(), viewModel.uiState.value.loggingIn)
    }

    @Test
    fun aSessionCanStartTheBrowserLoginOfItsTunnelById() = runTest(dispatcher) {
        val work = Tunnel(id = "1", name = "Work", deviceName = "gliff-a")
        val viewModel = viewModel()
        viewModel.save(work)
        viewModel.loginInBrowser("1")
        viewModel.loginInBrowser("gone")
        advanceUntilIdle()
        assertEquals(BrowserLogin("1", "https://login.tailscale.com/a/abc"), viewModel.uiState.value.browserLogin)
        assertEquals(listOf("start 1", "browser 1"), network.calls)
    }

    @Test
    fun anAbandonedBrowserLoginStopsTheNode()= runTest(dispatcher) {
        val work = Tunnel(id = "1", name = "Work", deviceName = "gliff-a")
        val viewModel = viewModel()
        viewModel.save(work)
        viewModel.loginInBrowser(work)
        advanceUntilIdle()
        viewModel.cancelBrowserLogin("1")
        advanceUntilIdle()
        assertEquals(listOf("start 1", "browser 1", "stop 1"), network.calls)
        assertEquals(LoginState.NeedsLogin, viewModel.uiState.value.tunnels.single().login)
        assertNull(viewModel.uiState.value.browserLogin)
        assertEquals(emptySet(), viewModel.uiState.value.loggingIn)
    }

    @Test
    fun anExpiredTunnelLogsInAgainInTheBrowser() = runTest(dispatcher) {
        val work = Tunnel(id = "1", name = "Work", deviceName = "gliff-a")
        val viewModel = viewModel()
        viewModel.save(work)
        network.report("1", LoginState.Expired)
        network.approval.complete(Unit)
        viewModel.loginInBrowser(work)
        advanceUntilIdle()
        assertEquals(LoginState.LoggedIn, viewModel.uiState.value.tunnels.single().login)
    }

    @Test
    fun loggingOutLeavesTheTunnelNeedingLoginAndStopsTheNode() = runTest(dispatcher) {
        val work = Tunnel(id = "1", name = "Work", deviceName = "gliff-a")
        val viewModel = viewModel()
        viewModel.save(work)
        network.report("1", LoginState.LoggedIn)
        advanceUntilIdle()
        viewModel.logout(work)
        advanceUntilIdle()
        assertEquals(listOf("start 1", "logout 1", "stop 1"), network.calls)
        assertEquals(LoginState.LoggedOut, viewModel.uiState.value.tunnels.single().login)
    }

    @Test
    fun theDeviceNameStaysLockedAfterALogout() = runTest(dispatcher) {
        val work = Tunnel(id = "1", name = "Work", deviceName = "gliff-a")
        val viewModel = viewModel()
        viewModel.save(work)
        network.report("1", LoginState.LoggedIn)
        advanceUntilIdle()
        viewModel.logout(work)
        advanceUntilIdle()
        assertEquals(false, viewModel.uiState.value.tunnels.single().deviceNameEditable)
    }

    @Test
    fun refreshingAsksTheNetworkAboutEachLoggedInTunnel() = runTest(dispatcher) {
        val viewModel = viewModel()
        listOf("1", "2").forEach { viewModel.save(Tunnel(id = it, name = it, deviceName = "gliff-$it")) }
        network.report("1", LoginState.LoggedIn)
        network.report("2", LoginState.Expired)
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(listOf("start 1", "refresh 1", "stop 1", "start 2", "refresh 2", "stop 2"), network.calls)
    }

    @Test
    fun aTunnelThatNeverLoggedInStartsNoNodeToBeRefreshed() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.save(Tunnel(id = "1", name = "1", deviceName = "gliff-1"))
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(emptyList(), network.calls)
    }

    @Test
    fun aSecondTunnelAddedInTheSameVisitDoesNotOverwriteTheFirst() = runTest(dispatcher) {
        val viewModel = viewModel()
        advanceUntilIdle()
        val first = viewModel.uiState.value.newTunnel.copy(name = "Work")
        viewModel.save(first)
        advanceUntilIdle()
        val second = viewModel.uiState.value.newTunnel.copy(name = "Home")
        viewModel.save(second)
        advanceUntilIdle()
        assertEquals(listOf("Work", "Home"), tunnels.tunnels.value.map { it.name })
    }

    @Test
    fun editingAnExistingTunnelKeepsTheFormForTheNextNewOne() = runTest(dispatcher) {
        val viewModel = viewModel()
        advanceUntilIdle()
        val draft = viewModel.uiState.value.newTunnel
        viewModel.save(Tunnel(id = "1", name = "Work", deviceName = "gliff-a"))
        advanceUntilIdle()
        assertEquals(draft, viewModel.uiState.value.newTunnel)
    }

    @Test
    fun refreshingALoggedInTunnelHoldsItsNodeSoASessionKeepsIt() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.save(Tunnel(id = "1", name = "1", deviceName = "gliff-1"))
        network.report("1", LoginState.LoggedIn)
        nodes.opened("1")
        advanceUntilIdle()
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(listOf("start 1", "refresh 1"), network.calls)
    }

    @Test
    fun aBlankAuthKeyIsNotSent() = runTest(dispatcher) {
        val work = Tunnel(id = "1", name = "Work", deviceName = "gliff-a")
        val viewModel = viewModel()
        viewModel.loginWithKey(work, "  ")
        advanceUntilIdle()
        assertEquals(emptyList(), network.calls)
    }

    @Test
    fun editingATunnelKeepsItsOtherFields()= runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.save(Tunnel(id = "1", name = "Work", deviceName = "gliff-a"))
        viewModel.save(Tunnel(id = "1", name = "Office", controlUrl = "https://hs.example.org", deviceName = "gliff-a"))
        advanceUntilIdle()
        assertEquals(
            listOf(Tunnel(id = "1", name = "Office", controlUrl = "https://hs.example.org", deviceName = "gliff-a")),
            viewModel.uiState.value.tunnels.map { it.tunnel },
        )
    }
}
