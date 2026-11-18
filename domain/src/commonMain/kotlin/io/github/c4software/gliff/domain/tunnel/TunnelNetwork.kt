package io.github.c4software.gliff.domain.tunnel

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** Where a Tunnel's login stands. */
enum class LoginState { LoggedIn, NeedsLogin, Expired }

/**
 * What the platform does for Tunnels: it runs one Tailscale node for each.
 * Platforms without Tailscale provide no implementation, and the app then
 * hides everything about Tunnels.
 */
interface TunnelNetwork {
    /** The device's model, for the default device name. */
    val deviceModel: String

    /** The login state by Tunnel id; a Tunnel missing from the map needs login. */
    val loginStates: StateFlow<Map<String, LoginState>>

    /** Start the node of `tunnel`, or reuse it if it is running. */
    suspend fun start(tunnel: Tunnel)

    /** Log `tunnel` in with an auth key. */
    suspend fun loginWithKey(tunnel: Tunnel, authKey: String)

    /** The URL to approve in a browser to log `tunnel` in; the flow ends once the login is complete. */
    fun loginInBrowser(tunnel: Tunnel): Flow<String>

    suspend fun logout(tunnel: Tunnel)

    /** Stop the node of the Tunnel with this id. */
    suspend fun stop(tunnelId: String)

    /** Delete the node state (login, keys) the Tunnel with this id left on the device; the node is stopped. */
    suspend fun forget(tunnelId: String)
}
