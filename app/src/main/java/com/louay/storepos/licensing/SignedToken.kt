package com.louay.storepos.licensing

import java.security.MessageDigest

/**
 * Developer-signed activation tokens — the ONLY activation credential
 * the app accepts (owner order 2026-11-02 removed the legacy
 * shared-secret HMAC codes outright). A token carries a
 * small text payload signed with the developer's Ed25519 PRIVATE key,
 * which exists only inside the owner's private generator; this app
 * embeds ONLY the 32-byte public key below, so a valid token can be
 * verified offline but never forged from anything the APK contains.
 *
 * Wire format (single line, paste-friendly):
 *   SP1.<base32 payload>.<base32 signature>
 * Payload (UTF-8, the exact signed bytes):
 *   SP1|<shop name>|<phone>|<issue month YYYY-MM>|<days>
 * with the name/phone already normalized by the generator with the same
 * canonicalization as [LicenseCore.normalizeShopName] /
 * [LicenseCore.normalizePhone]; parsing anchors on the RIGHT (days,
 * month, phone are the last three fields) so a shop name containing '|'
 * still parses. Days are part of the signed payload: 30 = monthly,
 * 365 = the single annual code. Base32 is RFC 4648 without padding;
 * decoding tolerates pasted whitespace, dashes, lower case, and the
 * 0→O / 1→I visual confusions (those digits never occur in a genuine
 * token, so mapping them can only repair a paste, never corrupt one).
 */
object SignedToken {

    /** Days granted by a monthly token. */
    const val DAYS_MONTHLY: Int = 30

    /** Days granted by the single annual token. */
    const val DAYS_ANNUAL: Int = 365

    private const val VERSION = "SP1"
    private const val REDEMPTION_ID_PREFIX = "T:"

    /**
     * The developer's Ed25519 PUBLIC key (32 bytes). Verification-only
     * material: safe to ship in the APK by design (that is the whole
     * point of the asymmetric scheme). SHA-256 fingerprint of these
     * bytes is recorded in the signed-token design document.
     */
    val PUBLIC_KEY: ByteArray = byteArrayOf(
        94, -115, -119, 119, 74, -123, -95, 33,
        9, 99, 47, -121, -110, -77, 3, -117,
        7, 1, -107, -19, -59, 6, 8, -72,
        -10, -96, 125, 1, 61, -74, -88, -37
    )

    /** A structurally valid token: signature still needs [verify]. */
    class Parsed(
        val name: String,
        val phone: String,
        val issueMonth: String,
        val days: Int,
        val payloadBytes: ByteArray,
        val signature: ByteArray
    ) {
        /**
         * Stable single-use identity stored in the redeemed set:
         * "T:" + the first 16 hex chars of the signature's SHA-256.
         * A token's signature is unique to its payload, so this id is
         * unique per issued token; it leaks nothing about the payload.
         */
        val redemptionId: String by lazy {
            val digest = MessageDigest.getInstance("SHA-256").digest(signature)
            REDEMPTION_ID_PREFIX + digest.joinToString("") { "%02x".format(it) }.substring(0, 16)
        }
    }

    /**
     * Parses [raw] as a signed token, or returns null when no token is
     * present in it (the caller then treats the input as a plain failed
     * attempt). The token is EXTRACTED from the input — a whole pasted
     * WhatsApp message, line breaks and all, parses fine — because
     * buyers paste, they do not transcribe. A token-shaped but broken
     * extraction still fails later (bad Base32 or bad fields → null
     * here; bad signature → [verify] false), so the attempt ends as a
     * plain wrong code with the usual throttle either way.
     */
    fun parse(raw: String): Parsed? {
        val cleaned = raw.uppercase().filter { !it.isWhitespace() && it != '-' }
        val tokenText = TOKEN_REGEX.find(cleaned)?.value ?: return null
        val parts = tokenText.split('.')
        if (parts.size != 3 || parts[0] != VERSION) return null
        val payloadBytes = base32Decode(parts[1]) ?: return null
        val signature = base32Decode(parts[2]) ?: return null
        if (signature.size != 64) return null
        val payload = runCatching { String(payloadBytes, Charsets.UTF_8) }.getOrNull() ?: return null
        val fields = payload.split('|')
        if (fields.size < 5 || fields[0] != VERSION) return null
        val days = fields.last().toIntOrNull() ?: return null
        if (days != DAYS_MONTHLY && days != DAYS_ANNUAL) return null
        val month = fields[fields.size - 2]
        if (!MONTH_REGEX.matches(month)) return null
        val phone = fields[fields.size - 3]
        if (phone.isEmpty() || phone.any { !it.isDigit() }) return null
        val name = fields.subList(1, fields.size - 3).joinToString("|")
        if (name.isEmpty()) return null
        return Parsed(name, phone, month, days, payloadBytes, signature)
    }

    /** True iff the token's signature is genuine under [PUBLIC_KEY]. */
    fun verify(parsed: Parsed): Boolean =
        Ed25519.verify(PUBLIC_KEY, parsed.payloadBytes, parsed.signature)

    private val MONTH_REGEX = Regex("""\d{4}-(0[1-9]|1[0-2])""")

    /**
     * Locates a token inside arbitrary pasted text. The segments accept
     * the full alphanumeric range (not just the Base32 alphabet) so the
     * visual confusions 0/1 survive extraction and are repaired by the
     * decoder's mapping instead of breaking the match.
     */
    private val TOKEN_REGEX = Regex("""SP1\.[A-Z0-9]+\.[A-Z0-9]+""")

    private const val BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    /**
     * RFC 4648 Base32 decoding (no padding). Tolerates the visual
     * confusions 0→O and 1→I before lookup; any other character outside
     * the alphabet fails the decode.
     */
    private fun base32Decode(text: String): ByteArray? {
        val out = ArrayList<Byte>(text.length * 5 / 8)
        var buffer = 0
        var bitsLeft = 0
        for (c in text) {
            val mapped = when (c) {
                '0' -> 'O'
                '1' -> 'I'
                else -> c
            }
            val value = BASE32_ALPHABET.indexOf(mapped)
            if (value < 0) return null
            buffer = (buffer shl 5) or value
            bitsLeft += 5
            if (bitsLeft >= 8) {
                bitsLeft -= 8
                out.add(((buffer shr bitsLeft) and 0xFF).toByte())
            }
        }
        return ByteArray(out.size) { out[it] }
    }
}
