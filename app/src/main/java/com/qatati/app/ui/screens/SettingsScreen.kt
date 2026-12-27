package com.qatati.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.qatati.app.automation.WhatsAppAccessibilityService
import com.qatati.app.data.AiClient
import com.qatati.app.data.AppSettings
import com.qatati.app.data.PROFIT_PERCENT
import com.qatati.app.ui.components.CircleIconButton
import com.qatati.app.ui.components.GhostButton
import com.qatati.app.ui.components.Pill
import com.qatati.app.ui.components.ScreenIconBadge
import com.qatati.app.ui.components.SoftCard
import com.qatati.app.util.areAppNotificationsEnabled
import com.qatati.app.util.isAccessibilityServiceEnabled
import com.qatati.app.util.isNotificationListenerEnabled
import com.qatati.app.util.openAccessibilitySettings
import com.qatati.app.util.openAppNotificationSettings
import com.qatati.app.util.openNotificationListenerSettings

@Composable
fun SettingsScreen(
    settings: AppSettings,
    pendingSendCount: Int = 0,
    onDispatchPending: () -> Unit = {},
    onSettingsChange: (AppSettings) -> Unit,
    onToast: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    var resumeTick by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }

    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        resumeTick++
        onToast(if (granted) "تم منح إذن جهات الاتصال" else "لم يتم منح إذن جهات الاتصال")
    }

    val notificationsPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        resumeTick++
        if (granted) {
            onToast("تم منح إذن الإشعارات")
        } else {
            onToast("لم يتم منح إذن الإشعارات")
            openAppNotificationSettings(context)
        }
    }

    val notificationEnabled = remember(resumeTick) { isNotificationListenerEnabled(context) }
    val notificationsEnabled = remember(resumeTick) { areAppNotificationsEnabled(context) }
    val contactsEnabled = remember(resumeTick) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
    }
    val accessibilityEnabled = remember(resumeTick) {
        isAccessibilityServiceEnabled(context, WhatsAppAccessibilityService::class.java)
    }

    // Exchange rate (Yemeni Rial per 1 Saudi Riyal) used for Excel/PDF inventory import.
    var rateText by remember {
        mutableStateOf(
            if (settings.sarToYerRate % 1.0 == 0.0) settings.sarToYerRate.toLong().toString()
            else settings.sarToYerRate.toString()
        )
    }

    val runTest: () -> Unit = {
        if (!testing) {
            testing = true
            testResult = null
            val baseUrl = settings.baseUrl
            val apiKey = settings.apiKey
            Thread {
                val result = AiClient.testConnection(baseUrl, apiKey)
                Handler(Looper.getMainLooper()).post {
                    testing = false
                    testResult = result
                }
            }.start()
        }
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
            ScreenIconBadge(icon = Icons.Rounded.Settings)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "الإعدادات",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = scheme.onBackground,
                )
                Text(
                    text = "الالتقاط التلقائي · الذكاء الاصطناعي · حدود الإرسال",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                )
            }
            CircleIconButton(
                icon = Icons.Rounded.Check,
                contentDescription = "الإعدادات محفوظة",
                onClick = { onToast("الإعدادات محفوظة تلقائياً ✓") },
            )
        }

        // AI provider
        SoftCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "مزود الذكاء الاصطناعي",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                    )
                }
                Pill(
                    text = if (settings.apiKey.isNotBlank()) "مُعد" else "غير مُعد",
                    containerColor = if (settings.apiKey.isNotBlank()) scheme.secondaryContainer else scheme.surfaceVariant,
                    contentColor = if (settings.apiKey.isNotBlank()) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(10.dp))
            LabeledField(
                label = "Base URL (متوافق مع OpenAI)",
                value = settings.baseUrl,
                onValueChange = { onSettingsChange(settings.copy(baseUrl = it)) },
                placeholder = "https://api.openai.com/v1",
            )
            Spacer(Modifier.height(8.dp))
            LabeledField(
                label = "اسم الموديل",
                value = settings.model,
                onValueChange = { onSettingsChange(settings.copy(model = it)) },
                placeholder = "gpt-4.1-mini",
            )
            Spacer(Modifier.height(8.dp))
            LabeledField(
                label = "مفتاح API",
                value = settings.apiKey,
                onValueChange = { onSettingsChange(settings.copy(apiKey = it)) },
                placeholder = "sk-...",
                isPassword = true,
            )
            Spacer(Modifier.height(8.dp))
            val statusText = when {
                testing -> "جاري اختبار الاتصال..."
                testResult != null -> testResult!!
                settings.apiKey.isBlank() -> "أدخل مفتاح API ثم اختبر الاتصال"
                else -> "لم يتم اختبار الاتصال بعد"
            }
            val statusColor = when {
                testing -> scheme.onSurfaceVariant
                testResult == null -> scheme.onSurfaceVariant
                testResult!!.startsWith("الاتصال ناجح") -> scheme.secondary
                else -> scheme.error
            }
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelSmall,
                color = statusColor,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(8.dp))
            GhostButton(
                text = if (testing) "جاري الاختبار..." else "اختبار الاتصال",
                icon = Icons.Rounded.Sync,
                onClick = runTest,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "يُحفظ المفتاح على الجهاز فقط ولا يُرسل إلا لمزودك المختار.",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(12.dp))

        // Message limits
        SoftCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "حدود الإرسال وحماية واتساب",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                    )
                }
                Pill("آمن", containerColor = scheme.secondaryContainer, contentColor = scheme.onSecondaryContainer)
            }
            Spacer(Modifier.height(4.dp))
            LimitStepper(
                title = "رسالة واحدة كل",
                subtitle = "لكل جهة اتصال على حدة",
                value = settings.perContactMinutes,
                unit = "دقيقة",
                onMinus = {
                    onSettingsChange(settings.copy(perContactMinutes = (settings.perContactMinutes - 1).coerceAtLeast(1)))
                },
                onPlus = {
                    onSettingsChange(settings.copy(perContactMinutes = (settings.perContactMinutes + 1).coerceAtMost(60)))
                },
            )
            LimitStepper(
                title = "الحد العام",
                subtitle = "أقصى عدد رسائل في الدقيقة",
                value = settings.globalPerMinute,
                unit = "رسالة/د",
                onMinus = {
                    onSettingsChange(settings.copy(globalPerMinute = (settings.globalPerMinute - 1).coerceAtLeast(1)))
                },
                onPlus = {
                    onSettingsChange(settings.copy(globalPerMinute = (settings.globalPerMinute + 1).coerceAtMost(60)))
                },
            )
            LimitStepper(
                title = "الحد اليومي",
                subtitle = "إجمالي الرسائل في اليوم",
                value = settings.dailyLimit,
                unit = "رسالة",
                onMinus = {
                    onSettingsChange(settings.copy(dailyLimit = (settings.dailyLimit - 20).coerceAtLeast(20)))
                },
                onPlus = {
                    onSettingsChange(settings.copy(dailyLimit = (settings.dailyLimit + 20).coerceAtMost(2000)))
                },
            )
            LimitStepper(
                title = "أقصى عدد تجار لكل طلب",
                subtitle = "عدد التجار الذين يراسلهم التطبيق",
                value = settings.maxTraders,
                unit = "تاجر",
                onMinus = {
                    onSettingsChange(settings.copy(maxTraders = (settings.maxTraders - 1).coerceAtLeast(1)))
                },
                onPlus = {
                    onSettingsChange(settings.copy(maxTraders = (settings.maxTraders + 1).coerceAtMost(50)))
                },
            )
            ToggleRow(
                title = "فاصل عشوائي بين الرسائل",
                subtitle = "20 – 60 ثانية لتقليل خطر الحظر",
                checked = settings.randomDelay,
                onToggle = { onSettingsChange(settings.copy(randomDelay = !settings.randomDelay)) },
            )
            ToggleRow(
                title = "تقييد الإرسال بأوقات العمل",
                subtitle = if (settings.workHoursEnabled) {
                    "الإرسال فقط بين ${settings.workStart} و${settings.workEnd} حسب توقيت الجهاز"
                } else {
                    "متوقف: الإرسال التلقائي مسموح 24 ساعة (الافتراضي)"
                },
                checked = settings.workHoursEnabled,
                onToggle = { onSettingsChange(settings.copy(workHoursEnabled = !settings.workHoursEnabled)) },
            )
            if (settings.workHoursEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        LabeledField(
                            label = "بداية أوقات العمل (HH:mm)",
                            value = settings.workStart,
                            onValueChange = { input ->
                                val cleaned = input.filter { it.isDigit() || it == ':' }.take(5)
                                onSettingsChange(settings.copy(workStart = cleaned))
                            },
                            placeholder = "08:00",
                        )
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        LabeledField(
                            label = "نهاية أوقات العمل (HH:mm)",
                            value = settings.workEnd,
                            onValueChange = { input ->
                                val cleaned = input.filter { it.isDigit() || it == ':' }.take(5)
                                onSettingsChange(settings.copy(workEnd = cleaned))
                            },
                            placeholder = "21:00",
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
            ToggleRow(
                title = "إرسال الرد للعميل بموافقتي (اختياري)",
                subtitle = "لا يُرسل أي رد للعميل إلا بعد تأكيدك · إرسال الطلبات للتجار تلقائي دائماً",
                checked = settings.approveCustomer,
                onToggle = { onSettingsChange(settings.copy(approveCustomer = !settings.approveCustomer)) },
            )
            Spacer(Modifier.height(6.dp))
            LabeledField(
                label = "سعر صرف الريال السعودي (ر.ي لكل 1 ر.س) — لاستيراد Excel/PDF",
                value = rateText,
                onValueChange = { input ->
                    val cleaned = input.replace(",", ".").filter { it.isDigit() || it == '.' }
                    rateText = cleaned
                    val parsed = cleaned.toDoubleOrNull()
                    if (parsed != null && parsed > 0) {
                        onSettingsChange(settings.copy(sarToYerRate = parsed))
                    }
                },
                placeholder = "140.2",
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (settings.workHoursEnabled) {
                    "أوقات العمل: ${settings.workStart} – ${settings.workEnd} · العملة: الريال اليمني · هامش الربح الثابت: $PROFIT_PERCENT%"
                } else {
                    "أوقات العمل: غير مقيّدة (24 ساعة) · العملة: الريال اليمني · هامش الربح الثابت: $PROFIT_PERCENT%"
                },
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                lineHeight = 17.sp,
            )
        }

        Spacer(Modifier.height(12.dp))

        // Automatic capture & automation rules (always on)
        SoftCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Bolt,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "قواعد الالتقاط التلقائي",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Pill(
                    text = "مطبقة",
                    containerColor = scheme.secondaryContainer,
                    contentColor = scheme.onSecondaryContainer,
                )
            }
            Spacer(Modifier.height(6.dp))
            RuleRow("قراءة إشعارات واتساب — المحادثات الفردية فقط", "المجموعات تُتجاهل")
            RuleRow("التقاط رسائل طلب القطع فقط (ليس كل الرسائل)", "مفعّل")
            RuleRow("رد تلقائي عند نقص نوع/سنة السيارة", "«ما نوع السيارة وسنة الصنع؟»")
            RuleRow("فحص المخزون ثم اختيار التاجر المتخصص", "تلقائي")
            RuleRow("إرسال الطلب للتاجر وقراءة رده وجلب السعر", "تلقائي")
            RuleRow("تجهيز الرد للعميل بهامش الربح 15%", "تلقائي")
            RuleRow("إرسال الرد للعميل", "بموافقتك فقط")
        }

        Spacer(Modifier.height(12.dp))

        // Permissions
        SoftCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "صلاحيات واتساب والجهات",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                )
            }
            Spacer(Modifier.height(4.dp))
            PermissionRow(
                title = "الاستماع لإشعارات واتساب (فردية فقط)",
                enabled = notificationEnabled,
                onClick = { openNotificationListenerSettings(context) },
            )
            PermissionRow(
                title = "الإرسال التلقائي عبر واتساب (خدمة إمكانية الوصول)",
                enabled = accessibilityEnabled,
                onClick = { openAccessibilitySettings(context) },
            )
            PermissionRow(
                title = "إشعارات التطبيق",
                enabled = notificationsEnabled,
                onClick = {
                    if (notificationsEnabled) {
                        openAppNotificationSettings(context)
                    } else if (Build.VERSION.SDK_INT >= 33) {
                        notificationsPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        openAppNotificationSettings(context)
                    }
                },
            )
            PermissionRow(
                title = "عرض جهات الاتصال عند الإضافة اليدوية فقط",
                enabled = contactsEnabled,
                onClick = { contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS) },
            )
            PermissionRow(
                title = "مزود الذكاء الاصطناعي",
                enabled = settings.apiKey.isNotBlank(),
                onClick = null,
            )
            if (pendingSendCount > 0) {
                Spacer(Modifier.height(8.dp))
                GhostButton(
                    text = "إرسال $pendingSendCount رسالة معلّقة الآن",
                    icon = Icons.Rounded.Sync,
                    onClick = onDispatchPending,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "الرسائل المعلقة تنتظر فتح واتساب والضغط على زر الإرسال تلقائياً — تأكد من تفعيل خدمة إمكانية الوصول. زر «إرسال الآن» يتجاوز تقييد أوقات العمل اختيارياً مع احترام الحدود اليومية/العام/الإيقاف الطارئ.",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    lineHeight = 16.sp,
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        // Emergency stop
        val stopped = settings.emergencyStopped
        val emergencyContainer = if (stopped) scheme.secondaryContainer else scheme.errorContainer
        val emergencyContent = if (stopped) scheme.onSecondaryContainer else scheme.onErrorContainer
        Surface(
            onClick = {
                onSettingsChange(settings.copy(emergencyStopped = !stopped))
                onToast(if (!stopped) "تم إيقاف كل الإرسال مؤقتاً" else "تمت إعادة تشغيل الإرسال")
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = emergencyContainer,
            border = BorderStroke(1.dp, emergencyContent.copy(alpha = 0.25f)),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = emergencyContent,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    text = if (stopped) "إعادة تشغيل الإرسال" else "إيقاف طارئ لكل الإرسال",
                    style = MaterialTheme.typography.labelLarge,
                    color = emergencyContent,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        Spacer(Modifier.height(26.dp))
    }
}

@Composable
private fun LabeledField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String = "",
    isPassword: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 4.dp, start = 2.dp),
        )
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text(placeholder, style = MaterialTheme.typography.bodySmall) },
                textStyle = MaterialTheme.typography.bodySmall.copy(color = scheme.onSurface),
                visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
                shape = RoundedCornerShape(14.dp),
            )
        }
    }
}

