package com.qatati.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Sync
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.qatati.app.data.BRAND_HYUNDAI_KIA
import com.qatati.app.data.BRAND_LABELS
import com.qatati.app.data.BRAND_TOYOTA
import com.qatati.app.data.CATEGORY_DISMANTLE
import com.qatati.app.data.CATEGORY_LABELS
import com.qatati.app.data.CATEGORY_RETAIL
import com.qatati.app.data.CATEGORY_WHOLESALE
import com.qatati.app.data.SPECIALTY_LABELS
import com.qatati.app.data.Supplier
import com.qatati.app.data.TraderMatcher
import com.qatati.app.data.brandLabel
import com.qatati.app.data.categoryLabel
import com.qatati.app.data.initialsOf
import com.qatati.app.data.normalizeArabic
import com.qatati.app.data.specialtyLabel
import com.qatati.app.ui.components.Avatar
import com.qatati.app.ui.components.CircleIconButton
import com.qatati.app.ui.components.GradientButton
import com.qatati.app.ui.components.Pill
import com.qatati.app.ui.components.ScreenIconBadge
import com.qatati.app.ui.components.SoftCard
import com.qatati.app.util.normalizePhone
import com.qatati.app.util.openWhatsApp
import com.qatati.app.util.readPhoneContacts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** How many trader cards are composed at once; the rest are reachable by searching. */
private const val MAX_VISIBLE_TRADERS = 150

