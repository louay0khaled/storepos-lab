package com.louay.storepos.data.session

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.louay.storepos.util.DisplayUnit
import com.louay.storepos.util.RateQuote
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings_prefs")

/** Local calendar-day stamp ("yyyy-MM-dd") for the AI daily request counter. */
internal fun aiTodayStamp(): String =
    java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())

/** App-wide appearance preference, persisted on-device only. */
enum class ThemeMode { LIGHT, DARK, SYSTEM }

/**
 * Visual identity. Orthogonal to [ThemeMode]: the mode decides light/day vs
 * dark/night, the identity decides the palette.
 *
 * WARM_ARTISAN («دافئ حرفي», design v4) is the product's BASE identity and
 * stays the default forever. 1.4-dev.7 adds seven ADDITIVE rainbow accents
 * beside it (owner-ordered, «إضافة للثيم الأساسي وليس استبدالًا له»):
 * RAINBOW_RED / ORANGE / YELLOW / GREEN / BLUE / INDIGO / VIOLET. Each one
 * re-hues only the accent family (primary/secondary/tertiary + containers)
 * over the same warm-neutral surfaces — see ui.theme.Theme.kt. The eight
 * v1.9 brand identities (APPLE, WHATSAPP, …) stay deleted; the [appTheme]
 * reader maps ANY unknown stored name to WARM_ARTISAN, so an upgraded
 * install can never crash on a retired string.
 */
enum class AppTheme {
    EXPRESSIVE,
    WARM_ARTISAN,
    RAINBOW_RED, RAINBOW_ORANGE, RAINBOW_YELLOW, RAINBOW_GREEN,
    RAINBOW_BLUE, RAINBOW_INDIGO, RAINBOW_VIOLET
}

/**
 * POS product-grid density (1.5.1, owner-approved Design A — committee
 * tension T4). COMPACT is the default for everyone: the 3-column
 * medallion tile (132dp) that answers «لا يظهر الا صنفان فقط».
 * COMFORTABLE («مريحة») keeps the pre-1.5.1 rich 2-column tile as a
 * genuine accessibility option for weak eyes. Persisted on-device only.
 */
enum class PosTileDensity { COMPACT, COMFORTABLE }

/**
 * Thermal (ESC/POS) printer configuration (v1.6): the bonded Bluetooth device
 * chosen by the owner, the roll width in dots, and the two behavior toggles.
 * [mac] null = no printer configured — thermal printing stays unavailable.
 */
data class ThermalPrinterSettings(
    val mac: String? = null,
    val name: String? = null,
    val widthDots: Int = WIDTH_58MM,
    val autoPrint: Boolean = false,
    val drawerPulse: Boolean = false
) {
    val configured: Boolean get() = !mac.isNullOrBlank()

    companion object {
        const val WIDTH_58MM = 384
        const val WIDTH_80MM = 576
    }
}

/**
 * Persisted offline-licensing state: the trial clock ([firstRunDay] +
 * [lastSeenDay], both epoch days — lastSeen is the wall-clock anti-rollback
 * guard), the elapsed-realtime anchor ([accumElapsedMs] closed boot
 * segments + [bootCount]/[lastElapsedMs] last observation +
 * [totalElapsedMs] monotonic total — wall-clock changes cannot move it),
 * the paid window ([paidUntilDay] epoch day, -1 = never redeemed;
 * [redeemedMonths] comma-joined "YYYY-MM" issue months already spent),
 * the last redemption's identity record ([name]/[phone], raw profile
 * values — informational only, never gates the status), and the
 * failed-attempt throttle ([fails], [lockoutUntil] epoch millis).
 * [month] is the retired pre-1.2.1 calendar-month field, kept only so old
 * stored values round-trip harmlessly. All logic lives in
 * [LicenseManager]; this is only the storage shape.
 */
data class LicensePrefs(
    val firstRunDay: Long = 0L,
    val lastSeenDay: Long = 0L,
    val month: String = "",
    val name: String = "",
    val phone: String = "",
    val fails: Int = 0,
    val lockoutUntil: Long = 0L,
    val paidUntilDay: Long = -1L,
    val redeemedMonths: String = "",
    val accumElapsedMs: Long = 0L,
    val bootCount: Int = -1,
    val lastElapsedMs: Long = -1L,
    val totalElapsedMs: Long = 0L
)

