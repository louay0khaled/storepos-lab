package com.louay.storepos.licensing

import java.text.Normalizer

/**
 * Identity canonicalization for the licensing path. A signed token
 * ([SignedToken]) seals the shop name and phone in exactly these
 * canonical forms, and the owner's private generator applies the same
 * ones, so LicenseManager's binding checks compare like with like.
 * [normalizePhone] is also the phone-matching canonicalization used by
 * purchase supplier snapshots.
 *
 * This file once held the legacy shared-secret HMAC code core; the
 * owner ordered that format removed outright (2026-11-02) — signed
 * tokens are the only activation credential the app accepts.
 */
object LicenseCore {

    /** Canonical shop-name form: Unicode NFC, whitespace runs collapsed, trimmed. */
    fun normalizeShopName(raw: String): String =
        Normalizer.normalize(raw, Normalizer.Form.NFC)
            .replace(Regex("\\s+"), " ")
            .trim()

    /**
     * Canonical phone form: digits only, international Syrian prefixes
     * (+963 / 00963) folded back to the local 0… form the owner typed.
     */
    fun normalizePhone(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        return when {
            digits.startsWith("00963") -> "0" + digits.drop(5)
            digits.startsWith("963") && digits.length == 12 -> "0" + digits.drop(3)
            else -> digits
        }
    }
}
