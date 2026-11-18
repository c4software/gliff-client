package io.github.c4software.gliff.domain.tunnel

import kotlin.test.Test
import kotlin.test.assertEquals

class TunnelTest {
    @Test
    fun theDeviceNameIsGliffAndTheModelAsAHostName() {
        assertEquals("gliff-pixel-8-pro", Tunnel.defaultDeviceName("Pixel 8 Pro"))
        assertEquals("gliff-sm-s918b", Tunnel.defaultDeviceName("SM-S918B"))
        assertEquals("gliff-moto-g-5g", Tunnel.defaultDeviceName("  moto g (5G)! "))
    }

    @Test
    fun aModelWithNothingUsableLeavesJustGliff() {
        assertEquals("gliff", Tunnel.defaultDeviceName(""))
        assertEquals("gliff", Tunnel.defaultDeviceName("???"))
    }

    @Test
    fun theDeviceNameFitsInAHostNameLabel() {
        val name = Tunnel.defaultDeviceName("x".repeat(100))
        assertEquals(63, name.length)
    }

    @Test
    fun aBlankControlServerMeansTailscaleCom() {
        assertEquals(true, Tunnel(name = "w", deviceName = "gliff-a").usesTailscaleCom)
        assertEquals(false, Tunnel(name = "w", controlUrl = "https://hs.example.org", deviceName = "gliff-a").usesTailscaleCom)
    }
}
