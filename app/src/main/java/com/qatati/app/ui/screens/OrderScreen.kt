package com.qatati.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.qatati.app.data.AiClient
import com.qatati.app.data.AppSettings
import com.qatati.app.data.MessageClassifier
import com.qatati.app.data.applyOffersToParts
import com.qatati.app.data.renderTraderTemplate
import com.qatati.app.data.CATEGORY_DISMANTLE
import com.qatati.app.data.CATEGORY_WHOLESALE
import com.qatati.app.data.Order
import com.qatati.app.data.Offer
import com.qatati.app.data.PartLine
import com.qatati.app.data.SupplierMatch
import com.qatati.app.data.TraderMatcher
import com.qatati.app.data.bestOffer
import com.qatati.app.data.buildReplyText
import com.qatati.app.data.categoryLabel
import com.qatati.app.data.customerPrice
import com.qatati.app.data.formatNumber
import com.qatati.app.data.formatYer
import com.qatati.app.data.initialsOf
import com.qatati.app.data.localOfferAnalysis
import com.qatati.app.data.normalizeArabic
import com.qatati.app.data.orderInquiryText
import com.qatati.app.data.statusLabel
import com.qatati.app.ui.components.Avatar
import com.qatati.app.ui.components.CircleIconButton
import com.qatati.app.ui.components.GhostButton
import com.qatati.app.ui.components.GradientButton
import com.qatati.app.ui.components.Pill
import com.qatati.app.ui.components.SectionHead
import com.qatati.app.ui.components.SoftCard
import com.qatati.app.util.copyToClipboard
import com.qatati.app.util.openWhatsApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun OrderScreen(
    order: Order,
    suppliers: List<com.qatati.app.data.Supplier>,
    settings: AppSettings,
    onBack: () -> Unit,
    onUpdateOrder: (Order) -> Unit,
    onIgnore: () -> Unit,
    onDelete: () -> Unit,
    onToast: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showSendDialog by remember { mutableStateOf(false) }
    var replyLoading by remember { mutableStateOf(false) }
    var analysisLoading by remember { mutableStateOf(false) }
    var showOffersDialog by remember { mutableStateOf(false) }
    var offerExtracting by remember { mutableStateOf(false) }
    var offerError by remember { mutableStateOf<String?>(null) }
    var confirmIgnore by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val matches = remember(order, suppliers) { TraderMatcher.matchSuppliers(order, suppliers, limit = 6) }
    val hasAiReply = !order.aiReply.isNullOrBlank() && order.aiReplyRaise == 0

    fun generateAiReply() {
        if (replyLoading) return
        val priced = order.parts.filter { it.basePrice != null }
        if (priced.isEmpty()) {
            onToast("أضف أسعار القطع أولاً حتى يتولد الرد")
            return
        }
        if (settings.apiKey.isBlank() || settings.model.isBlank()) {
            onToast("أضف مفتاح API وموديل الذكاء الاصطناعي من الإعدادات")
            return
        }
        val pricePairs = priced.map { it.name to formatYer(customerPrice(it.basePrice!!, 0)) }
        val totalText = formatYer(priced.sumOf { customerPrice(it.basePrice!!, 0) })
        replyLoading = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                AiClient.generateReply(
                    baseUrl = settings.baseUrl,
                    apiKey = settings.apiKey,
                    model = settings.model,
                    customerName = order.customerName,
                    vehicle = order.vehicle,
                    parts = pricePairs,
                    totalText = totalText,
                )
            }
            result.onSuccess { text ->
                onUpdateOrder(order.copy(aiReply = text, aiReplyRaise = 0))
                onToast("تم توليد الرد بالذكاء الاصطناعي ✓")
            }.onFailure { e ->
                onToast("تعذر توليد الرد بالذكاء: ${e.message ?: "خطأ"} — تم الإبقاء على القالب المحلي")
            }
            replyLoading = false
        }
    }

    fun runOfferAnalysis(targetOrder: Order, targetOffers: List<Offer>) {
        if (analysisLoading) return
        if (targetOffers.isEmpty()) {
            onToast("لا توجد عروض لتحليلها")
            return
        }
        if (settings.apiKey.isBlank() || settings.model.isBlank()) {
            onToast("أضف مفتاح API وموديل الذكاء الاصطناعي من الإعدادات")
            return
        }
        analysisLoading = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                AiClient.analyzeOffers(
                    baseUrl = settings.baseUrl,
                    apiKey = settings.apiKey,
                    model = settings.model,
                    order = targetOrder,
                    offers = targetOffers,
                )
            }
            result.onSuccess { text ->
                onUpdateOrder(targetOrder.copy(aiOfferAnalysis = text))
                onToast("تم تحليل العروض بالذكاء الاصطناعي ✓")
            }.onFailure { e ->
                onToast("تعذر تحليل العروض: ${e.message ?: "خطأ"} — يظهر الملخص المحلي")
            }
            analysisLoading = false
        }
    }

    fun extractOffers(text: String) {
        if (offerExtracting) return
        if (text.isBlank()) {
            offerError = "الصق رسالة أو أكثر من رسائل التجار أولاً"
            return
        }
        if (settings.apiKey.isBlank() || settings.model.isBlank()) {
            offerError = "أضف مفتاح API وموديل الذكاء الاصطناعي من الإعدادات"
            return
        }
        offerExtracting = true
        offerError = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                AiClient.parseOffers(
                    baseUrl = settings.baseUrl,
                    apiKey = settings.apiKey,
                    model = settings.model,
                    messageText = text,
                    sarToYerRate = settings.sarToYerRate,
                )
            }
            result.onSuccess { parsed ->
                val newOffers = parsed.map { p ->
                    val normName = normalizeArabic(p.traderName)
                    val sup = suppliers.firstOrNull { s ->
                        val ns = normalizeArabic(s.name)
                        ns.contains(normName) || normName.contains(ns) ||
                            (p.traderPhone.isNotBlank() && s.phone == p.traderPhone)
                    }
                    Offer(
                        traderName = p.traderName,
                        traderPhone = p.traderPhone.ifBlank { sup?.phone ?: "" },
                        basePrice = p.basePrice,
                        condition = p.condition.ifBlank { "—" },
                        city = if (p.city != "—" && p.city.isNotBlank()) p.city else sup?.city ?: "—",
                        rating = sup?.rating ?: "—",
                        response = sup?.response ?: "—",
                        partName = p.note,
                    )
                }
                val existing = order.offers
                val merged = (existing + newOffers.filter { n ->
                    existing.none { it.traderName == n.traderName && it.basePrice == n.basePrice }
                }).sortedBy { it.basePrice }
                val added = merged.size - existing.size
                if (added == 0) {
                    offerError = "العروض المستخرجة موجودة مسبقاً في الطلب"
                } else {
                    val updated = order.copy(
                        offers = merged,
                        parts = applyOffersToParts(order.parts, merged),
                        status = "ready",
                        aiOfferAnalysis = null,
                        traderCount = maxOf(order.traderCount, merged.size),
                    )
                    onUpdateOrder(updated)
                    showOffersDialog = false
                    offerError = null
                    onToast("تم استخراج $added عرض · جاري تحليل العروض بالذكاء...")
                    analysisLoading = true
                    val analysis = withContext(Dispatchers.IO) {
                        AiClient.analyzeOffers(
                            baseUrl = settings.baseUrl,
                            apiKey = settings.apiKey,
                            model = settings.model,
                            order = updated,
                            offers = merged,
                        )
                    }
                    analysis.onSuccess { txt ->
                        onUpdateOrder(updated.copy(aiOfferAnalysis = txt))
                        onToast("تم استخراج $added عرض وتحليلها بالذكاء الاصطناعي ✓")
                    }.onFailure { e ->
                        onToast("تم استخراج $added عرض · تعذر التحليل الذكي: ${e.message ?: "خطأ"} — يظهر الملخص المحلي")
                    }
                    analysisLoading = false
                }
            }.onFailure { e ->
                offerError = "تعذر استخراج العروض: ${e.message ?: "خطأ غير معروف"}"
            }
            offerExtracting = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp),
    ) {
        Spacer(Modifier.height(10.dp))

        // Page header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CircleIconButton(
                icon = Icons.Rounded.ArrowForward,
                contentDescription = "رجوع",
                onClick = onBack,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "تفاصيل الطلب #${order.id}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = scheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${order.customerName} · واتساب",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Pill(
                text = statusLabel(order.status),
                containerColor = when (order.status) {
                    "ready" -> scheme.secondaryContainer
                    "new" -> scheme.primaryContainer
                    "sent" -> scheme.surfaceVariant
                    else -> scheme.tertiaryContainer
                },
                contentColor = when (order.status) {
                    "ready" -> scheme.onSecondaryContainer
                    "new" -> scheme.onPrimaryContainer
                    "sent" -> scheme.onSurfaceVariant
                    else -> scheme.onTertiaryContainer
                },
            )
        }

        // Customer & vehicle card
        SoftCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Avatar(text = initialsOf(order.customerName), size = 40.dp, toneIndex = 0)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = order.customerName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "الرسالة الأصلية · ${order.timeLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
                Pill(
                    text = "واتساب",
                    icon = Icons.Rounded.Chat,
                    containerColor = scheme.surfaceVariant,
                    contentColor = scheme.onSurfaceVariant,
                )
            }

            if (order.status == "waiting_vehicle") {
                Spacer(Modifier.height(10.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = scheme.tertiaryContainer.copy(alpha = 0.65f),
                ) {
                    Text(
                        text = "⚠ الطلب يفتقد نوع السيارة وسنة الصنع — تم تجهيز رد تلقائي للعميل يطلب منه توضيح نوع السيارة وسنة الصنع.",
                        modifier = Modifier.padding(11.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onTertiaryContainer,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 17.sp,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                VehicleTile(
                    modifier = Modifier.weight(1f),
                    value = order.vehicle,
                    label = "السيارة",
                )
                VehicleTile(
                    modifier = Modifier.weight(1f),
                    value = order.engine,
                    label = "المحرك",
                )
                VehicleTile(
                    modifier = Modifier.weight(1f),
                    value = "${order.parts.size} قطع",
                    label = "مطلوبة",
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // AI analysis card
        SoftCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(scheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Column {
                        Text(
                            text = "تحليل الذكاء الاصطناعي",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onSurface,
                        )
                        Text(
                            text = "استخراج تلقائي من الرسالة",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
                Pill(
                    text = "ثقة ${order.confidence}%",
                    containerColor = scheme.secondaryContainer,
                    contentColor = scheme.onSecondaryContainer,
                )
            }

            Spacer(Modifier.height(10.dp))
            PartChips(parts = order.parts)

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(13.dp))
                    .background(scheme.secondaryContainer.copy(alpha = 0.6f))
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = scheme.onSecondaryContainer,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = if (order.status == "waiting_vehicle") {
                        "بانتظار نوع السيارة وسنة الصنع من العميل · هامش الربح 15% مضاف تلقائياً"
                    } else {
                        "تم التحقق من الطلب · هامش الربح 15% مضاف تلقائياً"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSecondaryContainer,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        OrderSteps(status = order.status)
        Spacer(Modifier.height(8.dp))
        AutoPipelineCard(order = order, matchesCount = matches.size, pendingVehicle = order.status == "waiting_vehicle")
        Spacer(Modifier.height(4.dp))

        // Suitable traders matched by category, car brands and part specialties
        SectionHead(
            title = "التجار المناسبون لهذا الطلب (${matches.size})",
            actionText = "دليل التجار",
            onAction = { onToast("افتح تبويب «التجار» من الشريط السفلي لتصنيف القائمة كاملة") },
        )
        if (matches.isEmpty()) {
            SoftCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "لا يوجد تجار مصنّفون يطابقون سيارة/تخصص هذا الطلب حالياً. صنّف التجار من تبويب «التجار» (جملة / تجزئة / تشليح + السيارات + التخصص) وسيظهرون هنا تلقائياً.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    lineHeight = 20.sp,
                )
            }
        } else {
            Text(
                text = "مرتبون حسب مطابقة السيارة ثم التخصص ثم الفئة — يُرسل الطلب تلقائياً لقالب كل تاجر عند عدم توفر القطع بالمخزون، أو اضغط «استفسار» يدوياً.",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                lineHeight = 17.sp,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            matches.forEachIndexed { index, match ->
                SuitableTraderCard(
                    match = match,
                    toneIndex = index,
                    onInquiry = {
                        val msg = renderTraderTemplate(match.supplier.template, match.supplier.name, order)
                        openWhatsApp(context, match.supplier.phone, msg)
                        onToast("تم فتح واتساب للاستفسار من ${match.supplier.name} بقالبه المخصص")
                    },
                )
            }
            Spacer(Modifier.height(4.dp))
        }

        // Offers
        SectionHead(
            title = "العروض الواردة (${order.offers.size})",
            actionText = "لصق عروض التجار",
            onAction = {
                offerError = null
                showOffersDialog = true
            },
        )
        if (order.offers.isEmpty()) {
            SoftCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = if (order.status == "waiting_vehicle") {
                        "بانتظار رد العميل بنوع السيارة وسنة الصنع. يمكنك أيضاً لصق عروض التجار يدوياً."
                    } else {
                        "لم تصل عروض بعد. عند وصول رد تاجر على واتساب يُقرأ ويُستخرج السعر تلقائياً، أو الصق رسائل العروض هنا ليستخرجها الذكاء الاصطناعي."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        } else {
            val sortedOffers = order.offers.sortedBy { it.basePrice }
            val best = order.bestOffer()
            sortedOffers.forEachIndexed { index, offer ->
                OfferCard(
                    offer = offer,
                    isBest = offer === best && index == 0,
                    toneIndex = index,
                )
            }
        }

        if (order.offers.isNotEmpty()) {
            SoftCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "تحليل عروض التجار",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onSurface,
                        )
                    }
                    Pill(
                        text = if (order.aiOfferAnalysis != null) "ذكاء اصطناعي" else "ملخص محلي",
                        containerColor = if (order.aiOfferAnalysis != null) scheme.primaryContainer else scheme.surfaceVariant,
                        contentColor = if (order.aiOfferAnalysis != null) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = scheme.surfaceVariant.copy(alpha = 0.5f),
                    border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.8f)),
                ) {
                    Text(
                        text = order.aiOfferAnalysis ?: localOfferAnalysis(order.offers),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurface,
                        lineHeight = 22.sp,
                    )
                }
                Spacer(Modifier.height(10.dp))
                GhostButton(
                    text = when {
                        analysisLoading -> "جاري تحليل العروض بالذكاء... (5–10 ث)"
                        order.aiOfferAnalysis != null -> "إعادة تحليل العروض بالذكاء الاصطناعي"
                        else -> "تحليل العروض بالذكاء الاصطناعي"
                    },
                    icon = Icons.Rounded.AutoAwesome,
                    onClick = { if (!analysisLoading) runOfferAnalysis(order, order.offers) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        // Suggested reply
        SoftCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = if (order.status == "waiting_vehicle") "السؤال التلقائي للعميل" else "الرد المجهّز للعميل",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                    )
                }
                Pill(
                    text = if (hasAiReply) "ذكاء اصطناعي" else "قالب محلي",
                    icon = if (hasAiReply) Icons.Rounded.AutoAwesome else null,
                    containerColor = if (hasAiReply) scheme.primaryContainer else scheme.surfaceVariant,
                    contentColor = if (hasAiReply) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (order.status == "waiting_vehicle") {
                    "يُرسل تلقائياً عند استلام طلب قطع بدون نوع سيارة — والإرسال النهائي بموافقتك"
                } else {
                    "كل قطعة في سطر مع سعرها بالريال اليمني · هامش الربح 15% مضاف تلقائياً · إرسال الرد للعميل بموافقتك فقط"
                },
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = scheme.surfaceVariant.copy(alpha = 0.5f),
                border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.8f)),
            ) {
                Text(
                    text = replyFor(order, 0),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurface,
                    lineHeight = 23.sp,
                )
            }
            Spacer(Modifier.height(8.dp))
            GhostButton(
                text = when {
                    replyLoading -> "جاري توليد الرد بالذكاء... (5–10 ث)"
                    hasAiReply -> "إعادة توليد الرد بالذكاء الاصطناعي"
                    else -> "توليد الرد بالذكاء الاصطناعي"
                },
                icon = Icons.Rounded.AutoAwesome,
                onClick = { if (!replyLoading) generateAiReply() },
                modifier = Modifier.fillMaxWidth(),
            )
            if (hasAiReply && order.status != "waiting_vehicle") {
                Text(
                    text = "الرد صيغ بالذكاء الاصطناعي وتم التحقق من كل قطعة وسعرها والإجمالي. أي رفع سعر عند الإرسال يستخدم القالب المحلي لضمان دقة الأسعار.",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(top = 5.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GradientButton(
                    text = when (order.status) {
                        "sent" -> "إعادة الإرسال"
                        "waiting_vehicle" -> "موافقة وإرسال سؤال السيارة"
                        else -> "موافقة وإرسال للعميل"
                    },
                    icon = Icons.Rounded.Send,
                    onClick = { showSendDialog = true },
                    modifier = Modifier.weight(1f),
                )
                GhostButton(
                    text = "رفع السعر",
                    onClick = { showSendDialog = true },
                    modifier = Modifier.width(104.dp),
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (order.status != "ignored") {
                GhostButton(
                    text = "تجاهل الطلب",
                    icon = Icons.Rounded.Block,
                    onClick = { confirmIgnore = true },
                    modifier = Modifier.weight(1f),
                )
            }
            GhostButton(
                text = "حذف الطلب",
                icon = Icons.Rounded.Delete,
                onClick = { confirmDelete = true },
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(Modifier.height(26.dp))
    }

    if (showSendDialog) {
        SendReplyDialog(
            order = order,
            onDismiss = { showSendDialog = false },
            onConfirm = { extraPercent, openWhatsApp ->
                val finalText = replyFor(order, extraPercent)
                copyToClipboard(context, finalText)
                if (openWhatsApp) {
                    openWhatsApp(context, order.customerPhone, finalText)
                }
                onUpdateOrder(order.copy(status = "sent"))
                showSendDialog = false
                onToast(
                    if (extraPercent > 0) "تم اعتماد الرد مع رفع السعر +$extraPercent%"
                    else "تم اعتماد الرد للعميل"
                )
            },
        )
    }

    if (showOffersDialog) {
        PasteOffersDialog(
            existingCount = order.offers.size,
            extracting = offerExtracting,
            error = offerError,
            onDismiss = {
                showOffersDialog = false
                offerError = null
            },
            onExtract = { extractOffers(it) },
        )
    }

    if (confirmIgnore) {
        AlertDialog(
            onDismissRequest = { confirmIgnore = false },
            containerColor = scheme.surface,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    text = "تجاهل الطلب #${order.id}؟",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                )
            },
            text = {
                Text(
                    text = "سيختفي الطلب من الرئيسية وقائمة الطلبات النشطة، ويمكنك استعادته لاحقاً من قسم «الطلبات المتجاهلة» في الرئيسية.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    lineHeight = 20.sp,
                )
            },
            confirmButton = {
                GradientButton(
                    text = "تجاهل",
                    icon = Icons.Rounded.Block,
                    onClick = {
                        confirmIgnore = false
                        onIgnore()
                    },
                )
            },
            dismissButton = {
                GhostButton(
                    text = "إلغاء",
                    onClick = { confirmIgnore = false },
                )
            },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = scheme.surface,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    text = "حذف الطلب #${order.id} نهائياً؟",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = scheme.error,
                )
            },
            text = {
                Text(
                    text = "سيُحذف الطلب وجميع عروضه ورسائله من التطبيق نهائياً، ولا يمكن التراجع عن الحذف. إن أردت إخفاءه مؤقتاً استخدم «تجاهل الطلب».",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    lineHeight = 20.sp,
                )
            },
            confirmButton = {
                GradientButton(
                    text = "حذف نهائي",
                    icon = Icons.Rounded.Delete,
                    onClick = {
                        confirmDelete = false
                        onDelete()
                    },
                )
            },
            dismissButton = {
                GhostButton(
                    text = "إلغاء",
                    onClick = { confirmDelete = false },
                )
            },
        )
    }
}

@Composable
private fun VehicleTile(
    modifier: Modifier,
    value: String,
    label: String,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(scheme.surfaceVariant.copy(alpha = 0.5f))
            .border(1.dp, scheme.outlineVariant, RoundedCornerShape(14.dp))
            .padding(horizontal = 6.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.ExtraBold,
            color = scheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun PartChips(parts: List<PartLine>) {
    val scheme = MaterialTheme.colorScheme
    if (parts.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        parts.chunked(2).forEach { rowParts ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                rowParts.forEach { part ->
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(11.dp),
                        color = scheme.surfaceVariant.copy(alpha = 0.75f),
                        border = BorderStroke(1.dp, scheme.outlineVariant),
                    ) {
                        Text(
                            text = part.name,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurface,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 16.sp,
                        )
                    }
                }
                if (rowParts.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun OrderSteps(status: String) {
    val scheme = MaterialTheme.colorScheme
    val labels = listOf("استلام", "تحليل", "مخزون", "تجار", "رد التاجر", "العروض", "الرد", "موافقة")
    val currentStage = when (status) {
        "new" -> 1
        "waiting_vehicle" -> 2
        "searching" -> 4
        "ready" -> 7
        "sent" -> 8
        else -> 5
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        labels.forEachIndexed { index, label ->
            val done = index < currentStage
            val current = index == currentStage
            val dotColor = when {
                done -> scheme.primary
                current -> scheme.tertiary
                else -> scheme.surfaceVariant
            }
            val contentColor = when {
                done -> scheme.onPrimary
                current -> scheme.onTertiary
                else -> scheme.onSurfaceVariant
            }
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                        .border(1.dp, scheme.outlineVariant, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (done) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(11.dp),
                        )
                    }
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        done -> scheme.primary
                        current -> scheme.onSurface
                        else -> scheme.onSurfaceVariant
                    },
                    fontWeight = if (done || current) FontWeight.Bold else FontWeight.Normal,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    fontSize = 9.sp,
                )
            }
        }
    }
}

@Composable
private fun AutoPipelineCard(
    order: Order,
    matchesCount: Int,
    pendingVehicle: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    val pricedCount = order.parts.count { it.basePrice != null }
    val totalParts = order.parts.size
    val missingCount = totalParts - pricedCount

    @Composable
    fun StepRow(step: String, title: String, detail: String, state: Int) {
        // state: 2 done, 1 active, 0 waiting
        val tint = when (state) {
            2 -> scheme.secondary
            1 -> scheme.tertiary
            else -> scheme.onSurfaceVariant
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(if (state == 2) scheme.secondaryContainer else scheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (state == 2) "✓" else step,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (state == 2) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
                    fontWeight = FontWeight.Bold,
                    fontSize = 9.sp,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = tint,
                )
                Text(
                    text = detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    lineHeight = 16.sp,
                )
            }
        }
    }

    SoftCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "المسار التلقائي",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
            )
            Pill(
                text = "تلقائي حتى موافقتك",
                containerColor = scheme.primaryContainer,
                contentColor = scheme.onPrimaryContainer,
            )
        }
        Spacer(Modifier.height(4.dp))
        StepRow("1", "استلام الرسالة وتصنيفها", "طلب قطع من محادثة فردية (المجموعات تُتجاهل)", 2)
        StepRow("2", "تحليل الطلب", "استخراج القطع والسيارة والمحرك", if (order.confidence >= 80) 2 else 1)
        if (pendingVehicle) {
            StepRow("3", "نوع السيارة ناقص", "تم تجهيز سؤال تلقائي للعميل عن نوع السيارة وسنة الصنع", 1)
        } else {
            StepRow(
                "3",
                "فحص المخزون",
                if (missingCount == 0) "كل القطع ($totalParts) متوفرة في مخزونك — لا حاجة للتواصل مع التجار"
                else "$pricedCount من $totalParts متوفرة بالمخزون · $missingCount تحتاج التجار",
                2,
            )
            StepRow(
                "4",
                "اختيار التجار المتخصصين",
                if (missingCount == 0) "لا حاجة — القطع متوفرة" else "$matchesCount تاجر مطابق للسيارة والتخصص ونوع التعامل",
                if (missingCount == 0) 2 else if (order.traderCount > 0) 2 else 1,
            )
            StepRow(
                "5",
                "الإرسال التلقائي للتجار",
                if (missingCount == 0) "لم يُرسل شيء" else "${order.traderCount} استفسار مجهّز بقالب كل تاجر · يفتح واتساب ويرسل تلقائياً",
                if (missingCount == 0 || order.traderCount > 0) 2 else 1,
            )
            StepRow(
                "6",
                "قراءة ردود التجار واستخراج الأسعار",
                if (order.offers.isEmpty()) "بانتظار رد التاجر على واتساب" else "${order.offers.size} عرض مستخرج تلقائياً",
                if (order.offers.isNotEmpty()) 2 else if (order.traderCount > 0) 1 else 0,
            )
            StepRow(
                "7",
                "تجهيز الرد للعميل بهامش 15%",
                if (pricedCount > 0) "تم تسعير $pricedCount قطعة بالريال اليمني وطرح 15% ربح" else "يُجهّز تلقائياً عند وصول أول عرض",
                if (pricedCount > 0) 2 else 0,
            )
        }
        StepRow(
            "8",
            "إرسال الرد للعميل",
            if (order.status == "sent") "تم الإرسال للعميل ✓" else "بموافقتك فقط — اضغط «موافقة وإرسال»",
            if (order.status == "sent") 2 else 0,
        )
    }
}

