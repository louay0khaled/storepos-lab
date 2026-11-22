package com.louay.storepos.ui.inventory

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.louay.storepos.AppContainer
import com.louay.storepos.data.local.CategoryEntity
import com.louay.storepos.data.repo.StoreRepository
import com.louay.storepos.ui.designsystem.AppDialog
import com.louay.storepos.ui.designsystem.AppDialogKind
import com.louay.storepos.ui.designsystem.EmptyState
import com.louay.storepos.ui.designsystem.ArtisanBottomBar
import com.louay.storepos.ui.designsystem.PrimaryButton
import com.louay.storepos.ui.designsystem.WarmCard
import com.louay.storepos.ui.designsystem.PremiumTextField
import com.louay.storepos.util.Numbers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class CategoriesViewModel(
    private val storeRepository: StoreRepository
) : ViewModel() {

    // 1.5-A1: «لا فئات بعد» may only render AFTER the first emission.
    val categoriesLoaded = MutableStateFlow(false)

    val categories: StateFlow<List<CategoryEntity>> = storeRepository.observeCategories()
        .onEach { categoriesLoaded.value = true }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Product count per category id — drives the row subtitle and delete warning. */
    val counts: StateFlow<Map<Long, Int>> = storeRepository.observeProductsWithStock()
        .map { products ->
            products.filter { it.categoryId != null }.groupingBy { it.categoryId!! }.eachCount()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    fun add(name: String) {
        viewModelScope.launch { storeRepository.addCategory(name) }
    }

    fun rename(category: CategoryEntity, name: String) {
        viewModelScope.launch { storeRepository.renameCategory(category.copy(name = name)) }
    }

    /**
     * m1: delete outcomes as one-shot events (the customers-screen shape):
     * the screen Toasts success ONLY after the repository call completes,
     * and surfaces failures instead of letting them die inside the launch.
     */
    private val _deleteError = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val deleteError: SharedFlow<String> = _deleteError.asSharedFlow()

    private val _deleteSuccess = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val deleteSuccess: SharedFlow<Unit> = _deleteSuccess.asSharedFlow()

    fun delete(category: CategoryEntity) {
        viewModelScope.launch {
            runCatching { storeRepository.deleteCategory(category) }
                .onSuccess { _deleteSuccess.tryEmit(Unit) }
                .onFailure { _deleteError.tryEmit(it.message ?: "تعذر الحذف") }
        }
    }
}

/**
 * Owner-defined categories (v1.6): create / rename / delete. Design v4
 * skin («دافئ حرفي»): large Baloo title, WarmCard rows with sand
 * squircle icons, and the add action as an amber pill in the attached
 * deep-earth ArtisanBottomBar. Deleting detaches its products (they
 * fall back to «بدون فئة») — the confirm dialog says so with the exact
 * attached count, and no product is ever removed from here.
 */
@Composable
fun CategoriesScreen(
    container: AppContainer,
    onBack: () -> Unit
) {
    val viewModel: CategoriesViewModel = viewModel(factory = viewModelFactory {
        initializer { CategoriesViewModel(container.storeRepository) }
    })
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val categoriesLoaded by viewModel.categoriesLoaded.collectAsStateWithLifecycle()
    val counts by viewModel.counts.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // m1: delete feedback fires only once the repository call settles —
    // success after completion, the refusal message when it fails.
    LaunchedEffect(viewModel) {
        viewModel.deleteSuccess.collect {
            Toast.makeText(context, "تم حذف الفئة", Toast.LENGTH_SHORT).show()
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.deleteError.collect { message ->
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    var editing by remember { mutableStateOf<CategoryEntity?>(null) }
    var showAdd by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<CategoryEntity?>(null) }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
            }
            Spacer(Modifier.weight(1f))
        }
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text(
                "إدارة الفئات",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            if (categoriesLoaded) {
                Text(
                    "${Numbers.int(categories.size)} فئة",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (!categoriesLoaded) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else if (categories.isEmpty()) {
            EmptyState(
                icon = Icons.Filled.Category,
                title = "لا فئات بعد",
                modifier = Modifier.weight(1f)
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(categories, key = { "cat_${it.id}" }, contentType = { "category_row" }) { category ->
                    val count = counts[category.id] ?: 0
                    WarmCard(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Filled.Category, contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    category.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    if (count == 0) "لا منتجات مرتبطة بعد"
                                    else "${Numbers.int(count)} منتج مرتبط",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { editing = category }) {
                                Icon(Icons.Filled.Edit, contentDescription = "إعادة تسمية")
                            }
                            IconButton(onClick = { deleting = category }) {
                                Icon(
                                    Icons.Filled.Delete, contentDescription = "حذف الفئة",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }

        // Attached deep-earth bar with the one amber add action.
        ArtisanBottomBar(Modifier.fillMaxWidth()) {
            PrimaryButton(
                text = "إضافة فئة جديدة",
                icon = Icons.Filled.Add,
                onClick = { showAdd = true },
                modifier = Modifier.weight(1f)
            )
        }
    }

    if (showAdd || editing != null) {
        val target = editing
        var name by remember(target, showAdd) { mutableStateOf(target?.name ?: "") }
        var error by remember { mutableStateOf<String?>(null) }
        AppDialog(
            onDismissRequest = { showAdd = false; editing = null },
            title = if (target == null) "فئة جديدة" else "إعادة تسمية الفئة",
            confirmText = "حفظ",
            onConfirm = {
                val trimmed = name.trim()
                when {
                    trimmed.isBlank() -> error = "اسم الفئة مطلوب"
                    categories.any { it.name == trimmed && it.id != (target?.id ?: -1L) } ->
                        error = "توجد فئة بهذا الاسم مسبقًا"
                    else -> {
                        if (target == null) viewModel.add(trimmed)
                        else viewModel.rename(target, trimmed)
                        showAdd = false
                        editing = null
                    }
                }
            },
            content = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PremiumTextField(
                        value = name,
                        onValueChange = { name = it; error = null },
                        label = "اسم الفئة"
                    )
                    error?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        )
    }

    deleting?.let { category ->
        val count = counts[category.id] ?: 0
        AppDialog(
            onDismissRequest = { deleting = null },
            title = "حذف الفئة",
            message = if (count > 0) {
                "حذف «${category.name}»؟ ${Numbers.int(count)} منتج سيصبح بدون فئة."
            } else {
                "حذف «${category.name}» نهائيًا؟"
            },
            confirmText = "حذف",
            onConfirm = {
                viewModel.delete(category)
                deleting = null
            },
            kind = AppDialogKind.Danger
        )
    }
}
