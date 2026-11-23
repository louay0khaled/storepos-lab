package com.louay.storepos.ui.navigation

import android.content.Intent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Inventory
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.louay.storepos.AppContainer
import com.louay.storepos.data.session.AppTheme
import com.louay.storepos.data.session.LicenseStatus
import com.louay.storepos.data.session.SettingsRepository
import com.louay.storepos.ui.auth.AuthScreen
import com.louay.storepos.ui.calculator.CalculatorScreen
import com.louay.storepos.ui.designsystem.AnimatedIconButton
import com.louay.storepos.ui.designsystem.AppDialog
import com.louay.storepos.ui.designsystem.BrandMark
import com.louay.storepos.ui.designsystem.LocalAnimationsEnabled
import com.louay.storepos.ui.designsystem.LocalSoundEffects
import com.louay.storepos.ui.designsystem.LogoImage
import com.louay.storepos.ui.designsystem.animatedPress
import com.louay.storepos.ui.designsystem.warmShadow
import com.louay.storepos.ui.theme.LocalAppTheme
import com.louay.storepos.ui.theme.ThmanyahFamily
import com.louay.storepos.ui.theme.ThmanyahShopNameFamily
import com.louay.storepos.ui.designsystem.rememberAppVersionName
import com.louay.storepos.ui.customers.CustomerDetailScreen
import com.louay.storepos.ui.customers.CustomersScreen
import com.louay.storepos.ui.customers.SupplierDetailScreen
import com.louay.storepos.ui.dashboard.DashboardScreen
import com.louay.storepos.ui.inventory.CategoriesScreen
import com.louay.storepos.ui.inventory.InventoryScreen
import com.louay.storepos.ui.invoice.InvoiceScreen
import com.louay.storepos.ui.invoice.ReturnScreen
import com.louay.storepos.ui.pos.PosScreen
import com.louay.storepos.ui.product.ProductEditScreen
import com.louay.storepos.ui.invoices.InvoicesScreen
import com.louay.storepos.ui.purchases.PurchaseCreateScreen
import com.louay.storepos.ui.purchases.PurchaseDetailScreen
import com.louay.storepos.ui.settings.SettingsDeepLink
import com.louay.storepos.ui.settings.SettingsScreen
import com.louay.storepos.ui.settings.SettingsSectionId
import com.louay.storepos.ui.theme.GlassBackdrop
import com.louay.storepos.update.UpdatePromptHost
import com.louay.storepos.util.CrashTrap
import kotlinx.coroutines.launch

object Routes {
    const val POS = "pos"
    const val DASHBOARD = "dashboard"
    const val INVENTORY = "inventory"
    const val CATEGORIES = "categories"
    const val CUSTOMERS = "customers"
    const val INVOICES = "invoices"
    const val PURCHASE_CREATE = "purchase_create"
    const val PURCHASE = "purchase/{purchaseId}"
    const val CALCULATOR = "calculator"
    const val SETTINGS = "settings"
    const val ASSISTANT = "assistant"
    const val PRODUCT_EDIT = "product_edit/{productId}"
    const val PRODUCT_IMPORT = "product_import"
    const val CUSTOMER_DETAIL = "customer/{customerId}"
    // Wave C task 3: full supplier detail screen, paralleling the customer one.
    const val SUPPLIER_DETAIL = "supplier/{supplierId}"
    const val INVOICE = "invoice/{invoiceId}"
    const val REFUND = "return/{invoiceId}"

    fun productEdit(productId: Long = -1L) = "product_edit/$productId"
    fun customerDetail(customerId: Long) = "customer/$customerId"
    fun supplierDetail(supplierId: Long) = "supplier/$supplierId"
    fun invoice(invoiceId: Long) = "invoice/$invoiceId"
    fun purchase(purchaseId: Long) = "purchase/$purchaseId"
    fun refund(invoiceId: Long) = "return/$invoiceId"
}

/** The main sections living behind the drawer (POS is home; المشتريات joined in v1.2-dev.4). */
private data class Section(val route: String, val label: String, val icon: ImageVector)

