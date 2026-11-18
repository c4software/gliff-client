package io.github.c4software.gliff.presentation.tunnels

import io.github.c4software.gliff.data.local.MemoryStore
import io.github.c4software.gliff.data.local.StoredTunnelRepository
import io.github.c4software.gliff.data.tunnel.FakeTunnelNetwork
import io.github.c4software.gliff.domain.tunnel.LoginState
import io.github.c4software.gliff.domain.tunnel.Tunnel
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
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
    private val network = FakeTunnelNetwork(deviceModel = "Pixel 8 Pro")

    private fun TestScope.viewModel(): TunnelsViewModel {
        val viewModel = TunnelsViewModel(tunnels, network)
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
    fun editingATunnelKeepsItsOtherFields() = runTest(dispatcher) {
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
