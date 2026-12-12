package com.rollinkxx.velum

import java.net.URL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateUrlPolicyTest {
    private val current = URL("https://github.com/rollinkxx/velum/releases/download/v0.1.20/")

    @Test
    fun allowsOnlyHttpsGitHubHosts() {
        assertEquals("github.com", UpdateUrlPolicy.parseAllowed("https://github.com/a")?.host)
        assertEquals("api.github.com", UpdateUrlPolicy.parseAllowed("https://api.github.com/a")?.host)
        assertEquals(
            "objects.githubusercontent.com",
            UpdateUrlPolicy.parseAllowed("https://objects.githubusercontent.com/a")?.host
        )
        assertEquals("github.com", UpdateUrlPolicy.parseAllowed("https://github.com:443/a")?.host)
    }

    @Test
    fun rejectsNonHttpsAndLookalikeHosts() {
        assertNull(UpdateUrlPolicy.parseAllowed("http://github.com/a"))
        assertNull(UpdateUrlPolicy.parseAllowed("ftp://github.com/a"))
        assertNull(UpdateUrlPolicy.parseAllowed("https://evil.example/a"))
        assertNull(UpdateUrlPolicy.parseAllowed("https://github.com.evil.example/a"))
        assertNull(UpdateUrlPolicy.parseAllowed("https://github.com@evil.example/a"))
        assertNull(UpdateUrlPolicy.parseAllowed("https://github.com:444/a"))
        assertNull(UpdateUrlPolicy.parseAllowed(""))
    }

    @Test
    fun resolvesRelativeAndAllowedRedirects() {
        val relative = UpdateUrlPolicy.resolveRedirect(current, "/rollinkxx/velum/releases/download/v0.1.20/x.apk", 0)
        assertEquals("github.com", relative?.host)
        assertEquals("https", relative?.protocol)

        val objects = UpdateUrlPolicy.resolveRedirect(
            current,
            "https://objects.githubusercontent.com/github-production-release-asset/x",
            0
        )
        assertEquals("objects.githubusercontent.com", objects?.host)
    }

    @Test
    fun rejectsDowngradeAndForeignRedirects() {
        assertNull(UpdateUrlPolicy.resolveRedirect(current, "http://github.com/a", 0))
        assertNull(UpdateUrlPolicy.resolveRedirect(current, "https://evil.example/a", 0))
        assertNull(UpdateUrlPolicy.resolveRedirect(current, "https://github.com:444/a", 0))
        assertNull(UpdateUrlPolicy.resolveRedirect(current, null, 0))
    }

    @Test
    fun allowsFiveRedirectsThenStops() {
        assertNotNull(UpdateUrlPolicy.resolveRedirect(current, "https://github.com/a", 4))
        assertNull(UpdateUrlPolicy.resolveRedirect(current, "https://github.com/a", 5))
        assertEquals(5, UpdateUrlPolicy.MAX_REDIRECTS)
    }

    @Test
    fun recognizesOnlyExplicitRedirectStatuses() {
        assertTrue(UpdateUrlPolicy.isRedirect(301))
        assertTrue(UpdateUrlPolicy.isRedirect(302))
        assertTrue(UpdateUrlPolicy.isRedirect(303))
        assertTrue(UpdateUrlPolicy.isRedirect(307))
        assertTrue(UpdateUrlPolicy.isRedirect(308))
        assertFalse(UpdateUrlPolicy.isRedirect(300))
        assertFalse(UpdateUrlPolicy.isRedirect(304))
    }
}
