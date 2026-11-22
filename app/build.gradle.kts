plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

import java.util.Base64

// Materialize the fixed debug keystore from its committed base64 form.
// The push pipeline carries UTF-8 text only, so the binary keystore cannot
// be committed raw; CI decodes it here at configuration time, before any
// signing happens. Locally the decoded file already exists and is kept.
val storeposDebugKeystore = rootProject.file("debug.keystore")
if (!storeposDebugKeystore.exists()) {
    val b64Text = rootProject.file("debug.keystore.b64").readText().replace(Regex("\\s"), "")
    storeposDebugKeystore.writeBytes(Base64.getDecoder().decode(b64Text))
}

// Materialize the Thmanyah Serif Display fonts (1.4-dev.4 — the owner's
// Thmanyah-only type rule enters the app). Same base64 route as the
// debug keystore above: the push pipeline carries UTF-8 text only, so
// the OTF binaries are committed as .b64 text under app/fonts-b64/
// and decoded here at configuration time into a generated res dir
// (added to the main source set below), so R.font.thmanyah_serif_*
// exist for Compose and for the raster/PDF renderers. Decoded sizes:
// regular 246668, medium 249124, black 247992 bytes.
// dev.6 calibration: only three files are generated — the Light .b64
// REMAINS staged under app/fonts-b64 but is intentionally NOT decoded
// (the app now uses Regular + Medium everywhere, and Black only for
// displaying the shop name — see ui/theme/Type.kt).
val thmanyahFontsResDir = layout.buildDirectory.dir("generated/thmanyahFonts/res").get().asFile
listOf(
    "thmanyah_serif_regular",
    "thmanyah_serif_medium",
    "thmanyah_serif_black"
).forEach { fontName ->
    val outFile = File(thmanyahFontsResDir, "font/$fontName.otf")
    if (!outFile.exists() || outFile.length() == 0L) {
        outFile.parentFile.mkdirs()
        val b64Text = file("fonts-b64/$fontName.b64").readText().replace(Regex("\\s"), "")
        outFile.writeBytes(Base64.getDecoder().decode(b64Text))
    }
}

// Materialize the Pack C «واقعية» sounds (1.4-dev.7): REAL CC0
// recordings (see app/SOUNDS_SOURCES.md, Pack C table). Same route as
// the fonts above — the push pipeline carries UTF-8 text only, so the
// OGG binaries are committed as .b64 text under app/sounds-b64/ and
// decoded here at configuration time into a generated res dir (added
// to the main source set below), so R.raw.snd_c_* exist for
// SoundManager. Packs A/B keep their committed res/raw binaries.
val packCSoundsResDir = layout.buildDirectory.dir("generated/packCSounds/res").get().asFile
listOf(
    "click", "add_to_cart", "sale_complete", "payment", "delete",
    "error", "scan", "print", "backup_done", "unlock"
).forEach { soundName ->
    val outFile = File(packCSoundsResDir, "raw/snd_c_$soundName.ogg")
    if (!outFile.exists() || outFile.length() == 0L) {
        outFile.parentFile.mkdirs()
        val b64Text = file("sounds-b64/snd_c_$soundName.b64").readText().replace(Regex("\\s"), "")
        outFile.writeBytes(Base64.getDecoder().decode(b64Text))
    }
}

