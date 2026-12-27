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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.qatati.app.data.DEFAULT_TRADER_TEMPLATE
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
import com.qatati.app.ui.components.GhostButton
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
    onAddSupplier: (Supplier) -> Unit,
    onUpdateSupplier: (Supplier) -> Unit,
    onDeleteSupplier: (Int) -> Unit,
    onToast: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var filter by remember { mutableStateOf("all") }
    var brandFilter by remember { mutableStateOf("all") }
    var query by remember { mutableStateOf("") }

    var contacts by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var contactsLoading by remember { mutableStateOf(false) }
    var showContactPicker by remember { mutableStateOf(false) }
    var showForm by remember { mutableStateOf(false) }
    var formSeed by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<Supplier?>(null) }
    var prefillName by remember { mutableStateOf("") }
    var prefillPhone by remember { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<Supplier?>(null) }

    fun loadContactsAndOpen() {
        if (contactsLoading) return
        scope.launch {
            contactsLoading = true
            val list = withContext(Dispatchers.IO) { readPhoneContacts(context) }
            contactsLoading = false
            contacts = list
            if (list.isEmpty()) {
                onToast("لا توجد جهات اتصال بأرقام صالحة — تأكد من منح إذن جهات الاتصال")
            } else {
                showContactPicker = true
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            loadContactsAndOpen()
        } else {
            onToast("نحتاج إذن جهات الاتصال لعرض قائمة الهاتف عند الإضافة اليدوية فقط")
        }
    }

    fun openContactPicker() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) loadContactsAndOpen() else permissionLauncher.launch(Manifest.permission.READ_CONTACTS)
    }

    fun openBlankForm() {
        editing = null
        prefillName = ""
        prefillPhone = ""
        formSeed++
        showForm = true
    }

    fun openEditForm(supplier: Supplier) {
        editing = supplier
        prefillName = supplier.name
        prefillPhone = supplier.phone
        formSeed++
        showForm = true
    }

    fun onContactPicked(name: String, phone: String) {
        editing = null
        prefillName = name
        prefillPhone = phone
        formSeed++
        showContactPicker = false
        showForm = true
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
                onClick = { openBlankForm() },
            )
        }

        // Manual add from phone contacts — NO automatic contacts sync.
        Surface(
            onClick = {
                if (contactsLoading) onToast("جاري تحميل جهات الاتصال...") else openContactPicker()
            },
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
                        imageVector = Icons.Rounded.Contacts,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (contactsLoading) "جاري عرض جهات الاتصال..." else "إضافة تاجر من جهات الاتصال",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                    )
                    Text(
                        text = "اختيار يدوي لتاجر واحد، ثم تحديد تخصصه ونوعه (جملة/تجزئة) وقالب رسالته — بدون مزامنة تلقائية",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        lineHeight = 16.sp,
                    )
                }
                Pill(
                    text = "يدوي",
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
                normalizeArabic(supplier.template).contains(normalizedQuery) ||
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
                    text = "لا توجد نتائج مطابقة. غيّر الفئة أو السيارة أو أضف تاجراً جديداً من جهات الاتصال.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        } else {
            val shown = filtered.take(MAX_VISIBLE_TRADERS)
            shown.forEachIndexed { index, supplier ->
                SupplierCard(
                    supplier = supplier,
                    toneIndex = index,
                    onWhatsApp = {
                        openWhatsApp(context, supplier.phone, "السلام عليكم")
                        onToast("تم فتح محادثة واتساب مع ${supplier.name}")
                    },
                    onEdit = { openEditForm(supplier) },
                    onDelete = { pendingDelete = supplier },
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

    if (showContactPicker) {
        val list = contacts.orEmpty()
        ContactPickerDialog(
            contacts = list,
            existingPhones = suppliers.map { normalizePhone(it.phone) }.toSet(),
            onDismiss = { showContactPicker = false },
            onSelect = { name, phone -> onContactPicked(name, phone) },
            onAlreadyAdded = { onToast("هذا الرقم مضاف مسبقاً — يمكنك تعديل بياناته من قائمة التجار") },
        )
    }

    if (showForm) {
        key(formSeed) {
            val current = editing
            SupplierFormDialog(
                initial = current,
                prefillName = prefillName,
                prefillPhone = prefillPhone,
                nextId = (suppliers.maxOfOrNull { it.id } ?: 0) + 1,
                onPickContact = {
                    showForm = false
                    openContactPicker()
                },
                onDismiss = { showForm = false },
                onSave = { supplier ->
                    if (current == null) onAddSupplier(supplier) else onUpdateSupplier(supplier)
                    showForm = false
                },
            )
        }
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = scheme.surface,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    text = "حذف التاجر «${target.name}»؟",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = scheme.error,
                )
            },
            text = {
                Text(
                    text = "سيتم حذف التاجر من دليلك ولن يصل إليه أي طلب جديد. الطلبات والعروض السابقة لا تتأثر.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    lineHeight = 20.sp,
                )
            },
            confirmButton = {
                GradientButton(
                    text = "حذف التاجر",
                    icon = Icons.Rounded.Delete,
                    onClick = {
                        val id = target.id
                        pendingDelete = null
                        onDeleteSupplier(id)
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
    onWhatsApp: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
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
    val templatePreview = supplier.template
        .ifBlank { DEFAULT_TRADER_TEMPLATE }
        .replace("\n", " ")
        .trim()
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

        Spacer(Modifier.height(8.dp))
        Text(
            text = "القالب: $templatePreview",
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 15.sp,
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            MiniActionButton(
                label = "واتساب",
                icon = Icons.Rounded.Chat,
                container = scheme.primaryContainer,
                content = scheme.onPrimaryContainer,
                onClick = onWhatsApp,
                modifier = Modifier.weight(1f),
            )
            MiniActionButton(
                label = "تعديل",
                icon = Icons.Rounded.Edit,
                container = scheme.surfaceVariant,
                content = scheme.onSurfaceVariant,
                onClick = onEdit,
                modifier = Modifier.weight(1f),
            )
            MiniActionButton(
                label = "حذف",
                icon = Icons.Rounded.Delete,
                container = scheme.errorContainer,
                content = scheme.onErrorContainer,
                onClick = onDelete,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun MiniActionButton(
    label: String,
    icon: ImageVector,
    container: Color,
    content: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = container,
    ) {
        Row(
            modifier = Modifier.padding(vertical = 7.dp, horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = content,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ContactPickerDialog(
    contacts: List<Pair<String, String>>,
    existingPhones: Set<String>,
    onDismiss: () -> Unit,
    onSelect: (name: String, phone: String) -> Unit,
    onAlreadyAdded: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var search by remember { mutableStateOf("") }
    val normalizedSearch = normalizeArabic(search)
    val filtered = remember(contacts, normalizedSearch) {
        if (normalizedSearch.isEmpty()) {
            contacts
        } else {
            val digitsSearch = normalizePhone(search)
            contacts.filter { (name, phone) ->
                normalizeArabic(name).contains(normalizedSearch) ||
                    (digitsSearch.isNotEmpty() && phone.contains(digitsSearch))
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 22.dp),
            shape = RoundedCornerShape(26.dp),
            color = scheme.surface,
            border = BorderStroke(1.dp, scheme.outlineVariant),
            tonalElevation = 6.dp,
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "إضافة تاجر من جهات الاتصال",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = scheme.onSurface,
                    )
                    CircleIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = "إغلاق",
                        onClick = onDismiss,
                    )
                }
                Text(
                    text = "اختيار يدوي من جهات هاتفك — لا توجد مزامنة تلقائية لجهات الاتصال. اختر تاجراً واحداً ثم حدد تخصصه ونوعه وقالبه.",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    lineHeight = 17.sp,
                )
                Spacer(Modifier.height(10.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = scheme.surfaceVariant.copy(alpha = 0.5f),
                    border = BorderStroke(1.dp, scheme.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(7.dp))
                        BasicTextField(
                            value = search,
                            onValueChange = { search = it },
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 10.dp),
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(color = scheme.onSurface),
                            cursorBrush = SolidColor(scheme.primary),
                            decorationBox = { inner ->
                                Box {
                                    if (search.isEmpty()) {
                                        Text(
                                            text = "ابحث بالاسم أو الرقم...",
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
                Spacer(Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 430.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    if (filtered.isEmpty()) {
                        Text(
                            text = "لا يوجد جهة اتصال بهذا الاسم.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 22.dp),
                        )
                    } else {
                        filtered.forEachIndexed { index, (name, phone) ->
                            val exists = normalizePhone(phone) in existingPhones
                            Surface(
                                onClick = {
                                    if (exists) onAlreadyAdded() else onSelect(name, phone)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 5.dp),
                                shape = RoundedCornerShape(14.dp),
                                color = scheme.surfaceVariant.copy(alpha = 0.35f),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                                ) {
                                    Avatar(text = initialsOf(name), size = 34.dp, toneIndex = index)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = name,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = scheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = phone,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = scheme.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
                                    Pill(
                                        text = if (exists) "مضاف" else "اختيار",
                                        containerColor = if (exists) scheme.surfaceVariant else scheme.primaryContainer,
                                        contentColor = if (exists) scheme.onSurfaceVariant else scheme.onPrimaryContainer,
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                GhostButton(
                    text = "إلغاء",
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun SupplierFormDialog(
    initial: Supplier?,
    prefillName: String,
    prefillPhone: String,
    nextId: Int,
    onPickContact: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (Supplier) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var name by remember { mutableStateOf(initial?.name ?: prefillName) }
    var phone by remember { mutableStateOf(initial?.phone ?: prefillPhone) }
    var city by remember { mutableStateOf(initial?.city?.takeIf { it != "—" } ?: "") }
    var specialtyNote by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(initial?.category ?: CATEGORY_RETAIL) }
    var selectedBrands by remember { mutableStateOf(initial?.brands?.toSet() ?: emptySet()) }
    var selectedSpecialties by remember { mutableStateOf(initial?.specialties?.toSet() ?: emptySet()) }
    var template by remember {
        mutableStateOf(initial?.template?.takeIf { it.isNotBlank() } ?: DEFAULT_TRADER_TEMPLATE)
    }
    var error by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp),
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
                    text = if (initial == null) "تخصيص التاجر الجديد" else "تعديل التاجر وتخصصه",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = scheme.onSurface,
                )
                if (name.isNotBlank()) {
                    Text(
                        text = "$name · $phone",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
                if (initial == null) {
                    Spacer(Modifier.height(8.dp))
                    GhostButton(
                        text = "اختيار الاسم والرقم من جهات الاتصال",
                        icon = Icons.Rounded.Contacts,
                        onClick = onPickContact,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("اسم التاجر") },
                    shape = RoundedCornerShape(14.dp),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it; error = null },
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
                    label = { Text("المدينة / المنطقة (اختياري)") },
                    shape = RoundedCornerShape(14.dp),
                )

                Spacer(Modifier.height(12.dp))
                Text(
                    text = "نوع التعامل",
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
                        Column(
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
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) scheme.onPrimary else scheme.onSurfaceVariant,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = when (key) {
                                    CATEGORY_WHOLESALE -> "مورد / جملة"
                                    CATEGORY_RETAIL -> "قطعة بالتجزئة"
                                    else -> "قطع مستعملة"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) scheme.onPrimary.copy(alpha = 0.8f) else scheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    text = "السيارات التي يخدمها (التخصص حسب السيارة)",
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
                    text = "التخصص (نوع القطعة) — اختر واحداً أو أكثر",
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
                        if (rowSpecs.size == 1) Spacer(Modifier.weight(1f))
                    }
                }

                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = specialtyNote,
                    onValueChange = { specialtyNote = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("ملاحظة تخصص إضافية (اختياري)") },
                    shape = RoundedCornerShape(14.dp),
                )

                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = template,
                    onValueChange = { template = it; error = null },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("قالب الرسالة المرسلة تلقائياً لهذا التاجر") },
                    minLines = 3,
                    maxLines = 6,
                    shape = RoundedCornerShape(14.dp),
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "المتغيرات: {اسم_التاجر} · {السيارة} · {القطع} · {المحرك}",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                        lineHeight = 15.sp,
                    )
                    Text(
                        text = "القالب الافتراضي",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.primary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { template = DEFAULT_TRADER_TEMPLATE; error = null }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }

                if (!error.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = error.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.error,
                        fontWeight = FontWeight.Bold,
                    )
                }

                Spacer(Modifier.height(14.dp))
                GradientButton(
                    text = if (initial == null) "إضافة التاجر" else "حفظ التعديلات",
                    onClick = {
                        if (name.isBlank() || normalizePhone(phone).length < 7) {
                            error = "الاسم ورقم الواتساب الصحيح مطلوبان"
                            return@GradientButton
                        }
                        if (template.isBlank()) {
                            error = "اكتب قالب الرسالة المرسلة تلقائياً لهذا التاجر"
                            return@GradientButton
                        }
                        val inferredText = "$name $specialtyNote"
                        val brands = selectedBrands.toList().ifEmpty {
                            TraderMatcher.detectBrands(inferredText).toList()
                        }
                        val specs = selectedSpecialties.toList().ifEmpty {
                            TraderMatcher.detectSpecialties(listOf(inferredText)).toList().ifEmpty { listOf("general") }
                        }
                        onSave(
                            Supplier(
                                id = initial?.id ?: nextId,
                                name = name.trim(),
                                phone = normalizePhone(phone),
                                type = if (category == CATEGORY_DISMANTLE) "dismantle" else "new",
                                tags = listOfNotNull(
                                    categoryLabel(category),
                                    specialtyNote.trim().takeIf { it.isNotBlank() },
                                ),
                                city = city.trim().ifBlank { "—" },
                                rating = initial?.rating ?: "—",
                                response = initial?.response ?: "جديد",
                                category = category,
                                brands = brands,
                                specialties = specs,
                                template = template.trim().ifBlank { DEFAULT_TRADER_TEMPLATE },
                            )
                        )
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