@Composable
fun TradersScreen(
    suppliers: List<Supplier>,
    onImportContacts: (List<Pair<String, String>>) -> Unit,
    onAddSupplier: (Supplier) -> Unit,
    onToast: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var filter by remember { mutableStateOf("all") }
    var brandFilter by remember { mutableStateOf("all") }
    var query by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }

    val doImport: () -> Unit = {
        scope.launch {
            val contacts = withContext(Dispatchers.IO) { readPhoneContacts(context) }
            if (contacts.isEmpty()) {
                onToast("لم يتم العثور على جهات اتصال بأرقام صالحة")
            } else {
                onImportContacts(contacts)
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            doImport()
        } else {
            onToast("نحتاج إذن جهات الاتصال لاستيراد أسماء التجار")
        }
    }

    fun requestSync() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) doImport() else permissionLauncher.launch(Manifest.permission.READ_CONTACTS)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp),
    ) {
        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ScreenIconBadge(icon = Icons.Rounded.People)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "التجار والمشلحون",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = scheme.onBackground,
                )
                Text(
                    text = "${suppliers.size} تاجر مصنّف في دليلك",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                )
            }
            CircleIconButton(
                icon = Icons.Rounded.Add,
                contentDescription = "إضافة تاجر",
                onClick = { showAddDialog = true },
            )
        }

        // Contacts sync card
        Surface(
            onClick = { requestSync() },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = scheme.surface,
            border = BorderStroke(1.dp, scheme.outlineVariant),
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(scheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Sync,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "مزامنة جهات الاتصال",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                    )
                    Text(
                        text = "استيراد الأسماء وتصنيفها تلقائياً (جملة / تجزئة / تشليح + السيارات والتخصص)",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
                Pill(
                    text = "متصل",
                    containerColor = scheme.secondaryContainer,
                    contentColor = scheme.onSecondaryContainer,
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // Search box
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
                    onValueChange = { query = it },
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
                                    text = "ابحث بالاسم أو المدينة أو السيارة أو التخصص (مثال: هيونداي، جملة، كهرباء)...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            inner()
                        }
                    },
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // Category filter chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(
                "all" to "كل الفئات",
                CATEGORY_WHOLESALE to "جملة",
                CATEGORY_RETAIL to "تجزئة",
                CATEGORY_DISMANTLE to "تشليح",
            ).forEach { (key, label) ->
                FilterPill(
                    label = label,
                    selected = filter == key,
                    onClick = { filter = key },
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        // Brand filter chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(
                "all" to "كل السيارات",
                BRAND_TOYOTA to "تويوتا / لكزس",
                BRAND_HYUNDAI_KIA to "هيونداي / كيا",
            ).forEach { (key, label) ->
                FilterPill(
                    label = label,
                    selected = brandFilter == key,
                    onClick = { brandFilter = key },
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        val normalizedQuery = normalizeArabic(query)
        val filtered = suppliers.filter { supplier ->
            val matchesFilter = filter == "all" || supplier.category == filter
            val matchesBrand = brandFilter == "all" || brandFilter in supplier.brands
            val matchesQuery = normalizedQuery.isEmpty() ||
                normalizeArabic(supplier.name).contains(normalizedQuery) ||
                normalizeArabic(supplier.city).contains(normalizedQuery) ||
                normalizeArabic(supplier.tags.joinToString(" ")).contains(normalizedQuery) ||
                normalizeArabic(categoryLabel(supplier.category)).contains(normalizedQuery) ||
                supplier.brands.any {
                    normalizeArabic(it).contains(normalizedQuery) ||
                        normalizeArabic(brandLabel(it)).contains(normalizedQuery)
                } ||
                supplier.specialties.any {
                    normalizeArabic(it).contains(normalizedQuery) ||
                        normalizeArabic(specialtyLabel(it)).contains(normalizedQuery)
                }
            matchesFilter && matchesBrand && matchesQuery
        }

        Text(
            text = "نتائج التصفية: ${filtered.size} من ${suppliers.size} تاجر",
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp),
        )

        if (filtered.isEmpty()) {
            SoftCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "لا توجد نتائج مطابقة. غيّر الفئة أو السيارة أو أضف تاجراً جديداً.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        } else {
            // Cap composed cards so a phone book import of thousands of contacts stays smooth.
            val shown = filtered.take(MAX_VISIBLE_TRADERS)
            shown.forEachIndexed { index, supplier ->
                SupplierCard(
                    supplier = supplier,
                    toneIndex = index,
                    onClick = {
                        openWhatsApp(context, supplier.phone, "السلام عليكم")
                        onToast("تم فتح محادثة واتساب مع ${supplier.name}")
                    },
                )
            }
            if (filtered.size > MAX_VISIBLE_TRADERS) {
                SoftCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "عرض أول $MAX_VISIBLE_TRADERS من أصل ${filtered.size} تاجر — استخدم الفلاتر أو البحث لتضييق النتائج.",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        Spacer(Modifier.height(26.dp))
    }

    if (showAddDialog) {
        AddSupplierDialog(
            suppliers = suppliers,
            onDismiss = { showAddDialog = false },
            onAdd = { supplier ->
                onAddSupplier(supplier)
                showAddDialog = false
            },
        )
    }
}

@Composable
private fun FilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(99.dp))
            .background(if (selected) scheme.primary else scheme.surface)
            .border(
                1.dp,
                if (selected) scheme.primary else scheme.outlineVariant,
                RoundedCornerShape(99.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) scheme.onPrimary else scheme.onSurfaceVariant,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun SupplierCard(
    supplier: Supplier,
    toneIndex: Int,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val (catContainer, catContent) = when (supplier.category) {
        CATEGORY_WHOLESALE -> scheme.primaryContainer to scheme.onPrimaryContainer
        CATEGORY_DISMANTLE -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        else -> scheme.secondaryContainer to scheme.onSecondaryContainer
    }
    val descriptorChips = buildList {
        supplier.brands.forEach { add(brandLabel(it)) }
        supplier.specialties.take(4).forEach { add(specialtyLabel(it)) }
        if (isEmpty()) supplier.tags.take(2).forEach { add(it) }
    }
    SoftCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        padding = 12.dp,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Avatar(text = initialsOf(supplier.name), size = 40.dp, toneIndex = toneIndex)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = supplier.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${supplier.city} · ${supplier.response}",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    descriptorChips.forEachIndexed { i, tag ->
                        Surface(
                            shape = RoundedCornerShape(7.dp),
                            color = if (i == 0) scheme.secondaryContainer else scheme.surfaceVariant,
                        ) {
                            Text(
                                text = tag,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (i == 0) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = null,
                        tint = scheme.tertiary,
                        modifier = Modifier.size(12.dp),
                    )
                    Text(
                        text = supplier.rating,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = scheme.tertiary,
                    )
                }
                Pill(
                    text = categoryLabel(supplier.category),
                    containerColor = catContainer,
                    contentColor = catContent,
                )
            }
        }
    }
}

