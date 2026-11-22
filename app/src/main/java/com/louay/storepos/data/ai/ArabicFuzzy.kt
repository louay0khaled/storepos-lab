package com.louay.storepos.data.ai

/**
 * Arabic-aware fuzzy name matching for the assistant's search tools
 * (1.4-dev.4 — owner: the assistant «became a bit stupid» from
 * strictness). The device test that motivated this: the owner asked to
 * sell «جبنة المثلثات» while the product is stored as «جبنة مثلثات
 * 24 قطعة» — a literal `contains` search found NOTHING and the model
 * declared the product nonexistent. Matching intelligence belongs in
 * the SEARCH layer: execution and money stay strict (ids + app-side
 * prices, confirmation cards), but FINDING a name must tolerate how
 * people actually say it.
 *
 * Normalization (applied identically to the query and to every stored
 * name before comparison):
 *  - trim + collapse whitespace; strip tatweel (ـ) and Arabic
 *    diacritics (ً ُ ِ ّ ْ ٰ);
 *  - unify letter variants: إ/أ/آ/ٱ → ا, ى → ي, ة → ه, ؤ → و, ئ → ي;
 *    Latin letters are lowercased;
 *  - drop a leading «ال» from each token when a real remainder (≥2
 *    chars) survives — «المثلثات» and «مثلثات» become the same token.
 *
 * Match qualities, best first (the search tools rank by these):
 *  - [Match.EXACT] — the normalized full strings are equal;
 *  - [Match.PREFIX] — the normalized name starts with the query;
 *  - [Match.ALL_TOKENS] — every query token is a substring of some
 *    name token (order-free);
 *  - [Match.ANY_TOKEN] — at least one query token (≥2 chars) hits some
 *    name token: the broad fallback, used ONLY when no stricter match
 *    exists and flagged approximate to the model.
 *
 * Pure, deterministic, allocation-light Kotlin — no model reliance.
 */
object ArabicFuzzy {

    enum class Match { EXACT, PREFIX, ALL_TOKENS, ANY_TOKEN }

    private const val DEFINITE_ARTICLE = "ال"

    /** One token, normalized (see the class doc), «ال» prefix dropped. */
    fun normalizeToken(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            when (ch) {
                'ـ' -> Unit // tatweel
                in 'ً'..'ٓ', 'ٰ' -> Unit // harakat + superscript alef
                'إ', 'أ', 'آ', 'ٱ' -> sb.append('ا')
                'ى', 'ئ' -> sb.append('ي')
                'ة' -> sb.append('ه')
                'ؤ' -> sb.append('و')
                else -> sb.append(ch.lowercaseChar())
            }
        }
        var token = sb.toString()
        if (token.length > DEFINITE_ARTICLE.length + 1 &&
            token.startsWith(DEFINITE_ARTICLE)
        ) {
            token = token.substring(DEFINITE_ARTICLE.length)
        }
        return token
    }

    /** Normalized tokens of a full name/query, empties removed. */
    fun tokensOf(text: String): List<String> =
        text.split(Regex("\\s+")).map { normalizeToken(it) }.filter { it.isNotEmpty() }

    /** The normalized full string (tokens joined by single spaces). */
    fun normalize(text: String): String = tokensOf(text).joinToString(" ")

    /**
     * The best match quality of [query] against [name], or null when
     * even the broad fallback misses. A blank query matches nothing
     * here (callers define their own blank behavior).
     */
    fun matchQuality(query: String, name: String): Match? {
        val q = normalize(query)
        if (q.isEmpty()) return null
        val n = normalize(name)
        if (n.isEmpty()) return null
        if (q == n) return Match.EXACT
        if (n.startsWith(q)) return Match.PREFIX
        val qTokens = tokensOf(query)
        val nTokens = tokensOf(name)
        if (qTokens.isEmpty() || nTokens.isEmpty()) return null
        if (qTokens.all { qt -> nTokens.any { nt -> nt.contains(qt) } }) {
            return Match.ALL_TOKENS
        }
        if (qTokens.any { qt -> qt.length >= 2 && nTokens.any { nt -> nt.contains(qt) } }) {
            return Match.ANY_TOKEN
        }
        return null
    }

    /** One ranked hit: the item, its quality, and its sort keys. */
    data class Hit<T>(val item: T, val match: Match, val nameLength: Int)

    /**
     * Ranks [items] against [query] by name: strict qualities
     * (EXACT/PREFIX/ALL_TOKENS) first; the ANY_TOKEN broad fallback is
     * included ONLY when no strict hit exists (the caller flags it
     * approximate). Within a quality: shorter normalized names first
     * (closer to what was asked), then stable input order. At most
     * [limit] hits.
     */
    fun <T> rank(
        query: String,
        items: List<T>,
        limit: Int = 8,
        nameOf: (T) -> String
    ): List<Hit<T>> {
        val hits = ArrayList<Hit<T>>()
        for (item in items) {
            val name = nameOf(item)
            val quality = matchQuality(query, name) ?: continue
            hits += Hit(item, quality, normalize(name).length)
        }
        val strict = hits.filter { it.match != Match.ANY_TOKEN }
        val pool = if (strict.isNotEmpty()) strict else hits
        return pool
            .sortedWith(compareBy({ it.match.ordinal }, { it.nameLength }))
            .take(limit)
    }
}
