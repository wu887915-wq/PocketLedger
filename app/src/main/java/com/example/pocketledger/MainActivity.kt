package com.example.pocketledger

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pocketledger.ui.theme.PocketLedgerTheme
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    REPORTS("报表&统计"),
    SEARCH("流水搜索")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LedgerHomeScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { LedgerDatabase.getInstance(context) }
    val dao = remember { db.transactionDao() }
    val categoryDao = remember { db.categoryDao() }
    val currencyDao = remember { db.currencyDao() }
    val templateDao = remember { db.templateDao() }

    // 直接订阅 Room 数据库，表里任何增删改都会自动驱动 UI 刷新
    val transactions by dao.observeAll().collectAsState(initial = emptyList())
    val categories by categoryDao.observeAll().collectAsState(initial = emptyList())
    val currencies by currencyDao.observeAll().collectAsState(initial = DefaultLedgerSeed.currencies)
    val templates by templateDao.observeAll().collectAsState(initial = emptyList())
    val currencyMap = remember(currencies) { currencies.associateBy { it.code } }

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

    // 新增自定义币种或数据库加载完币种列表时，补充缺失币种的默认/缓存汇率
    LaunchedEffect(currencies) {
        val loaded = RateCache.loadRates(context, currencies)
        val merged = loaded.toMutableMap()
        latestRates.forEach { (code, rate) ->
            if (code in merged && (currencyMap[code]?.isCustom != true)) {
                merged[code] = rate
            }
        }
        latestRates = merged
    }

    fun syncRatesAndSettle() {
        if (isSyncingRates) return
        scope.launch {
            isSyncingRates = true
            rateSyncStatus = "正在同步最新汇率..."
            val allCodes = currencyDao.getAll().map { it.code }.ifEmpty {
                DefaultLedgerSeed.currencies.map { it.code }
            }
            val fetched = ExchangeRateService.fetchLatestRatesToCny(allCodes)
            if (fetched != null) {
                val (newRates, dateLabel) = fetched
                val mergedRates = latestRates + newRates
                latestRates = mergedRates
                RateCache.saveRates(context, mergedRates, dateLabel)
                rateSyncStatus = if (dateLabel.isNotBlank()) {
                    "实时汇率已同步 ($dateLabel)"
                } else {
                    "实时汇率已同步"
                }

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

    val saveCustomCurrency: suspend (CurrencyEntity) -> String? = { entity ->
        currencyDao.upsert(entity)
        val updatedRates = latestRates.toMutableMap()
        if (entity.isCustom || entity.code !in updatedRates) {
            updatedRates[entity.code] = entity.defaultRateToBase
            latestRates = updatedRates
            RateCache.saveRates(context, mapOf(entity.code to entity.defaultRateToBase), "")
        }
        null
    }

    val deleteCustomCurrency: suspend (CurrencyEntity) -> String? = { entity ->
        if (!entity.isCustom || entity.code == BASE_CURRENCY_CODE) {
            "内置币种不可删除"
        } else {
            currencyDao.delete(entity)
            null
        }
    }

    val addCategory: suspend (TransactionType, String) -> String? = { type, rawName ->
        val trimmed = rawName.trim()
        when {
            trimmed.isEmpty() -> "分类名称不能为空"
            categoryDao.findByTypeAndName(type, trimmed) != null -> "分类「$trimmed」已存在"
            else -> {
                val nextOrder = (categories.filter { it.type == type }.maxOfOrNull { it.sortOrder } ?: 0) + 1
                categoryDao.upsert(CategoryEntity(name = trimmed, type = type, sortOrder = nextOrder))
                null
            }
        }
    }

    val renameCategory: suspend (CategoryEntity, String) -> String? = { category, rawNewName ->
        val trimmed = rawNewName.trim()
        when {
            trimmed.isEmpty() -> "分类名称不能为空"
            trimmed == category.name -> null
            categoryDao.findByTypeAndName(category.type, trimmed) != null -> "分类「$trimmed」已存在"
            else -> {
                categoryDao.renameCategory(category, trimmed)
                null
            }
        }
    }

    val deleteCategory: suspend (CategoryEntity) -> String? = { category ->
        val count = categories.count { it.type == category.type }
        if (count <= 1) {
            "至少保留一个分类"
        } else {
            categoryDao.delete(category)
            null
        }
    }

    var showNewTransactionDialog by remember { mutableStateOf(false) }
    var editingTransaction by remember { mutableStateOf<Transaction?>(null) }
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
                        text = when (selectedTab) {
                            LedgerTab.LEDGER -> "PocketLedger"
                            LedgerTab.REPORTS -> "报表&统计"
                            LedgerTab.SEARCH -> "流水搜索"
                        },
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
                    selected = selectedTab == LedgerTab.REPORTS,
                    onClick = { selectedTab = LedgerTab.REPORTS },
                    icon = { StatsTabIcon() },
                    label = { Text(LedgerTab.REPORTS.label) }
                )
                NavigationBarItem(
                    selected = selectedTab == LedgerTab.SEARCH,
                    onClick = { selectedTab = LedgerTab.SEARCH },
                    icon = { SearchTabIcon() },
                    label = { Text(LedgerTab.SEARCH.label) }
                )
            }
        },
        floatingActionButton = {
            if (selectedTab == LedgerTab.LEDGER) {
                FloatingActionButton(
                    onClick = {
                        editingTransaction = null
                        showNewTransactionDialog = true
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
                                    currencyMap = currencyMap,
                                    onEdit = { editingTransaction = item },
                                    onDelete = {
                                        scope.launch { dao.delete(item) }
                                    }
                                )
                            }
                        }
                    }
                }
            }

            LedgerTab.REPORTS -> {
                ReportsScreen(
                    dao = dao,
                    latestRates = latestRates,
                    currencyMap = currencyMap,
                    rateSyncStatus = rateSyncStatus,
                    snackbarHostState = snackbarHostState,
                    onEditTransaction = { item -> editingTransaction = item },
                    onDeleteTransaction = { item ->
                        scope.launch { dao.delete(item) }
                    },
                    modifier = Modifier.padding(innerPadding)
                )
            }

            LedgerTab.SEARCH -> {
                TransactionSearchScreen(
                    transactions = transactions,
                    categories = categories,
                    latestRates = latestRates,
                    currencyMap = currencyMap,
                    onEditTransaction = { item -> editingTransaction = item },
                    onDeleteTransaction = { item ->
                        scope.launch { dao.delete(item) }
                    },
                    modifier = Modifier.padding(innerPadding)
                )
            }
        }

        if (showNewTransactionDialog) {
            NewTransactionPagerDialog(
                templates = templates,
                currencies = currencies,
                currencyMap = currencyMap,
                categories = categories,
                latestRates = latestRates,
                onDismiss = { showNewTransactionDialog = false },
                onSaveTransaction = { savedTransaction ->
                    scope.launch {
                        dao.upsert(savedTransaction)
                        currencyDao.recordUsage(savedTransaction.currency, System.currentTimeMillis())
                    }
                    showNewTransactionDialog = false
                },
                onQuickRecordTemplate = { template ->
                    scope.launch {
                        val now = System.currentTimeMillis()
                        val tx = TemplateTransactionBuilder.buildFromTemplate(
                            template = template,
                            latestRates = latestRates,
                            currencyMap = currencyMap,
                            nowMillis = now
                        )
                        dao.upsert(tx)
                        currencyDao.recordUsage(tx.currency, now)
                        showNewTransactionDialog = false
                        snackbarHostState.showSnackbar("已按模板「${template.name}」记账")
                    }
                },
                onSaveTemplate = { template ->
                    templateDao.upsert(template)
                    currencyDao.recordUsage(template.currency, System.currentTimeMillis())
                },
                onDeleteTemplate = { template ->
                    templateDao.delete(template)
                },
                onSaveCurrency = saveCustomCurrency,
                onDeleteCurrency = deleteCustomCurrency,
                onAddCategory = addCategory,
                onRenameCategory = renameCategory,
                onDeleteCategory = deleteCategory
            )
        }

        val editTarget = editingTransaction
        if (editTarget != null) {
            EditTransactionDialog(
                initialTransaction = editTarget,
                currencies = currencies,
                currencyMap = currencyMap,
                categories = categories,
                latestRates = latestRates,
                onDismiss = { editingTransaction = null },
                onConfirm = { savedTransaction ->
                    scope.launch {
                        dao.upsert(savedTransaction)
                        currencyDao.recordUsage(savedTransaction.currency, System.currentTimeMillis())
                    }
                    editingTransaction = null
                },
                onSaveCurrency = saveCustomCurrency,
                onDeleteCurrency = deleteCustomCurrency,
                onAddCategory = addCategory,
                onRenameCategory = renameCategory,
                onDeleteCategory = deleteCategory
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
private fun SearchTabIcon() {
    val color = LocalContentColor.current
    Canvas(modifier = Modifier.size(20.dp)) {
        val stroke = 2.dp.toPx()
        val radius = size.minDimension * 0.32f
        val center = Offset(size.width * 0.42f, size.height * 0.42f)
        drawCircle(
            color = color,
            radius = radius,
            center = center,
            style = Stroke(width = stroke)
        )
        drawLine(
            color = color,
            start = Offset(center.x + radius * 0.72f, center.y + radius * 0.72f),
            end = Offset(size.width * 0.88f, size.height * 0.88f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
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
    latestRates: Map<String, Double>,
    currencyMap: Map<String, CurrencyEntity>,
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
    val symbol = DefaultLedgerSeed.symbolFor(transaction.currency, currencyMap)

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
                    text = "$sign${formatMoney(transaction.amountInCents, symbol)}",
                    color = amountColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
                if (transaction.currency != BASE_CURRENCY_CODE) {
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
