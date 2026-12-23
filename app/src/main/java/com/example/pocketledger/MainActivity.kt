package com.example.pocketledger

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pocketledger.ui.theme.PocketLedgerTheme
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToLong

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PocketLedgerTheme {
                LedgerHomeScreen()
            }
        }
    }
}

private enum class LedgerTab(val label: String) {
    LEDGER("账单明细"),
    STATS("月度统计")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LedgerHomeScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = remember { LedgerDatabase.getInstance(context).transactionDao() }

    // 直接订阅 Room 数据库，表里任何增删改都会自动驱动 UI 刷新
    val transactions by dao.observeAll().collectAsState(initial = emptyList())

    // 启动时先读本地缓存汇率，断网也能正常折算
    var latestRates by remember { mutableStateOf(RateCache.loadRates(context)) }
    val cachedDate = remember { RateCache.loadSyncDate(context) }
    var rateSyncStatus by remember {
        mutableStateOf(
            if (cachedDate != null) "已加载缓存汇率 ($cachedDate)，同步中..."
            else "正在同步最新汇率..."
        )
    }
    var isSyncingRates by remember { mutableStateOf(false) }

    fun syncRatesAndSettle() {
        if (isSyncingRates) return
        scope.launch {
            isSyncingRates = true
            rateSyncStatus = "正在同步最新汇率..."
            val fetched = ExchangeRateService.fetchLatestRatesToCny()
            if (fetched != null) {
                val (newRates, dateLabel) = fetched
                val mergedRates = latestRates + newRates
                latestRates = mergedRates
                RateCache.saveRates(context, mergedRates, dateLabel)
                rateSyncStatus = "实时汇率已同步 ($dateLabel)"

                // 直接查数据库里所有待结算条目，把已到期的自动锁定写回 Room
                val dueTransactions = dao.getEstimatedTransactions()
                    .filter { !isFutureDate(it.timestamp) }

                for (tx in dueTransactions) {
                    val exactRate = ExchangeRateService
                        .fetchRateToCnyForDate(tx.currency, tx.timestamp)?.first
                        ?: mergedRates[tx.currency]
                        ?: tx.exchangeRateToBase

                    dao.upsert(
                        tx.copy(
                            exchangeRateToBase = exactRate,
                            rateStatus = RateStatus.LOCKED
                        )
                    )
                }
            } else {
                val lastDate = RateCache.loadSyncDate(context)
                rateSyncStatus = if (lastDate != null) {
                    "离线模式：使用上次缓存汇率 ($lastDate)"
                } else {
                    "汇率同步失败，当前使用内置默认汇率"
                }
            }
            isSyncingRates = false
        }
    }

    LaunchedEffect(Unit) {
        syncRatesAndSettle()
    }

    var showEditorDialog by remember { mutableStateOf(false) }
    var editingTransaction by remember { mutableStateOf< Transaction? >(null) }
    var selectedTab by remember { mutableStateOf(LedgerTab.LEDGER) }
    val snackbarHostState = remember { SnackbarHostState() }

