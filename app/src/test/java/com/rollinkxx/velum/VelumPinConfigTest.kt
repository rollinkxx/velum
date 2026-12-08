package com.rollinkxx.velum

import java.io.File
import java.util.Base64
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Menjaga agar pin set tidak kosong/berubah tanpa sengaja. */
class VelumPinConfigTest {
    private fun configFile(): File {
        val candidates = listOf(
            File("src/main/res/xml/network_security_config.xml"),
            File("app/src/main/res/xml/network_security_config.xml")
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("network_security_config.xml tidak ditemukan dari ${File(".").absolutePath}")
    }

    private fun parse(): org.w3c.dom.Document {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = false
        return factory.newDocumentBuilder().parse(configFile())
    }

    @Test
    fun pinSetMemuatEnamSpkiSha256TanpaExpiration() {
        val doc = parse()
        val pinSet = doc.getElementsByTagName("pin-set").item(0)
        assertTrue("pin-set harus ada", pinSet != null)
        val element = pinSet as org.w3c.dom.Element
        // Kebijakan 2026-12-08: fail-closed, tanpa tanggal fail-open.
        assertFalse("pin-set tidak boleh memasang expiration", element.hasAttribute("expiration"))

        val pins = doc.getElementsByTagName("pin")
        assertEquals(6, pins.length)
        for (i in 0 until pins.length) {
            val pin = pins.item(i) as org.w3c.dom.Element
            assertEquals("SHA-256", pin.getAttribute("digest"))
            val decoded = Base64.getDecoder().decode(pin.textContent.trim())
            assertEquals("pin harus 32 byte", 32, decoded.size)
        }
    }

    @Test
    fun domainYangDipinHanyaApiCloudflareclient() {
        val doc = parse()
        val domains = doc.getElementsByTagName("domain")
        assertEquals(1, domains.length)
        assertEquals("api.cloudflareclient.com", domains.item(0).textContent.trim())
    }

    @Test
    fun cleartextDimatikanPadaBaseConfig() {
        val doc = parse()
        val base = doc.getElementsByTagName("base-config").item(0) as org.w3c.dom.Element
        assertEquals("false", base.getAttribute("cleartextTrafficPermitted"))
    }
}
