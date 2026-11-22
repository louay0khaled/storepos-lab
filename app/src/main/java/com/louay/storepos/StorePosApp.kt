package com.louay.storepos

import android.app.Application
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.louay.storepos.data.backup.AutoBackupManager
import com.louay.storepos.data.backup.BackupRepository
import com.louay.storepos.data.cloud.CloudBackupManager
import com.louay.storepos.data.local.AppDatabase
import com.louay.storepos.data.repo.ExportRepository
import com.louay.storepos.data.repo.ProductImporter
import com.louay.storepos.data.repo.PurchaseRepository
import com.louay.storepos.data.repo.DemoDataSeeder
import com.louay.storepos.data.repo.SalesRepository
import com.louay.storepos.data.repo.StoreRepository
import com.louay.storepos.data.session.LicenseManager
import com.louay.storepos.data.session.SessionRepository
import com.louay.storepos.data.session.SettingsRepository
import com.louay.storepos.update.ManualUpdateOutcome
import com.louay.storepos.util.CrashTrap
import com.louay.storepos.util.DataChangeBus
import com.louay.storepos.util.ExchangeRateFetcher
import com.louay.storepos.util.ImageStore
import com.louay.storepos.util.InvoicePdfGenerator
import com.louay.storepos.util.PurchasePdfGenerator
import com.louay.storepos.util.RateRefreshWorker
import com.louay.storepos.util.SoundManager
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Manual dependency container (no Hilt — deliberately simple and transparent). */
class AppContainer(application: Application) {
    val database: AppDatabase = AppDatabase.get(application)
    val sessionRepository: SessionRepository = SessionRepository(application)
    val settingsRepository: SettingsRepository = SettingsRepository(application)

    /** v1.10: repositories ping this after every mutation; the auto-backup manager listens. */
    val dataChangeBus: DataChangeBus = DataChangeBus()

    /**
     * 1.5 Stage C (committee): the change-due hand-off. The POS sets
     * this right before navigating to a fresh invoice whose sale
     * produced change; the invoice screen shows it ONCE as a
     * non-blocking banner and clears it (the old blocking change
     * dialog is gone). Plain in-memory state — process death simply
     * drops the banner, never any money data.
     */
    val pendingChangeBanner = MutableStateFlow<String?>(null)

    /**
     * 1.5.1: the manual update-check channel (workstream D). Settings'
     * «التحقق من التحديثات» row increments [manualUpdateCheckRequests];
     * [UpdatePromptHost] — the updater's only UI — observes the counter,
     * runs the unthrottled check, and either shows its usual offer
     * prompt (writing nothing here) or reports the no-offer outcome
     * through [manualUpdateCheckOutcome] for Settings to confirm.
     * Plain in-memory state, exactly like [pendingChangeBanner].
     */
    val manualUpdateCheckRequests = MutableStateFlow(0)
    val manualUpdateCheckOutcome = MutableStateFlow<ManualUpdateOutcome?>(null)

    /** Application-lifetime scope for background systems (auto-backup, sound settings). */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val storeRepository: StoreRepository = StoreRepository(database, dataChangeBus)
    val salesRepository: SalesRepository = SalesRepository(database, dataChangeBus)

    /** v1.2 (DB v6): suppliers + purchase invoices — the buying side. */
    val purchaseRepository: PurchaseRepository = PurchaseRepository(database, dataChangeBus)

    /** 1.5 flow sprint: the built-in demo data set (seed once on an empty shop, one-tap delete). */
    val demoData: DemoDataSeeder =
        DemoDataSeeder(database, storeRepository, salesRepository, settingsRepository, dataChangeBus)
    val backupRepository: BackupRepository =
        BackupRepository(application, database, sessionRepository, settingsRepository)
    val exportRepository: ExportRepository = ExportRepository(application, database)

    /** v1.11: Excel product import (pure planner + this Room/file glue). */
    val productImporter: ProductImporter = ProductImporter(application, database, dataChangeBus)
    val imageStore: ImageStore = ImageStore(application)
    val pdfGenerator: InvoicePdfGenerator = InvoicePdfGenerator(application)

    /** v1.2-dev.4: purchase-invoice PDF generator (the buying side's mirror). */
    val purchasePdfGenerator: PurchasePdfGenerator = PurchasePdfGenerator(application)

    /** v1.10: synthesized operation sounds (SoundPool, fire-and-forget). */
    val soundManager: SoundManager = SoundManager(application, settingsRepository, appScope)

    /**
     * v1.2 (Phase-0 prototype): hidden-WebView USD rate fetcher for
     * «الليرة اليوم». Stateless — each fetch creates and destroys its
     * own off-screen WebView on the main thread; Settings drives it.
     */
    val exchangeRateFetcher: ExchangeRateFetcher = ExchangeRateFetcher()

