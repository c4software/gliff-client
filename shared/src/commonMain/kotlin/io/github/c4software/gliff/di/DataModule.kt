package io.github.c4software.gliff.di

import io.github.c4software.gliff.data.local.StoredMachineRepository
import io.github.c4software.gliff.data.local.StoredSettingsRepository
import io.github.c4software.gliff.data.local.StoredTunnelRepository
import io.github.c4software.gliff.data.Logger
import io.github.c4software.gliff.data.tunnel.TunnelSessions
import io.github.c4software.gliff.domain.tunnel.TunnelNetwork
import io.github.c4software.gliff.domain.tunnel.TunnelRemoval
import io.github.c4software.gliff.domain.tunnel.TunnelRepository
import io.github.c4software.gliff.data.preview.NoPreviews
import io.github.c4software.gliff.data.session.Sessions
import io.github.c4software.gliff.domain.machine.MachineRepository
import io.github.c4software.gliff.domain.settings.SettingsRepository
import org.koin.dsl.module

/**
 * The domain's contracts bound to their implementations. What depends on the
 * platform (the store, ssh, the decoder, the clipboard, the log) comes from
 * the platform's module.
 */
val dataModule = module {
    single<MachineRepository> { StoredMachineRepository(get()) }
    single<TunnelRepository> { StoredTunnelRepository(get()) }
    // Only where the platform has a TunnelNetwork, like the screen that uses it.
    factory { TunnelRemoval(get(), get(), get()) }
    single<SettingsRepository> { StoredSettingsRepository(get()) }
    // Only where the platform has a TunnelNetwork. One owner of the nodes' lifetime, for the sessions and the login screen.
    single { TunnelSessions(get(), get(), get(), get<Logger>().let { log -> { e: Throwable -> log.log("tunnel did not start", e) } }) }
    single {
        Sessions(
            machines = get(),
            settings = get(),
            connector = get(),
            scope = get(),
            io = get<AppDispatchers>().io,
            clock = get(),
            clipboard = get(),
            logger = get(),
            decoders = get(),
            previews = getOrNull() ?: NoPreviews,
            tunnels = get(),
            tunnelSessions = getOrNull<TunnelNetwork>()?.let { get<TunnelSessions>() },
        )
    }
}