private val SECTIONS = listOf(
    Section(Routes.POS, "نقطة البيع", Icons.Filled.PointOfSale),
    Section(Routes.DASHBOARD, "لوحة المتابعة", Icons.Filled.Dashboard),
    Section(Routes.INVENTORY, "المخزون", Icons.Filled.Inventory),
    Section(Routes.CUSTOMERS, "الزبائن والموردون", Icons.Filled.People),
    Section(Routes.INVOICES, "الفواتير", Icons.Filled.ReceiptLong),
    Section(Routes.ASSISTANT, "المساعد الذكي", Icons.Filled.AutoAwesome),
    Section(Routes.CALCULATOR, "الآلة الحاسبة", Icons.Filled.Calculate),
    Section(Routes.SETTINGS, "الإعدادات", Icons.Filled.Settings)
)

private val SECTION_ROUTES = SECTIONS.map { it.route }.toSet()

/** Drawer grouping (v3 blueprint): destinations read as three quiet groups. */
private data class SectionGroup(val title: String, val routes: List<String>)

private val SECTION_GROUPS = listOf(
    SectionGroup("البيع", listOf(Routes.POS, Routes.INVOICES)),
    SectionGroup("المحل", listOf(Routes.INVENTORY, Routes.CUSTOMERS, Routes.DASHBOARD)),
    SectionGroup("أدوات", listOf(Routes.ASSISTANT, Routes.CALCULATOR, Routes.SETTINGS))
)

/**
 * Session gate: loading → fake auth → main app. The session lives in
 * DataStore, so the gate survives process death.
 *
 * Security gate (v1.9; semantics v1.9.2): with the Settings master switch
 * ON (and a PIN set), entry demands authentication whenever this process
 * has not been unlocked. The session lock()s only when the app is CLOSED —
 * cold start (the in-memory flag starts false), Recents task swipe
 * (LockOnTaskRemovedService), a real MainActivity finish, or an explicit
 * logout — never on mere backgrounding (the v1.9 lock-on-every-exit rule
 * was reversed by the owner as too annoying). With the switch OFF the gate
 * behaves exactly as it always did (the persisted loggedIn flag decides).
 *
 * This root also renders the active identity's backdrop.
 */
