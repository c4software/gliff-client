package io.github.c4software.gliff.di

import io.github.c4software.gliff.data.preview.NoPreviews
import io.github.c4software.gliff.data.session.Sessions
import io.github.c4software.gliff.domain.tunnel.TunnelNetwork
import io.github.c4software.gliff.domain.tunnel.TunnelRepository
import io.github.c4software.gliff.presentation.machines.MachinesViewModel
import io.github.c4software.gliff.presentation.session.SessionTabsViewModel
import io.github.c4software.gliff.presentation.session.SessionViewModel
import io.github.c4software.gliff.presentation.tunnels.TunnelsViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val presentationModule = module {
    viewModel {
        MachinesViewModel(
            get(), get(), get(), getOrNull(), get(), getOrNull() ?: NoPreviews, get<Sessions>().open,
            tunnelsAvailable = getOrNull<TunnelNetwork>() != null,
            // Without a TunnelNetwork the editor has no picker, so no repository is given.
            tunnels = getOrNull<TunnelNetwork>()?.let { get<TunnelRepository>() },
            deviceModel = getOrNull<TunnelNetwork>()?.deviceModel.orEmpty(),
        )
    }
    // Only where the platform has a TunnelNetwork: the screen is hidden elsewhere.
    viewModel { TunnelsViewModel(get(), get(), get(), get()) }
    viewModel { SessionTabsViewModel(get()) }
    viewModel { (machineId: String) -> SessionViewModel(machineId, get(), get(), getOrNull()) }
}