@Composable
private fun OfferCard(
    offer: Offer,
    isBest: Boolean,
    toneIndex: Int,
) {
    val scheme = MaterialTheme.colorScheme
    val salePrice = customerPrice(offer.basePrice)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        shape = RoundedCornerShape(18.dp),
        color = if (isBest) scheme.surface else scheme.surface,
        border = BorderStroke(
            width = if (isBest) 1.5.dp else 1.dp,
            color = if (isBest) scheme.tertiary else scheme.outlineVariant,
        ),
        tonalElevation = if (isBest) 2.dp else 0.dp,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Avatar(text = initialsOf(offer.traderName), size = 34.dp, toneIndex = toneIndex)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = offer.traderName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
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
                            text = "${offer.rating} · ${offer.city} · يرد خلال ${offer.response}",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = formatYer(salePrice),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = scheme.primary,
                    )
                    Text(
                        text = "سعر التاجر ${formatNumber(offer.basePrice)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (isBest) {
                    Pill(
                        text = "الأفضل",
                        icon = Icons.Rounded.Star,
                        containerColor = scheme.tertiaryContainer,
                        contentColor = scheme.onTertiaryContainer,
                    )
                }
                Pill(
                    text = "متوفر",
                    containerColor = scheme.secondaryContainer,
                    contentColor = scheme.onSecondaryContainer,
                )
                Pill(
                    text = offer.condition,
                    containerColor = scheme.surfaceVariant,
                    contentColor = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SendReplyDialog(
    order: Order,
    onDismiss: () -> Unit,
    onConfirm: (extraPercent: Int, openWhatsApp: Boolean) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var extra by remember { mutableIntStateOf(0) }
    val usesAi = extra == 0 && !order.aiReply.isNullOrBlank() && order.aiReplyRaise == 0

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
                    text = "إرسال الرد للعميل",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = scheme.onSurface,
                )
                Text(
                    text = "${order.customerName} · ${order.vehicle}",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                )

                Spacer(Modifier.height(12.dp))
                Text(
                    text = "معاينة الرسالة النهائية · " + if (usesAi) "صياغة ذكاء اصطناعي" else "قالب محلي",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                )
                Spacer(Modifier.height(6.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = scheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.8f)),
                ) {
                    Text(
                        text = replyFor(order, extra),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurface,
                        lineHeight = 22.sp,
                    )
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    text = "رفع السعر عند الإرسال",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                )
                Text(
                    text = "اختياري: نسبة إضافية على سعر البيع النهائي بعد هامش الربح 15%",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StepBoxButton(symbol = "−", onClick = { extra = (extra - 5).coerceAtLeast(0) })
                    Text(
                        text = "+$extra%",
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (extra > 0) scheme.primary else scheme.onSurface,
                    )
                    StepBoxButton(symbol = "+", onClick = { extra = (extra + 5).coerceAtMost(50) })
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(0, 5, 10, 15).forEach { value ->
                        val selected = extra == value
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) scheme.primary else scheme.surfaceVariant)
                                .border(
                                    1.dp,
                                    if (selected) scheme.primary else scheme.outlineVariant,
                                    RoundedCornerShape(10.dp),
                                )
                                .clickable { extra = value }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (value == 0) "بدون" else "+$value%",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) scheme.onPrimary else scheme.onSurfaceVariant,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                GradientButton(
                    text = "إرسال عبر واتساب",
                    icon = Icons.Rounded.Send,
                    onClick = { onConfirm(extra, true) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GhostButton(
                        text = "اعتماد فقط",
                        onClick = { onConfirm(extra, false) },
                        modifier = Modifier.weight(1f),
                    )
                    GhostButton(
                        text = "إلغاء",
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "يتم نسخ الرد تلقائياً إلى الحافظة قبل الإرسال.",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun StepBoxButton(
    symbol: String,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(scheme.surfaceVariant)
            .border(1.dp, scheme.outlineVariant, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = symbol,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.ExtraBold,
            color = scheme.onSurface,
        )
    }
}

/** Uses the validated AI reply only when no extra raise was chosen; otherwise the exact local template. */
private fun replyFor(order: Order, extraPercent: Int): String {
    if (order.status == "waiting_vehicle") {
        return MessageClassifier.missingVehicleReply(order.customerName)
    }
    val ai = order.aiReply
    return if (extraPercent == 0 && !ai.isNullOrBlank() && order.aiReplyRaise == 0) ai else buildReplyText(order, extraPercent)
}

@Composable
private fun SuitableTraderCard(
    match: SupplierMatch,
    toneIndex: Int,
    onInquiry: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val supplier = match.supplier
    val (catContainer, catContent) = when (supplier.category) {
        CATEGORY_WHOLESALE -> scheme.primaryContainer to scheme.onPrimaryContainer
        CATEGORY_DISMANTLE -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        else -> scheme.secondaryContainer to scheme.onSecondaryContainer
    }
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
            Avatar(text = initialsOf(supplier.name), size = 38.dp, toneIndex = toneIndex)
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
                if (match.reasons.isNotEmpty()) {
                    Text(
                        text = match.reasons.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.primary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 15.sp,
                    )
                }
            }
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Pill(
                    text = categoryLabel(supplier.category),
                    containerColor = catContainer,
                    contentColor = catContent,
                )
                Surface(
                    onClick = onInquiry,
                    shape = RoundedCornerShape(9.dp),
                    color = scheme.primary,
                ) {
                    Text(
                        text = "استفسار واتساب",
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun PasteOffersDialog(
    existingCount: Int,
    extracting: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onExtract: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var text by remember { mutableStateOf("") }

    Dialog(
        onDismissRequest = { if (!extracting) onDismiss() },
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
                    .imePadding()
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = "لصق عروض التجار",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = scheme.onSurface,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "انسخ رسائل التجار من واتساب والصقها هنا، وسيستخرج الذكاء الاصطناعي العروض والأسعار ثم يحللها تلقائياً.",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    lineHeight = 17.sp,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { if (!extracting) text = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 140.dp),
                    label = { Text("رسائل / عروض التجار") },
                    placeholder = {
                        Text(
                            text = "مثال:\nمحل النور: فلتر زيت كامري 45 ريال\nمشلح الأمانة: مكينة كامري 2008 — 8,500 ر.ي\nالسرعة: حساس هواء 60 ريال سعودي",
                            style = MaterialTheme.typography.labelSmall,
                        )
                    },
                    minLines = 6,
                    maxLines = 10,
                    shape = RoundedCornerShape(14.dp),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "• الأسعار بالريال السعودي تُحوَّل تلقائياً بسعر الصرف في الإعدادات ثم يضاف ربح 15% في سعر العميل.\n• العروض الحالية في الطلب: $existingCount",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    lineHeight = 17.sp,
                )
                if (!error.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = error.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.error,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 17.sp,
                    )
                }
                Spacer(Modifier.height(12.dp))
                GradientButton(
                    text = if (extracting) "جاري استخراج العروض وتحليلها بالذكاء..." else "استخراج العروض وتحليلها بالذكاء",
                    icon = Icons.Rounded.AutoAwesome,
                    onClick = { onExtract(text) },
                    enabled = !extracting,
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
                        .clickable(enabled = !extracting, onClick = onDismiss)
                        .padding(vertical = 8.dp),
                )
            }
        }
    }
}
