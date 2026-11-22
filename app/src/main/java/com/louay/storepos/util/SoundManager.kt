package com.louay.storepos.util

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.louay.storepos.R
import com.louay.storepos.data.session.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The operation-sound taxonomy. Every event maps to one file in each of
 * the three bundled sound packs (see [SoundManager]); the owner picks a
 * PACK in Settings («الأصوات») instead of per-event variants.
 */
enum class SoundEvent(val label: String) {
    CLICK("نقرات التنقّل والأزرار"),
    ADD_TO_CART("إضافة منتج إلى السلة"),
    SALE_COMPLETE("إتمام البيع (صوت الكاشير)"),
    PAYMENT("تسديد دفعة / استلام مبلغ"),
    DELETE("حذف عنصر"),
    ERROR("تنبيه خطأ"),
    SCAN("مسح باركود ناجح"),
    PRINT("إرسال إلى الطباعة"),
    BACKUP_DONE("اكتمال النسخة الاحتياطية"),
    UNLOCK("فتح القفل بنجاح")
}

/**
 * Operation sounds (v1.2). A SoundPool preloaded with REAL audio files
 * — three packs of CC0 recordings, loudness-normalized to −14 LUFS
 * (see `app/SOUNDS_SOURCES.md` for per-file sources and licensing).
 * This replaces the v1.10 runtime-synthesized tones, which the owner
 * judged «تافهة».
 *
 * Pack A (index 0, «احترافية هادئة») = `R.raw.snd_a_*` (Kenney, res/raw);
 * Pack B (index 1, «كاشير كلاسيكية») = `R.raw.snd_b_*` (Kenney, res/raw);
 * Pack C (index 2, «واقعية», 1.4-dev.7) = `R.raw.snd_c_*` — REAL
 * recorded sounds (scanner beep, register drawer + coins, printer
 * burst, crumple, latch…) from CC0/public-domain sources, shipped as
 * base64 text under app/sounds-b64 and decoded at build time into a
 * generated res dir (see app/build.gradle.kts), because the push
 * pipeline carries UTF-8 text only.
 * The files are referenced by explicit R ids below, so they are part of
 * the compiled resource table and R8 cannot shrink them away.
 *
 * Playback contract: [play] is fire-and-forget — it never suspends,
 * never blocks the caller's action, and silently no-ops when the
 * master switch is off or the pool has not finished loading a sample.
 * Sounds ride the MEDIA stream: the OS mute/volume behavior is
 * respected, never fought.
 */
class SoundManager(
    context: Context,
    private val settingsRepository: SettingsRepository,
    scope: CoroutineScope
) {
    private val appContext = context.applicationContext

    private val pool: SoundPool = SoundPool.Builder()
        .setMaxStreams(4)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    /** SoundPool ids per pack: [event][packIndex]. Loaded once at init. */
    private val soundIds: Map<SoundEvent, IntArray> = SoundEvent.entries.associateWith { event ->
        PACK_RESOURCES.getValue(event).map { resId -> pool.load(appContext, resId, 1) }.toIntArray()
    }

    @Volatile
    private var masterOn = true

    /** Currently selected pack (0 = A, 1 = B, 2 = C «واقعية»). */
    @Volatile
    private var currentPack = 0

    init {
        scope.launch { settingsRepository.soundEnabled.collect { masterOn = it } }
        scope.launch {
            settingsRepository.soundPack.collect { currentPack = it.coerceIn(0, PACK_COUNT - 1) }
        }
    }

    /** Plays [event] from the currently selected pack. Non-blocking; safe from any thread. */
    fun play(event: SoundEvent) {
        if (!masterOn) return
        val id = soundIds[event]?.getOrNull(currentPack) ?: return
        runCatching { pool.play(id, 0.9f, 0.9f, 1, 0, 1f) }
    }

    /** Settings preview: plays [event] in the currently selected pack, even when muted per-master. */
    fun preview(event: SoundEvent) {
        val id = soundIds[event]?.getOrNull(currentPack) ?: return
        runCatching { pool.play(id, 1f, 1f, 1, 0, 1f) }
    }

    companion object {
        /** Number of bundled packs; indexes match SettingsRepository.soundPack. */
        const val PACK_COUNT = 3

        /** Arabic pack names in Settings order. */
        val PACK_LABELS = listOf("احترافية هادئة", "كاشير كلاسيكية", "واقعية")

        /** Explicit R.raw ids per event, in pack order (A, B, C). */
        private val PACK_RESOURCES: Map<SoundEvent, List<Int>> = mapOf(
            SoundEvent.CLICK to listOf(R.raw.snd_a_click, R.raw.snd_b_click, R.raw.snd_c_click),
            SoundEvent.ADD_TO_CART to listOf(R.raw.snd_a_add_to_cart, R.raw.snd_b_add_to_cart, R.raw.snd_c_add_to_cart),
            SoundEvent.SALE_COMPLETE to listOf(R.raw.snd_a_sale_complete, R.raw.snd_b_sale_complete, R.raw.snd_c_sale_complete),
            SoundEvent.PAYMENT to listOf(R.raw.snd_a_payment, R.raw.snd_b_payment, R.raw.snd_c_payment),
            SoundEvent.DELETE to listOf(R.raw.snd_a_delete, R.raw.snd_b_delete, R.raw.snd_c_delete),
            SoundEvent.ERROR to listOf(R.raw.snd_a_error, R.raw.snd_b_error, R.raw.snd_c_error),
            SoundEvent.SCAN to listOf(R.raw.snd_a_scan, R.raw.snd_b_scan, R.raw.snd_c_scan),
            SoundEvent.PRINT to listOf(R.raw.snd_a_print, R.raw.snd_b_print, R.raw.snd_c_print),
            SoundEvent.BACKUP_DONE to listOf(R.raw.snd_a_backup_done, R.raw.snd_b_backup_done, R.raw.snd_c_backup_done),
            SoundEvent.UNLOCK to listOf(R.raw.snd_a_unlock, R.raw.snd_b_unlock, R.raw.snd_c_unlock)
        )
    }
}
