package com.qatati.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.qatati.app.data.AiClient
import com.qatati.app.data.AppSettings
import com.qatati.app.data.ImportOutcome
import com.qatati.app.data.InventoryItem
import com.qatati.app.data.InventorySearch
import com.qatati.app.data.PROFIT_PERCENT
import com.qatati.app.data.customerPrice
import com.qatati.app.data.formatNumber
import com.qatati.app.data.formatYer
import com.qatati.app.data.importInventoryFromUri
import com.qatati.app.ui.components.CircleIconButton
import com.qatati.app.ui.components.GhostButton
import com.qatati.app.ui.components.GradientButton
import com.qatati.app.ui.components.ScreenIconBadge
import com.qatati.app.ui.components.SoftCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** How many rows are composed at once; the rest are reachable by searching. */
private const val MAX_VISIBLE_ROWS = 150

@Composable
fun InventoryScreen(
    inventory: List<InventoryItem>,
    sarRate: Double,
    settings: AppSettings,
    onAddMany: (List<InventoryItem>) -> Unit,
    onAddItem: (InventoryItem) -> Unit,
    onDeleteItem: (Int) -> Unit,
    onToast: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<InventoryItem?>(null) }
    val nextId = (inventory.maxOfOrNull { it.id } ?: 0) + 1

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            importing = true
            scope.launch {
                val outcome = withContext(Dispatchers.IO) {
                    runCatching { importInventoryFromUri(context, uri, nextId, sarRate) }
                        .getOrElse { ImportOutcome.Failure("تعذر قراءة الملف: ${it.message ?: "خطأ غير معروف"}") }
                }
                importing = false
                when (outcome) {
                    is ImportOutcome.Success -> {
                        onAddMany(outcome.items)
                        onToast(outcome.message)
                    }
                    is ImportOutcome.Failure -> onToast(outcome.message)
                }
            }
        }
    }

    // Local smart search: instant, normalized Arabic, synonyms and typo tolerance.
    val searchIndex = remember(inventory) { InventorySearch.buildIndex(inventory) }
    val trimmedQuery = query.trim()
    val localResults = remember(searchIndex, trimmedQuery) {
        if (trimmedQuery.isEmpty()) inventory else InventorySearch.search(searchIndex, trimmedQuery)
    }
    var aiResults by remember { mutableStateOf<List<InventoryItem>?>(null) }
    var aiNote by remember { mutableStateOf<String?>(null) }
    var aiError by remember { mutableStateOf<String?>(null) }
    var aiQuery by remember { mutableStateOf("") }
    var aiLoading by remember { mutableStateOf(false) }
    val showingAi = aiResults != null && aiQuery == trimmedQuery
    val filtered = if (showingAi) aiResults.orEmpty() else localResults

    fun resetAiState() {
        aiResults = null
        aiNote = null
        aiError = null
    }

    fun runAiSearch() {
        val q = query.trim()
        if (q.isEmpty()) {
            onToast("اكتب اسم القطعة المطلوبة أولاً")
            return
        }
        if (aiLoading) return
        if (settings.apiKey.isBlank() || settings.model.isBlank()) {
            onToast("أضف مفتاح API وموديل الذكاء الاصطناعي من الإعدادات لتفعيل البحث الذكي")
            return
        }
        val candidates = InventorySearch.candidates(searchIndex, q, 36)
        if (candidates.isEmpty()) {
            aiError = "لا توجد نتائج قريبة في المخزون ليرتبها الذكاء الاصطناعي"
            aiResults = null
            aiNote = null
            onToast(aiError!!)
            return
        }
        aiLoading = true
        aiError = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                AiClient.smartSearchInventory(
                    baseUrl = settings.baseUrl,
                    apiKey = settings.apiKey,
                    model = settings.model,
                    query = q,
                    candidates = candidates,
                )
            }
            result.onSuccess { (ids, note) ->
                val byId = candidates.associateBy { it.id }
                val ordered = ids.mapNotNull { byId[it] }
                if (query.trim() == q && ordered.isNotEmpty()) {
                    aiResults = ordered
                    aiNote = note
                    aiQuery = q
                    aiError = null
                    onToast("البحث الذكي وجد ${ordered.size} نتيجة مناسبة")
                }
            }.onFailure { e ->
                if (query.trim() == q) {
                    aiError = e.message ?: "تعذر البحث الذكي"
                    resetAiState()
                    aiError = e.message ?: "تعذر البحث الذكي"
                }
                onToast("تعذر البحث الذكي: ${e.message ?: "خطأ غير معروف"} — النتائج المحلية ظاهرة")
            }
            aiLoading = false
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 18.dp),
    ) {
        item { Spacer(Modifier.height(10.dp)) }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ScreenIconBadge(icon = Icons.Rounded.Inventory2)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "مخزون المحل",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = scheme.onBackground,
                    )
                    Text(
                        text = "مكتبة القطع المستوردة من ملفاتك",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
                CircleIconButton(
                    icon = Icons.Rounded.Add,
                    contentDescription = "إضافة قطعة",
                    onClick = { showAddDialog = true },
                )
            }
        }

        // Upload zone
        item {
            Surface(
                onClick = {
                    if (!importing) {
                        picker.launch(
                            arrayOf(
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                "application/pdf",
                                "text/csv",
                                "text/*",
                                "application/csv",
                                "application/vnd.ms-excel",
                                "image/*",
                                "*/*",
                            )
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = scheme.surface,
                border = BorderStroke(1.5.dp, scheme.primary.copy(alpha = 0.45f)),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(scheme.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CloudUpload,
                            contentDescription = null,
                            tint = scheme.onPrimary,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (importing) "جاري قراءة الملف واستيراد القطع..." else "اضغط لاختيار ملف أو صورة للمخزون",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "استيراد Excel (xlsx) أو PDF أو صور (OCR) أو CSV — أسعار Excel/PDF/الصور بالريال السعودي تُحوَّل بسعر الصرف ثم يضاف ربح $PROFIT_PERCENT%",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        lineHeight = 17.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        listOf("Excel", "PDF", "صور OCR", "CSV", "TXT").forEach { label ->
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = scheme.surfaceVariant,
                            ) {
                                Text(
                                    text = label,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = scheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(10.dp)) }

        // Stats
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                InvStat(
                    modifier = Modifier.weight(1f),
                    value = formatNumber(inventory.sumOf { it.qty.toLong() }),
                    label = "إجمالي القطع",
                    tint = scheme.primary,
                )
                InvStat(
                    modifier = Modifier.weight(1f),
                    value = formatNumber(inventory.size.toLong()),
                    label = "أصناف مسجلة",
                    tint = scheme.secondary,
                )
                InvStat(
                    modifier = Modifier.weight(1f),
                    value = "+$PROFIT_PERCENT%",
                    label = "هامش الربح",
                    tint = scheme.tertiary,
                )
            }
        }

        item { Spacer(Modifier.height(10.dp)) }

        // Search
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(15.dp),
                color = scheme.surface,
                border = BorderStroke(1.dp, scheme.outlineVariant),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    BasicTextField(
                        value = query,
                        onValueChange = { newValue ->
                            query = newValue
                            if (newValue.trim() != aiQuery) resetAiState()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 12.dp),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(color = scheme.onSurface),
                        cursorBrush = SolidColor(scheme.primary),
                        decorationBox = { inner ->
                            Box {
                                if (query.isEmpty()) {
                                    Text(
                                        text = "ابحث بالقطعة أو رقم OEM أو الشركة أو السيارة...",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurfaceVariant,
                                    )
                                }
                                inner()
                            }
                        },
                    )
                }
            }
        }

        item { Spacer(Modifier.height(8.dp)) }

        // AI smart search controls
        item {
            GradientButton(
                text = if (aiLoading) "جاري البحث الذكي بالذكاء الاصطناعي..." else "بحث ذكي بالذكاء الاصطناعي",
                icon = Icons.Rounded.AutoAwesome,
                onClick = { runAiSearch() },
                enabled = !aiLoading && !importing,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = "البحث المحلي يفهم المرادفات والأخطاء الإملائية فوراً · البحث الذكي يرتب أفضل النتائج بالذكاء الاصطناعي",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                lineHeight = 16.sp,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        item { Spacer(Modifier.height(10.dp)) }

        if (trimmedQuery.isNotEmpty()) {
            item {
                Column(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "النتائج: ${formatNumber(filtered.size.toLong())}" +
                                if (showingAi) " · مرتبة بالذكاء الاصطناعي" else " · بحث محلي ذكي",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (showingAi) scheme.primary else scheme.onSurfaceVariant,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        if (showingAi) {
                            Text(
                                text = "عرض النتائج المحلية",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.primary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { resetAiState() }
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                            )
                        }
                    }
                    if (showingAi && !aiNote.isNullOrBlank()) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = "ملاحظة الذكاء الاصطناعي: ${aiNote.orEmpty()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                            lineHeight = 16.sp,
                        )
                    }
                    if (showingAi) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = "نتائج الذكاء الاصطناعي معتمدة على المرشحين من البحث المحلي داخل المخزون · الربح $PROFIT_PERCENT% مضاف في الأسعار المعروضة",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                            lineHeight = 16.sp,
                        )
                    }
                    if (!aiError.isNullOrBlank()) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = "تعذر البحث الذكي: ${aiError.orEmpty()} — تظهر النتائج المحلية.",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.error,
                            lineHeight = 16.sp,
                        )
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                SoftCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "لا توجد قطع مطابقة. جرّب كلمات أقل أو وصفاً آخر، أو أضف قطعة يدوياً أو استورد ملف Excel / PDF / صورة (OCR) / CSV.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            val shown = filtered.take(MAX_VISIBLE_ROWS)
            items(shown, key = { it.id }) { item ->
                InventoryCard(item = item, onDelete = { pendingDelete = item })
            }
            if (filtered.size > MAX_VISIBLE_ROWS) {
                item {
                    SoftCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "عرض أول $MAX_VISIBLE_ROWS من أصل ${formatNumber(filtered.size.toLong())} نتيجة — اكتب في البحث لتضييق النتائج.",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(26.dp)) }
    }

    if (showAddDialog) {
        AddInventoryDialog(
            nextId = nextId,
            onDismiss = { showAddDialog = false },
            onAdd = { item ->
                onAddItem(item)
                showAddDialog = false
            },
        )
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = scheme.surface,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    text = "حذف القطعة من المخزون؟",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = scheme.error,
                )
            },
            text = {
                Text(
                    text = "«${target.description}»\nلن تظهر هذه القطعة في فحص المخزون بعد الآن، وأي طلب لها سيوجَّه تلقائياً للتجار المتخصصين.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    lineHeight = 20.sp,
                )
            },
            confirmButton = {
                GradientButton(
                    text = "حذف القطعة",
                    icon = Icons.Rounded.Delete,
                    onClick = {
                        val id = target.id
                        pendingDelete = null
                        onDeleteItem(id)
                    },
                )
            },
            dismissButton = {
                GhostButton(
                    text = "إلغاء",
                    onClick = { pendingDelete = null },
                )
            },
        )
    }
}

