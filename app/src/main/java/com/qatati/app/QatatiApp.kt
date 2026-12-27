package com.qatati.app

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.qatati.app.data.AiClient
import com.qatati.app.data.AppRepository
import com.qatati.app.data.AppSettings
import com.qatati.app.data.InventoryItem
import com.qatati.app.data.Order
import com.qatati.app.data.PartLine
import com.qatati.app.data.Supplier
import com.qatati.app.data.TraderMatcher
import com.qatati.app.data.categoryLabel
import com.qatati.app.data.brandLabel
import com.qatati.app.data.specialtyLabel
import com.qatati.app.ui.components.GhostButton
import com.qatati.app.ui.components.GradientButton
import com.qatati.app.ui.screens.HomeScreen
import com.qatati.app.ui.screens.InventoryScreen
import com.qatati.app.ui.screens.OrderScreen
import com.qatati.app.ui.screens.SettingsScreen
import com.qatati.app.ui.screens.TradersScreen
import com.qatati.app.ui.theme.QatatiTheme
import com.qatati.app.util.normalizePhone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun QatatiApp(repo: AppRepository) {
    var darkTheme by rememberSaveable { mutableStateOf(true) }
    var screen by rememberSaveable { mutableStateOf("home") }
    var selectedOrderId by rememberSaveable { mutableStateOf<Int?>(null) }

    var orders by remember { mutableStateOf(repo.loadOrders()) }
    var inventory by remember { mutableStateOf(repo.loadInventory()) }
    var suppliers by remember { mutableStateOf(repo.loadSuppliers()) }
    var settings by remember { mutableStateOf(repo.loadSettings()) }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    fun showToast(message: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    val activeOrders = orders.filter { it.status != "ignored" }
    val ignoredOrders = orders.filter { it.status == "ignored" }

    fun refreshInbox() {
        val inbox = repo.readInbox()
        if (inbox.isEmpty()) {
            showToast("لا توجد رسائل واتساب جديدة")
            return
        }
        val currentSettings = settings
        val canUseAi = currentSettings.apiKey.isNotBlank() && currentSettings.model.isNotBlank()
        if (canUseAi) showToast("جاري تحليل ${inbox.size} رسالة بالذكاء الاصطناعي...")
        scope.launch {
            val analyzed = withContext(Dispatchers.IO) {
                // Parse all new messages in parallel so one slow model call doesn't serialize the rest.
                coroutineScope {
                    inbox.map { message ->
                        async {
                            val parsed = if (canUseAi) {
                                runCatching {
                                    AiClient.parseOrder(
                                        baseUrl = currentSettings.baseUrl,
                                        apiKey = currentSettings.apiKey,
                                        model = currentSettings.model,
                                        message = message.body,
                                    ).getOrNull()
                                }.getOrNull()
                            } else {
                                null
                            }
                            Triple(message, parsed, message.body.take(160))
                        }
                    }.awaitAll()
                }
            }
            var nextId = (orders.maxOfOrNull { it.id } ?: 1041) + 1
            var aiUsed = 0
            var aiFailed = 0
            val created = analyzed.map { (message, parsed, raw) ->
                if (parsed != null) aiUsed++ else if (canUseAi) aiFailed++
                val parts = (parsed?.parts?.takeIf { it.isNotEmpty() } ?: fallbackParts(raw)).map { PartLine(it) }
                Order(
                    id = nextId++,
                    customerName = parsed?.customerName?.takeIf { it.isNotBlank() }
                        ?: message.title.ifBlank { "عميل واتساب" },
                    customerPhone = "",
                    timeLabel = "الآن",
                    vehicle = parsed?.vehicle?.takeIf { it.isNotBlank() } ?: "غير محدد",
                    engine = parsed?.engine?.takeIf { it.isNotBlank() } ?: "—",
                    message = message.body,
                    parts = parts,
                    offers = emptyList(),
                    status = "new",
                    confidence = if (parsed != null) 96 else 70,
                    traderCount = 0,
                )
            }
            val updated = created + orders
            orders = updated
            repo.saveOrders(updated)
            repo.clearInbox()
            selectedOrderId = created.first().id
            val suffix = when {
                aiUsed > 0 && aiFailed > 0 -> " · الذكاء الاصطناعي: $aiUsed نجحت، $aiFailed فشلت (استخراج محلي)"
                aiUsed > 0 -> " · حُللت بالذكاء الاصطناعي"
                aiFailed > 0 -> " · تعذر الذكاء الاصطناعي، تم الاستخراج المحلي"
                else -> ""
            }
            showToast("وصلت ${inbox.size} رسالة واتساب جديدة$suffix")
        }
    }

    QatatiTheme(darkTheme = darkTheme) {
        val scheme = MaterialTheme.colorScheme
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            scheme.background,
                            scheme.surface.copy(alpha = 0.75f),
                            scheme.background,
                        )
                    )
                )
        ) {
            Scaffold(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding(),
                containerColor = Color.Transparent,
                snackbarHost = {
                    SnackbarHost(snackbarHostState) { data ->
                        Snackbar(
                            snackbarData = data,
                            shape = RoundedCornerShape(14.dp),
                            containerColor = scheme.inverseSurface,
                            contentColor = scheme.inverseOnSurface,
                        )
                    }
                },
                bottomBar = {
                    BottomNav(
                        current = screen,
                        scheme = scheme,
                        onSelect = { key ->
                            screen = key
                            if (key == "order" && selectedOrderId == null) {
                                selectedOrderId = orders.firstOrNull { it.status != "ignored" }?.id
                            }
                        },
                    )
                },
            ) { padding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                ) {
                    when (screen) {
                        "home" -> HomeScreen(
                            orders = activeOrders,
                            ignoredOrders = ignoredOrders,
                            settings = settings,
                            darkTheme = darkTheme,
                            onToggleTheme = { darkTheme = !darkTheme },
                            onRefresh = { refreshInbox() },
                            onOpenOrder = { id ->
                                selectedOrderId = id
                                screen = "order"
                            },
                            onGoOrders = {
                                selectedOrderId = activeOrders.firstOrNull()?.id
                                screen = "order"
                            },
                            onGoTraders = { screen = "traders" },
                            onGoInventory = { screen = "inventory" },
                            onGoSettings = { screen = "settings" },
                            onRestoreOrder = { id ->
                                val restored = orders.map {
                                    if (it.id == id) {
                                        it.copy(status = if (it.offers.isNotEmpty()) "ready" else "new")
                                    } else {
                                        it
                                    }
                                }
                                orders = restored
                                repo.saveOrders(restored)
                                showToast("تمت استعادة الطلب #$id إلى الطلبات النشطة")
                            },
                            onDeleteOrder = { id ->
                                val remaining = orders.filterNot { it.id == id }
                                orders = remaining
                                repo.saveOrders(remaining)
                                if (selectedOrderId == id) {
                                    selectedOrderId = remaining.firstOrNull { it.status != "ignored" }?.id
                                }
                                showToast("تم حذف الطلب #$id نهائياً")
                            },
                        )

                        "order" -> {
                            val order = orders.firstOrNull { it.id == selectedOrderId }
                                ?: orders.firstOrNull { it.status != "ignored" }
                                ?: orders.firstOrNull()
                            if (order != null) {
                                OrderScreen(
                                    order = order,
                                    suppliers = suppliers,
                                    settings = settings,
                                    onBack = { screen = "home" },
                                    onUpdateOrder = { updated ->
                                        orders = orders.map { if (it.id == updated.id) updated else it }
                                        repo.saveOrders(orders)
                                    },
                                    onIgnore = {
                                        val updatedOrders = orders.map {
                                            if (it.id == order.id) it.copy(status = "ignored") else it
                                        }
                                        orders = updatedOrders
                                        repo.saveOrders(updatedOrders)
                                        selectedOrderId = updatedOrders.firstOrNull { it.status != "ignored" }?.id
                                        screen = "home"
                                        showToast("تم تجاهل الطلب #${order.id} — يمكنك استعادته من الرئيسية")
                                    },
                                    onDelete = {
                                        val remaining = orders.filterNot { it.id == order.id }
                                        orders = remaining
                                        repo.saveOrders(remaining)
                                        selectedOrderId = remaining.firstOrNull { it.status != "ignored" }?.id
                                            ?: remaining.firstOrNull()?.id
                                        screen = "home"
                                        showToast("تم حذف الطلب #${order.id} نهائياً")
                                    },
                                    onToast = { showToast(it) },
                                )
                            } else {
                                EmptyOrder(onGoHome = { screen = "home" })
                            }
                        }

                        "traders" -> TradersScreen(
                            suppliers = suppliers,
                            onImportContacts = { contacts ->
                                val existing = suppliers.map { normalizePhone(it.phone) }.toSet()
                                var nextId = (suppliers.maxOfOrNull { it.id } ?: 0) + 1
                                val imported = contacts
                                    .filter { (_, phone) -> phone.isNotBlank() && phone !in existing }
                                    .map { (name, phone) ->
                                        val category = TraderMatcher.autoCategory(name)
                                        val brands = TraderMatcher.autoBrands(name)
                                        val specialties = TraderMatcher.autoSpecialties(name)
                                        Supplier(
                                            id = nextId++,
                                            name = name,
                                            phone = phone,
                                            type = if (category == "dismantle") "dismantle" else "new",
                                            tags = listOf("جهة اتصال", categoryLabel(category)) +
                                                brands.map { brandLabel(it) } +
                                                specialties.map { specialtyLabel(it) },
                                            city = "—",
                                            rating = "—",
                                            response = "جديد",
                                            category = category,
                                            brands = brands,
                                            specialties = specialties,
                                        )
                                    }
                                if (imported.isEmpty()) {
                                    showToast("كل جهات الاتصال مضافة مسبقاً")
                                } else {
                                    suppliers = imported + suppliers
                                    repo.saveSuppliers(suppliers)
                                    showToast("تم استيراد ${imported.size} جهة اتصال مع تصنيف تلقائي حسب الاسم (عدّل التصنيف عند الحاجة)")
                                }
                            },
                            onAddSupplier = { supplier ->
                                suppliers = listOf(supplier) + suppliers
                                repo.saveSuppliers(suppliers)
                                showToast("تم حفظ التاجر ${supplier.name}")
                            },
                            onToast = { showToast(it) },
                        )

                        "inventory" -> InventoryScreen(
                            inventory = inventory,
                            sarRate = settings.sarToYerRate,
                            settings = settings,
                            onAddMany = { items ->
                                inventory = items + inventory
                                repo.saveInventory(inventory)
                            },
                            onAddItem = { item ->
                                inventory = listOf(item) + inventory
                                repo.saveInventory(inventory)
                                showToast("تمت إضافة القطعة إلى المخزون")
                            },
                            onToast = { showToast(it) },
                        )

                        "settings" -> SettingsScreen(
                            settings = settings,
                            onSettingsChange = { updated ->
                                settings = updated
                                repo.saveSettings(updated)
                            },
                            onToast = { showToast(it) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BottomNav(
    current: String,
    scheme: ColorScheme,
    onSelect: (String) -> Unit,
) {
    val items: List<Triple<String, String, ImageVector>> = listOf(
        Triple("home", "الرئيسية", Icons.Rounded.Home),
        Triple("order", "الطلب", Icons.Rounded.ReceiptLong),
        Triple("traders", "التجار", Icons.Rounded.People),
        Triple("inventory", "المخزون", Icons.Rounded.Inventory2),
        Triple("settings", "الإعدادات", Icons.Rounded.Settings),
    )
    Surface(
        color = scheme.surface.copy(alpha = 0.98f),
        tonalElevation = 8.dp,
        shadowElevation = 14.dp,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEach { (key, label, icon) ->
                val selected = current == key
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (selected) scheme.primaryContainer else Color.Transparent)
                        .clickable { onSelect(key) }
                        .padding(vertical = 8.dp, horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                        modifier = Modifier.size(21.dp),
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyOrder(onGoHome: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "لا توجد طلبات بعد",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = scheme.onBackground,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "فعّل استماع إشعارات واتساب من الإعدادات ثم اضغط تحديث في الرئيسية.",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(14.dp))
        GradientButton(
            text = "العودة للرئيسية",
            onClick = onGoHome,
        )
    }
}

/** Simple local fallback splitter used when AI is not configured or a request fails. */
private fun fallbackParts(body: String): List<String> =
    body.split(Regex("[،,؛;\\n]+|\\s+و(?=\\S)"))
        .map { it.trim().trim('.', '!', '؟', '?') }
        .filter { it.length > 1 }
        .take(12)
        .ifEmpty { listOf(body.take(120)) }
