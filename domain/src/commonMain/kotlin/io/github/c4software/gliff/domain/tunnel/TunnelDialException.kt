package io.github.c4software.gliff.domain.tunnel

/**
 * Why [TunnelNetwork.dial] could not reach a machine through its Tunnel. Each
 * cause is one the user can act on; the message is what the node said.
 */
sealed class TunnelDialException(detail: String) : Exception(detail) {
    /** The Tunnel is logged out, or its key has expired. */
    class NeedsLogin(detail: String) : TunnelDialException(detail)

    /** The tailnet does not know the machine's name. */
    class NameNotFound(detail: String) : TunnelDialException(detail)

    /** The name resolves but the peer does not answer: it is off, offline, or filtered. */
    class PeerUnreachable(detail: String) : TunnelDialException(detail)

    companion object {
        /** The error for a message of the node ("needs-login: ..."), null if the message is not one of its dial errors. */
        fun fromNode(message: String?): TunnelDialException? {
            val text = message ?: return null
            val detail = text.substringAfter(": ")
            return when (text.substringBefore(": ")) {
                "needs-login" -> NeedsLogin(detail)
                "name-not-found" -> NameNotFound(detail)
                "peer-unreachable" -> PeerUnreachable(detail)
                else -> null
            }
        }
    }
}
