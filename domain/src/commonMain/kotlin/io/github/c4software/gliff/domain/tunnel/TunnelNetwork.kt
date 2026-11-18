package io.github.c4software.gliff.domain.tunnel

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** Where a Tunnel's login stands. */
enum class LoginState {
    LoggedIn,

    /** Never logged in: the device has no record in any tailnet. */
    NeedsLogin,

    /** Logged in before and the key ran out. */
    Expired,

    /** Logged in before, then logged out: the tailnet still has the device under its name. */
    LoggedOut,
}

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

    /** Log `tunnel` out: the device leaves the tailnet and the Tunnel needs login again. */
    suspend fun logout(tunnel: Tunnel)

    /**
     * Reach `host:port` inside the tailnet of `tunnel`; `host` is a MagicDNS
     * short or full name or a 100.x address. Returns a port on 127.0.0.1 whose
     * first connection is the tailnet connection. Fails here, not later, when
     * the peer cannot be reached.
     *
     * The node must be running: a dial never starts one, and stopping the node
     * ([stop]) aborts a dial under way with [TunnelDialException.NodeStopped].
     * Whoever starts nodes (TunnelSessions) owns their lifetime.
     */
    suspend fun dial(tunnel: Tunnel, host: String, port: Int): Int

    /**
     * The route to the peer `host` (as in [dial]) in the tailnet of `tunnel`,
     * kept current while the flow is collected. Needs the node to be running.
     */
    fun route(tunnel: Tunnel, host: String): Flow<Route>

    /** Read the live login state of `tunnel` into [loginStates], starting the node for it if it is stopped. */
    suspend fun refresh(tunnel: Tunnel) = Unit

    /** Stop the node of the Tunnel with this id. */
    suspend fun stop(tunnelId: String)

    /** Delete the node state (login, keys) the Tunnel with this id left on the device; the node is stopped. */
    suspend fun forget(tunnelId: String)
}
