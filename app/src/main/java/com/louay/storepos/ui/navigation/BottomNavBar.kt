package com.louay.storepos.ui.navigation

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Inventory
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.louay.storepos.ui.designsystem.LocalAnimationsEnabled
import com.louay.storepos.ui.designsystem.LocalSoundEffects
import com.louay.storepos.ui.designsystem.PressSpec
import com.louay.storepos.ui.theme.ThmanyahFamily
import com.louay.storepos.util.SoundEvent
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Wave C task 1 — the hot-sections bottom bar + the owner's signed
 * gesture (plan §«ميزة موقّعة»: long-press → drag → release), with the
 * behavior orders of 2026-11-02 folded in (see the parameters).
 *
 * The bar lives ALONGSIDE the drawer: the drawer keeps tools/settings
 * (dashboard, assistant, calculator, settings) and the bar carries the
 * owner's own ordered pick of 1–5 shortcuts (owner refinement
 * 2026-11-02 — see [BOTTOM_BAR_SHORTCUT_CATALOG] and the [shortcuts]
 * parameter; the factory pick is the original five: the four hot
 * sections plus «المزيد»). Route names are REUSED from [Routes] — no
 * new destination is invented here; «المزيد» is an action, not a
 * destination.
 *
 * Gesture contract (all inside one pointerInput, so tap and drag can
 * never double-fire):
 * - Normal tap: navigates instantly, exactly as the drawer rows do
 *   today (same CLICK sound, same section switch).
 * - Finger held for the wake threshold ([longPressMillis], a Settings
 *   value — 0.3s by default since the owner's 2026-11-02 order,
 *   replacing the original fixed 0.7s) without sliding past touch slop:
 *   the bar WAKES — the indicator pill springs to the pressed section
 *   and the sections near the finger magnify like a Dock lens (unless
 *   the lens is switched off in Settings via [lensEnabled]).
 * - Drag: the selection follows the finger with a spring lag (the
 *   [PressSpec] spring), with one light haptic tick per section
 *   boundary crossed (same [HapticFeedbackType.TextHandleMove] tick the
 *   shared AddButton already uses). With live switching ON
 *   ([liveSwitchEnabled], the default and the owner's order), crossing
 *   into a hot section switches the PAGE immediately, mid-drag;
 *   «المزيد» never fires mid-drag.
 * - Release: on «المزيد» it opens the drawer; on a hot section it
 *   navigates only when live switching is off or the page is not there
 *   yet — releasing on the current section is a no-op, never a
 *   state-resetting re-navigate. A finger lifted before the wake
 *   threshold, or slid off before it, is a plain tap/cancel.
 * - The owner's motion master switch ([LocalAnimationsEnabled]) turns
 *   the lens and the spring lag into instant jumps; the gesture itself,
 *   the tap and the haptics keep working.
 */
private const val DEFAULT_LONG_PRESS_MILLIS = 300L
private const val LENS_MAX_BOOST = 0.30f

/**
 * One shortcut the bar can carry (owner refinement 2026-11-02: the
 * bar's cells are the owner's own ordered pick, not a fixed five).
 * [key] is the storage token: the destination's route, or
 * [BOTTOM_BAR_MORE_KEY] for the drawer action (whose [route] is null).
 * [barLabel] is the SHORT label that fits a bar cell; [fullLabel] is
 * the full name the Settings editor and its picker show.
 */
data class BottomBarShortcut(
    val key: String,
    val route: String?,
    val barLabel: String,
    val fullLabel: String,
    val icon: ImageVector
)

/** Storage token of the «المزيد» drawer action (it has no route). */
const val BOTTOM_BAR_MORE_KEY = "more"

/**
 * Every shortcut the owner may place on the bar: all main destinations
 * (the drawer's own set — labels and icons reused from it) plus the
 * «المزيد» drawer action. Bar labels stay short (a cell is one fifth
 * of the screen at most): «الزبائن والموردون» shortens to «الزبائن»
 * and «لوحة المتابعة» to «المتابعة» on the bar only — the full names
 * stay intact in the drawer and in the Settings editor.
 */
val BOTTOM_BAR_SHORTCUT_CATALOG: List<BottomBarShortcut> = listOf(
    BottomBarShortcut(Routes.POS, Routes.POS, "نقطة البيع", "نقطة البيع", Icons.Filled.PointOfSale),
    BottomBarShortcut(Routes.INVOICES, Routes.INVOICES, "الفواتير", "الفواتير", Icons.Filled.ReceiptLong),
    BottomBarShortcut(Routes.INVENTORY, Routes.INVENTORY, "المخزون", "المخزون", Icons.Filled.Inventory),
    BottomBarShortcut(Routes.CUSTOMERS, Routes.CUSTOMERS, "الزبائن", "الزبائن والموردون", Icons.Filled.People),
    BottomBarShortcut(Routes.DASHBOARD, Routes.DASHBOARD, "المتابعة", "لوحة المتابعة", Icons.Filled.Dashboard),
    BottomBarShortcut(Routes.ASSISTANT, Routes.ASSISTANT, "المساعد", "المساعد الذكي", Icons.Filled.AutoAwesome),
    BottomBarShortcut(Routes.CALCULATOR, Routes.CALCULATOR, "الحاسبة", "الآلة الحاسبة", Icons.Filled.Calculate),
    BottomBarShortcut(Routes.SETTINGS, Routes.SETTINGS, "الإعدادات", "الإعدادات", Icons.Filled.Settings),
    BottomBarShortcut(BOTTOM_BAR_MORE_KEY, null, "المزيد", "المزيد — فتح القائمة الجانبية", Icons.Filled.MoreHoriz)
)

/** The factory bar: the original five shortcuts, in their original order. */
val DEFAULT_BOTTOM_BAR_SHORTCUT_KEYS: List<String> = listOf(
    Routes.POS, Routes.INVOICES, Routes.INVENTORY, Routes.CUSTOMERS, BOTTOM_BAR_MORE_KEY
)

val DEFAULT_BOTTOM_BAR_SHORTCUTS: List<BottomBarShortcut> =
    DEFAULT_BOTTOM_BAR_SHORTCUT_KEYS.map { key ->
        BOTTOM_BAR_SHORTCUT_CATALOG.first { it.key == key }
    }

/** Storage encoding of an ordered shortcut key list (comma-joined keys). */
fun encodeBottomBarShortcutKeys(keys: List<String>): String = keys.joinToString(",")

/**
 * Resolves a stored key string into bar items: unknown tokens drop,
 * duplicates drop, the list caps at 5, and an empty/unusable stored
 * value falls back to the factory five — the bar can never render an
 * empty or broken list from a damaged stored value.
 */
fun decodeBottomBarShortcuts(encoded: String?): List<BottomBarShortcut> {
    val byKey = BOTTOM_BAR_SHORTCUT_CATALOG.associateBy { it.key }
    val resolved = encoded.orEmpty().split(',')
        .map { it.trim() }
        .filter { it in byKey }
        .distinct()
        .take(5)
        .map { byKey.getValue(it) }
    return resolved.ifEmpty { DEFAULT_BOTTOM_BAR_SHORTCUTS }
}

/** Physical slot (0 = leftmost) of a logical item under [isRtl]. */
private fun physicalSlot(logicalIndex: Int, count: Int, isRtl: Boolean): Int =
    if (isRtl) count - 1 - logicalIndex else logicalIndex

/** Logical item index under finger x (px) across a bar [barWidthPx] wide. */
private fun indexAtX(x: Float, barWidthPx: Int, count: Int, isRtl: Boolean): Int {
    if (barWidthPx <= 0) return 0
    val slot = (x / (barWidthPx.toFloat() / count)).toInt().coerceIn(0, count - 1)
    return if (isRtl) count - 1 - slot else slot
}

@Composable
fun HotSectionsBottomBar(
    currentRoute: String?,
    onNavigateToSection: (String) -> Unit,
    onOpenDrawer: () -> Unit,
    modifier: Modifier = Modifier,
    // Bottom-bar customization (Settings → «المظهر», owner orders
    // 2026-11-02), all read LIVE: the shell passes the stored values, so
    // a Settings change reshapes the gesture with no restart.
    liveSwitchEnabled: Boolean = true,
    longPressMillis: Long = DEFAULT_LONG_PRESS_MILLIS,
    lensEnabled: Boolean = true,
    shortcuts: List<BottomBarShortcut> = DEFAULT_BOTTOM_BAR_SHORTCUTS
) {
    val animationsOn = LocalAnimationsEnabled.current
    val sounds = LocalSoundEffects.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // The bar renders the owner's CURRENT shortcut list (1–5 cells);
    // every width/centre/lens computation below follows this live count.
    val items = shortcuts
    val count = items.size

    // The selected cell (owner refinement 2026-11-02): the current
    // route's own cell when the owner placed it on the bar; otherwise
    // the «المزيد» cell when present (destinations reached through the
    // drawer live there); otherwise nothing (-1) — the pill hides and
    // no cell highlights.
    val selectedIndex = when {
        currentRoute != null -> {
            val own = items.indexOfFirst { it.route == currentRoute }
            if (own >= 0) own else items.indexOfFirst { it.route == null }
        }
        else -> -1
    }

    var barWidthPx by remember { mutableIntStateOf(0) }
    var gestureActive by remember { mutableStateOf(false) }
    var pressedIndex by remember { mutableStateOf<Int?>(null) }
    var fingerX by remember { mutableFloatStateOf(0f) }
    var fingerIndex by remember { mutableIntStateOf(0) }

    // The selection the pill/highlight follows: the finger while the
    // gesture is awake, the current section otherwise. The spring is the
    // one PressSpec spring — the visible «lag behind the finger».
    val pillTarget = if (gestureActive) fingerIndex.toFloat() else selectedIndex.toFloat()
    val laggedIndex by animateFloatAsState(
        targetValue = pillTarget,
        animationSpec = if (animationsOn) {
            spring(
                dampingRatio = PressSpec.DampingRatio,
                stiffness = PressSpec.Stiffness
            )
        } else {
            snap()
        },
        label = "bottomNavPill"
    )
    val highlightIndex = if (gestureActive) laggedIndex.roundToInt() else selectedIndex

    val latestNavigate by rememberUpdatedState(onNavigateToSection)
    val latestOpenDrawer by rememberUpdatedState(onOpenDrawer)
    val latestSounds by rememberUpdatedState(sounds)
    // The pointerInput(Unit) block below is created once, so it must
    // read the CURRENT settings through updated state too — a duration
    // or live-switch change in Settings applies to the very next press,
    // not to the gesture machinery of the first composition.
    val latestLiveSwitch by rememberUpdatedState(liveSwitchEnabled)
    val latestLongPressMillis by rememberUpdatedState(longPressMillis)
    // The pointer machinery is created once (pointerInput(Unit)); it
    // reads the CURRENT item list through this updated state, so an
    // edit in Settings (add / remove / reorder) applies to the very
    // next press without restarting anything.
    val latestItems by rememberUpdatedState(items)
    // The pointerInput(Unit) block below is created once, so activate()
    // must read the CURRENT route through updated state — comparing
    // against the captured `currentRoute` parameter would freeze on the
    // route of the first composition and break every later tap.
    val latestCurrentRoute by rememberUpdatedState(currentRoute)

    fun activate(index: Int) {
        val item = latestItems.getOrNull(index) ?: return
        if (item.route != null) {
            if (item.route != latestCurrentRoute) {
                latestSounds(SoundEvent.CLICK)
                latestNavigate(item.route)
            }
        } else {
            latestSounds(SoundEvent.CLICK)
            latestOpenDrawer()
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { barWidthPx = it.width }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val downIndex = indexAtX(
                        down.position.x, size.width, latestItems.size, isRtl
                    )
                    pressedIndex = downIndex
                    fingerX = down.position.x
                    fingerIndex = downIndex
                    val touchSlop = viewConfiguration.touchSlop
                    var woke = false
                    // Phase 1 — wait for the wake threshold (the owner's
                    // Settings duration, 0.3s by default). A lift before
                    // it is a tap; a slide past touch slop cancels. All
                    // decisions read the tracked pointer's own change
                    // (never the event's aggregate type), so a second
                    // finger cannot hijack the gesture.
                    val timedOut = withTimeoutOrNull(latestLongPressMillis) {
                        var done = false
                        while (!done) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: continue
                            when {
                                change.previousPressed && !change.pressed && !change.isConsumed -> {
                                    // Plain tap, only if the finger is
                                    // still on the pressed cell.
                                    if (indexAtX(
                                            change.position.x, size.width,
                                            latestItems.size, isRtl
                                        ) == downIndex
                                    ) {
                                        activate(downIndex)
                                    }
                                    done = true
                                }
                                // Up already consumed elsewhere: a cancel, not a tap.
                                change.previousPressed && !change.pressed -> {
                                    done = true // cancelled: no navigation
                                }
                                !change.isConsumed &&
                                    change.position != change.previousPosition &&
                                    (abs(change.position.x - down.position.x) > touchSlop ||
                                        abs(change.position.y - down.position.y) > touchSlop) -> {
                                    done = true // pre-wake slide: cancel
                                }
                            }
                        }
                        false // returned only when the loop ended early
                    }
                    // withTimeoutOrNull returns null on timeout (the wake)
                    // and false when phase 1 ended early (tap/cancel).
                    woke = timedOut == null
                    if (woke) {
                        gestureActive = true
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        // Phase 2 — drag until release/cancel.
                        var dragging = true
                        while (dragging) {
                            val event = awaitPointerEvent()
                            // A fresh Press for another pointer means our
                            // gesture already ended (release exactly on
                            // the wake boundary) and a new one began:
                            // end without navigating rather than swallow
                            // the new gesture's events forever.
                            if (event.type == PointerEventType.Press &&
                                event.changes.any { it.id != down.id }
                            ) {
                                dragging = false
                                continue
                            }
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: continue
                            when {
                                change.previousPressed && !change.pressed && !change.isConsumed -> {
                                    // Release. With live switching the page
                                    // is usually already under the finger, so
                                    // activate() no-ops on hot routes; on
                                    // «المزيد» it opens the drawer; with
                                    // live switching OFF this is the classic
                                    // navigate-on-release.
                                    activate(fingerIndex)
                                    dragging = false
                                }
                                // Up already consumed elsewhere: a cancel, not a release-navigate.
                                change.previousPressed && !change.pressed -> {
                                    dragging = false
                                }
                                !change.isConsumed &&
                                    change.position != change.previousPosition -> {
                                    change.consume()
                                    fingerX = change.position.x
                                    val next = indexAtX(
                                        change.position.x, size.width,
                                        latestItems.size, isRtl
                                    )
                                    if (next != fingerIndex) {
                                        fingerIndex = next
                                        haptics.performHapticFeedback(
                                            HapticFeedbackType.TextHandleMove
                                        )
                                        // Live switching (owner order
                                        // 2026-11-02): crossing into a HOT
                                        // section switches the page NOW,
                                        // mid-drag — activate() already
                                        // no-ops when that route is current,
                                        // so crossing back home stays
                                        // silent. «المزيد» (route == null)
                                        // NEVER fires here: it opens the
                                        // drawer on release only.
                                        if (latestLiveSwitch &&
                                            latestItems.getOrNull(next)?.route != null
                                        ) {
                                            activate(next)
                                        }
                                    }
                                }
                            }
                        }
                        gestureActive = false
                    }
                    pressedIndex = null
                }
            }
    ) {
        // Indicator pill: rides the lagged selection; hidden only when
        // no section is current (should not happen on section screens).
        if (selectedIndex >= 0 || gestureActive) {
            val itemWidthPx = if (barWidthPx > 0) barWidthPx.toFloat() / count else 0f
            val pillWidthPx = itemWidthPx * 0.88f
            // NO manual RTL inversion here. The placement chain is
            // already direction-aware: align(CenterStart) anchors to
            // the start edge (physical right in RTL) and offset{} is
            // rtlAware (placeRelative), so in RTL the framework maps
            // this offset as pillLeft = (W - pillWidth) - pillX —
            // exactly the mirror that turns a LOGICAL index into the
            // physical slot of that same logical cell. Feeding
            // laggedIndex straight through therefore seats the pill on
            // the logical cell in BOTH directions; the old slotFloat
            // inversion inverted a second time on top of the
            // framework's mirror, so the pill slid opposite the finger
            // and rested on the mirrored cell in RTL.
            val pillX = (laggedIndex * itemWidthPx + (itemWidthPx - pillWidthPx) / 2f)
                .coerceAtLeast(0f)
            Box(
                Modifier
                    .offset { IntOffset(pillX.roundToInt(), 0) }
                    .size(
                        width = with(density) { pillWidthPx.toDp() },
                        height = 56.dp
                    )
                    .align(Alignment.CenterStart)
                    .clip(RoundedCornerShape(28.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer)
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .height(72.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEachIndexed { index, item ->
                val isHighlighted = index == highlightIndex
                // Dock lens: cells near the finger grow up to +30% while
                // the gesture is awake (flat 1f when motion is off or the
                // owner's lens switch is off); a merely-pressed cell
                // whispers with the PressSpec card scale until the bar
                // wakes.
                val itemCenterX = if (barWidthPx > 0) {
                    val itemWidthPx = barWidthPx.toFloat() / count
                    physicalSlot(index, count, isRtl) * itemWidthPx + itemWidthPx / 2f
                } else {
                    0f
                }
                val distanceCells = if (barWidthPx > 0) {
                    abs(fingerX - itemCenterX) / (barWidthPx.toFloat() / count)
                } else {
                    Float.MAX_VALUE
                }
                val lensScale = if (gestureActive && animationsOn && lensEnabled) {
                    1f + LENS_MAX_BOOST * (1f - (distanceCells / 1.5f)).coerceIn(0f, 1f)
                } else {
                    1f
                }
                val pressScale = if (pressedIndex == index && !gestureActive) {
                    PressSpec.Card
                } else {
                    1f
                }
                Column(
                    Modifier
                        .weight(1f)
                        // 1.5 Stage C (committee, navigation): per-cell
                        // TalkBack semantics. The bar's touch layer is
                        // one custom gesture surface, so without this
                        // each destination is unreachable by screen
                        // reader; every cell now exposes its label, its
                        // selected state, and an activation action that
                        // runs the very same activate() as a tap.
                        .semantics(mergeDescendants = true) {
                            contentDescription = item.barLabel
                            selected = index == selectedIndex
                            onClick(label = item.barLabel) {
                                activate(index)
                                true
                            }
                        }
                        .graphicsLayer {
                            val s = lensScale * pressScale
                            scaleX = s
                            scaleY = s
                        },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        item.icon,
                        contentDescription = item.barLabel,
                        modifier = Modifier.size(24.dp),
                        tint = if (isHighlighted) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    Spacer(Modifier.size(2.dp))
                    Text(
                        item.barLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = ThmanyahFamily
                        ),
                        fontWeight = if (isHighlighted) {
                            FontWeight.Bold
                        } else {
                            FontWeight.SemiBold
                        },
                        color = if (isHighlighted) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1
                    )
                }
            }
        }
    }
}