    val totalExpenseCents = transactions
        .filter { it.type == TransactionType.EXPENSE }
        .sumOf { it.effectiveBaseAmountInCents(latestRates) }
    val totalIncomeCents = transactions
        .filter { it.type == TransactionType.INCOME }
        .sumOf { it.effectiveBaseAmountInCents(latestRates) }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (selectedTab == LedgerTab.LEDGER) "PocketLedger" else "月度统计",
                        fontWeight = FontWeight.Bold
                    )
                },
                actions = {
                    TextButton(
                        onClick = { syncRatesAndSettle() },
                        enabled = !isSyncingRates
                    ) {
                        Text(if (isSyncingRates) "同步中..." else "刷新汇率")
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == LedgerTab.LEDGER,
                    onClick = { selectedTab = LedgerTab.LEDGER },
                    icon = { LedgerTabIcon() },
                    label = { Text(LedgerTab.LEDGER.label) }
                )
                NavigationBarItem(
                    selected = selectedTab == LedgerTab.STATS,
                    onClick = { selectedTab = LedgerTab.STATS },
                    icon = { StatsTabIcon() },
                    label = { Text(LedgerTab.STATS.label) }
                )
            }
        },
        floatingActionButton = {
            if (selectedTab == LedgerTab.LEDGER) {
                FloatingActionButton(
                    onClick = {
                        editingTransaction = null
                        showEditorDialog = true
                    }
                ) {
                    Text("+", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    ) { innerPadding ->
        when (selectedTab) {
            LedgerTab.LEDGER -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(horizontal = 16.dp)
                ) {
                    SummaryCard(
                        totalExpenseCents = totalExpenseCents,
                        totalIncomeCents = totalIncomeCents,
                        rateSyncStatus = rateSyncStatus
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "近期明细",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "点击条目可修改",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.Gray
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    if (transactions.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("还没有账单，点右下角 + 记第一笔", color = Color.Gray)
                        }
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 80.dp)
                        ) {
                            items(transactions, key = { it.id }) { item ->
                                TransactionRow(
                                    transaction = item,
                                    latestRates = latestRates,
                                    onEdit = {
                                        editingTransaction = item
                                        showEditorDialog = true
                                    },
                                    onDelete = {
                                        scope.launch { dao.delete(item) }
                                    }
                                )
                            }
                        }
                    }
                }
            }

            LedgerTab.STATS -> {
                MonthlyStatsScreen(
                    dao = dao,
                    latestRates = latestRates,
                    rateSyncStatus = rateSyncStatus,
                    snackbarHostState = snackbarHostState,
                    onEditTransaction = { item ->
                        editingTransaction = item
                        showEditorDialog = true
                    },
                    onDeleteTransaction = { item ->
                        scope.launch { dao.delete(item) }
                    },
                    modifier = Modifier.padding(innerPadding)
                )
            }
        }

        if (showEditorDialog) {
            TransactionEditorDialog(
                initialTransaction = editingTransaction,
                latestRates = latestRates,
                onDismiss = {
                    showEditorDialog = false
                    editingTransaction = null
                },
                onConfirm = { savedTransaction ->
                    scope.launch {
                        dao.upsert(savedTransaction)
                    }
                    showEditorDialog = false
                    editingTransaction = null
                }
            )
        }
    }
}

