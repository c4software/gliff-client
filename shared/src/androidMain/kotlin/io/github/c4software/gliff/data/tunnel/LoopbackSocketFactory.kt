package io.github.c4software.gliff.data.tunnel

import java.net.InetAddress
import java.net.Socket
import javax.net.SocketFactory

/**
 * Hands ssh the socket to the port a Tunnel's node opened on 127.0.0.1 for one
 * connection (see [io.github.c4software.gliff.domain.tunnel.TunnelNetwork.dial]).
 * Whatever address ssh asks for, the connection is the one the node carries.
 */
class LoopbackSocketFactory(private val port: Int) : SocketFactory() {
    override fun createSocket(): Socket = Socket(InetAddress.getLoopbackAddress(), port)
    override fun createSocket(host: String?, port: Int): Socket = createSocket()
    override fun createSocket(host: String?, port: Int, local: InetAddress?, localPort: Int): Socket = createSocket()
    override fun createSocket(host: InetAddress?, port: Int): Socket = createSocket()
    override fun createSocket(address: InetAddress?, port: Int, local: InetAddress?, localPort: Int): Socket = createSocket()
}