@Composable
fun AppRoot(container: AppContainer) {
    val session by container.sessionRepository.session
        .collectAsStateWithLifecycle(initialValue = null)
    val onboardingSeen by container.settingsRepository.onboardingSeen
        .collectAsStateWithLifecycle(initialValue = false)
    // 1.5 flow sprint: «ابدأ فوراً» — setup answered by skipping; the
    // identity is demanded at the first print/share/activation instead.
    val setupSkipped by container.settingsRepository.setupSkipped
        .collectAsStateWithLifecycle(initialValue = false)
    val securityEnabled by container.settingsRepository.securityEnabled
        .collectAsStateWithLifecycle(initialValue = false)
    val animationsEnabled by container.settingsRepository.animationsEnabled
        .collectAsStateWithLifecycle(initialValue = true)
    val unlockedInProcess by container.sessionRepository.unlockedInProcess
        .collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    val current = session
    val needsSetup = current != null && !current.hasProfile && !setupSkipped
    val lockedByFlag = current != null && current.hasProfile && !current.loggedIn
    val lockedBySecurity = current != null && current.hasProfile &&
        securityEnabled && current.pin.isNotEmpty() && !unlockedInProcess
    Box(Modifier.fillMaxSize()) {
        GlassBackdrop(modifier = Modifier.fillMaxSize())
        CompositionLocalProvider(
            // v1.10: the shared motion/sound system roots here — wrappers
            // app-wide read the owner's masters + the sound sink from these.
            LocalAnimationsEnabled provides animationsEnabled,
            LocalSoundEffects provides { event -> container.soundManager.play(event) }
        ) {
            when {
                current == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                // Cinematic onboarding (commercial v1.1.1): a genuine fresh
                // install — no profile yet and the intro never seen — meets
                // the presentation FIRST; finishing or skipping it lands on
                // the profile setup below, then POS.
                // The gate needs «no profile», so returning/upgrading users
                // (who always have one) can never reach it, and the lock
                // branches are untouched (onboarding precedes any PIN by
                // construction).
                current != null && !current.hasProfile && !onboardingSeen ->
                    com.louay.storepos.ui.onboarding.OnboardingScreen(
                        onFinished = {
                            scope.launch { container.settingsRepository.markOnboardingSeen() }
                        }
                    )
                needsSetup || lockedByFlag || lockedBySecurity -> AuthScreen(container)
                // 1.5 flow sprint: the backup-folder step LEFT session
                // one (committee) — it now lives as a contextual card on
                // the Dashboard until answered (BackupFolderIntroScreen
                // is hosted there), so nothing stands between setup and
                // the shell anymore.
                else -> MainShell(container)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainShell(container: AppContainer) {
    // 1.5 flow sprint: seed the built-in demo set once, the first time
    // the shell is entered with a genuinely empty shop (the seeder
    // re-checks the persisted decision itself; this effect only fires
    // while the decision is untaken and both counts read zero).
    val demoSeeded by container.settingsRepository.demoSeeded
        .collectAsStateWithLifecycle(initialValue = false)
    val productCount by container.storeRepository.observeProductCount()
        .collectAsStateWithLifecycle(initialValue = -1)
    val customerCount by container.storeRepository.observeCustomerCount()
        .collectAsStateWithLifecycle(initialValue = -1)
    LaunchedEffect(demoSeeded, productCount, customerCount) {
        if (!demoSeeded && productCount == 0 && customerCount == 0) {
            runCatching { container.demoData.seedIfNeeded() }
        }
    }

    // 1.5 Stage C2: the in-app updater's prompt host (throttled silent
    // check on shell entry; renders only when an update is offered).
    // The updater is detachable: this call + the update package are
    // the whole feature.
    UpdatePromptHost(container)

    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val onSection = currentRoute in SECTION_ROUTES
    val section = SECTIONS.firstOrNull { it.route == currentRoute }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val session by container.sessionRepository.session
        .collectAsStateWithLifecycle(initialValue = null)
    // 1.5.2 (committee item 7): the drawer's brand card carries a QUIET
    // trial line — only while trialing or expired, never for subscribers.
    val licenseStatus by container.licenseManager.state
        .collectAsStateWithLifecycle()
    // Bottom-bar customization (Settings → «المظهر», owner orders
    // 2026-11-02), collected live so a Settings change re-shapes the
    // bar / its gesture with no app restart.
    val bottomBarVisible by container.settingsRepository.bottomBarVisible
        .collectAsStateWithLifecycle(initialValue = true)
    val bottomBarLiveSwitch by container.settingsRepository.bottomBarLiveSwitch
        .collectAsStateWithLifecycle(initialValue = true)
    val bottomBarLongPressMs by container.settingsRepository.bottomBarLongPressMs
        .collectAsStateWithLifecycle(
            initialValue = SettingsRepository.DEFAULT_BOTTOM_BAR_LONG_PRESS_MS
        )
    val bottomBarLensEnabled by container.settingsRepository.bottomBarLensEnabled
        .collectAsStateWithLifecycle(initialValue = true)
    // The owner's ordered bar shortcuts (2026-11-02 refinement),
    // stored as one encoded string and resolved against the catalog
    // here — the bar itself stays a pure function of the list.
    val bottomBarShortcutsEncoded by container.settingsRepository.bottomBarShortcutsEncoded
        .collectAsStateWithLifecycle(initialValue = "")
    val context = LocalContext.current
    val appVersion = rememberAppVersionName()

    // v3 shell: solid TONAL chrome — the scaffold and top bar sit on the
    // identity background and the drawer is a tonal sheet with an inverse
    // brand block.

    // Feed the crash trap: the current route pattern is the single most useful
    // clue in a report (e.g. it names the screen that was open when things died).
    LaunchedEffect(currentRoute) {
        CrashTrap.lastRoute = currentRoute
    }

    // If the previous session left crash evidence, offer to share it — once.
    var crashReport by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        crashReport = CrashTrap.pendingReport(context)
    }
    crashReport?.let { report ->
        AppDialog(
            onDismissRequest = {
                CrashTrap.clearPending(context)
                crashReport = null
            },
            title = "حدث عطل في آخر جلسة",
            message = report.lines().take(6).joinToString("\n"),
            confirmText = "إرسال التقرير للمطوّر",
            onConfirm = {
                val intent = CrashTrap.shareIntent(context, report)
                context.startActivity(Intent.createChooser(intent, "إرسال التقرير للمطوّر"))
                CrashTrap.clearPending(context)
                crashReport = null
            },
            dismissText = "تجاهل",
            onDismiss = {
                CrashTrap.clearPending(context)
                crashReport = null
            }
        )
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        // Owner orders (2026-11-02): the drawer NEVER opens by a screen
        // swipe — the edge drag fought the bottom bar's own slide
        // gesture. It opens from its buttons only: the top-bar menu
        // button and the bar's «المزيد» cell. But once OPEN it must
        // dismiss like any drawer (refinement, same day): a tap on the
        // empty scrim area beside it, or a swipe back toward the edge
        // it came from. So gestures are enabled exactly while the
        // drawer is open and disabled while it is closed — closed ⇒ no
        // gesture can open it; open ⇒ scrim tap + close-swipe work.
        // Rows inside still close it on tap.
        gesturesEnabled = drawerState.isOpen,
        drawerContent = {
            ModalDrawerSheet(
                // Material3 names this `drawerContainerColor` (NOT `containerColor`
                // like Scaffold/TopAppBar) — the wrong name failed overload
                // resolution for the whole call in v1.7's first CI runs.
                // v4: a CREAM sheet (the app background) with the v4 card
                // radius on its free edge.
                drawerContainerColor = MaterialTheme.colorScheme.background,
                drawerShape = RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp)
            ) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                // Brand block (v4): a DEEP-EARTH CARD floating on the cream —
                // inverse-surface at 28dp radius with a warm shadow — carrying
                // the OWNER'S LOGO in a paper disc (v1.9: his brand leads his
                // drawer; the app brand mark is only the no-logo fallback),
                // the store name in Baloo (inverseOnSurface), and the phone
                // in the amber-light inversePrimary.
                val brandShape = RoundedCornerShape(28.dp)
                Box(
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 16.dp)
                        .fillMaxWidth()
                        .warmShadow(10.dp, brandShape, MaterialTheme.colorScheme.inverseSurface)
                        .clip(brandShape)
                        .background(MaterialTheme.colorScheme.inverseSurface)
                ) {
                    Row(
                        Modifier.padding(horizontal = 20.dp, vertical = 20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surface),
                            contentAlignment = Alignment.Center
                        ) {
                            val logoPath = session?.logoPath.orEmpty()
                            if (logoPath.isNotBlank()) {
                                LogoImage(
                                    path = logoPath,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(CircleShape)
                                )
                            } else {
                                BrandMark(
                                    Modifier.size(30.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Spacer(Modifier.size(14.dp))
                        Column {
                            Text(
                                session?.storeName?.ifBlank { "متجري" } ?: "متجري",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.inverseOnSurface,
                                // dev.6: the shop name is the ONE text
                                // in the app set in Thmanyah Black.
                                fontFamily = ThmanyahShopNameFamily,
                                fontWeight = FontWeight.Normal,
                                maxLines = 1
                            )
                            if (!session?.ownerPhone.isNullOrBlank()) {
                                Text(
                                    session?.ownerPhone ?: "",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.inversePrimary
                                )
                            }
                            // 1.5.2 (committee item 7): a QUIET license line —
                            // shown only while trialing or after expiry;
                            // subscribers never see it.
                            when (val ls = licenseStatus) {
                                is LicenseStatus.Trial -> Text(
                                    "الفترة التجريبية — تبقّى ${ls.daysLeft} يوم",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.inversePrimary
                                )
                                is LicenseStatus.Expired -> Text(
                                    "انتهت الفترة التجريبية — التفعيل من الإعدادات",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.error
                                )
                                else -> Unit
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                val sounds = LocalSoundEffects.current
                SECTION_GROUPS.forEach { group ->
                    Text(
                        group.title,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = ThmanyahFamily,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 6.dp)
                    )
                    group.routes.forEach { route ->
                        val item = SECTIONS.first { it.route == route }
                        DrawerRow(
                            item = item,
                            selected = currentRoute == item.route,
                            onClick = {
                                sounds(com.louay.storepos.util.SoundEvent.CLICK)
                                scope.launch { drawerState.close() }
                                navController.navigateToSection(item.route)
                            }
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                }
                Spacer(Modifier.height(8.dp))
                Column(Modifier.padding(horizontal = 28.dp, vertical = 16.dp)) {
                    Text(
                        "متجري POS — الإصدار $appVersion",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "طُوِّر بواسطة لؤي خالد",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                }
            }
        }
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            // Wave C task 1: the hot-sections bar rides alongside the
            // drawer (which keeps tools/settings); it shows on section
            // screens only, so detail screens keep their full height.
            // Scaffold's content padding already lifts screen content
            // above the bar, including the POS sticky checkout strip.
            // The owner's «إظهار الشريط السفلي» switch (2026-11-02)
            // hides it entirely — navigation is then drawer-only.
            bottomBar = {
                if (onSection && bottomBarVisible) {
                    HotSectionsBottomBar(
                        currentRoute = currentRoute,
                        onNavigateToSection = { route ->
                            navController.navigateToSection(route)
                        },
                        onOpenDrawer = { scope.launch { drawerState.open() } },
                        liveSwitchEnabled = bottomBarLiveSwitch,
                        longPressMillis = bottomBarLongPressMs,
                        lensEnabled = bottomBarLensEnabled,
                        shortcuts = decodeBottomBarShortcuts(bottomBarShortcutsEncoded)
                    )
                }
            },
            topBar = {
                if (onSection && section != null) {
                    // Round 3 (2026-11-23): under EXPRESSIVE the section
                    // title grows to a bold headline in the signature
                    // blue — one bar, every screen. Other identities
                    // keep the current quiet title.
                    val expressiveBar = LocalAppTheme.current == AppTheme.EXPRESSIVE
                    TopAppBar(
                        title = {
                            Text(
                                section.label,
                                style = if (expressiveBar) MaterialTheme.typography.headlineSmall
                                else MaterialTheme.typography.titleLarge,
                                fontWeight = if (expressiveBar) FontWeight.ExtraBold else FontWeight.Normal
                            )
                        },
                        navigationIcon = {
                            AnimatedIconButton(onClick = { scope.launch { drawerState.open() } }) {
                                Icon(Icons.Filled.Menu, contentDescription = "القائمة")
                            }
                        },
                        actions = {
                            if (section.route != Routes.CALCULATOR) {
                                AnimatedIconButton(
                                    onClick = { navController.navigateToSection(Routes.CALCULATOR) }
                                ) {
                                    Icon(Icons.Filled.Calculate, contentDescription = "الآلة الحاسبة")
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background,
                            titleContentColor = if (expressiveBar) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface,
                            navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                            actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                }
            }
        ) { padding ->
            AppNavHost(container, navController, Modifier.padding(padding))
        }
    }
}

/**
 * One drawer destination (v4): a 52dp row whose selected state is the
 * PEACH primary-container PILL with terracotta icon + Baloo Bold text;
 * unselected rows read warm brown. 24dp icon, spring press, no ripple
 * wash (the pill + press carry the feedback, with the CLICK sound fired
 * by the caller).
 */
@Composable
private fun DrawerRow(item: Section, selected: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    // 1.5.2 (committee item 7): the AI assistant is a core feature, so its
    // row stays softly featured (peach wash + terracotta icon) even when
    // unselected — inside the theme tokens, no off-system colour.
    val featured = item.route == Routes.ASSISTANT
    Row(
        modifier = Modifier
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .fillMaxWidth()
            .height(52.dp)
            .clip(CircleShape)
            .background(
                when {
                    selected -> MaterialTheme.colorScheme.primaryContainer
                    featured -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    else -> Color.Transparent
                }
            )
            .animatedPress(interaction, pressedScale = com.louay.storepos.ui.designsystem.PressSpec.Card)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            item.icon,
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = if (selected || featured) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.size(14.dp))
        Text(
            item.label,
            style = MaterialTheme.typography.titleSmall.copy(fontFamily = ThmanyahFamily),
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
            color = if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurface
        )
    }
}

/** Tab-style section switching: POS stays the start destination, state is saved/restored. */
private fun NavHostController.navigateToSection(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun AppNavHost(
    container: AppContainer,
    navController: NavHostController,
    modifier: Modifier = Modifier
) {
    // v3 transitions (design spec): fade + a subtle ~24dp horizontal
    // slide, 280ms. The owner's motion master switch degrades every spec
    // to instant — no slide, no fade duration.
    val animationsOn = LocalAnimationsEnabled.current
    NavHost(
        navController = navController,
        startDestination = Routes.POS,
        modifier = modifier,
        enterTransition = {
            if (animationsOn) {
                fadeIn(tween(280)) +
                    slideInHorizontally(tween(280)) { (it * 0.07f).toInt() }
            } else {
                fadeIn(tween(0))
            }
        },
        exitTransition = { fadeOut(tween(if (animationsOn) 200 else 0)) },
        popEnterTransition = { fadeIn(tween(if (animationsOn) 280 else 0)) },
        popExitTransition = {
            if (animationsOn) {
                fadeOut(tween(220)) +
                    slideOutHorizontally(tween(280)) { (it * 0.07f).toInt() }
            } else {
                fadeOut(tween(0))
            }
        }
    ) {
        composable(Routes.POS) {
            PosScreen(
                container = container,
                onCheckoutDone = { invoiceId -> navController.navigate(Routes.invoice(invoiceId)) },
                // Slice-01 E: the «لا منتجات بعد» empty state's exit —
                // the same product-edit route Inventory/Dashboard use.
                onAddProduct = { navController.navigate(Routes.productEdit()) }
            )
        }
        composable(Routes.DASHBOARD) {
            DashboardScreen(
                container = container,
                onEditProduct = { id -> navController.navigate(Routes.productEdit(id)) },
                onOpenCustomer = { id -> navController.navigate(Routes.customerDetail(id)) },
                // dev.5 quick actions: sections ride the SAME state-saving
                // section switch as the drawer (passed down from AppShell).
                onOpenPos = { navController.navigateToSection(Routes.POS) },
                onCreatePurchase = { navController.navigate(Routes.PURCHASE_CREATE) },
                onAddProduct = { navController.navigate(Routes.productEdit()) },
                onOpenInvoices = { navController.navigateToSection(Routes.INVOICES) },
                onOpenCustomers = { navController.navigateToSection(Routes.CUSTOMERS) }
            )
        }
        composable(Routes.INVENTORY) {
            InventoryScreen(
                container = container,
                onEditProduct = { id -> navController.navigate(Routes.productEdit(id)) },
                onAddProduct = { navController.navigate(Routes.productEdit()) },
                onManageCategories = { navController.navigate(Routes.CATEGORIES) },
                onImportProducts = { navController.navigate(Routes.PRODUCT_IMPORT) },
                onCreatePurchase = { navController.navigate(Routes.PURCHASE_CREATE) }
            )
        }
        composable(Routes.PRODUCT_IMPORT) {
            com.louay.storepos.ui.inventory.ProductImportScreen(
                container = container,
                onBack = { navController.popBackStack() }
            )
        }
        composable(Routes.CATEGORIES) {
            CategoriesScreen(
                container = container,
                onBack = { navController.popBackStack() }
            )
        }
        composable(Routes.CUSTOMERS) {
            CustomersScreen(
                container = container,
                onOpenCustomer = { id -> navController.navigate(Routes.customerDetail(id)) },
                onOpenSupplier = { id -> navController.navigate(Routes.supplierDetail(id)) }
            )
        }
        composable(Routes.INVOICES) {
            InvoicesScreen(
                container = container,
                onOpenInvoice = { invoiceId -> navController.navigate(Routes.invoice(invoiceId)) },
                onOpenPurchase = { purchaseId -> navController.navigate(Routes.purchase(purchaseId)) }
            )
        }
        composable(Routes.PURCHASE_CREATE) {
            PurchaseCreateScreen(
                container = container,
                onBack = { navController.popBackStack() },
                onCreated = { purchaseId ->
                    navController.popBackStack()
                    navController.navigate(Routes.purchase(purchaseId))
                }
            )
        }
        composable(
            Routes.PURCHASE,
            arguments = listOf(navArgument("purchaseId") { type = NavType.LongType })
        ) { entry ->
            val purchaseId = entry.arguments?.getLong("purchaseId") ?: 0L
            PurchaseDetailScreen(
                container = container,
                purchaseId = purchaseId,
                onBack = { navController.popBackStack() }
            )
        }
        composable(Routes.ASSISTANT) {
            com.louay.storepos.ui.assistant.AssistantScreen(
                container = container,
                // 1.5 deep link: the assistant's gate cards («فعّل المساعد
                // من الإعدادات») land the owner AT the assistant section
                // of Settings, not at the top of the page.
                onOpenSettings = {
                    SettingsDeepLink.request(SettingsSectionId.ASSISTANT)
                    navController.navigateToSection(Routes.SETTINGS)
                }
            )
        }
        composable(Routes.CALCULATOR) {
            CalculatorScreen()
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(container = container)
        }
        composable(
            Routes.PRODUCT_EDIT,
            arguments = listOf(navArgument("productId") {
                type = NavType.LongType
                defaultValue = -1L
            })
        ) { entry ->
            val productId = entry.arguments?.getLong("productId") ?: -1L
            ProductEditScreen(
                container = container,
                productId = if (productId < 0) null else productId,
                onDone = { navController.popBackStack() }
            )
        }
        composable(
            Routes.CUSTOMER_DETAIL,
            arguments = listOf(navArgument("customerId") { type = NavType.LongType })
        ) { entry ->
            val customerId = entry.arguments?.getLong("customerId") ?: 0L
            CustomerDetailScreen(
                container = container,
                customerId = customerId,
                onBack = { navController.popBackStack() },
                onOpenInvoice = { invoiceId -> navController.navigate(Routes.invoice(invoiceId)) }
            )
        }
        composable(
            Routes.SUPPLIER_DETAIL,
            arguments = listOf(navArgument("supplierId") { type = NavType.LongType })
        ) { entry ->
            val supplierId = entry.arguments?.getLong("supplierId") ?: 0L
            SupplierDetailScreen(
                container = container,
                supplierId = supplierId,
                onBack = { navController.popBackStack() },
                onOpenPurchase = { purchaseId -> navController.navigate(Routes.purchase(purchaseId)) }
            )
        }
        composable(
            Routes.INVOICE,
            arguments = listOf(navArgument("invoiceId") { type = NavType.LongType })
        ) { entry ->
            val invoiceId = entry.arguments?.getLong("invoiceId") ?: 0L
            InvoiceScreen(
                container = container,
                invoiceId = invoiceId,
                onBack = { navController.popBackStack() },
                onRefund = { id -> navController.navigate(Routes.refund(id)) }
            )
        }
        composable(
            Routes.REFUND,
            arguments = listOf(navArgument("invoiceId") { type = NavType.LongType })
        ) { entry ->
            val invoiceId = entry.arguments?.getLong("invoiceId") ?: 0L
            ReturnScreen(
                container = container,
                invoiceId = invoiceId,
                onBack = { navController.popBackStack() },
                onDone = { navController.popBackStack() }
            )
        }
    }
}
