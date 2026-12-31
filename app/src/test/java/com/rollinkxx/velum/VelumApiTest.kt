package com.rollinkxx.velum

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.net.InetSocketAddress
import java.util.concurrent.Executors

class VelumApiTest {
    private lateinit var server: HttpServer
    private var baseUrl = ""

    @Before
    fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = Executors.newSingleThreadExecutor()
        server.start()
        baseUrl = "http://127.0.0.1:${server.address.port}"
    }

    @After
    fun tearDown() {
        server.stop(0)
    }

    private fun respond(
        path: String,
        status: Int,
        body: String,
        capture: ((HttpExchange, String) -> Unit)? = null
    ) {
        server.createContext(path) { exchange ->
            val requestBody = exchange.requestBody.bufferedReader().use { it.readText() }
            capture?.invoke(exchange, requestBody)
            val bytes = body.toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
    }

    @Test
    fun requestOnceReturnsSuccessfulBody() {
        respond("/ok", 200, "{\"ok\":true}")

        val body = VelumApi.requestOnce(
            method = "GET",
            url = "$baseUrl/ok",
            body = null,
            bearer = null,
            headers = emptyMap()
        )

        assertEquals("{\"ok\":true}", body)
    }

    @Test
    fun requestOnceSendsBearerAndCustomHeaders() {
        var authorization = ""
        var custom = ""
        respond("/headers", 200, "ok") { exchange, _ ->
            authorization = exchange.requestHeaders.getFirst("Authorization").orEmpty()
            custom = exchange.requestHeaders.getFirst("X-Velum-Test").orEmpty()
        }

        VelumApi.requestOnce(
            method = "GET",
            url = "$baseUrl/headers",
            body = null,
            bearer = "token-1",
            headers = mapOf("X-Velum-Test" to "yes")
        )

        assertEquals("Bearer token-1", authorization)
        assertEquals("yes", custom)
    }

    @Test
    fun requestOnceWritesPostBody() {
        var received = ""
        respond("/post", 200, "ok") { _, requestBody -> received = requestBody }

        VelumApi.requestOnce(
            method = "POST",
            url = "$baseUrl/post",
            body = "{\"key\":\"value\"}",
            bearer = null,
            headers = emptyMap()
        )

        assertEquals("{\"key\":\"value\"}", received)
    }

    @Test
    fun requestOnceMapsClientRejectionToHttpError() {
        respond("/unauthorized", 401, "no")

        val error = assertThrows(VelumApi.HttpError::class.java) {
            VelumApi.requestOnce("GET", "$baseUrl/unauthorized", null, null, emptyMap())
        }

        assertEquals(401, error.code)
    }

    @Test
    fun errorMessageDoesNotEchoSensitiveResponseBody() {
        val canary = "canary-token-7f3a9c1d"
        respond("/reject-with-secret", 403, "{\"token\":\"$canary\",\"private_key\":\"$canary\"}")

        val error = assertThrows(VelumApi.HttpError::class.java) {
            VelumApi.requestOnce("GET", "$baseUrl/reject-with-secret", null, null, emptyMap())
        }

        assertEquals(403, error.code)
        assertEquals("HTTP 403", error.message)
        assertTrue(
            "pesan galat tidak boleh memuat isi respons",
            canary !in error.message.orEmpty()
        )
    }

    @Test
    fun requestOnceMapsServerFailureToIoException() {
        respond("/server-error", 500, "no")

        val error = assertThrows(IOException::class.java) {
            VelumApi.requestOnce("GET", "$baseUrl/server-error", null, null, emptyMap())
        }

        assertTrue(error !is VelumApi.HttpError)
    }

    @Test
    fun requestOnceDoesNotFollowRedirects() {
        respond("/redirect", 302, "")

        val error = assertThrows(IOException::class.java) {
            VelumApi.requestOnce("GET", "$baseUrl/redirect", null, null, emptyMap())
        }

        assertEquals("HTTP 302", error.message)
    }

    @Test
    fun requestOnceMembatalkanSebelumPermintaanDikirim() {
        val serverTersentuh = java.util.concurrent.atomic.AtomicBoolean(false)
        respond("/batal-sebelum", 200, "ok") { _, _ -> serverTersentuh.set(true) }

        assertThrows(VelumApi.CancelledException::class.java) {
            VelumApi.requestOnce(
                method = "GET",
                url = "$baseUrl/batal-sebelum",
                body = null,
                bearer = null,
                headers = emptyMap(),
                cancelled = { true },
                deadlineMs = Long.MAX_VALUE
            )
        }

        assertFalse("permintaan yang sudah dibatalkan tidak boleh menyentuh jaringan", serverTersentuh.get())
    }

    @Test
    fun requestOnceMembatalkanHasilYangDatangSetelahNiatBerubah() {
        respond("/batal-sesudah", 200, "ok")
        val pemeriksaan = java.util.concurrent.atomic.AtomicInteger(0)
        // Pemeriksaan sebelum permintaan lolos; pemeriksaan sesudah respons membatalkan.
        val cancelled = { pemeriksaan.incrementAndGet() > 1 }

        assertThrows(VelumApi.CancelledException::class.java) {
            VelumApi.requestOnce(
                method = "GET",
                url = "$baseUrl/batal-sesudah",
                body = null,
                bearer = null,
                headers = emptyMap(),
                cancelled = cancelled,
                deadlineMs = Long.MAX_VALUE
            )
        }
    }

    @Test
    fun requestOnceMenolakPermintaanSetelahAnggaranHabis() {
        val serverTersentuh = java.util.concurrent.atomic.AtomicBoolean(false)
        respond("/anggaran-habis", 200, "ok") { _, _ -> serverTersentuh.set(true) }

        assertThrows(IOException::class.java) {
            VelumApi.requestOnce(
                method = "GET",
                url = "$baseUrl/anggaran-habis",
                body = null,
                bearer = null,
                headers = emptyMap(),
                cancelled = { false },
                deadlineMs = 0L
            )
        }

        assertFalse("anggaran habis harus gagal sebelum menyentuh jaringan", serverTersentuh.get())
    }

    @Test
    fun registrationPathEncodesIdAsOneSegment() {
        assertEquals("/reg/dev-1", VelumApi.registrationPath("dev-1"))
        assertEquals(
            "/reg/a%2Fb%3Fc%23d%20e%25%2B",
            VelumApi.registrationPath("a/b?c#d e%+")
        )
        assertEquals("/reg/id%C3%A9", VelumApi.registrationPath("idé"))
    }

    @Test
    fun fetchTraceFromParsesWarpTrace() {
        respond("/trace", 200, "warp=on\ncolo=SIN\nip=203.0.113.7\n")

        val trace = VelumApi.fetchTraceFrom("$baseUrl/trace", 5_000)

        assertEquals("on", trace.warp)
        assertEquals("SIN", trace.colo)
        assertTrue(VelumTrace.isWarpActive(trace))
    }

    @Test
    fun fetchTraceFromRejectsCaptivePortalHtml() {
        respond("/portal", 200, "<html><body>login</body></html>")

        assertThrows(IOException::class.java) {
            VelumApi.fetchTraceFrom("$baseUrl/portal", 5_000)
        }
    }
}
