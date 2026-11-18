package io.github.c4software.gliff.domain.tunnel

/**
 * Why a Tunnel could not log in, log out or read its login. The presentation
 * says it in words; the message is what the node said, for diagnosis.
 */
sealed class TunnelLoginException(detail: String) : Exception(detail) {
    /** An auth key was asked for and none was given. */
    class EmptyAuthKey : TunnelLoginException("the auth key is empty")

    /** The login did not complete: the tailnet refused the key, or did not answer in time. */
    class Incomplete(detail: String) : TunnelLoginException(detail)

    /** The node was stopped under the login: the screen was left, or the Tunnel deleted. */
    class NodeStopped : TunnelLoginException("the node is not running")

    /** Anything else the node or the platform said. */
    class Other(detail: String) : TunnelLoginException(detail)

    companion object {
        /** The login error for a message of the node ("login-incomplete: ..."), [Other] for any other. */
        fun fromNode(message: String?): TunnelLoginException {
            val text = message.orEmpty()
            val detail = text.substringAfter(": ")
            return when (text.substringBefore(": ")) {
                "empty-auth-key" -> EmptyAuthKey()
                "login-incomplete" -> Incomplete(detail)
                else -> Other(text)
            }
        }

        /** `e` as a login error, keeping what it said. */
        fun of(e: Exception): TunnelLoginException =
            e as? TunnelLoginException ?: Other(e.message ?: e::class.simpleName.orEmpty())
    }
}
