package com.louay.storepos.ui.lab

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.louay.storepos.AppContainer
import com.louay.storepos.ui.navigation.AppRoot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Lab entry point (trial build only — MainActivity routes here instead
 * of [AppRoot]). First run: the direction picker. Afterwards: the lab
 * shell in the chosen design, with an always-available switcher in
 * «المزيد» and an escape hatch to the full current app for everything
 * the lab does not cover yet (settings, backup, assistant…).
 */
@Composable
fun LabRoot(container: AppContainer) {
    val context = LocalContext.current
    var design by remember { mutableStateOf(LabDesignStore.get(context)) }
    var showFullApp by rememberSaveable { mutableStateOf(false) }

    // Same demo seed the shipped onboarding performs, so the lab opens
    // on a stocked shop the owner can sell from immediately.
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { runCatching { container.demoData.seedIfNeeded() } }
    }

    if (showFullApp) {
        Box(Modifier.fillMaxSize()) {
            AppRoot(container)
            SmallFloatingActionButton(
                onClick = { showFullApp = false },
                modifier = Modifier.align(Alignment.BottomStart).padding(16.dp)
            ) { Text("عودة للمختبر", Modifier.padding(horizontal = 10.dp)) }
        }
        return
    }

    val current = design
    if (current == null) {
        LabPicker { picked ->
            LabDesignStore.set(context, picked)
            design = picked
        }
    } else {
        LabShell(
            container = container,
            design = current,
            onSwitchDesign = { next ->
                LabDesignStore.set(context, next)
                design = next
            },
            onOpenFullApp = { showFullApp = true }
        )
    }
}

@Composable
private fun LabPicker(onPick: (LabDesign) -> Unit) {
    MaterialTheme(
        colorScheme = labTheme(LabDesign.EXPRESSIVE).colorScheme,
        typography = labTheme(LabDesign.EXPRESSIVE).typography,
        shapes = labTheme(LabDesign.EXPRESSIVE).shapes
    ) {
        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
                .verticalScroll(rememberScrollState()).padding(22.dp)
        ) {
            Spacer(Modifier.height(18.dp))
            Text("مختبر التصميم", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                "تلاتة اتجاهات عالمية لنفس التطبيق ونفس بياناتك. اختر واحدًا وجرّبه بالبيع الفعلي، وبدّل بيناتهن بأي وقت من «المزيد» — يلي بيعجبك بنعتمده للكل.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 16.sp
            )
            Spacer(Modifier.height(22.dp))
            LabDesign.entries.forEach { design ->
                val theme = labTheme(design)
                Surface(
                    shape = theme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth().clickable { onPick(design) }
                ) {
                    Column(Modifier.padding(18.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.width(14.dp).height(38.dp)
                                    .background(theme.payColor, theme.shapes.small)
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(design.title, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(design.tagline, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }
}

private data class LabDest(val title: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

@Composable
private fun LabShell(
    container: AppContainer,
    design: LabDesign,
    onSwitchDesign: (LabDesign) -> Unit,
    onOpenFullApp: () -> Unit
) {
    val theme = labTheme(design)
    var selected by rememberSaveable { mutableStateOf(0) }
    val destinations = listOf(
        LabDest("بيع", Icons.Filled.PointOfSale),
        LabDest("البضاعة", Icons.Filled.Inventory2),
        LabDest("الفواتير", Icons.Filled.ReceiptLong),
        LabDest("الديون", Icons.Filled.People),
        LabDest("المزيد", Icons.Filled.MoreHoriz)
    )
    MaterialTheme(
        colorScheme = theme.colorScheme,
        typography = theme.typography,
        shapes = theme.shapes
    ) {
        Scaffold(
            bottomBar = {
                NavigationBar(containerColor = theme.navContainer ?: theme.colorScheme.surface) {
                    destinations.forEachIndexed { index, dest ->
                        NavigationBarItem(
                            selected = selected == index,
                            onClick = { selected = index },
                            icon = { Icon(dest.icon, contentDescription = dest.title) },
                            label = { Text(dest.title) }
                        )
                    }
                }
            }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                when (selected) {
                    0 -> LabPosScreen(container, design)
                    1 -> LabInventoryScreen(container, design)
                    2 -> LabInvoicesScreen(container, design)
                    3 -> LabCustomersScreen(container, design)
                    else -> LabMoreScreen(design, onSwitchDesign, onOpenFullApp)
                }
            }
        }
    }
}

@Composable
private fun LabMoreScreen(
    design: LabDesign,
    onSwitchDesign: (LabDesign) -> Unit,
    onOpenFullApp: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("المزيد", style = MaterialTheme.typography.headlineMedium)
        Text(
            "الاتجاه الحالي: ${design.title}",
            fontWeight = FontWeight.Bold, fontSize = 17.sp
        )
        Text("بدّل الاتجاه — البيانات والسلة ما بيتغيروا:", color = MaterialTheme.colorScheme.onSurfaceVariant)
        LabDesign.entries.forEach { option ->
            if (option == design) {
                Button(onClick = {}, modifier = Modifier.fillMaxWidth().height(54.dp)) {
                    Text("${option.title} ✓", fontWeight = FontWeight.ExtraBold)
                }
            } else {
                OutlinedButton(onClick = { onSwitchDesign(option) }, modifier = Modifier.fillMaxWidth().height(54.dp)) {
                    Text(option.title)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "المختبر بيغطي: البيع، البضاعة، الفواتير، الديون. كل شي تاني (إعدادات، نسخ احتياطي، مساعد، طباعة…) موجود بالنسخة الكاملة الحالية:",
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedButton(onClick = onOpenFullApp, modifier = Modifier.fillMaxWidth().height(54.dp)) {
            Text("فتح النسخة الكاملة الحالية")
        }
        Text(
            "ملاحظة المختبر: البيع بالباركود والطباعة الحرارية لسا ما دخلوا المختبر — الحكم هون على الشكل والتقسيم وسرعة البيع باللمس.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp
        )
    }
}
