package com.louay.storepos.util

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.louay.storepos.MainActivity
import com.louay.storepos.R

/**
 * Home-screen identity (v1.9.2): a PINNED SHORTCUT wearing the shop's own
 * name and logo.
 *
 * Platform honesty (explained to the owner before building this): Android
 * cannot rewrite an installed app's launcher label or icon with user
 * content — activity-alias labels/icons are static resources baked into
 * the APK — so the app-drawer entry keeps the StorePOS identity forever.
 * What the platform DOES allow is this: a pinned shortcut on the home
 * screen with HIS name as its label and HIS logo as its icon, opening the
 * app directly. That is what this object builds, updates after name/logo
 * changes, and offers in Settings.
 */
object ShopShortcut {

    /** Stable id: pinning again / updating targets the same shortcut. */
    const val SHORTCUT_ID = "storepos_shop"

    private const val FALLBACK_LABEL = "متجري POS"
    private const val ICON_SIZE_PX = 192

    /** True when the current launcher accepts pinned-shortcut requests. */
    fun isSupported(context: Context): Boolean =
        ShortcutManagerCompat.isRequestPinShortcutSupported(context)

    /** The shortcut label: the shop's name, gracefully truncated; fallback when blank. */
    private fun labelFor(storeName: String): String {
        val name = storeName.trim()
        if (name.isEmpty()) return FALLBACK_LABEL
        return if (name.length > 25) name.take(24).trimEnd() + "…" else name
    }

    private fun buildInfo(context: Context, storeName: String, logoBitmap: Bitmap?): ShortcutInfoCompat {
        val fullName = storeName.trim().ifEmpty { FALLBACK_LABEL }
        val icon = if (logoBitmap != null) {
            IconCompat.createWithBitmap(logoBitmap)
        } else {
            IconCompat.createWithBitmap(renderBrandIconBitmap(context))
        }
        val intent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
        }
        return ShortcutInfoCompat.Builder(context, SHORTCUT_ID)
            .setShortLabel(labelFor(storeName))
            .setLongLabel(fullName)
            .setIcon(icon)
            .setIntent(intent)
            .build()
    }

    /**
     * Asks the launcher to pin the shortcut (the system shows its own
     * confirmation UI). Returns false when the launcher refuses outright.
     */
    fun requestPin(context: Context, storeName: String, logoBitmap: Bitmap?): Boolean =
        runCatching {
            ShortcutManagerCompat.requestPinShortcut(context, buildInfo(context, storeName, logoBitmap), null)
        }.getOrDefault(false)

    /**
     * Best-effort refresh of an already-pinned shortcut after the store
     * name or logo changes. Silent by design: a launcher that doesn't
     * know the id (never pinned, or removed by the owner) just says no.
     */
    fun update(context: Context, storeName: String, logoBitmap: Bitmap?) {
        runCatching {
            ShortcutManagerCompat.updateShortcuts(context, listOf(buildInfo(context, storeName, logoBitmap)))
        }
    }

    /**
     * The StorePOS launcher icon rendered to a bitmap (deep-ink background
     * + gold-bag foreground, the adaptive-icon pair) — the shortcut's icon
     * when the owner has no logo of his own.
     */
    fun renderBrandIconBitmap(context: Context): Bitmap {
        val bitmap = Bitmap.createBitmap(ICON_SIZE_PX, ICON_SIZE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        listOf(R.drawable.ic_launcher_background, R.drawable.ic_launcher_foreground).forEach { resId ->
            ContextCompat.getDrawable(context, resId)?.let { drawable ->
                drawable.setBounds(0, 0, ICON_SIZE_PX, ICON_SIZE_PX)
                drawable.draw(canvas)
            }
        }
        return bitmap
    }
}
