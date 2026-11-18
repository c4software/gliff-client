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
    fun theDetailIsWhatFollowsTheTag() {
        assertEquals("lookup pi: no such host", TunnelDialException.fromNode("name-not-found: lookup pi: no such host")?.message)
    }

    @Test
    fun anyOtherMessageIsNotATunnelDialError() {
        assertNull(TunnelDialException.fromNode("the node has no directory for its keys"))
        assertNull(TunnelDialException.fromNode(null))
    }
}
