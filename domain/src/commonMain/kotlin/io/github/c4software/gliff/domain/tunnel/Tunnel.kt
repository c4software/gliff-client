package io.github.c4software.gliff.domain.tunnel

import kotlin.random.Random

/**
 * One saved Tailscale login the app holds itself. Whether it is logged in is
 * the platform's to say (see [TunnelNetwork]), so it is not stored here.
 */
data class Tunnel(
    val id: String = newId(),
    val name: String,
    /** The control server; blank means tailscale.com. */
    val controlUrl: String = "",
    /** How this device shows up in the tailnet's admin console. */
    val deviceName: String,
) {
    val usesTailscaleCom: Boolean get() = controlUrl.isBlank()

    companion object {
        const val DEFAULT_CONTROL_SERVER = "tailscale.com"
        private const val MAX_LABEL = 63

        fun newId(): String = Random.nextLong().toULong().toString(16)

        /** `gliff-<device model>` as a valid host name label: lower case letters, digits and hyphens. */
        fun defaultDeviceName(model: String): String {
            val slug = model.lowercase().map { if (it in 'a'..'z' || it in '0'..'9') it else '-' }
                .joinToString("").split('-').filter { it.isNotEmpty() }.joinToString("-")
            return if (slug.isEmpty()) "gliff" else "gliff-$slug".take(MAX_LABEL).trimEnd('-')
        }
    }
}