@Composable
private fun InvStat(
    modifier: Modifier,
    value: String,
    label: String,
    tint: Color,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = scheme.surface,
        border = BorderStroke(1.dp, scheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = tint,
                maxLines = 1,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun InventoryCard(item: InventoryItem, onDelete: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val salePrice = customerPrice(item.basePrice)
    SoftCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        padding = 12.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(scheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Inventory2,
                    contentDescription = null,
                    tint = scheme.onSecondaryContainer,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.description,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(5.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    SmallTag(item.brand)
                    SmallTag(item.code)
                    SmallTag("متوفر · ${item.qty}")
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "سعر البيع",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                )
                Text(
                    text = formatYer(salePrice),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = scheme.primary,
                    maxLines = 1,
                )
                Text(
                    text = "التكلفة ${formatNumber(item.basePrice)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Spacer(Modifier.height(5.dp))
                Surface(
                    onClick = onDelete,
                    shape = RoundedCornerShape(9.dp),
                    color = scheme.errorContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = "حذف القطعة",
                            tint = scheme.onErrorContainer,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = "حذف",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onErrorContainer,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SmallTag(text: String) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(7.dp),
        color = scheme.surfaceVariant,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

@Composable
private fun AddInventoryDialog(
    nextId: Int,
    onDismiss: () -> Unit,
    onAdd: (InventoryItem) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var description by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var brand by remember { mutableStateOf("") }
    var priceText by remember { mutableStateOf("") }
    var qtyText by remember { mutableStateOf("1") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp),
            shape = RoundedCornerShape(26.dp),
            color = scheme.surface,
            border = BorderStroke(1.dp, scheme.outlineVariant),
            tonalElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = "إضافة قطعة للمخزون",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = scheme.onSurface,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("وصف القطعة") },
                    shape = RoundedCornerShape(14.dp),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("رقم القطعة / OEM") },
                    shape = RoundedCornerShape(14.dp),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = brand,
                    onValueChange = { brand = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("الشركة / المنشأ") },
                    shape = RoundedCornerShape(14.dp),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = priceText,
                    onValueChange = { priceText = it.filter { ch -> ch.isDigit() } },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("سعر التكلفة (ريال يمني)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(14.dp),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { qtyText = it.filter { ch -> ch.isDigit() } },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("الكمية") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(14.dp),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "سيضاف هامش ربح $PROFIT_PERCENT% تلقائياً على سعر البيع.",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                GradientButton(
                    text = "حفظ القطعة",
                    onClick = {
                        val price = priceText.toLongOrNull()
                        if (description.isNotBlank() && price != null && price > 0) {
                            onAdd(
                                InventoryItem(
                                    id = nextId,
                                    code = code.trim().ifBlank { "—" },
                                    brand = brand.trim().ifBlank { "—" },
                                    description = description.trim(),
                                    basePrice = price,
                                    qty = qtyText.toIntOrNull()?.coerceAtLeast(1) ?: 1,
                                )
                            )
                        }
                    },

                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "إلغاء",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onDismiss)
                        .padding(vertical = 8.dp),
                )
            }
        }
    }
}