android {
    namespace = "com.louay.storepos"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.louay.storepos.lab"
        minSdk = 26
        targetSdk = 34
        versionCode = 50
        // Commercial release "1.4.1" (owner-ordered 2026-11-02): the whole
        // 1.4 round from "1.4.0" — Gemini AI assistant (BYOK), per-invoice
        // pinned payments («كل شي لحال»), seven full tonal rainbow themes
        // on top of Warm Artisan, real recorded sound Pack C, unified
        // spring motion, rotated-barcode scanning, R8-minified builds, and
        // the re-cut launcher icon — PLUS the post-1.4.0 rounds: the
        // customizable bottom bar (live-switch slide, 0.3s long-press,
        // ordered 1–5 shortcuts), Ed25519 signed-token activation
        // (SP1 — now the ONLY accepted credential: the legacy HMAC codes
        // were removed outright by owner order), PIN recovery by signed
        // token, numeric yyyy/MM/dd dates everywhere, and drawer
        // close-gestures restored while open (open-by-swipe stays off).
        // Signed locally with the project keystore; CI artifacts stay
        // unsigned. Commercial numbering restarted at "1.1.1" (owner's
        // explicit decision — not a typo for 1.11.x); versionCode rises
        // monotonically.
        //
        // Dev "1.4.2-dev.1" (2026-11-08, owner-ordered improvement round
        // from the ten-slice Artemis design review): (A) change due at
        // payment — an optional tendered amount with a LIVE «الباقي
        // للزبون» figure and a change step after the sale, while the
        // recorded payment stays capped at the invoice's due (the
        // pinned «كل شي لحال» law is untouched; SalesRepository is
        // unchanged); (B) MoneyText can no longer clip a figure
        // silently (wrap, then Visible overflow); (C) accent tokens
        // re-tuned so status badges and the equivalent-currency line
        // clear WCAG 4.5 in both schemes; (D) the Dashboard gained a
        // real error state with retry (loading/error no longer pose
        // as empty or as zeros); (E) EmptyState gained an optional
        // action slot, wired on Inventory and POS empties; (F) body
        // line-height floor 1.6; (G) every raw AlertDialog unified
        // onto AppDialog; (H) POS header compressed ~42dp; (I) thermal
        // printing gained genuinely separate measured 58mm/80mm
        // templates (58 output is byte-identical to before); (J) the
        // AI assistant's ai_actions audit log got its Wave-4 screen
        // (read-only — undo stays deferred: reversibleJson is bespoke
        // per tool and the DAO is append-only by design).
        // 1.5.1 (2026-11-17): POS density — Design A «Compact Medallion
        // Grid» (3 columns, fixed 132dp tiles, collapsing chrome per the
        // owner's scroll law, 64dp cart peek bar; «مريحة» density kept),
        // demo-set resurrection fix (decision persisted before seeding +
        // atomic seed transaction), backup-folder restore blindness fix
        // (folder scan + one-tap restore + pick-time prompt), and a
        // manual «التحقق من التحديثات» in Settings.
        // Tablet 1.0 (experimental, 2026-11-18): the dedicated-tablet
        // build is the SAME codebase/APK (kiosk is an in-app mode, not
        // a flavor); its CI workflow passes -PstoreposVersionName=1.0
        // so the tablet channel carries its own «1.0» name while
        // versionCode keeps rising monotonically on the main line.
        // 1.5.2 (2026-11-20): the external-notes committee round — POS
        // compact-tile price never truncates, inventory stats 2×2 with the
        // unit in the label + one merged filter row + list-by-default on
        // phones, duplicated in-content titles removed, customers summary
        // gains the unpaid-accounts count (kind chips removed), invoices
        // sort collapses to one stateful button, the drawer features the
        // AI assistant + a quiet trial line, and Settings becomes
        // Android-style: an index page opening one page per section.
        versionName = (findProperty("storeposVersionName") as String?) ?: "1.5.2"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        // FIXED debug key (base64 form committed at the project root as
        // debug.keystore.b64, decoded above; standard public Android-debug
        // credentials — NOT a secret). CI runners generate a
        // fresh debug keystore on every run, so without this every CI debug
        // APK carried a different signature and Android refused install-over
        // updates (the owner had to uninstall before every test build).
        // Pinning one keystore makes all debug builds share one signature.
        create("storeposDebug") {
            storeFile = rootProject.file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            // R8 minify + resource shrinking: smaller, faster-loading release builds.
            // No signingConfig here on purpose — CI artifacts stay unsigned and
            // signing happens externally with the project keystore.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            // dev.6 — owner's standing order: even TEST builds ship
            // R8-minified + resource-shrunk («لو حتى كان بناء تجريبي
            // اضربه بR8 لتوفير باقة الانترنت»): the artifact he
            // downloads over mobile data is release-sized. Same proguard
            // files as the proven commercial release rules. The FIXED
            // storeposDebug signing below is untouched, so these builds
            // keep one signature and install over each other.
            isMinifyEnabled = true
            isShrinkResources = true
            // Run #73's log warned that a DEBUGGABLE build gets no name
            // minification, no optimization and no obfuscation — R8 in
            // name only, hollow against the owner's data-saving order.
            // These artifacts are installed, never debugger-attached,
            // so the debug type ships non-debuggable and R8 runs in
            // full. Name, output path and the fixed signing below are
            // unchanged, so builds still install over each other.
            isDebuggable = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("storeposDebug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    sourceSets {
        getByName("main") {
            // The decoded Thmanyah fonts (see the configuration-time
            // block at the top of this file) join the bundled res.
            res.srcDir(layout.buildDirectory.dir("generated/thmanyahFonts/res"))
            // The decoded Pack C sounds join the same way (1.4-dev.7).
            res.srcDir(layout.buildDirectory.dir("generated/packCSounds/res"))
        }
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)

    // SAF folder access for the automatic backup (v1.10). Declared
    // EXPLICITLY since v1.10.1: nothing in the resolved graph provides
    // androidx.documentfile, so v1.10.0's DocumentFile code had no class
    // to bind to and failed to compile (CI run #27). 1.0.1 is the
    // classic Java API this code was written against (listFiles etc.).
    implementation(libs.androidx.documentfile)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    // NOTE: no lifecycle-process since v1.9.2 — the lock-on-background
    // observer that used ProcessLifecycleOwner was removed when the owner
    // reversed the lock rule (lock only when the app is CLOSED).

    // Fingerprint unlock (v1.9): the platform biometric prompt. USE_BIOMETRIC
    // is a normal (install-time) permission; no network, no Google services.
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)

    // Background scheduling for the automatic USD exchange-rate refresh
    // (v1.2-dev.2): a 30-minute periodic worker re-runs the hidden-WebView
    // fetcher. 2.9.0 is the current stable WorkManager line compatible
    // with compileSdk 34 / Kotlin 2.0.
    implementation(libs.androidx.work.runtime.ktx)

    // Offline barcode scanning (ZXing embedded — no Google services, no network).
    implementation(libs.zxing.android.embedded)
    // 1.5 Stage D: Baseline Profiles (profileinstaller packages
    // src/main/baselineProfiles/baseline-prof.txt into the release).
    implementation(libs.androidx.profileinstaller)
    // 1.5 Stage D: JVM unit tests (the 16-scheme contrast suite).
    testImplementation(libs.junit)

}
