package io.github.c4software.gliff.domain.tunnel

/**
 * Why a machine could not be reached through its Tunnel. Each cause is one the
 * user can act on or that the session can name; the message is for diagnosis.
 */
sealed class TunnelDialException(detail: String) : Exception(detail) {
    /** The Tunnel is logged out, or its key has expired. */
    class NeedsLogin(detail: String) : TunnelDialException(detail)

    /** The tailnet does not know the machine's name. */
    class NameNotFound(detail: String) : TunnelDialException(detail)

    /** The name resolves but the peer does not answer: it is off, offline, or filtered. */
    class PeerUnreachable(detail: String) : TunnelDialException(detail)

    /** The node was stopped while the connection was being made: the session is over. */
    class NodeStopped(detail: String) : TunnelDialException(detail)

    /** The machine's Tunnel was deleted. */
    class TunnelRemoved : TunnelDialException("the tunnel does not exist")

    companion object {
        /** The error for a message of the node ("needs-login: ..."), null if the message is not one of its dial errors. */
        fun fromNode(message: String?): TunnelDialException? {
            val text = message ?: return null
            val detail = text.substringAfter(": ")
            return when (text.substringBefore(": ")) {
                "needs-login" -> NeedsLogin(detail)
                "name-not-found" -> NameNotFound(detail)
                "peer-unreachable" -> PeerUnreachable(detail)
                "node-stopped" -> NodeStopped(detail)
                else -> null
            }
        }
    }
}
