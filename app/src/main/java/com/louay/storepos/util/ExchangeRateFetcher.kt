package com.louay.storepos.util

import android.content.Context
import android.os.SystemClock
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * One USD/SYP quote as published by «الليرة اليوم» (v1.2, Phase-0 prototype).
 *
 * The site now leads with the NEW lira («141.00 ل.س جديدة») and prints the
 * OLD lira value right beside it («14,100 قديمة»). The app still runs on
 * the OLD scale, so both pairs are captured and kept side by side — the
 * caller decides which scale to display; nothing is silently rescaled.
 */
data class RateQuote(
    /** Buy («شراء») in OLD lira — what the app's price scale uses. */
    val buyOld: Double,
    /** Sell («بيع/مبيع») in OLD lira. */
    val sellOld: Double,
    /** Buy in NEW lira, exactly as the page prints it. */
    val buyNew: Double,
    /** Sell in NEW lira, exactly as the page prints it. */
    val sellNew: Double,
    /** When this quote was read from the page (epoch millis). */
    val fetchedAt: Long,
    /** Page the quote came from (always [ExchangeRateFetcher.SOURCE_URL] today). */
    val sourceUrl: String
)

/**
 * Hidden-WebView exchange-rate fetcher (v1.2, Phase-0 prototype — the
 * owner's exact specification: «ليس عبر API بل عبر WebView مخفي في
 * الخلفية»).
 *
 * A [WebView] that is NEVER attached to any view hierarchy (created,
 * loaded and destroyed off-screen) opens the «الليرة اليوم» dollar page
 * exactly like a real browser — JavaScript on, DOM storage on, a real
 * Chrome-for-Android user agent, cookies kept by the platform WebView —
 * which is what carries it past the site's Cloudflare / JavaScript
 * challenges. Once the page finishes loading, a small extraction script
 * is injected via `evaluateJavascript` every [RETRY_INTERVAL_MS]; the
 * first successful parse wins. The whole attempt is capped at
 * [TOTAL_TIMEOUT_MS].
 *
 * Failure contract: NEVER silent. Every failure path returns
 * [Result.failure] carrying a human-readable Arabic reason (timeout,
 * suspected Cloudflare challenge, page load error, parse failure) so
 * Settings can show exactly what went wrong — the same
 * failures-must-be-visible rule the owner set for the rest of the app.
 *
 * Threading contract: WebView lives on the main thread only, so [fetch]
 * runs entirely on [Dispatchers.Main]; the retry loop polls the CURRENT
 * page in the same WebView, which also covers the challenge flow — if
 * Cloudflare serves an interstitial first, the poll keeps reading the
 * DOM until the real page replaces it (or the timeout lands). The
 * WebView is always destroyed before this function returns.
 */
class ExchangeRateFetcher {

