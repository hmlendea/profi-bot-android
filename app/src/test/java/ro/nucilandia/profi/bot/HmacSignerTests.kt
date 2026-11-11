package ro.nucilandia.profi.bot.hmac

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies the HMAC token generation against vectors produced by the reference Python client
 * (`bot_server.py::generate_hmac`) and by the NuciSecurity.HMAC encoder.
 */
class HmacSignerTests {

    @Test
    fun `an account balance payload produces the reference token`() {
        val token = HmacSigner.generateToken(
            listOf("1234567", "13.92"),
            "P@ssword123"
        )

        assertEquals(
            "yWV5XMD%D0%BB%D0%9Bf5VBgLAjyIKLGOp3peytulIFpjq7QLto%D0%9BfYBIQ5Rl%D0%9BLplxRCcItnPjpFkm6t4zQQ%D0%9BpMF49tx6GjRaaa",
            token
        )
    }

    @Test
    fun `a lifetime balance payload produces the reference token`() {
        val token = HmacSigner.generateToken(
            listOf("1234567", "56.75"),
            "P@ssword123"
        )

        assertEquals(
            "rRq1eQ8ZN%D0%9BptvSoCUw18%D0%BB3LZ9q%D0%BBP0y9k7ef9p6JX535mzS3dHTD89j3MxaeuO3RvU7TPn8q%D0%9BUn4c%D0%9BbiO7%D0%9BsRzaaa",
            token
        )
    }

    @Test
    fun `a check-in eligibility payload produces the reference token`() {
        val token = HmacSigner.generateToken(
            listOf("1234567", "2206827229657", "0.0.0.0"),
            "OradeaIunie2026!"
        )

        assertEquals(
            "xttsesHWYc4gu9v9j%D0%9BVbb1%D0%9BSO1vJA%D0%BBaFE27IZB5eTK2nn5hIzUH11%D0%BBq3IFcUANV5%D0%BBwsr9eRxmA8qTS3WhcFNoaaa",
            token
        )
    }

    @Test
    fun `a check-in record payload produces the reference token`() {
        val token = HmacSigner.generateToken(
            listOf(
                "1234567",
                "9909783390302",
                "2026-11-11 18:58 +0200",
                "200",
                "None / Paying with the app? / Let the cashier know",
                "90.95.49.82"
            ),
            "fLT7qm4psUs!^NcL7^3Z4xph^u*2tc6\$mTVEUctT\$^w5WG9*rF4U"
        )

        assertEquals(
            "5HSFR9cIPk2RIs9pX2MGjuGZ8OKawNaS8dOTtX8sISb397VPJMuXtKUFMkXG9AHOHxsbNroIQo%D0%9BYcTh0KAcOoqaa",
            token
        )
    }

    @Test
    fun `an account detail payload produces the reference token`() {
        val token = HmacSigner.generateToken(
            listOf("hori", "968d821a-c239-487f-bb5b-e63e47cafff6", "10683819"),
            "968d821a-c239-487f-bb5b-e63e47cafff6"
        )

        assertEquals(
            "raWiIAEpBabG%D0%BBlYhS1rN3IKI6drD7vgMToNAm97PE7L2cBTSY2eXlxt%D0%BBZNJnCZkWaFWmjOXWtIXAVs9xB5acDqaa",
            token
        )
    }

    @Test
    fun `a random QR payload produces the reference token`() {
        val token = HmacSigner.generateToken(
            listOf("10683819"),
            "968d821a-c239-487f-bb5b-e63e47cafff6"
        )

        assertEquals(
            "4MN%D0%9BHEXlVSKMvMMzE1TfIY9BY0kvA4UW%D0%BB4tmHS%D0%BBbV26Wil6xsho533GYS7pE7f%D0%9B2%D0%9BxMCHdihv77x6tjNK%D0%9B9vyaaa",
            token
        )
    }

    @Test
    fun `a prize report payload produces the reference token`() {
        val token = HmacSigner.generateToken(
            listOf("1234567", "a|#FieldSeparator#|b"),
            "6a3q2y978G7ELa68498538Ep"
        )

        assertEquals(
            "ehTh%D0%BBehEQ2kXNgMCdduORS1mR5OJ5fOP%D0%BBKOrnEqu3atrrRkeh4P3h5sz8wsE6H%D0%9BGx%D0%9BHoH%D0%BB66a8I35Z1o80L%D0%9BJaaa",
            token
        )
    }

    @Test
    fun `a mixed empty and null payload produces the reference token`() {
        val token = HmacSigner.generateToken(
            listOf("1234567", "", null),
            "OradeaIunie2026!"
        )

        assertEquals(
            "9sKIKLAdWfF%D0%9BYn1cgm7zzBcSBTYdHF6Wi3f%D0%BB28D6HUqpj7MRZzacplQf2gzqVyj4I4hxJnjiyt6nnXj913dOxaaa",
            token
        )
    }

    @Test
    fun `a null field produces the empty-value token`() {
        val nullToken = HmacSigner.generateToken(listOf("1234567", null), "P@ssword123")
        val explicitToken = HmacSigner.generateToken(
            listOf("1234567", HmacSigner.EMPTY_VALUE),
            "P@ssword123"
        )

        assertEquals(explicitToken, nullToken)
    }

    @Test
    fun `an empty field is signed as empty rather than as a missing value`() {
        val nullToken = HmacSigner.generateToken(listOf("1234567", null), "P@ssword123")
        val emptyToken = HmacSigner.generateToken(listOf("1234567", ""), "P@ssword123")

        assertFalse(emptyToken == nullToken)
    }

    @Test
    fun `collection elements are joined with the field separator`() {
        assertEquals("a${HmacSigner.FIELD_SEPARATOR}b", HmacSigner.joinCollection(listOf("a", "b")))
        assertEquals("", HmacSigner.joinCollection(emptyList()))
        assertEquals(HmacSigner.EMPTY_VALUE, HmacSigner.joinCollection(listOf(null)))
    }

    @Test
    fun `the canonical string ends with a trailing field separator`() {
        val canonical = HmacSigner.buildStringForSigning(listOf("a", "b"))

        assertEquals("a${HmacSigner.FIELD_SEPARATOR}b${HmacSigner.FIELD_SEPARATOR}", canonical)
    }

    @Test
    fun `the token uses only percent-encoded header-safe characters`() {
        val token = HmacSigner.generateToken(listOf("1234567"), "P@ssword123")

        assertTrue(token.all { character -> character.isLetterOrDigit() || character == '%' })
        assertFalse(token.any { character -> character in "/+=" })
        assertFalse(token.contains(HmacSigner.STATIC_SALT))
    }
}