@Composable
private fun AddSupplierDialog(
    suppliers: List<Supplier>,
    onDismiss: () -> Unit,
    onAdd: (Supplier) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var specialty by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(CATEGORY_RETAIL) }
    var selectedBrands by remember { mutableStateOf(setOf<String>()) }
    var selectedSpecialties by remember { mutableStateOf(setOf<String>()) }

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
                    text = "إضافة تاجر أو مشلح",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = scheme.onSurface,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("الاسم") },
                    shape = RoundedCornerShape(14.dp),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("رقم الواتساب (مع رمز الدولة)") },
                    shape = RoundedCornerShape(14.dp),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = city,
                    onValueChange = { city = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("المدينة / المنطقة") },
                    shape = RoundedCornerShape(14.dp),
                )
                Spacer(Modifier.height(12.dp))

                Text(
                    text = "فئة التاجر",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CATEGORY_LABELS.forEach { (key, label) ->
                        val selected = category == key
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) scheme.primary else scheme.surfaceVariant)
                                .border(
                                    1.dp,
                                    if (selected) scheme.primary else scheme.outlineVariant,
                                    RoundedCornerShape(12.dp),
                                )
                                .clickable { category = key }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) scheme.onPrimary else scheme.onSurfaceVariant,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    text = "السيارات التي يخدمها (يمكن اختيار الاثنتين)",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    BRAND_LABELS.forEach { (key, label) ->
                        val selected = key in selectedBrands
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) scheme.secondaryContainer else scheme.surfaceVariant)
                                .border(
                                    1.dp,
                                    if (selected) scheme.secondary else scheme.outlineVariant,
                                    RoundedCornerShape(12.dp),
                                )
                                .clickable {
                                    selectedBrands = if (selected) selectedBrands - key else selectedBrands + key
                                }
                                .padding(vertical = 9.dp, horizontal = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    text = "التخصصات (قطع الغيار التي يوفرها)",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(6.dp))
                SPECIALTY_LABELS.entries.chunked(2).forEach { rowSpecs ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        rowSpecs.forEach { (key, label) ->
                            val selected = key in selectedSpecialties
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) scheme.tertiaryContainer else scheme.surfaceVariant)
                                    .border(
                                        1.dp,
                                        if (selected) scheme.tertiary else scheme.outlineVariant,
                                        RoundedCornerShape(12.dp),
                                    )
                                    .clickable {
                                        selectedSpecialties =
                                            if (selected) selectedSpecialties - key else selectedSpecialties + key
                                    }
                                    .padding(vertical = 8.dp, horizontal = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) scheme.onTertiaryContainer else scheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = specialty,
                    onValueChange = { specialty = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("ملاحظة تخصص إضافية (اختياري)") },
                    shape = RoundedCornerShape(14.dp),
                )
                Spacer(Modifier.height(14.dp))
                GradientButton(
                    text = "حفظ التاجر",
                    onClick = {
                        if (name.isBlank() || normalizePhone(phone).isBlank()) return@GradientButton
                        val inferredText = "$name $specialty"
                        val brands = selectedBrands.toList().ifEmpty {
                            TraderMatcher.detectBrands(inferredText).toList()
                        }
                        val specs = selectedSpecialties.toList().ifEmpty {
                            TraderMatcher.detectSpecialties(listOf(inferredText)).toList().ifEmpty { listOf("general") }
                        }
                        onAdd(
                            Supplier(
                                id = (suppliers.maxOfOrNull { it.id } ?: 0) + 1,
                                name = name.trim(),
                                phone = normalizePhone(phone),
                                type = if (category == CATEGORY_DISMANTLE) "dismantle" else "new",
                                tags = listOfNotNull(
                                    categoryLabel(category),
                                    specialty.trim().takeIf { it.isNotBlank() },
                                ),
                                city = city.trim().ifBlank { "—" },
                                rating = "—",
                                response = "جديد",
                                category = category,
                                brands = brands,
                                specialties = specs,
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "الاسم ورقم الواتساب مطلوبان. التصنيف يُستخدم لعرض التاجر المناسب لكل طلب.",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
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
