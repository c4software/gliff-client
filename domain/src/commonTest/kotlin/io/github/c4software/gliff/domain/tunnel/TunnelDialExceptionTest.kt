package io.github.c4software.gliff.domain.tunnel

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class TunnelDialExceptionTest {
    @Test
    fun theNodesTaggedMessagesBecomeTypedErrors() {
        assertIs<TunnelDialException.NeedsLogin>(TunnelDialException.fromNode("needs-login: the node has no login"))
        assertIs<TunnelDialException.NameNotFound>(TunnelDialException.fromNode("name-not-found: lookup pi: no such host"))
        assertIs<TunnelDialException.PeerUnreachable>(TunnelDialException.fromNode("peer-unreachable: i/o timeout"))
    }

    @Test
    fun aStoppedNodeIsItsOwnError() {
        assertIs<TunnelDialException.NodeStopped>(TunnelDialException.fromNode("node-stopped: the node is not running"))
    }

    @Test
    fun theNodesLoginMessagesBecomeTypedErrors() {
        assertIs<TunnelLoginException.EmptyAuthKey>(TunnelLoginException.fromNode("empty-auth-key: the auth key is empty"))
        assertEquals("NeedsLogin; key refused", TunnelLoginException.fromNode("login-incomplete: NeedsLogin; key refused").message)
        assertIs<TunnelLoginException.Incomplete>(TunnelLoginException.fromNode("login-incomplete: x"))
        assertEquals("no such directory", assertIs<TunnelLoginException.Other>(TunnelLoginException.fromNode("no such directory")).message)
    }

    @Test
    fun theDetailIsWhatFollowsTheTag() {
        assertEquals("lookup pi: no such host", TunnelDialException.fromNode("name-not-found: lookup pi: no such host")?.message)
    }

    @Test
    fun anyOtherMessageIsNotATunnelDialError() {
        assertNull(TunnelDialException.fromNode("the node has no directory for its keys"))
        assertNull(TunnelDialException.fromNode(null))
    }
}
