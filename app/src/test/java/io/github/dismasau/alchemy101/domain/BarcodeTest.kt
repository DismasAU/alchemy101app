package io.github.dismasau.alchemy101.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BarcodeTest {
    @Test
    fun `EAN-13 is kept as read`() {
        assertEquals("9300650658615", Barcode.normalise("9300650658615"))
        assertEquals("4006381333931", Barcode.normalise(" 4006381333931 "))
    }

    @Test
    fun `UPC-A gains a leading zero so it matches its EAN-13 form`() {
        assertEquals("0036000291452", Barcode.normalise("036000291452"))
    }

    @Test
    fun `eight digit codes are taken as read`() {
        assertEquals("96385074", Barcode.normalise("96385074"))
    }

    @Test
    fun `a mistyped digit is rejected`() {
        assertNull(Barcode.normalise("9300650658616"))
        assertNull(Barcode.normalise("036000291453"))
    }

    @Test
    fun `other lengths and non-digits are rejected`() {
        assertNull(Barcode.normalise(""))
        assertNull(Barcode.normalise("12345"))
        assertNull(Barcode.normalise("93006506586150"))
        assertNull(Barcode.normalise("93006506A8615"))
    }

    @Test
    fun `check digit follows the GS1 rule`() {
        assertTrue(Barcode.hasValidCheckDigit("4006381333931"))
        assertTrue(Barcode.hasValidCheckDigit("96385074"))
        assertFalse(Barcode.hasValidCheckDigit("4006381333932"))
    }
}