@Composable
private fun LimitStepper(
    title: String,
    subtitle: String,
    value: Int,
    unit: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.size(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            StepButton(symbol = "−", onClick = onMinus)
            Text(
                text = value.toString(),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.ExtraBold,
                color = scheme.primary,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(min = 34.dp),
            )
            StepButton(symbol = "+", onClick = onPlus)
            Text(
                text = unit,
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun StepButton(
    symbol: String,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(scheme.surfaceVariant)
            .border(1.dp, scheme.outlineVariant, RoundedCornerShape(9.dp))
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

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.size(8.dp))
        Box(
            modifier = Modifier
                .size(width = 44.dp, height = 26.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(if (checked) scheme.primary.copy(alpha = 0.28f) else scheme.surfaceVariant)
                .border(
                    1.dp,
                    if (checked) scheme.primary.copy(alpha = 0.7f) else scheme.outlineVariant,
                    RoundedCornerShape(99.dp),
                )
                .clickable(onClick = onToggle)
                .padding(2.dp),
            contentAlignment = if (checked) Alignment.CenterStart else Alignment.CenterEnd,
        ) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(if (checked) scheme.primary else scheme.outline),
            )
        }
    }
}

@Composable
private fun RuleRow(
    title: String,
    value: String,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = scheme.onSurface,
            modifier = Modifier.weight(1f),
            lineHeight = 18.sp,
        )
        Spacer(Modifier.size(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            color = scheme.secondary,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.End,
            maxLines = 2,
        )
    }
}

@Composable
private fun PermissionRow(
    title: String,
    enabled: Boolean,
    onClick: (() -> Unit)?,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = scheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.size(8.dp))
        Pill(
            text = if (enabled) "مفعّل" else "غير مفعّل",
            containerColor = if (enabled) scheme.secondaryContainer else scheme.surfaceVariant,
            contentColor = if (enabled) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
        )
    }
}
