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
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.qatati.app.data.Order
import com.qatati.app.data.Offer
import com.qatati.app.data.PartLine
import com.qatati.app.data.bestOffer
import com.qatati.app.data.buildReplyText
import com.qatati.app.data.customerPrice
import com.qatati.app.data.formatNumber
import com.qatati.app.data.formatYer
import com.qatati.app.data.initialsOf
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

@Composable
fun OrderScreen(
    order: Order,
    onBack: () -> Unit,
    onUpdateOrder: (Order) -> Unit,
    onToast: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    var showSendDialog by remember { mutableStateOf(false) }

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
                    text = "تم التحقق من الطلب · هامش الربح 15% مضاف تلقائياً",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSecondaryContainer,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        OrderSteps(status = order.status)
        Spacer(Modifier.height(4.dp))

        // Offers
        SectionHead(
            title = "العروض الواردة (${order.offers.size})",
            actionText = "+ تجار إضافيون",
            onAction = { onToast("سيتم إرسال استفسار لعدد إضافي من التجار ضمن حدود الإرسال") },
        )
        if (order.offers.isEmpty()) {
            SoftCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "لم تصل عروض بعد. سيتم إرسال استفسارات للتجار المطابقين ضمن حدود الإرسال.",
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
                        text = "الرد المقترح للعميل",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                    )
                }
                Pill(
                    text = "ريال يمني",
                    containerColor = scheme.secondaryContainer,
                    contentColor = scheme.onSecondaryContainer,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "كل قطعة في سطر مع سعرها · هامش الربح 15% مضاف تلقائياً",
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
                    text = buildReplyText(order, 0),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurface,
                    lineHeight = 23.sp,
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GradientButton(
                    text = if (order.status == "sent") "إعادة الإرسال" else "موافقة وإرسال للعميل",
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

        Spacer(Modifier.height(26.dp))
    }

    if (showSendDialog) {
        SendReplyDialog(
            order = order,
            onDismiss = { showSendDialog = false },
            onConfirm = { extraPercent, openWhatsApp ->
                val finalText = buildReplyText(order, extraPercent)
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
    val labels = listOf("استلام", "تحليل", "مخزون", "تجار", "العروض", "موافقة")
    val currentStage = when (status) {
        "new" -> 1
        "searching" -> 4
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
                        .size(20.dp)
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
                            modifier = Modifier.size(12.dp),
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
                )
            }
        }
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
                    text = "معاينة الرسالة النهائية",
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
                        text = buildReplyText(order, extra),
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
