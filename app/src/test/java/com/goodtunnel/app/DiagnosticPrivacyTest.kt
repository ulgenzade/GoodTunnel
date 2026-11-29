package com.goodtunnel.app

import com.goodtunnel.app.diagnostics.DiagnosticCategory
import com.goodtunnel.app.diagnostics.DiagnosticLevel
import com.goodtunnel.app.vpn.VpnStateHolder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DiagnosticPrivacyTest {

    @Before
    fun setUp() {
        VpnStateHolder.clearEvents()
    }

    @After
    fun tearDown() {
        VpnStateHolder.clearEvents()
    }

    @Test
    fun logEvent_redactsFullHttpsUrlInMessageAndMetadata() {
        val secretMessageUrl = "https://example.com/private/endpoint?token=supersecret&uid=42#section"
        val secretMetadataUrl = "https://auth.internal.org/oauth/callback?code=xyz987"

        VpnStateHolder.logEvent(
            level = DiagnosticLevel.INFO,
            category = DiagnosticCategory.SMART_SELECTOR,
            code = "PROBE_TEST",
            message = "Hedef test edildi: $secretMessageUrl",
            metadata = mapOf("target" to secretMetadataUrl)
        )

        val events = VpnStateHolder.events.value
        assertEquals(1, events.size)

        val recorded = events.first()
        assertFalse(recorded.message.contains("https://"))
        assertFalse(recorded.message.contains("/private/endpoint"))
        assertFalse(recorded.message.contains("token=supersecret"))
        assertTrue(recorded.message.contains("host:example.com"))

        val recordedMeta = recorded.metadata["target"].orEmpty()
        assertFalse(recordedMeta.contains("https://"))
        assertFalse(recordedMeta.contains("/oauth/callback"))
        assertFalse(recordedMeta.contains("code=xyz987"))
        assertTrue(recordedMeta.contains("host:auth.internal.org"))
    }
}