    companion object {
        const val SOURCE_URL = "https://sp-today.com/currency/us-dollar"

        /** A current Chrome-for-Android UA — the page must see a real browser. */
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/120.0.6099.230 Mobile Safari/537.36"

        /** Poll cadence after onPageFinished, and the total attempt budget. */
        private const val RETRY_INTERVAL_MS = 2_000L
        private const val TOTAL_TIMEOUT_MS = 40_000L

        /**
         * Extraction script. Reads `document.body.innerText` and matches
         * the verified live text shape:
         * «شراء, 141.00 ل.س جديدة, 14,100 قديمة, بيع, 141.50 ل.س جديدة, 14,150 قديمة»
         * — per side it captures the NEW value (before «ل.س جديدة») and
         * the OLD value (before «قديمة»); «بيع» and «مبيع» both count as
         * the sell label. Returns a JSON string
         * {buyNew,buyOld,sellNew,sellOld} (numbers as comma-stripped
         * strings), a JSON string {challenge:true} when the page looks
         * like a Cloudflare interstitial, or "" when nothing matched.
         *
         * Fallback: when the whole-body regex misses, the same patterns
         * are retried against every element's text (tables/cards render
         * the numbers in separate nodes on some layouts), and finally a
         * loose proximity scan around each label.
         */
        private const val EXTRACTION_JS = """
(function() {
  function clean(s) { return (s || '').replace(/,/g, '').trim(); }
  function sidePatterns(labelSrc) {
    return new RegExp(labelSrc + '[\\s,،:]*([0-9][0-9,]*\\.?[0-9]*)\\s*ل\\.س\\s*جديدة[\\s,،]*([0-9][0-9,]*\\.?[0-9]*)\\s*قديمة');
  }
  function extractFrom(text) {
    if (!text) return null;
    var buy = text.match(sidePatterns('شراء'));
    var sell = text.match(sidePatterns('(?:مبيع|بيع)'));
    if (buy && sell) {
      return {
        buyNew: clean(buy[1]), buyOld: clean(buy[2]),
        sellNew: clean(sell[1]), sellOld: clean(sell[2])
      };
    }
    return null;
  }
  function looseExtract(text) {
    // Last resort: near each label, the first «ل.س جديدة» number is the
    // NEW value and the first «قديمة» number after it is the OLD one.
    function near(labelSrc) {
      var m = text.match(new RegExp(labelSrc + '([\\s\\S]{0,160})'));
      if (!m) return null;
      var seg = m[1];
      var n = seg.match(/([0-9][0-9,]*\.?[0-9]*)\s*ل\.س\s*جديدة/);
      var o = seg.match(/([0-9][0-9,]*\.?[0-9]*)\s*قديمة/);
      if (n && o) return { nw: clean(n[1]), old: clean(o[1]) };
      return null;
    }
    var b = near('شراء');
    var s = near('(?:مبيع|بيع)');
    if (b && s) {
      return { buyNew: b.nw, buyOld: b.old, sellNew: s.nw, sellOld: s.old };
    }
    return null;
  }
  try {
    var bodyText = document.body ? (document.body.innerText || '') : '';
    var title = document.title || '';
    if (/just a moment|checking your browser|cloudflare|verify you are human/i.test(title + ' ' + bodyText.slice(0, 400))) {
      // Still answer with numbers if the interstitial already carries
      // them; otherwise flag the challenge for the caller.
      var fromChallenge = extractFrom(bodyText);
      if (fromChallenge) return JSON.stringify(fromChallenge);
      return JSON.stringify({ challenge: true });
    }
    var direct = extractFrom(bodyText);
    if (direct) return JSON.stringify(direct);
    var nodes = document.querySelectorAll('table, tr, td, th, div, span, p, li, section');
    for (var i = 0; i < nodes.length; i++) {
      var t = nodes[i].innerText || '';
      if (t.length > 0 && t.length < 600 && t.indexOf('قديمة') >= 0) {
        var hit = extractFrom(t);
        if (hit) return JSON.stringify(hit);
      }
    }
    var loose = looseExtract(bodyText);
    if (loose) return JSON.stringify(loose);
    return '';
  } catch (e) {
    return '';
  }
})()
"""
    }

