package ro.nucilandia.profi.bot.hmac

import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Reproduces the NuciSecurity HMAC token used by the Profi Bot Server.
 *
 * The server validates every signed request with `NuciSecurity.HMAC` version 4.1.4. The
 * canonical string, the static salt, the Cyrillic base64 substitutions, the case inversion, and
 * the URL escaping below mirror that implementation and the reference Python client
 * (`bot_server.py::generate_hmac`). A change in any of them invalidates every signed request.
 */
object HmacSigner {

    const val STATIC_SALT = "NuciSecurity.HMAC.StaticSalt.8fc5307e-c10b-40d0-b710-de79e7954358"
    const val FIELD_SEPARATOR = "|#FieldSeparator#|"
    const val EMPTY_VALUE = "|#EmptyValue#|"

    private const val SLASH_SUBSTITUTE = '\u041B'
    private const val PLUS_SUBSTITUTE = '\u043B'

    private const val HMAC_ALGORITHM = "HmacSHA512"
    private const val DIGEST_ALGORITHM = "MD5"
    private const val BASE64_PADDING_BLOCK = 3
    private const val UNSIGNED_BYTE_MASK = 0xFF

    /**
     * Builds the canonical signing string for the ordered field values.
     *
     * A `null` value becomes the empty-value token, while an empty string or an empty
     * collection remains empty, which mirrors both the server encoder and the reference client.
     *
     * @param fieldValues Field values in the exact order declared by the server contract.
     * @return The canonical string terminated by the trailing field separator.
     */
    fun buildStringForSigning(fieldValues: List<String?>): String {
        val builder = StringBuilder()

        for (fieldValue in fieldValues) {
            builder.append(fieldValue ?: EMPTY_VALUE)
            builder.append(FIELD_SEPARATOR)
        }

        return builder.toString()
    }

    /**
     * Generates the URL-escaped HMAC token for the ordered field values.
     *
     * @param fieldValues Field values in the exact order declared by the server contract.
     * @param sharedSecretKey Signing key, which is the API key or the account password.
     * @return The escaped HMAC token suitable for the `X-HMAC` header.
     */
    fun generateToken(fieldValues: List<String?>, sharedSecretKey: String): String {
        require(sharedSecretKey.isNotBlank()) { "The HMAC shared secret key must not be blank." }

        val stringForSigning = buildStringForSigning(fieldValues)
        val prefix = "|#Length:${stringForSigning.length};Checksum:${computeMd5(stringForSigning)}#|"
        val signedInput = prefix + stringForSigning.reversed()

        return escape(computeHmac(signedInput, sharedSecretKey))
    }

    /**
     * Escapes a signed value for transport in a header.
     *
     * @param value The raw token.
     * @return The percent-encoded token.
     */
    fun escape(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    /**
     * Joins collection elements the way the server encoder joins them.
     *
     * @param elements The collection elements in order.
     * @return The joined representation, which is empty for an empty collection.
     */
    fun joinCollection(elements: List<String?>): String =
        elements.joinToString(separator = FIELD_SEPARATOR) { element -> element ?: EMPTY_VALUE }

    private fun computeMd5(input: String): String {
        val digest = MessageDigest.getInstance(DIGEST_ALGORITHM)
            .digest(input.toByteArray(StandardCharsets.UTF_8))

        return digest.joinToString(separator = "") { byte ->
            "%02x".format(byte.toInt() and UNSIGNED_BYTE_MASK)
        }
    }

    private fun computeHmac(signedInput: String, sharedSecretKey: String): String {
        val mac = Mac.getInstance(HMAC_ALGORITHM)
        mac.init(SecretKeySpec(sharedSecretKey.toByteArray(StandardCharsets.UTF_8), HMAC_ALGORITHM))

        val saltedInput = "$STATIC_SALT.$signedInput"
        val hash = mac.doFinal(saltedInput.toByteArray(StandardCharsets.UTF_8))
        val paddedHash = padToBase64Block(hash)

        return Base64.getEncoder().encodeToString(paddedHash)
            .replace("/", SLASH_SUBSTITUTE.toString())
            .replace("+", PLUS_SUBSTITUTE.toString())
            .invertCase()
    }

    private fun padToBase64Block(hash: ByteArray): ByteArray {
        val paddingLength = (BASE64_PADDING_BLOCK - (hash.size % BASE64_PADDING_BLOCK)) % BASE64_PADDING_BLOCK

        if (paddingLength == 0) {
            return hash
        }

        return hash.copyOf(hash.size + paddingLength)
    }

    private fun String.invertCase(): String = map { character ->
        when {
            character.isUpperCase() -> character.lowercaseChar()
            character.isLowerCase() -> character.uppercaseChar()
            else -> character
        }
    }.joinToString(separator = "")
}