    /** v1.10: debounced atomic+verified auto-backup (SAF folder + internal copy). */
    val autoBackupManager: AutoBackupManager =
        AutoBackupManager(application, backupRepository, settingsRepository, dataChangeBus, appScope)

    /**
     * v1.3-dev.5: Telegram cloud backup (owner architecture د — personal
     * bot per shop; opt-in, OFF by default). Scheduling only — uploads
     * run in CloudBackupWorker; when disabled or unlinked this manager's
     * markDirty never produces network traffic.
     */
    val cloudBackupManager: CloudBackupManager =
        CloudBackupManager(application, backupRepository, settingsRepository, appScope)

    /**
     * AI assistant (Gemini, BYOK — spec 2026-10-30, Wave 1): the client
     * plus its read-only tool layer. Stateless and offline-safe: nothing
     * here touches the network until the owner enables the assistant and
     * sends a chat message, and the owner's own key never leaves
     * SettingsRepository's DataStore except as the x-goog-api-key header
     * to Google (it is excluded from every backup by construction).
     */
    val geminiClient: com.louay.storepos.data.ai.GeminiClient =
        com.louay.storepos.data.ai.GeminiClient()

    val aiReadTools: com.louay.storepos.data.ai.AiReadTools =
        com.louay.storepos.data.ai.AiReadTools(
            database, salesRepository, purchaseRepository, settingsRepository, sessionRepository,
            storeRepository
        )

    /**
     * AI assistant Wave 2: the write-tool layer (proposals + executors).
     * Holds the application context for the thermal printer and the
     * invoice PDF generator — the exact InvoiceScreen output paths.
     * Nothing executes without the owner's confirmation-card tap, which
     * the chat ViewModel owns.
     */
    val aiWriteTools: com.louay.storepos.data.ai.AiWriteTools =
        com.louay.storepos.data.ai.AiWriteTools(
            application, database, salesRepository, settingsRepository, sessionRepository,
            pdfGenerator, imageStore, storeRepository, purchaseRepository
        )

    init {
        // The DataChangeBus holds ONE listener and AutoBackupManager's
        // init claimed it for itself — chain BOTH backup engines here so
        // every mutation also dirties the cloud schedule.
        dataChangeBus.listener = {
            autoBackupManager.markDirty()
            cloudBackupManager.markDirty()
        }
        // 1.4-dev.2 one-time silent migration: a stored gemini-2.5*
        // assistant model (unavailable to new API keys) is rewritten
        // to the new default. Fire-and-forget on the app scope; the
        // aiModel flow already resolves retired values at read time,
        // so nothing waits on this.
        appScope.launch { settingsRepository.migrateAiModelIfNeeded() }
    }

    /**
     * Offline subscription licensing: 3-day free trial, then HMAC
     * activation codes (bound to shop name + owner phone + issue month)
     * that each grant 30 days of selling from redemption. The Context
     * feeds the elapsed-realtime anti-clock-editing anchor. Gates POS
     * selling only — never entry, viewing, or data flows.
     */
    val licenseManager: LicenseManager =
        LicenseManager(application, settingsRepository, sessionRepository, appScope)
}

class StorePosApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        // First line, before anything can throw: capture crash evidence for the developer.
        CrashTrap.install(this)
        super.onCreate()
        container = AppContainer(this)

        // Automatic USD-rate refresh (v1.2-dev.2, owner: «خليه تلقائي كل
        // نص ساعة»): unique periodic work every 30 minutes, network-only.
        // KEEP: an already-scheduled chain survives app updates untouched.
        // The schedule is static by design — RateRefreshWorker itself
        // checks the owner's auto-refresh preference on every run, so the
        // Settings toggle never triggers re-enqueue logic here.
        val rateRefreshRequest =
            PeriodicWorkRequestBuilder<RateRefreshWorker>(30, TimeUnit.MINUTES)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            RateRefreshWorker.UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            rateRefreshRequest
        )

        // Lock semantics (v1.9.2, owner reversed the v1.9 rule: «الدخول
        // المتكرر مزعج جدًا»): with the security switch ON the app locks
        // ONLY when it is closed — cold start (the session's in-memory
        // unlock flag starts false), the task being swiped away
        // (LockOnTaskRemovedService), MainActivity finishing for real, or
        // an explicit logout. There is deliberately NO lifecycle lock
        // here anymore: while the process lives in the background the
        // session stays unlocked, so returning — or coming back from the
        // camera / gallery / share sheet — never asks for the PIN or the
        // fingerprint again.
    }
}