    /**
     * Fetches the current USD quote. Suspends on the main thread (WebView
     * requirement) for up to ~40s; returns success with the parsed
     * [RateQuote] or failure with an Arabic, user-presentable reason.
     */
    suspend fun fetch(context: Context): Result<RateQuote> = withContext(Dispatchers.Main) {
        val scope = this
        val deferred = CompletableDeferred<RateQuote>()
        // ONE deadline for the whole attempt: the retry loop below is a
        // child of this withContext scope, and withContext waits for its
        // children — an unbounded loop would hang the fetch forever.
        val fetchStartedAt = SystemClock.elapsedRealtime()

        // Both flags are main-thread confined: every WebView callback and
        // the retry loop (a child of this Main-dispatcher scope) run there.
        var pageFinished = false
        var challengeSuspected = false
        val webView = WebView(context.applicationContext)
        try {
            webView.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                userAgentString = USER_AGENT
            }
            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    if (pageFinished) return
                    pageFinished = true
                    // Poll THIS WebView's DOM: if a Cloudflare interstitial
                    // was served first, the same WebView navigates on to
                    // the real page and a later poll reads the real DOM.
                    scope.launch {
                        while (!deferred.isCompleted &&
                            SystemClock.elapsedRealtime() - fetchStartedAt < TOTAL_TIMEOUT_MS
                        ) {
                            delay(RETRY_INTERVAL_MS)
                            if (deferred.isCompleted) break
                            // Bounded per attempt: on a page whose JS
                            // context died (load error), the
                            // evaluateJavascript callback may never fire —
                            // the timeout cancels the wait so the loop can
                            // notice completion/deadline and exit.
                            val raw = runCatching {
                                withTimeoutOrNull(3_000L) { evaluateOnce(webView) }
                            }.getOrNull() ?: continue
                            val inner = unwrapJsString(raw) ?: continue
                            val json = runCatching { JSONObject(inner) }.getOrNull()
                                ?: continue
                            if (json.optBoolean("challenge", false)) {
                                challengeSuspected = true
                                continue
                            }
                            val quote = parseQuote(json)
                            if (quote != null) {
                                deferred.complete(quote)
                            }
                        }
                    }
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    // Sub-resource errors (images, trackers) are noise; a
                    // MAIN-frame error means the page itself never arrived
                    // — fail fast with the platform's own description.
                    if (request?.isForMainFrame == true && !deferred.isCompleted) {
                        val description = error?.description?.toString()?.takeIf { it.isNotBlank() }
                            ?: "خطأ شبكة غير معروف"
                        deferred.completeExceptionally(
                            IllegalStateException("تعذّر تحميل صفحة الليرة اليوم: $description")
                        )
                    }
                }
            }
            webView.loadUrl(SOURCE_URL)

            val quote = withTimeoutOrNull(TOTAL_TIMEOUT_MS) { deferred.await() }
            if (quote != null) {
                Result.success(quote)
            } else {
                Result.failure(
                    IllegalStateException(
                        when {
                            challengeSuspected ->
                                "انتهت المهلة ويبدو أن الموقع يعرض صفحة تحقق (Cloudflare) لم تُجتز — أعد المحاولة بعد قليل"
                            pageFinished ->
                                "تم تحميل الصفحة لكن تعذّر قراءة سعري الشراء والمبيع منها — ربما تغيّرت بنية صفحة الليرة اليوم"
                            else ->
                                "انتهت مهلة الجلب (40 ثانية) دون اكتمال تحميل صفحة الليرة اليوم — تحقق من اتصال الإنترنت"
                        }
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException(e.message?.takeIf { it.isNotBlank() } ?: "فشل جلب سعر الصرف لسبب غير معروف")
            )
        } finally {
            // The WebView is never displayed and never outlives the fetch.
            runCatching {
                webView.stopLoading()
                webView.webViewClient = WebViewClient()
                webView.destroy()
            }
        }
    }

    /** One evaluateJavascript round-trip; null when the JS returned null. */
    private suspend fun evaluateOnce(webView: WebView): String? =
        suspendCancellableCoroutine { continuation ->
            webView.evaluateJavascript(EXTRACTION_JS) { result ->
                if (continuation.isActive) continuation.resume(result)
            }
        }

    /**
     * evaluateJavascript hands back a JSON-encoded string: our payload
     * arrives double-encoded (a quoted JSON text). Unwrap one level;
     * «null» / empty means the script found nothing on this poll.
     */
    private fun unwrapJsString(result: String?): String? {
        if (result.isNullOrBlank() || result == "null") return null
        return runCatching {
            val value = org.json.JSONArray("[$result]").opt(0)
            (value as? String)?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    /** Builds a [RateQuote] from the script's JSON, or null when any leg is missing/implausible. */
    private fun parseQuote(json: JSONObject): RateQuote? {
        fun number(name: String): Double? =
            json.optString(name, "").replace(",", "").trim().toDoubleOrNull()
                ?.takeIf { it > 0.0 }

        val buyNew = number("buyNew") ?: return null
        val buyOld = number("buyOld") ?: return null
        val sellNew = number("sellNew") ?: return null
        val sellOld = number("sellOld") ?: return null
        // Sanity: the OLD scale is the NEW scale ×100 on this site; reject
        // a parse that crossed the two scales rather than poison the cache.
        if (buyOld <= buyNew || sellOld <= sellNew) return null
        // Scale coherence (dev.7 audit): old must BE new ×100 within ±3% —
        // the <= check above alone lets a DOM misread pair a new-scale buy
        // with an unrelated large number and poison peg pricing.
        fun scaleCoherent(newScale: Double, oldScale: Double): Boolean =
            kotlin.math.abs(oldScale - newScale * 100.0) <= newScale * 100.0 * 0.03
        if (!scaleCoherent(buyNew, buyOld) || !scaleCoherent(sellNew, sellOld)) return null
        return RateQuote(
            buyOld = buyOld,
            sellOld = sellOld,
            buyNew = buyNew,
            sellNew = sellNew,
            fetchedAt = System.currentTimeMillis(),
            sourceUrl = SOURCE_URL
        )
    }
}
