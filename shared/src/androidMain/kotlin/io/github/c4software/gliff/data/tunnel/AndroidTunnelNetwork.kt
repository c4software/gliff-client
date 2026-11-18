package io.github.c4software.gliff.data.tunnel

import android.os.Build
import io.github.c4software.gliff.domain.tunnel.LoginState
import io.github.c4software.gliff.domain.tunnel.Tunnel
import io.github.c4software.gliff.domain.tunnel.TunnelNetwork
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The Tunnels' Tailscale nodes. The embedded node is not here yet: every
 * Tunnel reports that it needs login, and none can be started.
 */
class AndroidTunnelNetwork : TunnelNetwork {
    override val deviceModel: String = Build.MODEL.orEmpty()

    override val loginStates: StateFlow<Map<String, LoginState>> = MutableStateFlow(emptyMap())

    override suspend fun start(tunnel: Tunnel) = unavailable()

    override suspend fun loginWithKey(tunnel: Tunnel, authKey: String) = unavailable()

    override fun loginInBrowser(tunnel: Tunnel): Flow<String> = unavailable()

    override suspend fun logout(tunnel: Tunnel) = unavailable()

    override suspend fun stop(tunnelId: String) = Unit

    private fun unavailable(): Nothing = throw UnsupportedOperationException("the Tailscale node is not built in yet")
}
