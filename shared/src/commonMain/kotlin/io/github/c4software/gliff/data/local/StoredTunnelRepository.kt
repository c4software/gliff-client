package io.github.c4software.gliff.data.local

import io.github.c4software.gliff.domain.tunnel.Tunnel
import io.github.c4software.gliff.domain.tunnel.TunnelRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The saved tunnels, as one JSON list in the store, next to the machines. */
class StoredTunnelRepository(private val store: KeyValueStore) : TunnelRepository {
    private val json = Json { ignoreUnknownKeys = true }
    private val state = MutableStateFlow(load())

    override val tunnels: StateFlow<List<Tunnel>> get() = state

    override fun find(id: String): Tunnel? = state.value.firstOrNull { it.id == id }

    override fun save(tunnel: Tunnel) = change { all ->
        if (all.any { it.id == tunnel.id }) all.map { if (it.id == tunnel.id) tunnel else it } else all + tunnel
    }

    override fun remove(id: String) = change { all -> all.filterNot { it.id == id } }

    private fun change(edit: (List<Tunnel>) -> List<Tunnel>) {
        state.update(edit)
        store.set(KEY, json.encodeToString(state.value.map(::TunnelRecord)))
    }

    private fun load(): List<Tunnel> =
        store.get(KEY)?.let { text ->
            runCatching { json.decodeFromString<List<TunnelRecord>>(text).map(TunnelRecord::toTunnel) }.getOrNull()
        } ?: emptyList()

    private companion object {
        const val KEY = "tunnels"
    }
}

/** A tunnel as it is stored. Like [MachineRecord], its names and defaults are frozen once released. */
@Serializable
internal data class TunnelRecord(
    val id: String,
    val name: String,
    val controlUrl: String = "",
    val deviceName: String,
) {
    constructor(tunnel: Tunnel) : this(tunnel.id, tunnel.name, tunnel.controlUrl, tunnel.deviceName)

    fun toTunnel() = Tunnel(id, name, controlUrl, deviceName)
}
