package io.github.beacon.app

import io.github.beacon.app.feature.messages.prettyJson
import io.github.beacon.app.feature.messages.verificationCode
import org.junit.Assert.*
import org.junit.Test

class ArticlePresentationTest {
    @Test fun formattingPreservesEscapesNumbersAndDuplicateKeys() {
        val raw = """{"x":"a, b\\c\"d","x":1.2300e-19,"items":[{},[]]}"""
        val formatted = prettyJson(raw)
        assertTrue(formatted.contains("""  "x": "a, b\\c\"d","""))
        assertTrue(formatted.contains("""  "x": 1.2300e-19,"""))
        assertTrue(formatted.contains("    {},\n    []"))
        assertEquals(formatted, prettyJson(formatted))
    }

    @Test fun extremeNestingFallsBackToSource() {
        val body = "[".repeat(1000) + "]".repeat(1000)
        assertEquals(body, prettyJson(body))
    }

    @Test fun codeDetectionRejectsAmbiguityAndKeepsLeadingZeros() {
        assertEquals("001234", verificationCode("验证码", "001234"))
        assertNull(verificationCode("验证码 123456", "OTP 654321"))
        assertNull(verificationCode("订单", "123456"))
    }
}