@Composable
private fun LedgerTabIcon() {
    val color = LocalContentColor.current
    Canvas(modifier = Modifier.size(20.dp)) {
        val stroke = 2.dp.toPx()
        val yPositions = listOf(size.height * 0.25f, size.height * 0.5f, size.height * 0.75f)
        yPositions.forEach { y ->
            drawLine(
                color = color,
                start = Offset(size.width * 0.15f, y),
                end = Offset(size.width * 0.85f, y),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun StatsTabIcon() {
    val color = LocalContentColor.current
    Canvas(modifier = Modifier.size(20.dp)) {
        val stroke = 2.dp.toPx()
        val inset = stroke / 2f
        val diameter = size.minDimension - stroke
        drawArc(
            color = color,
            startAngle = -90f,
            sweepAngle = 250f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = Size(diameter, diameter),
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
        drawArc(
            color = color,
            startAngle = 185f,
            sweepAngle = 60f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = Size(diameter, diameter),
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
    }
}

@Composable
fun SummaryCard(
    totalExpenseCents: Long,
    totalIncomeCents: Long,
    rateSyncStatus: String
) {
    val balanceCents = totalIncomeCents - totalExpenseCents
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("折合结余 (CNY)", style = MaterialTheme.typography.labelMedium)
            Text(
                text = formatMoney(balanceCents, "¥"),
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("总支出：${formatMoney(totalExpenseCents, "¥")}")
                Text("总收入：${formatMoney(totalIncomeCents, "¥")}")
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = rateSyncStatus,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionRow(
    transaction: Transaction,
    latestRates: Map< Currency, Double >,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val sign = if (transaction.type == TransactionType.EXPENSE) "-" else "+"
    val amountColor = if (transaction.type == TransactionType.EXPENSE) {
        Color(0xFFD32F2F)
    } else {
        Color(0xFF2E7D32)
    }
    val effectiveRate = transaction.effectiveRate(latestRates)
    val baseCents = transaction.effectiveBaseAmountInCents(latestRates)

    Card(
        onClick = onEdit,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = transaction.category,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp
                )
                val subtitle = buildString {
                    if (transaction.note.isNotBlank()) {
                        append(transaction.note)
                        append(" · ")
                    }
                    append(formatTime(transaction.timestamp))
                }
                Text(text = subtitle, color = Color.Gray, fontSize = 12.sp)
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "$sign${formatMoney(transaction.amountInCents, transaction.currency.symbol)}",
                    color = amountColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
                if (transaction.currency != Currency.CNY) {
                    val statusTag = if (transaction.rateStatus == RateStatus.ESTIMATED) "预估" else "已锁"
                    Text(
                        text = "≈ ${formatMoney(baseCents, "¥")} ($statusTag ${formatRate(effectiveRate)})",
                        color = if (transaction.rateStatus == RateStatus.ESTIMATED) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            Color.Gray
                        },
                        fontSize = 11.sp
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            TextButton(
                onClick = onDelete,
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                modifier = Modifier.defaultMinSize(minWidth = 32.dp)
            ) {
                Text("✕", color = Color.Gray)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionEditorDialog(
    initialTransaction: Transaction?,
    latestRates: Map< Currency, Double >,
    onDismiss: () -> Unit,
    onConfirm: (Transaction) -> Unit
) {
    val scope = rememberCoroutineScope()
    val isEditing = initialTransaction != null
    val categories = listOf("餐饮", "交通", "购物", "娱乐", "学习", "其他")

    var selectedType by remember {
        mutableStateOf(initialTransaction?.type ?: TransactionType.EXPENSE)
    }
    var selectedCurrency by remember {
        mutableStateOf(initialTransaction?.currency ?: Currency.HKD)
    }
    var selectedCategory by remember {
        mutableStateOf(initialTransaction?.category ?: categories.first())
    }
    var amountText by remember {
        mutableStateOf(
            if (initialTransaction != null) {
                String.format(Locale.US, "%.2f", initialTransaction.amountInCents / 100.0)
            } else {
                ""
            }
        )
    }
    var noteText by remember {
        mutableStateOf(initialTransaction?.note ?: "")
    }
    var selectedTimestamp by remember {
        mutableStateOf(initialTransaction?.timestamp ?: System.currentTimeMillis())
    }

    val initialRate = initialTransaction?.exchangeRateToBase
        ?: latestRates[selectedCurrency]
        ?: selectedCurrency.defaultRateToBase

    var rateText by remember {
        mutableStateOf(formatRate(initialRate))
    }
    var rateStatus by remember {
        mutableStateOf(
            initialTransaction?.rateStatus
                ?: if (isFutureDate(selectedTimestamp)) RateStatus.ESTIMATED else RateStatus.LOCKED
        )
    }
    var rateHint by remember {
        mutableStateOf(
            if (isEditing) {
                if (initialTransaction?.rateStatus == RateStatus.ESTIMATED) {
                    "当前为未来预估状态，可手动修改或锁定"
                } else {
                    "保留该条目已锁定的汇率"
                }
            } else {
                ""
            }
        )
    }
    var isFetchingRate by remember { mutableStateOf(false) }
    var skipInitialAutoFetch by remember { mutableStateOf(isEditing) }

    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    val selectedDateKey = remember(selectedTimestamp) { formatDateKey(selectedTimestamp) }

    suspend fun fetchOnlineRate(currency: Currency, timestamp: Long, autoAdjustStatus: Boolean) {
        if (currency == Currency.CNY) {
            rateText = "1.0000"
            rateStatus = RateStatus.LOCKED
            rateHint = "基准币种"
            return
        }
        val future = isFutureDate(timestamp)
        if (autoAdjustStatus) {
            rateStatus = if (future) RateStatus.ESTIMATED else RateStatus.LOCKED
        }
        isFetchingRate = true
        rateHint = if (future) "正在获取最新预估汇率..." else "正在查询 $selectedDateKey 汇率..."

        val result = ExchangeRateService.fetchRateToCnyForDate(currency, timestamp)
        isFetchingRate = false

        if (result != null) {
            val (fetchedRate, actualDate) = result
            rateText = formatRate(fetchedRate)
            rateHint = if (future) {
                "未来日期暂按最新汇率 ($actualDate) 预估"
            } else {
                "已同步 $actualDate 参考汇率"
            }
        } else {
            val fallback = latestRates[currency] ?: currency.defaultRateToBase
            rateText = formatRate(fallback)
            rateHint = "联网失败，已使用本地缓存汇率，也可手动填写"
        }
    }

    LaunchedEffect(selectedCurrency, selectedDateKey) {
        if (skipInitialAutoFetch) {
            skipInitialAutoFetch = false
            return@LaunchedEffect
        }
        fetchOnlineRate(selectedCurrency, selectedTimestamp, autoAdjustStatus = true)
    }

    val parsedAmount = amountText.toDoubleOrNull()
    val parsedRate = if (selectedCurrency == Currency.CNY) 1.0 else rateText.toDoubleOrNull()
    val previewBaseCents = if (parsedAmount != null && parsedAmount > 0 && parsedRate != null && parsedRate > 0) {
        (parsedAmount * 100 * parsedRate).roundToLong()
    } else null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isEditing) "编辑账单" else "记一笔") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedType == TransactionType.EXPENSE,
                        onClick = { selectedType = TransactionType.EXPENSE },
                        label = { Text("支出") }
                    )
                    FilterChip(
                        selected = selectedType == TransactionType.INCOME,
                        onClick = { selectedType = TransactionType.INCOME },
                        label = { Text("收入") }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { showDatePicker = true },
                        modifier = Modifier.weight(1.3f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Text(formatDateOnly(selectedTimestamp), fontSize = 13.sp)
                    }
                    OutlinedButton(
                        onClick = { showTimePicker = true },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Text(formatHourMinuteOnly(selectedTimestamp), fontSize = 13.sp)
                    }
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(Currency.entries) { currency ->
                        FilterChip(
                            selected = selectedCurrency == currency,
                            onClick = { selectedCurrency = currency },
                            label = { Text(currency.code) }
                        )
                    }
                }

                OutlinedTextField(
                    value = amountText,
                    onValueChange = { input ->
                        if (input.isEmpty() || input.matches(Regex("^\\d*\\.?\\d{0,2}$"))) {
                            amountText = input
                        }
                    },
                    label = { Text("金额 (${selectedCurrency.code})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (selectedCurrency != Currency.CNY) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = rateText,
                            onValueChange = { input ->
                                if (input.isEmpty() || input.matches(Regex("^\\d*\\.?\\d{0,6}$"))) {
                                    rateText = input
                                    rateStatus = RateStatus.LOCKED
                                    rateHint = "已手动修改并自动锁定汇率"
                                }
                            },
                            label = { Text("汇率 (1 ${selectedCurrency.code} = ? CNY)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    fetchOnlineRate(selectedCurrency, selectedTimestamp, autoAdjustStatus = false)
                                }
                            },
                            enabled = !isFetchingRate,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 14.dp)
                        ) {
                            Text(if (isFetchingRate) "..." else "查当日", fontSize = 12.sp)
                        }
                    }

                    if (rateHint.isNotBlank()) {
                        Text(
                            text = rateHint,
                            fontSize = 11.sp,
                            color = Color.Gray
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = rateStatus == RateStatus.LOCKED,
                            onClick = { rateStatus = RateStatus.LOCKED },
                            label = { Text("锁定汇率", fontSize = 12.sp) }
                        )
                        FilterChip(
                            selected = rateStatus == RateStatus.ESTIMATED,
                            onClick = { rateStatus = RateStatus.ESTIMATED },
                            label = { Text("浮动预估", fontSize = 12.sp) }
                        )
                    }

                    Text(
                        text = if (rateStatus == RateStatus.LOCKED) {
                            "已锁定：固定按当前输入框汇率折算，之后不再随市场变动"
                        } else {
                            "浮动预估：到期前按最新汇率动态折算，到期后打开 App 自动结算锁定"
                        },
                        fontSize = 11.sp,
                        color = Color.Gray
                    )

                    if (previewBaseCents != null) {
                        Text(
                            text = "预计折合 ≈ ${formatMoney(previewBaseCents, "¥")}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(categories) { category ->
                        FilterChip(
                            selected = selectedCategory == category,
                            onClick = { selectedCategory = category },
                            label = { Text(category) }
                        )
                    }
                }

                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text("备注（可选）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val value = amountText.toDoubleOrNull()
                    val finalRate = if (selectedCurrency == Currency.CNY) 1.0 else rateText.toDoubleOrNull()
                    if (value != null && value > 0 && finalRate != null && finalRate > 0) {
                        onConfirm(
                            Transaction(
                                id = initialTransaction?.id ?: 0L,
                                type = selectedType,
                                amountInCents = (value * 100).roundToLong(),
                                currency = selectedCurrency,
                                exchangeRateToBase = finalRate,
                                rateStatus = if (selectedCurrency == Currency.CNY) RateStatus.LOCKED else rateStatus,
                                category = selectedCategory,
                                note = noteText.trim(),
                                timestamp = selectedTimestamp
                            )
                        )
                    }
                },
                enabled = parsedAmount != null && parsedAmount > 0 &&
                        parsedRate != null && parsedRate > 0 && !isFetchingRate
            ) {
                Text(if (isEditing) "更新" else "保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )

    if (showDatePicker) {
        val localCal = Calendar.getInstance().apply { timeInMillis = selectedTimestamp }
        val initialUtcMillis = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(
                localCal.get(Calendar.YEAR),
                localCal.get(Calendar.MONTH),
                localCal.get(Calendar.DAY_OF_MONTH)
            )
        }.timeInMillis

        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialUtcMillis)

        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { pickedUtcMillis ->
                            val pickedUtc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                                timeInMillis = pickedUtcMillis
                            }
                            val updatedLocal = Calendar.getInstance().apply {
                                timeInMillis = selectedTimestamp
                                set(Calendar.YEAR, pickedUtc.get(Calendar.YEAR))
                                set(Calendar.MONTH, pickedUtc.get(Calendar.MONTH))
                                set(Calendar.DAY_OF_MONTH, pickedUtc.get(Calendar.DAY_OF_MONTH))
                            }
                            selectedTimestamp = updatedLocal.timeInMillis
                        }
                        showDatePicker = false
                    }
                ) {
                    Text("确定")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("取消")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showTimePicker) {
        val localCal = Calendar.getInstance().apply { timeInMillis = selectedTimestamp }
        val timePickerState = rememberTimePickerState(
            initialHour = localCal.get(Calendar.HOUR_OF_DAY),
            initialMinute = localCal.get(Calendar.MINUTE),
            is24Hour = true
        )

        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("选择时间") },
            text = {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    TimePicker(state = timePickerState)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val updatedLocal = Calendar.getInstance().apply {
                            timeInMillis = selectedTimestamp
                            set(Calendar.HOUR_OF_DAY, timePickerState.hour)
                            set(Calendar.MINUTE, timePickerState.minute)
                            set(Calendar.SECOND, 0)
                        }
                        selectedTimestamp = updatedLocal.timeInMillis
                        showTimePicker = false
                    }
                ) {
                    Text("确定")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) {
                    Text("取消")
                }
            }
        )
    }
}

fun formatMoney(cents: Long, symbol: String): String {
    return String.format(Locale.getDefault(), "%s%.2f", symbol, cents / 100.0)
}

fun formatRate(rate: Double): String {
    return String.format(Locale.US, "%.4f", rate)
}

fun formatTime(timestamp: Long): String {
    val sdf = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
    return sdf.format(Date(timestamp))
}

fun formatDateOnly(timestamp: Long): String {
    val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
    return sdf.format(Date(timestamp))
}

fun formatHourMinuteOnly(timestamp: Long): String {
    val sdf = SimpleDateFormat("HH:mm", Locale.getDefault())
    return sdf.format(Date(timestamp))
}