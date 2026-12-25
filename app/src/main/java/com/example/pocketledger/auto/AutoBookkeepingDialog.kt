package com.example.pocketledger.auto

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.pocketledger.R
import com.example.pocketledger.ui.theme.LedgerTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun AutoBookkeepingDialog(
    onDismiss: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val ledgerColors = LedgerTheme.colors

    var settings by remember { mutableStateOf(AutoBookkeepingPrefs.load(context)) }
    var hasListenerAccess by remember {
        mutableStateOf(AutoBookkeepingPrefs.isNotificationAccessGranted(context))
    }
    var isServiceConnected by remember {
        mutableStateOf(PaymentNotificationListenerService.isConnected)
    }
    var recentLogs by remember {
        mutableStateOf(AutoBookkeepingPrefs.loadDiagnosticLogs(context))
    }
    var pendingSimulation by remember { mutableStateOf<Pair<String, String>?>(null) }

    fun refreshRuntimeStatus() {
        hasListenerAccess = AutoBookkeepingPrefs.isNotificationAccessGranted(context)
        isServiceConnected = PaymentNotificationListenerService.isConnected
        recentLogs = AutoBookkeepingPrefs.loadDiagnosticLogs(context)
    }

    // 打开弹窗时若已授权但断开，主动请求系统重连
    LaunchedEffect(Unit) {
        if (hasListenerAccess && !isServiceConnected) {
            PaymentNotificationListenerService.requestRebindService(context)
            delay(500)
            refreshRuntimeStatus()
        }
    }

    // 从系统设置返回时自动刷新权限与连接状态
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasListenerAccess = AutoBookkeepingPrefs.isNotificationAccessGranted(context)
                if (hasListenerAccess && !PaymentNotificationListenerService.isConnected) {
                    PaymentNotificationListenerService.requestRebindService(context)
                }
                scope.launch {
                    delay(400)
                    refreshRuntimeStatus()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val queued = pendingSimulation
        pendingSimulation = null
        if (granted && queued != null) {
            postSimulatedPaymentNotification(context, queued.first, queued.second)
            onFeedback("已发送模拟支付通知，稍候自动入账")
            scope.launch {
                delay(700)
                refreshRuntimeStatus()
            }
        } else if (!granted) {
            onFeedback("需要通知发送权限才能测试模拟通知")
        }
    }

    fun triggerSimulation(title: String, body: String) {
        refreshRuntimeStatus()
        if (!hasListenerAccess) {
            onFeedback("请先开启系统的「通知使用权」")
            return
        }
        if (!isServiceConnected) {
            PaymentNotificationListenerService.forceToggleRebind(context)
            onFeedback("监听服务未连接，已尝试强制重连，请等 1 秒后再试")
            scope.launch {
                delay(1000)
                refreshRuntimeStatus()
            }
            return
        }
        if (!settings.enabled) {
            AutoBookkeepingPrefs.setEnabled(context, true)
            settings = AutoBookkeepingPrefs.load(context)
        }
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            postSimulatedPaymentNotification(context, title, body)
            onFeedback("已发送模拟通知，请查看自动记账结果")
            scope.launch {
                delay(700)
                refreshRuntimeStatus()
            }
        } else {
            pendingSimulation = title to body
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = "通知栏自动记账",
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 权限与服务连接状态
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.background,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "监听服务状态",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium
                            )
                            val (statusText, statusBg, statusFg) = when {
                                !hasListenerAccess -> Triple(
                                    "未授权",
                                    ledgerColors.expenseContainer,
                                    ledgerColors.expense
                                )
                                isServiceConnected -> Triple(
                                    "运行中",
                                    ledgerColors.incomeContainer,
                                    ledgerColors.income
                                )
                                else -> Triple(
                                    "已断开，需重连",
                                    ledgerColors.estimatedContainer,
                                    ledgerColors.estimated
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = statusBg
                            ) {
                                Text(
                                    text = statusText,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = statusFg,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }

                        Text(
                            text = "纯本地解析不上传数据。若隔夜或换包后状态显示「已断开」，点下方「重连监听」即可恢复；建议在「应用信息 → 电池」设为「无限制」防后台被杀。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    if (hasListenerAccess && !isServiceConnected) {
                                        PaymentNotificationListenerService.forceToggleRebind(context)
                                        onFeedback("已触发系统重新绑定监听服务")
                                        scope.launch {
                                            delay(900)
                                            refreshRuntimeStatus()
                                        }
                                    } else {
                                        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                        context.startActivity(intent)
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = when {
                                        !hasListenerAccess -> "去开启授权"
                                        !isServiceConnected -> "重连监听"
                                        else -> "管理权限"
                                    },
                                    fontSize = 13.sp
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                        data = Uri.parse("package:${context.packageName}")
                                    }
                                    context.startActivity(intent)
                                },
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("应用信息", fontSize = 13.sp)
                            }
                        }
                    }
                }

                // 总开关与分应用开关
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.background,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        SettingSwitchRow(
                            title = "启用自动记账",
                            subtitle = "自动归入「🤖 自动记账」，待手动改分类",
                            checked = settings.enabled,
                            onCheckedChange = { checked ->
                                AutoBookkeepingPrefs.setEnabled(context, checked)
                                settings = AutoBookkeepingPrefs.load(context)
                                if (checked && hasListenerAccess) {
                                    PaymentNotificationListenerService.requestRebindService(context)
                                }
                            }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        SettingSwitchRow(
                            title = "监听微信支付通知",
                            subtitle = "需在微信内开启「通知显示消息详情」",
                            checked = settings.wechatEnabled,
                            enabled = settings.enabled,
                            onCheckedChange = { checked ->
                                AutoBookkeepingPrefs.setWechatEnabled(context, checked)
                                settings = AutoBookkeepingPrefs.load(context)
                            }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        SettingSwitchRow(
                            title = "监听支付宝通知",
                            subtitle = "自动识别人民币与常见外币扣款/收款",
                            checked = settings.alipayEnabled,
                            enabled = settings.enabled,
                            onCheckedChange = { checked ->
                                AutoBookkeepingPrefs.setAlipayEnabled(context, checked)
                                settings = AutoBookkeepingPrefs.load(context)
                            }
                        )
                    }
                }

                // 模拟测试区域
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.background,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "模拟通知测试",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        OutlinedButton(
                            onClick = {
                                triggerSimulation(
                                    title = "微信支付",
                                    body = "已支付28.50"
                                )
                            },
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("模拟微信支出（已支付28.50）", fontSize = 13.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                triggerSimulation(
                                    title = "支付宝",
                                    body = "支付宝：在港铁站消费HK$45.00，付款成功"
                                )
                            },
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("模拟支付宝外币支出（HK$45.00）", fontSize = 13.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                triggerSimulation(
                                    title = "微信支付",
                                    body = "微信支付：收款到账66.00元"
                                )
                            },
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("模拟微信收款（¥66.00）", fontSize = 13.sp)
                        }
                    }
                }

                // 最近通知诊断记录
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.background,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "最近监听记录",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(
                                    onClick = { refreshRuntimeStatus() },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                ) {
                                    Text("刷新", fontSize = 12.sp)
                                }
                                if (recentLogs.isNotEmpty()) {
                                    TextButton(
                                        onClick = {
                                            AutoBookkeepingPrefs.clearDiagnosticLogs(context)
                                            recentLogs = emptyList()
                                        },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                    ) {
                                        Text("清空", fontSize = 12.sp)
                                    }
                                }
                            }
                        }

                        if (recentLogs.isEmpty()) {
                            Text(
                                text = "暂无记录。收到微信/支付宝或模拟通知后，这里会显示实际抓取原文与识别结果。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            recentLogs.forEach { entry ->
                                Text(
                                    text = entry,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("完成", fontSize = 15.sp)
            }
        }
    )
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled
        )
    }
}

private fun postSimulatedPaymentNotification(
    context: Context,
    title: String,
    body: String
) {
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    val channel = NotificationChannel(
        NotificationPaymentParser.TEST_NOTIFICATION_CHANNEL_ID,
        "自动记账模拟测试",
        NotificationManager.IMPORTANCE_DEFAULT
    )
    manager.createNotificationChannel(channel)

    val notification = NotificationCompat.Builder(
        context,
        NotificationPaymentParser.TEST_NOTIFICATION_CHANNEL_ID
    )
        .setSmallIcon(R.drawable.ic_launcher_foreground)
        .setContentTitle(title)
        .setContentText(body)
        .setStyle(NotificationCompat.BigTextStyle().bigText(body))
        .setAutoCancel(true)
        .build()

    manager.notify((System.currentTimeMillis() % 100_000L).toInt(), notification)
}
