package com.qatati.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qatati.app.data.AppSettings
import com.qatati.app.data.CaptureEvent
import com.qatati.app.data.Order
import com.qatati.app.data.bestOfferSalePrice
import com.qatati.app.data.formatYer
import com.qatati.app.data.initialsOf
import com.qatati.app.data.statusLabel
import com.qatati.app.data.statusProgress
import com.qatati.app.ui.components.Avatar
import com.qatati.app.ui.components.CircleIconButton
import com.qatati.app.ui.components.GhostButton
import com.qatati.app.ui.components.GradientButton
import com.qatati.app.ui.components.Pill
import com.qatati.app.ui.components.SectionHead
import com.qatati.app.ui.components.SoftCard

@Composable
fun HomeScreen(
    orders: List<Order>,
    ignoredOrders: List<Order>,
    captureLog: List<CaptureEvent> = emptyList(),
    pendingCount: Int = 0,
    settings: AppSettings,
    darkTheme: Boolean,
    onToggleTheme: () -> Unit,
    onRefresh: () -> Unit,
    onOpenOrder: (Int) -> Unit,
    onGoOrders: () -> Unit,
    onGoTraders: () -> Unit,
    onGoInventory: () -> Unit,
    onGoSettings: () -> Unit,
    onRestoreOrder: (Int) -> Unit,
    onDeleteOrder: (Int) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val latest = orders.firstOrNull()
    val waiting = orders.count { it.status == "new" || it.status == "searching" || it.status == "waiting_vehicle" }
    val ready = orders.count { it.status == "ready" }
    var pendingDelete by remember { mutableStateOf<Order?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp),
    ) {
        Spacer(Modifier.height(12.dp))

        // Brand bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Brush.linearGradient(listOf(scheme.primary, scheme.tertiary))),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(23.dp),
                    )
                }
                Column {
                    Text(
                        text = "قطعتي",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = scheme.onBackground,
                    )
                    Text(
                        text = "مساعد قطع الغيار الذكي",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircleIconButton(
                    icon = if (darkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                    contentDescription = "تبديل الوضع الليلي",
                    onClick = onToggleTheme,
                )
                CircleIconButton(
                    icon = Icons.Rounded.Refresh,
                    contentDescription = "تحديث الرسائل الجديدة",
                    onClick = onRefresh,
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // Hero
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            scheme.primaryContainer.copy(alpha = 0.9f),
                            scheme.surface,
                            scheme.tertiaryContainer.copy(alpha = 0.55f),
                        )
                    )
                )
                .border(1.dp, scheme.outline.copy(alpha = 0.8f), RoundedCornerShape(26.dp))
                .padding(17.dp),
        ) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = when {
                                settings.emergencyStopped -> "الإرسال متوقف مؤقتاً"
                                settings.apiKey.isNotBlank() -> "الذكاء الاصطناعي جاهز"
                                else -> "أضف مفتاح API من الإعدادات"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (settings.emergencyStopped) scheme.error else scheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    if (!settings.emergencyStopped) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(scheme.primary)
                            )
                            Text(
                                text = if (settings.apiKey.isNotBlank()) "مباشر" else "غير مُعد",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "مرحباً بك في قطعتي",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = scheme.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "عندك ${orders.size} طلبات اليوم. ألتقط طلبات القطع من المحادثات الفردية، أفحص المخزون، وأرسل للتجار المتخصصين تلقائياً — والأسعار بالريال اليمني.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    lineHeight = 20.sp,
                )
                if (pendingCount > 0) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "⏳ $pendingCount رسالة تلقائية بانتظار الإرسال عبر واتساب",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.tertiary,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GradientButton(
                        text = "راجع أحدث طلب",
                        icon = Icons.Rounded.AutoAwesome,
                        onClick = { latest?.let { onOpenOrder(it.id) } ?: onGoOrders() },
                        modifier = Modifier.weight(1f),
                    )
                    GhostButton(
                        text = "استيراد مخزون",
                        icon = Icons.Rounded.CloudUpload,
                        onClick = onGoInventory,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Stats
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatCard(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.ReceiptLong,
                value = orders.size.toString(),
                label = "طلبات اليوم",
                tint = scheme.primary,
            )
            StatCard(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.Schedule,
                value = waiting.toString(),
                label = "بانتظار عروض",
                tint = scheme.tertiary,
            )
            StatCard(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.CheckCircle,
                value = ready.toString(),
                label = "جاهزة للرد",
                tint = scheme.secondary,
            )
        }

        // Latest order alert
        if (latest != null) {
            Spacer(Modifier.height(12.dp))
            Surface(
                onClick = { onOpenOrder(latest.id) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = scheme.surface,
                border = BorderStroke(1.dp, scheme.tertiary.copy(alpha = 0.4f)),
            ) {
                Row(
                    modifier = Modifier.padding(13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(scheme.tertiaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Notifications,
                            contentDescription = null,
                            tint = scheme.onTertiaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "طلب جديد من ${latest.customerName}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${latest.vehicle} · ${latest.parts.size} قطع · ثقة ${latest.confidence}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        SectionHead(
            title = "الطلبات النشطة",
            actionText = "عرض الكل",
            onAction = onGoOrders,
        )

        if (orders.isEmpty()) {
            SoftCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "لا توجد طلبات بعد. فعّل استماع إشعارات واتساب وخدمة الإرسال التلقائي من الإعدادات، وسيُلتقط أي طلب قطع جديد تلقائياً.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        } else {
            orders.forEachIndexed { index, order ->
                OrderCard(
                    order = order,
                    toneIndex = index,
                    onClick = { onOpenOrder(order.id) },
                )
            }
        }

        if (ignoredOrders.isNotEmpty()) {
            SectionHead(title = "الطلبات المتجاهلة (${ignoredOrders.size})")
            ignoredOrders.forEach { ignored ->
                SoftCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    padding = 12.dp,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${ignored.customerName} · طلب #${ignored.id}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${ignored.vehicle} · ${ignored.parts.joinToString("، ") { it.name }.take(80)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Pill(
                            text = "متجاهل",
                            containerColor = scheme.surfaceVariant,
                            contentColor = scheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        GhostButton(
                            text = "استعادة الطلب",
                            onClick = { onRestoreOrder(ignored.id) },
                            modifier = Modifier.weight(1f),
                        )
                        GhostButton(
                            text = "حذف نهائي",
                            onClick = { pendingDelete = ignored },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        SectionHead(
            title = "سجل الالتقاط التلقائي",
            actionText = if (captureLog.isNotEmpty()) "آخر ${captureLog.size} حدث" else null,
        )
        if (captureLog.isEmpty()) {
            SoftCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "سيظهر هنا كل طلب قطة أو رسالة مجموعة تم تجاهلها أو إرسال تلقائي لتاجر أو رد تلقائي بطلب نوع السيارة.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        } else {
            captureLog.take(8).forEach { event ->
                val (container, content, label) = when (event.type) {
                    CaptureEvent.TYPE_OK -> Triple(scheme.secondaryContainer, scheme.onSecondaryContainer, "تم")
                    CaptureEvent.TYPE_WARN -> Triple(scheme.tertiaryContainer, scheme.onTertiaryContainer, "تنبيه")
                    else -> Triple(scheme.surfaceVariant, scheme.onSurfaceVariant, "تُجوهل")
                }
                SoftCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 7.dp),
                    padding = 11.dp,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = event.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = event.detail,
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                                lineHeight = 16.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Pill(text = label, containerColor = container, contentColor = content)
                    }
                }
            }
        }

        SectionHead(title = "إجراءات سريعة")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            QuickAction(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.People,
                label = "التجار",
                onClick = onGoTraders,
            )
            QuickAction(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.CloudUpload,
                label = "استيراد مخزون",
                onClick = onGoInventory,
            )
            QuickAction(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.Shield,
                label = "حدود الإرسال",
                onClick = onGoSettings,
            )
        }

        Spacer(Modifier.height(26.dp))
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = scheme.surface,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    text = "حذف الطلب #${target.id} نهائياً؟",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = scheme.error,
                )
            },
            text = {
                Text(
                    text = "سيُحذف الطلب «${target.customerName}» وجميع عروضه نهائياً ولا يمكن التراجع. يمكنك بدلاً من ذلك استعادة الطلب وإبقاءه متجاهلاً.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    lineHeight = 20.sp,
                )
            },
            confirmButton = {
                GradientButton(
                    text = "حذف نهائي",
                    onClick = {
                        val id = target.id
                        pendingDelete = null
                        onDeleteOrder(id)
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
private fun StatCard(
    modifier: Modifier,
    icon: ImageVector,
    value: String,
    label: String,
    tint: Color,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = scheme.surface,
        border = BorderStroke(1.dp, scheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(19.dp))
            Spacer(Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                color = tint,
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
private fun OrderCard(
    order: Order,
    toneIndex: Int,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val pillContainer: Color
    val pillContent: Color
    when (order.status) {
        "ready" -> {
            pillContainer = scheme.secondaryContainer
            pillContent = scheme.onSecondaryContainer
        }
        "new" -> {
            pillContainer = scheme.primaryContainer
            pillContent = scheme.onPrimaryContainer
        }
        "sent" -> {
            pillContainer = scheme.surfaceVariant
            pillContent = scheme.onSurfaceVariant
        }
        else -> {
            pillContainer = scheme.tertiaryContainer
            pillContent = scheme.onTertiaryContainer
        }
    }
    val partsSummary = order.parts.joinToString("، ") { it.name }
    val priceText = order.bestOfferSalePrice()?.let { formatYer(it) } ?: "بانتظار العروض"

    SoftCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp),
        padding = 14.dp,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Avatar(text = initialsOf(order.customerName), toneIndex = toneIndex, size = 38.dp)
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
                        text = "واتساب · ${order.timeLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.size(8.dp))
            Pill(
                text = statusLabel(order.status),
                containerColor = pillContainer,
                contentColor = pillContent,
            )
        }

        Text(
            text = partsSummary,
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 20.sp,
            modifier = Modifier.padding(top = 10.dp, bottom = 8.dp),
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(scheme.surfaceVariant),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(statusProgress(order.status))
                    .height(5.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(if (order.status == "ready") scheme.secondary else scheme.primary),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "${order.traderCount} تجار · ${order.offers.size} عروض",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
            )
            Text(
                text = priceText,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.ExtraBold,
                color = scheme.primary,
            )
        }
    }
}

@Composable
private fun QuickAction(
    modifier: Modifier,
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = scheme.surface,
        border = BorderStroke(1.dp, scheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(icon, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(20.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }
    }
}
