package io.github.c4software.gliff.domain.tunnel

import kotlinx.coroutines.flow.StateFlow

/** The saved tunnels. */
interface TunnelRepository {
    val tunnels: StateFlow<List<Tunnel>>

    fun find(id: String): Tunnel?

    /** Add `tunnel`, or replace the one with its id. */
    fun save(tunnel: Tunnel)

    fun remove(id: String)
}