/** Small preferences store for app settings that are not part of the shop session. */
class SettingsRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val APP_THEME = stringPreferencesKey("app_theme")
        val THEME_CHOSEN = booleanPreferencesKey("theme_chosen")
        val ONBOARDING_SEEN = booleanPreferencesKey("onboarding_seen")
        // 1.5 flow sprint: the owner may enter with «ابدأ فوراً» and no
        // typed identity; the flag records that the setup gate was
        // answered by skipping (identity is then demanded at the first
        // print/share/activation — see ui.auth.IdentityRequiredSheet).
        val SETUP_SKIPPED = booleanPreferencesKey("setup_skipped")
        // 1.5 flow sprint: the built-in demo data set (data.repo
        // .DemoDataSeeder). SEEDED = the one-shot decision was taken;
        // ACTIVE = the demo rows are still in the books; RECORD =
        // "productId,productId,…|customerId|invoiceId" for one-tap
        // deletion of exactly the seeded rows.
        val DEMO_SEEDED = booleanPreferencesKey("demo_seeded")
        val DEMO_ACTIVE = booleanPreferencesKey("demo_active")
        val DEMO_RECORD = stringPreferencesKey("demo_record")
        // 1.5 Stage C2: in-app updater state — the last version-check
        // attempt (epoch ms; attempts throttle at one per 24h, failures
        // included) and the versionCode the owner chose to skip.
        val LAST_UPDATE_CHECK = longPreferencesKey("last_update_check")
        val SKIPPED_UPDATE_VERSION = intPreferencesKey("skipped_update_version")
        // 1.5.1: POS tile density (Design A / tension T4) — the enum
        // name is stored; anything unknown reads back as COMPACT.
        val POS_TILE_DENSITY = stringPreferencesKey("pos_tile_density")
        val LOW_STOCK_THRESHOLD = doublePreferencesKey("low_stock_threshold")
        val PRINTER_MAC = stringPreferencesKey("printer_mac")
        val PRINTER_NAME = stringPreferencesKey("printer_name")
        val PRINTER_WIDTH = intPreferencesKey("printer_width")
        val PRINTER_AUTO = booleanPreferencesKey("printer_auto")
        val PRINTER_DRAWER = booleanPreferencesKey("printer_drawer")
        val SECURITY_ENABLED = booleanPreferencesKey("security_enabled")
        val BIOMETRIC_ENABLED = booleanPreferencesKey("biometric_enabled")
        // v1.10 — automatic backup (SAF folder) + sound/animation masters.
        val AUTO_BACKUP_ENABLED = booleanPreferencesKey("auto_backup_enabled")
        val AUTO_BACKUP_TREE_URI = stringPreferencesKey("auto_backup_tree_uri")
        val AUTO_BACKUP_FOLDER_NAME = stringPreferencesKey("auto_backup_folder_name")
        val AUTO_BACKUP_LAST_AT = longPreferencesKey("auto_backup_last_at")
        val AUTO_BACKUP_STATUS = intPreferencesKey("auto_backup_status")
        // v1.3-dev.4 — the first-launch backup-folder step has been answered.
        val BACKUP_INTRO_DONE = booleanPreferencesKey("backup_intro_done")
        // v1.3-dev.5 — Telegram cloud backup (owner architecture د: a
        // personal bot per shop; opt-in). The token is the OWNER's own bot
        // token, entered by him on his own device, stored in this
        // app-private DataStore like every other preference.
        val CLOUD_ENABLED = booleanPreferencesKey("cloud_enabled")
        val CLOUD_BOT_TOKEN = stringPreferencesKey("cloud_bot_token")
        val CLOUD_BOT_USERNAME = stringPreferencesKey("cloud_bot_username")
        val CLOUD_BOT_NAME = stringPreferencesKey("cloud_bot_name")
        val CLOUD_CHAT_ID = longPreferencesKey("cloud_chat_id")
        val CLOUD_OWNER_NAME = stringPreferencesKey("cloud_owner_name")
        val CLOUD_KEY_SALT = stringPreferencesKey("cloud_key_salt")
        val CLOUD_KEY_B64 = stringPreferencesKey("cloud_key_b64")
        val CLOUD_COPIES = stringPreferencesKey("cloud_copies")
        val CLOUD_LAST_OK_AT = longPreferencesKey("cloud_last_ok_at")
        val CLOUD_LAST_ERROR = stringPreferencesKey("cloud_last_error")
        val CLOUD_UPDATES_OFFSET = longPreferencesKey("cloud_updates_offset")
        val SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
        val SOUND_PACK = intPreferencesKey("sound_pack")
        val ANIMATIONS_ENABLED = booleanPreferencesKey("animations_enabled")
        // Bottom-bar customization (owner orders 2026-11-02): bar
        // visibility, live page switching while slide-dragging, the
        // long-press wake threshold (ms), and the dock-lens toggle.
        val BOTTOM_BAR_VISIBLE = booleanPreferencesKey("bottom_bar_visible")
        val BOTTOM_BAR_LIVE_SWITCH = booleanPreferencesKey("bottom_bar_live_switch")
        val BOTTOM_BAR_LONG_PRESS_MS = longPreferencesKey("bottom_bar_long_press_ms")
        val BOTTOM_BAR_LENS = booleanPreferencesKey("bottom_bar_lens_enabled")
        val BOTTOM_BAR_SHORTCUTS = stringPreferencesKey("bottom_bar_shortcuts")
        // v1.2 (Phase-0 prototype) — last fetched USD quote, both scales.
        val USD_BUY_OLD = doublePreferencesKey("usd_buy_old")
        val USD_SELL_OLD = doublePreferencesKey("usd_sell_old")
        val USD_BUY_NEW = doublePreferencesKey("usd_buy_new")
        val USD_SELL_NEW = doublePreferencesKey("usd_sell_new")
        val USD_FETCHED_AT = longPreferencesKey("usd_fetched_at")
        val USD_SOURCE_URL = stringPreferencesKey("usd_source_url")
        // v1.2-dev.2 — automatic refresh: the owner's on/off preference and
        // HOW the cached quote was fetched (manual vs automatic), stored
        // alongside the quote so Settings can show its provenance and the
        // «مسح السعر المحفوظ» proof action can wipe everything at once.
        val USD_AUTO_REFRESH = booleanPreferencesKey("usd_auto_refresh")
        val USD_RATE_SOURCE = stringPreferencesKey("usd_rate_source")
        // v1.2-dev.3 — dual currency master switch (default OFF).
        val USD_ENABLED = booleanPreferencesKey("usd_enabled")
        // v1.3 — display denomination («عملة العرض»): "NEW" / "OLD";
        // absent = NEW (the owner's default).
        val DISPLAY_CURRENCY = stringPreferencesKey("display_currency")

        // AI assistant (Gemini, BYOK — spec 2026-10-30, Wave 1): master
        // switch, the OWNER's own Gemini API key, the model name, and the
        // daily request counter (day stamp "yyyy-MM-dd" + count). These
        // live ONLY in this app-private DataStore: BackupRepository
        // serializes an explicit whitelist (profile / prefs / license)
        // and never reads these keys, so the API key can never travel
        // into a local or Telegram-cloud backup — exactly like the PIN,
        // which lives in SessionRepository and is likewise never exported.
        val AI_ENABLED = booleanPreferencesKey("ai_enabled")
        val AI_API_KEY = stringPreferencesKey("ai_api_key")
        val AI_MODEL = stringPreferencesKey("ai_model")
        val AI_REQ_DAY = stringPreferencesKey("ai_req_day")
        val AI_REQ_COUNT = intPreferencesKey("ai_req_count")

        // Offline licensing (activation system): trial clock + activated
        // month/identity snapshot + attempt throttle. Logic: LicenseManager.
        val LICENSE_FIRST_RUN_DAY = longPreferencesKey("license_first_run_day")
        val LICENSE_LAST_SEEN_DAY = longPreferencesKey("license_last_seen_day")
        val LICENSE_MONTH = stringPreferencesKey("license_month")
        val LICENSE_NAME = stringPreferencesKey("license_name")
        val LICENSE_PHONE = stringPreferencesKey("license_phone")
        val LICENSE_FAILS = intPreferencesKey("license_fails")
        val LICENSE_LOCKOUT_UNTIL = longPreferencesKey("license_lockout_until")
        // v1.2.1 — paid-window model: a redeemed code grants 30 days from
        // redemption (paid-until epoch day + the spent issue-month set),
        // replacing calendar-month validity (LICENSE_MONTH is retired).
        val LICENSE_PAID_UNTIL_DAY = longPreferencesKey("license_paid_until_day")
        val LICENSE_REDEEMED_MONTHS = stringPreferencesKey("license_redeemed_months")
        // v1.2.1 — elapsed-realtime anchor segments (anti date-editing):
        // closed-boot accumulated ms, last observed BOOT_COUNT / elapsed,
        // and the monotonic total (never decreases once persisted).
        val LICENSE_ACCUM_ELAPSED_MS = longPreferencesKey("license_accum_elapsed_ms")
        val LICENSE_BOOT_COUNT = intPreferencesKey("license_boot_count")
        val LICENSE_LAST_ELAPSED_MS = longPreferencesKey("license_last_elapsed_ms")
        val LICENSE_TOTAL_ELAPSED_MS = longPreferencesKey("license_total_elapsed_ms")
    }

    // NOTE (v1.2): the v1.10 per-event variant keys ("sound_variant_*")
    // are intentionally left in stored preferences untouched — harmless
    // orphans now that pack selection replaced them. No user data is
    // migrated or deleted.

    companion object {
        /** The threshold the stock chips have always used (LOW below 5) — the default. */
        const val DEFAULT_LOW_STOCK_THRESHOLD = 5.0

        /** Default bottom-bar wake threshold — the owner's 0.3s order (2026-11-02). */
        const val DEFAULT_BOTTOM_BAR_LONG_PRESS_MS = 300L

        /** The only wake thresholds the Settings duration picker offers (ms). */
        val BOTTOM_BAR_LONG_PRESS_OPTIONS_MS: List<Long> = listOf(300L, 500L, 700L)

        /**
         * Default Gemini model for the AI assistant (1.4-dev.2 hotfix):
         * Google closed the gemini-2.5 family to NEW API keys (fresh
         * keys get 404 «no longer available to new users»), so the
         * default is its named replacement for new keys — Flash-Lite
         * with full function calling and the roomiest free quota
         * (≈500 requests/day). Stored 2.5 values are migrated to this
         * at read time AND rewritten once at app start; see [aiModel]
         * and [migrateAiModelIfNeeded].
         */
        const val DEFAULT_AI_MODEL = "gemini-3.5-flash-lite"

        /** Prefix of the retired model family migrated away from in 1.4-dev.2. */
        const val RETIRED_AI_MODEL_PREFIX = "gemini-2.5"

        /** [lastRateSource] value: the owner pressed «جلب السعر الآن» in Settings. */
        const val RATE_SOURCE_MANUAL = "يدوي"

        /** [lastRateSource] value: the 30-minute worker or the on-resume check fetched it. */
        const val RATE_SOURCE_AUTO = "تلقائي"
    }

    val themeMode: Flow<ThemeMode> = context.settingsDataStore.data.map { prefs ->
        when (prefs[Keys.THEME_MODE]) {
            "LIGHT" -> ThemeMode.LIGHT
            "DARK" -> ThemeMode.DARK
            else -> ThemeMode.SYSTEM
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.THEME_MODE] = mode.name }
    }

    /**
     * Chosen visual identity: the base WARM_ARTISAN plus the seven
     * 1.4-dev.7 rainbow accents — every stored enum name round-trips.
     * Installs upgraded from the v1.9 brand-identity lineup carry one of
     * those retired names; they (and null / anything unknown) land on
     * WARM_ARTISAN safely, never a crash.
     */
    val appTheme: Flow<AppTheme> = context.settingsDataStore.data.map { prefs ->
        when (prefs[Keys.APP_THEME]) {
            "EXPRESSIVE" -> AppTheme.EXPRESSIVE
            "WARM_ARTISAN" -> AppTheme.WARM_ARTISAN
            "RAINBOW_RED" -> AppTheme.RAINBOW_RED
            "RAINBOW_ORANGE" -> AppTheme.RAINBOW_ORANGE
            "RAINBOW_YELLOW" -> AppTheme.RAINBOW_YELLOW
            "RAINBOW_GREEN" -> AppTheme.RAINBOW_GREEN
            "RAINBOW_BLUE" -> AppTheme.RAINBOW_BLUE
            "RAINBOW_INDIGO" -> AppTheme.RAINBOW_INDIGO
            "RAINBOW_VIOLET" -> AppTheme.RAINBOW_VIOLET
            // "WARM_ARTISAN", retired v1.9 identities, null, unknown.
            else -> AppTheme.EXPRESSIVE
        }
    }

    /** True once the owner has seen the first-launch theme picker (or skipped it). */
    val themeChosen: Flow<Boolean> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.THEME_CHOSEN] ?: false
    }

    /** Applies a theme immediately and marks the picker as done. */
    suspend fun setAppTheme(theme: AppTheme) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.APP_THEME] = theme.name
            prefs[Keys.THEME_CHOSEN] = true
        }
    }

    /** Dismisses the first-launch picker without changing the current theme. */
    suspend fun markThemeChosen() {
        context.settingsDataStore.edit { prefs -> prefs[Keys.THEME_CHOSEN] = true }
    }

    /**
     * True once the owner has been through the cinematic first-launch
     * onboarding (commercial v1.1.1). Absent on every pre-1.1.1 install —
     * but the onboarding gate ALSO requires «no profile yet», and any
     * pre-existing install already has a profile, so upgraders never see
     * it; only genuine fresh installs do. (The old cloud-share backup
     * timestamp key that lived here was removed with that card in 1.1.1;
     * the orphaned stored value, if any, is simply never read again.)
     */
    val onboardingSeen: Flow<Boolean> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.ONBOARDING_SEEN] ?: false
    }

    /** Marks the onboarding as seen — it never shows again on this install. */
    suspend fun markOnboardingSeen() {
        context.settingsDataStore.edit { prefs -> prefs[Keys.ONBOARDING_SEEN] = true }
    }

    // ---- 1.5 flow sprint: setup skip + demo data state ----

    /** True once the first-run setup was answered with «ابدأ فوراً» (skip). */
    val setupSkipped: Flow<Boolean> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.SETUP_SKIPPED] ?: false
    }

    suspend fun setSetupSkipped() {
        context.settingsDataStore.edit { prefs -> prefs[Keys.SETUP_SKIPPED] = true }
    }

    /** True once the demo-data seeding decision was taken (either way). */
    val demoSeeded: Flow<Boolean> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.DEMO_SEEDED] ?: false
    }

    /** True while the seeded demo rows are still in the books. */
    val demoActive: Flow<Boolean> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.DEMO_ACTIVE] ?: false
    }

    /** The seeded rows' identity record (see Keys.DEMO_RECORD), null once deleted. */
    val demoRecord: Flow<String?> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.DEMO_RECORD]
    }

    /**
     * 1.5.1 resurrection fix: persists the seeding DECISION alone,
     * BEFORE any demo row is inserted. The seeder writes this first and
     * only then seeds inside one Room transaction — so a mid-seed
     * failure can never leave live demo rows behind an untaken
     * decision (the state that used to resurrect the set every time
     * the owner emptied the shop by hand).
     */
    suspend fun markDemoSeedStarted() {
        context.settingsDataStore.edit { prefs -> prefs[Keys.DEMO_SEEDED] = true }
    }

    /** Records a completed seeding: decision taken, rows live, record stored. */
    suspend fun markDemoSeeded(record: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.DEMO_SEEDED] = true
            prefs[Keys.DEMO_ACTIVE] = true
            prefs[Keys.DEMO_RECORD] = record
        }
    }

    /** Records the seeding decision WITHOUT seeding (a real catalogue already exists). */
    suspend fun markDemoSeedSkipped() {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.DEMO_SEEDED] = true
            prefs[Keys.DEMO_ACTIVE] = false
        }
    }

    // ---- 1.5 Stage C2: in-app updater state ----

    /** Epoch ms of the last update-check attempt (0 = never checked). */
    val lastUpdateCheck: Flow<Long> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.LAST_UPDATE_CHECK] ?: 0L
    }

    suspend fun setLastUpdateCheck(epochMs: Long) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.LAST_UPDATE_CHECK] = epochMs }
    }

    /** The update versionCode the owner skipped («تخطَّ هذه النسخة»); 0 = none. */
    val skippedUpdateVersion: Flow<Int> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.SKIPPED_UPDATE_VERSION] ?: 0
    }

    suspend fun setSkippedUpdateVersion(versionCode: Int) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.SKIPPED_UPDATE_VERSION] = versionCode }
    }

    // ---- 1.5.1: POS tile density (Design A, tension T4) ----

    /** The POS grid density; COMPACT (Design A) unless the owner chose «مريحة». */
    val posTileDensity: Flow<PosTileDensity> = context.settingsDataStore.data.map { prefs ->
        when (prefs[Keys.POS_TILE_DENSITY]) {
            PosTileDensity.COMFORTABLE.name -> PosTileDensity.COMFORTABLE
            else -> PosTileDensity.COMPACT
        }
    }

    suspend fun setPosTileDensity(density: PosTileDensity) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.POS_TILE_DENSITY] = density.name }
    }

    /** One-tap demo deletion finished: rows gone, record dropped, never re-seeds. */
    suspend fun markDemoDeleted() {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.DEMO_ACTIVE] = false
            prefs.remove(Keys.DEMO_RECORD)
        }
    }

    /** Low-stock alert threshold for the dashboard's low-stock section (v1.6; section relocated in v1.7). */
    val lowStockThreshold: Flow<Double> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.LOW_STOCK_THRESHOLD] ?: DEFAULT_LOW_STOCK_THRESHOLD
    }

    suspend fun setLowStockThreshold(value: Double) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.LOW_STOCK_THRESHOLD] = value.coerceAtLeast(0.0)
        }
    }

    /** Thermal printer configuration (v1.6), read by Settings + invoice/POS print actions. */
    val thermalPrinter: Flow<ThermalPrinterSettings> = context.settingsDataStore.data.map { prefs ->
        ThermalPrinterSettings(
            mac = prefs[Keys.PRINTER_MAC],
            name = prefs[Keys.PRINTER_NAME],
            widthDots = prefs[Keys.PRINTER_WIDTH] ?: ThermalPrinterSettings.WIDTH_58MM,
            autoPrint = prefs[Keys.PRINTER_AUTO] ?: false,
            drawerPulse = prefs[Keys.PRINTER_DRAWER] ?: false
        )
    }

    /**
     * App-lock master switch (v1.9, owner: «خيار الأمان زر تشغيل وإيقاف»).
     * OFF (default) = the app never locks: a stored PIN stays unused.
     * ON = a PIN must exist (Settings routes through PIN creation when the
     * switch is flipped with no PIN) and the app locks when it is CLOSED
     * (cold start, Recents swipe, real activity finish, explicit logout).
     * Since v1.9.2 backgrounding alone NEVER locks — the owner found the
     * v1.9 lock-on-every-exit rule «مزعج جدًا» and reversed it.
     */
    val securityEnabled: Flow<Boolean> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.SECURITY_ENABLED] ?: false
    }

    suspend fun setSecurityEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.SECURITY_ENABLED] = enabled
            // Fingerprint unlock lives UNDER the master switch: killing the
            // switch retires the sub-toggle's stored value with it, so the
            // two can never disagree about state.
            if (!enabled) prefs[Keys.BIOMETRIC_ENABLED] = false
        }
    }

    /**
     * Fingerprint-unlock sub-toggle (v1.9): meaningful only while
     * [securityEnabled] is on. Settings renders it only when the device can
     * actually authenticate (hardware present + a fingerprint enrolled).
     */
    val biometricEnabled: Flow<Boolean> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.BIOMETRIC_ENABLED] ?: false
    }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.BIOMETRIC_ENABLED] = enabled }
    }

    // ------------------------------------------------------------------
    // v1.10 — automatic backup (owner: «حفظ تلقائي عند أي تعديل»)
    // ------------------------------------------------------------------

    /** Auto-backup master switch — ON by default; the internal copy is always refreshed. */
    val autoBackupEnabled: Flow<Boolean> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.AUTO_BACKUP_ENABLED] ?: true
    }

    suspend fun setAutoBackupEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.AUTO_BACKUP_ENABLED] = enabled }
    }

    /** Persisted SAF tree URI of the owner's chosen folder; "" = none chosen. */
    val autoBackupTreeUri: Flow<String> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.AUTO_BACKUP_TREE_URI] ?: ""
    }

    /** Display name of the chosen folder (captured at pick time); "" = none. */
    val autoBackupFolderName: Flow<String> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.AUTO_BACKUP_FOLDER_NAME] ?: ""
    }

    suspend fun setAutoBackupFolder(treeUri: String, folderName: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.AUTO_BACKUP_TREE_URI] = treeUri
            prefs[Keys.AUTO_BACKUP_FOLDER_NAME] = folderName
        }
    }

    /** When the last auto-backup write VERIFIED successfully — 0 = never. */
    val lastAutoBackupAt: Flow<Long> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.AUTO_BACKUP_LAST_AT] ?: 0L
    }

    /**
     * Destination status of the last auto-backup attempt:
     * 0 = internal copy only (no folder chosen / feature never ran),
     * 1 = folder copy written + verified, 2 = folder problem (needs re-pick).
     */
    val autoBackupStatus: Flow<Int> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.AUTO_BACKUP_STATUS] ?: 0
    }

    suspend fun setAutoBackupResult(atMs: Long, status: Int) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.AUTO_BACKUP_LAST_AT] = atMs
            prefs[Keys.AUTO_BACKUP_STATUS] = status
        }
    }

    suspend fun setAutoBackupStatus(status: Int) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.AUTO_BACKUP_STATUS] = status }
    }

    /**
     * True once the first-launch backup-folder step has been answered —
     * either way: a folder picked, or «لاحقاً» (v1.3-dev.4, owner: an
     * owner who works a month without ever seeing the Settings backup
     * section must not lose everything to an accidental uninstall). The
     * AppRoot gate ALSO requires «no folder stored», so an owner who
     * picked one — in Settings or at first launch — never sees the step.
     */
    val backupIntroDone: Flow<Boolean> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.BACKUP_INTRO_DONE] ?: false
    }

    /** Marks the first-launch backup-folder step as answered — it never shows again. */
    suspend fun markBackupIntroDone() {
        context.settingsDataStore.edit { prefs -> prefs[Keys.BACKUP_INTRO_DONE] = true }
    }

    // ------------------------------------------------------------------
    // v1.3-dev.5 — Telegram cloud backup (owner architecture د)
    // ------------------------------------------------------------------

    /** Cloud backup master switch — OFF by default (opt-in feature). */
    val cloudEnabled: Flow<Boolean> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.CLOUD_ENABLED] ?: false
    }

    suspend fun setCloudEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.CLOUD_ENABLED] = enabled }
    }

    /** The owner's own bot token (entered by him in the linking wizard); "" = none. */
    val cloudBotToken: Flow<String> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.CLOUD_BOT_TOKEN] ?: ""
    }

    val cloudBotUsername: Flow<String> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.CLOUD_BOT_USERNAME] ?: ""
    }

    val cloudBotName: Flow<String> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.CLOUD_BOT_NAME] ?: ""
    }

    suspend fun setCloudBot(token: String, username: String, name: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.CLOUD_BOT_TOKEN] = token
            prefs[Keys.CLOUD_BOT_USERNAME] = username
            prefs[Keys.CLOUD_BOT_NAME] = name
        }
    }

    /** The bound private chat with the owner's bot; 0 = not bound. */
    val cloudChatId: Flow<Long> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.CLOUD_CHAT_ID] ?: 0L
    }

    /** The owner's Telegram display name, captured at bind time; "" = unbound. */
    val cloudOwnerName: Flow<String> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.CLOUD_OWNER_NAME] ?: ""
    }

    suspend fun setCloudChat(chatId: Long, ownerName: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.CLOUD_CHAT_ID] = chatId
            prefs[Keys.CLOUD_OWNER_NAME] = ownerName
        }
    }

    /**
     * The device-side encryption key material: a Base64 salt + the
     * PBKDF2-derived AES key (Base64). Storing the DERIVED key (never the
     * password) is what lets uploads run unattended; the password itself
     * is the owner's recovery secret for a NEW phone, where the key is
     * re-derived from the salt embedded in each backup file.
     */
    val cloudKeySalt: Flow<String> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.CLOUD_KEY_SALT] ?: ""
    }

    val cloudKeyB64: Flow<String> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.CLOUD_KEY_B64] ?: ""
    }

    suspend fun setCloudKey(saltB64: String, keyB64: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.CLOUD_KEY_SALT] = saltB64
            prefs[Keys.CLOUD_KEY_B64] = keyB64
        }
    }

    /** Tracked cloud copies, encoded by CloudBackupManager; "" = none. */
    val cloudCopies: Flow<String> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.CLOUD_COPIES] ?: ""
    }

    suspend fun setCloudCopies(encoded: String) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.CLOUD_COPIES] = encoded }
    }

    /** When the last cloud upload succeeded — 0 = never. */
    val cloudLastOkAt: Flow<Long> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.CLOUD_LAST_OK_AT] ?: 0L
    }

    /** Last cloud error line for the Settings status; "" = none. */
    val cloudLastError: Flow<String> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.CLOUD_LAST_ERROR] ?: ""
    }

    suspend fun setCloudUploadResult(atMs: Long) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.CLOUD_LAST_OK_AT] = atMs
            prefs[Keys.CLOUD_LAST_ERROR] = ""
        }
    }

    suspend fun setCloudError(message: String) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.CLOUD_LAST_ERROR] = message }
    }

    /** getUpdates consumption offset for binding / restore polling. */
    val cloudUpdatesOffset: Flow<Long> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.CLOUD_UPDATES_OFFSET] ?: 0L
    }

    suspend fun setCloudUpdatesOffset(offset: Long) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.CLOUD_UPDATES_OFFSET] = offset }
    }

    /** Unlinks the bot (token, chat, tracked copies); the key material stays for later re-linking. */
    suspend fun clearCloudLink() {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.CLOUD_BOT_TOKEN] = ""
            prefs[Keys.CLOUD_BOT_USERNAME] = ""
            prefs[Keys.CLOUD_BOT_NAME] = ""
            prefs[Keys.CLOUD_CHAT_ID] = 0L
            prefs[Keys.CLOUD_OWNER_NAME] = ""
            prefs[Keys.CLOUD_COPIES] = ""
            prefs[Keys.CLOUD_LAST_ERROR] = ""
        }
    }

    // ------------------------------------------------------------------
    // v1.10 — sounds & motion masters (v1.2: pack selection, see below)
    // ------------------------------------------------------------------

    /** Master sound switch (default ON); the chosen pack lives under it. */
    val soundEnabled: Flow<Boolean> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.SOUND_ENABLED] ?: true
    }

    suspend fun setSoundEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.SOUND_ENABLED] = enabled }
    }

    /**
     * Chosen sound pack (v1.2): 0 = «احترافية هادئة» (pack A),
     * 1 = «كاشير كلاسيكية» (pack B), 2 = «واقعية» (pack C, 1.4-dev.7 —
     * real CC0 recordings). Absent = 0. One pack applies to every
     * event — this replaces the v1.10 per-event synth variants.
     * SoundManager coerces any out-of-range stored value into range.
     */
    val soundPack: Flow<Int> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.SOUND_PACK] ?: 0
    }

    suspend fun setSoundPack(pack: Int) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.SOUND_PACK] = pack }
    }

    /** Master animation switch (default ON) — the calm/accessibility mode. */
    val animationsEnabled: Flow<Boolean> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.ANIMATIONS_ENABLED] ?: true
    }

    suspend fun setAnimationsEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.ANIMATIONS_ENABLED] = enabled }
    }

    // ------------------------------------------------------------------
    // Bottom-bar customization (owner orders 2026-11-02): the bar's
    // visibility and gesture behavior, read live by AppNav's shell so a
    // Settings change reshapes the bar with no app restart.
    // ------------------------------------------------------------------

    /** Bottom hot-sections bar visibility — ON by default. While off, the bar is gone and navigation is drawer-only. */
    val bottomBarVisible: Flow<Boolean> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.BOTTOM_BAR_VISIBLE] ?: true
    }

    suspend fun setBottomBarVisible(enabled: Boolean) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.BOTTOM_BAR_VISIBLE] = enabled }
    }

    /**
     * Live page switching while slide-dragging the bar — ON by default
     * (owner order): crossing into a hot section switches the page
     * mid-drag; off restores the classic navigate-on-release gesture.
     */
    val bottomBarLiveSwitch: Flow<Boolean> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.BOTTOM_BAR_LIVE_SWITCH] ?: true
    }

    suspend fun setBottomBarLiveSwitch(enabled: Boolean) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.BOTTOM_BAR_LIVE_SWITCH] = enabled }
    }

    /**
     * The bar gesture's long-press wake threshold (ms). Only the three
     * picker values are honored — an absent or foreign stored value
     * reads as [DEFAULT_BOTTOM_BAR_LONG_PRESS_MS], never a crash or a
     * surprise duration.
     */
    val bottomBarLongPressMs: Flow<Long> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.BOTTOM_BAR_LONG_PRESS_MS]
            ?.takeIf { it in BOTTOM_BAR_LONG_PRESS_OPTIONS_MS }
            ?: DEFAULT_BOTTOM_BAR_LONG_PRESS_MS
    }

    suspend fun setBottomBarLongPressMs(ms: Long) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.BOTTOM_BAR_LONG_PRESS_MS] =
                ms.takeIf { it in BOTTOM_BAR_LONG_PRESS_OPTIONS_MS }
                    ?: DEFAULT_BOTTOM_BAR_LONG_PRESS_MS
        }
    }

    /** Dock-lens magnification while sliding the bar — ON by default. */
    val bottomBarLensEnabled: Flow<Boolean> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.BOTTOM_BAR_LENS] ?: true
    }

    suspend fun setBottomBarLensEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.BOTTOM_BAR_LENS] = enabled }
    }

    /**
     * The bar's ordered shortcut list (owner refinement 2026-11-02),
     * stored as ONE comma-joined string of shortcut keys (route keys;
     * the «المزيد» drawer action rides as its own token). This store
     * stays a dumb string on purpose: decoding/validation lives with
     * the shortcut catalog in ui.navigation, so the data layer never
     * depends on UI definitions. "" = never customized.
     */
    val bottomBarShortcutsEncoded: Flow<String> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.BOTTOM_BAR_SHORTCUTS] ?: ""
    }

    suspend fun setBottomBarShortcutsEncoded(encoded: String) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.BOTTOM_BAR_SHORTCUTS] = encoded }
    }

    // ------------------------------------------------------------------
    // v1.2 (Phase-0 prototype) — cached USD exchange-rate quote
    // ------------------------------------------------------------------

    /**
     * The last quote the hidden-WebView fetcher read from «الليرة اليوم»
     * (see util.ExchangeRateFetcher), or null when no fetch has ever
     * succeeded on this install. Both scales are stored (OLD = the app's
     * working scale, NEW = as the site prints it) so a later round can
     * display either without re-deriving one from the other.
     */
    val lastRateQuote: Flow<RateQuote?> = context.settingsDataStore.data.map { prefs ->
        val fetchedAt = prefs[Keys.USD_FETCHED_AT] ?: 0L
        val buyOld = prefs[Keys.USD_BUY_OLD]
        val sellOld = prefs[Keys.USD_SELL_OLD]
        val buyNew = prefs[Keys.USD_BUY_NEW]
        val sellNew = prefs[Keys.USD_SELL_NEW]
        if (fetchedAt <= 0L || buyOld == null || sellOld == null || buyNew == null || sellNew == null) {
            null
        } else {
            RateQuote(
                buyOld = buyOld,
                sellOld = sellOld,
                buyNew = buyNew,
                sellNew = sellNew,
                fetchedAt = fetchedAt,
                sourceUrl = prefs[Keys.USD_SOURCE_URL] ?: ""
            )
        }
    }

    /**
     * Automatic-refresh preference (v1.2-dev.2, owner: «خليه تلقائي كل
     * نص ساعة») — ON by default. The periodic worker is always scheduled
     * and enforces this flag itself, and the on-resume check reads it too,
     * so toggling needs no re-scheduling anywhere.
     */
    val rateAutoRefresh: Flow<Boolean> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.USD_AUTO_REFRESH] ?: true
    }

    suspend fun setRateAutoRefresh(enabled: Boolean) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.USD_AUTO_REFRESH] = enabled }
    }

    /**
     * Dual-currency master switch (v1.2-dev.3, spec: «مفتاح تفعيل الدولار
     * رئيسي») — ON by default (owner decision 2026-10-24: the dollar is
     * active out of the box; a shop owner who does not want it turns it
     * off here). An explicitly stored value always wins. While off,
     * NOTHING in the app shows or accepts dollars: prices render as pure
     * SYP and the POS has no currency toggle. On top of this switch, every
     * USD surface additionally requires a saved quote — with no rate there
     * are no dollar figures anywhere, invented or otherwise.
     */
    val usdEnabled: Flow<Boolean> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.USD_ENABLED] ?: true
    }

    /** The persisted offline-licensing state (see [LicensePrefs]). */
    val licensePrefs: Flow<LicensePrefs> = context.settingsDataStore.data.map { prefs ->
        LicensePrefs(
            firstRunDay = prefs[Keys.LICENSE_FIRST_RUN_DAY] ?: 0L,
            lastSeenDay = prefs[Keys.LICENSE_LAST_SEEN_DAY] ?: 0L,
            month = prefs[Keys.LICENSE_MONTH] ?: "",
            name = prefs[Keys.LICENSE_NAME] ?: "",
            phone = prefs[Keys.LICENSE_PHONE] ?: "",
            fails = prefs[Keys.LICENSE_FAILS] ?: 0,
            lockoutUntil = prefs[Keys.LICENSE_LOCKOUT_UNTIL] ?: 0L,
            paidUntilDay = prefs[Keys.LICENSE_PAID_UNTIL_DAY] ?: -1L,
            redeemedMonths = prefs[Keys.LICENSE_REDEEMED_MONTHS] ?: "",
            accumElapsedMs = prefs[Keys.LICENSE_ACCUM_ELAPSED_MS] ?: 0L,
            bootCount = prefs[Keys.LICENSE_BOOT_COUNT] ?: -1,
            lastElapsedMs = prefs[Keys.LICENSE_LAST_ELAPSED_MS] ?: -1L,
            totalElapsedMs = prefs[Keys.LICENSE_TOTAL_ELAPSED_MS] ?: 0L
        )
    }

    /** Atomically persists the whole licensing state in one DataStore edit. */
    suspend fun saveLicensePrefs(value: LicensePrefs) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.LICENSE_FIRST_RUN_DAY] = value.firstRunDay
            prefs[Keys.LICENSE_LAST_SEEN_DAY] = value.lastSeenDay
            if (value.month.isBlank()) prefs.remove(Keys.LICENSE_MONTH) else prefs[Keys.LICENSE_MONTH] = value.month
            if (value.name.isBlank()) prefs.remove(Keys.LICENSE_NAME) else prefs[Keys.LICENSE_NAME] = value.name
            if (value.phone.isBlank()) prefs.remove(Keys.LICENSE_PHONE) else prefs[Keys.LICENSE_PHONE] = value.phone
            prefs[Keys.LICENSE_FAILS] = value.fails
            prefs[Keys.LICENSE_LOCKOUT_UNTIL] = value.lockoutUntil
            prefs[Keys.LICENSE_PAID_UNTIL_DAY] = value.paidUntilDay
            if (value.redeemedMonths.isBlank()) prefs.remove(Keys.LICENSE_REDEEMED_MONTHS)
            else prefs[Keys.LICENSE_REDEEMED_MONTHS] = value.redeemedMonths
            prefs[Keys.LICENSE_ACCUM_ELAPSED_MS] = value.accumElapsedMs
            prefs[Keys.LICENSE_BOOT_COUNT] = value.bootCount
            prefs[Keys.LICENSE_LAST_ELAPSED_MS] = value.lastElapsedMs
            prefs[Keys.LICENSE_TOTAL_ELAPSED_MS] = value.totalElapsedMs
        }
    }

    suspend fun setUsdEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.USD_ENABLED] = enabled }
    }

    /**
     * Display denomination (v1.3, owner order): the ONE lira — new or
     * old — that every screen, entry field and produced file renders.
     * NEW when the key is absent or holds anything unrecognized; storage
     * and accounting stay canonical OLD lira regardless (see
     * util.Currency's display layer).
     */
    val displayUnit: Flow<DisplayUnit> = context.settingsDataStore.data.map { prefs ->
        when (prefs[Keys.DISPLAY_CURRENCY]) {
            "OLD" -> DisplayUnit.OLD
            else -> DisplayUnit.NEW
        }
    }

    suspend fun setDisplayUnit(unit: DisplayUnit) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.DISPLAY_CURRENCY] = unit.name }
    }

    /**
     * How the cached quote was fetched: [RATE_SOURCE_MANUAL] («يدوي») or
     * [RATE_SOURCE_AUTO] («تلقائي»); "" when no quote has ever been saved
     * (or a dev.1 install saved one before provenance existed).
     */
    val lastRateSource: Flow<String> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.USD_RATE_SOURCE] ?: ""
    }

    /**
     * Persists a freshly fetched quote, replacing the previous cached one,
     * together with its [source] provenance (see [lastRateSource]).
     */
    suspend fun setLastRateQuote(quote: RateQuote, source: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.USD_BUY_OLD] = quote.buyOld
            prefs[Keys.USD_SELL_OLD] = quote.sellOld
            prefs[Keys.USD_BUY_NEW] = quote.buyNew
            prefs[Keys.USD_SELL_NEW] = quote.sellNew
            prefs[Keys.USD_FETCHED_AT] = quote.fetchedAt
            prefs[Keys.USD_SOURCE_URL] = quote.sourceUrl
            prefs[Keys.USD_RATE_SOURCE] = source
        }
    }

    /**
     * Wipes the cached quote AND its provenance (v1.2-dev.2) — the
     * owner's proof that no rate is pre-baked into the app: after this,
     * Settings shows «لم يتم جلب السعر بعد» until a fetch actually runs.
     * The auto-refresh preference itself is NOT cleared: it is a setting,
     * not fetched data.
     */
    suspend fun clearLastRateQuote() {
        context.settingsDataStore.edit { prefs ->
            prefs.remove(Keys.USD_BUY_OLD)
            prefs.remove(Keys.USD_SELL_OLD)
            prefs.remove(Keys.USD_BUY_NEW)
            prefs.remove(Keys.USD_SELL_NEW)
            prefs.remove(Keys.USD_FETCHED_AT)
            prefs.remove(Keys.USD_SOURCE_URL)
            prefs.remove(Keys.USD_RATE_SOURCE)
        }
    }

    // ------------------------------------------------------------------
    // AI assistant (Gemini BYOK) — Wave 1. The key is the owner's own
    // credential: stored here, used only by GeminiClient, and NEVER
    // exported (see the Keys comment — backups whitelist their fields).
    // ------------------------------------------------------------------

    /** Assistant master switch — OFF by default (opt-in layer). */
    val aiEnabled: Flow<Boolean> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.AI_ENABLED] ?: false
    }

    suspend fun setAiEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.AI_ENABLED] = enabled }
    }

    /** The owner's own Gemini API key; "" = not set up yet. */
    val aiApiKey: Flow<String> = context.settingsDataStore.data.map { prefs ->
        prefs[Keys.AI_API_KEY] ?: ""
    }

    suspend fun setAiApiKey(key: String) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.AI_API_KEY] = key.trim() }
    }

    /**
     * Chosen Gemini model name; blank/absent resolves to
     * [DEFAULT_AI_MODEL]. Any stored gemini-2.5* value also resolves
     * to the new default (1.4-dev.2: that family is unavailable to new
     * keys), exactly like [appTheme] resolves retired identity names —
     * and [migrateAiModelIfNeeded] additionally rewrites the stored
     * value once at app start so Settings shows the truth.
     */
    val aiModel: Flow<String> = context.settingsDataStore.data.map { prefs ->
        val stored = prefs[Keys.AI_MODEL]?.takeIf { it.isNotBlank() }
        when {
            stored == null -> DEFAULT_AI_MODEL
            stored.startsWith(RETIRED_AI_MODEL_PREFIX) -> DEFAULT_AI_MODEL
            else -> stored
        }
    }

    suspend fun setAiModel(model: String) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.AI_MODEL] = model.trim() }
    }

    /**
     * One-time silent migration (1.4-dev.2), launched once from
     * AppContainer: if the STORED model is a retired gemini-2.5*
     * value, overwrite it with [DEFAULT_AI_MODEL]. Idempotent — after
     * the rewrite the stored value no longer matches the prefix, so
     * later launches are a single read and a no-op. A model the owner
     * deliberately typed (anything not 2.5*) is never touched.
     */
    suspend fun migrateAiModelIfNeeded() {
        val stored = context.settingsDataStore.data.first()[Keys.AI_MODEL] ?: return
        if (stored.startsWith(RETIRED_AI_MODEL_PREFIX)) {
            setAiModel(DEFAULT_AI_MODEL)
        }
    }

    /** Requests sent to Gemini TODAY (local calendar day); 0 on any other day. */
    val aiRequestsToday: Flow<Int> = context.settingsDataStore.data.map { prefs ->
        if (prefs[Keys.AI_REQ_DAY] == aiTodayStamp()) prefs[Keys.AI_REQ_COUNT] ?: 0 else 0
    }

    /**
     * Counts one outgoing Gemini request against today's quota display,
     * rolling the counter over at local midnight. Returns today's total.
     */
    suspend fun incrementAiRequestCount(): Int {
        var total = 0
        context.settingsDataStore.edit { prefs ->
            val today = aiTodayStamp()
            total = if (prefs[Keys.AI_REQ_DAY] == today) {
                (prefs[Keys.AI_REQ_COUNT] ?: 0) + 1
            } else {
                1
            }
            prefs[Keys.AI_REQ_DAY] = today
            prefs[Keys.AI_REQ_COUNT] = total
        }
        return total
    }

    suspend fun setThermalPrinter(settings: ThermalPrinterSettings) {
        context.settingsDataStore.edit { prefs ->
            if (settings.mac == null) prefs.remove(Keys.PRINTER_MAC) else prefs[Keys.PRINTER_MAC] = settings.mac
            if (settings.name == null) prefs.remove(Keys.PRINTER_NAME) else prefs[Keys.PRINTER_NAME] = settings.name
            prefs[Keys.PRINTER_WIDTH] = settings.widthDots
            prefs[Keys.PRINTER_AUTO] = settings.autoPrint
            prefs[Keys.PRINTER_DRAWER] = settings.drawerPulse
        }
    }
}
