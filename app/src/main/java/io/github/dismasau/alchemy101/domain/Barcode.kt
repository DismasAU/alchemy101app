package io.github.dismasau.alchemy101.domain

/** Retail barcodes: EAN-13, EAN-8, UPC-A and UPC-E. */
object Barcode {
    /**
     * The form a barcode is stored and looked up in, or null when [raw] is not a usable
     * retail barcode. UPC-A gains a leading zero, so it matches the same product read as
     * EAN-13.
     */
    fun normalise(raw: String): String? {
        val digits = raw.trim()
        if (digits.isEmpty() || digits.any { it !in '0'..'9' }) return null
        return when (digits.length) {
            // EAN-8 and UPC-E are both eight digits and use different check digits, so
            // eight-digit codes are taken as read.
            8 -> digits
            12 -> "0$digits".takeIf { hasValidCheckDigit(it) }
            13 -> digits.takeIf { hasValidCheckDigit(it) }
            else -> null
        }
    }

    /** The GS1 check: weights of 3 and 1 alternate leftwards from the digit before the last. */
    fun hasValidCheckDigit(code: String): Boolean {
        if (code.length < 2 || code.any { it !in '0'..'9' }) return false
        val sum = code.dropLast(1).reversed().mapIndexed { index, digit ->
            (digit - '0') * if (index % 2 == 0) 3 else 1
        }.sum()
        return (10 - sum % 10) % 10 == code.last() - '0'
    }
}
