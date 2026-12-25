package com.example.pocketledger

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pocketledger.auto.AutoBookkeepingDialog
import com.example.pocketledger.auto.AutoBookkeepingPrefs
import com.example.pocketledger.auto.PaymentNotificationListenerService
import com.example.pocketledger.ui.components.CategoryAvatar
import com.example.pocketledger.ui.components.CurrencyBadge
import com.example.pocketledger.ui.components.DateSectionHeader
import com.example.pocketledger.ui.components.LedgerCard
import com.example.pocketledger.ui.components.RateStatusBadge
import com.example.pocketledger.ui.components.categoryAccentColor
import com.example.pocketledger.ui.theme.LedgerMoneyStyles
import com.example.pocketledger.ui.theme.LedgerTheme
import com.example.pocketledger.ui.theme.PocketLedgerTheme
import com.example.pocketledger.ui.theme.tabularNumbers
import com.example.pocketledger.widget.WidgetUpdater
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val pendingQuickAddRequest = mutableStateOf<QuickAddRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleDeepLinkIntent(intent)

        setContent {
            PocketLedgerTheme {
                LedgerHomeScreen(
                    quickAddRequest = pendingQuickAddRequest.value,
                    onConsumeQuickAddRequest = { pendingQuickAddRequest.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLinkIntent(intent)
    }

    private fun handleDeepLinkIntent(intent: Intent?) {
        val parsed = QuickAddDeepLink.parseUriString(intent?.dataString)
        if (parsed != null) {
            pendingQuickAddRequest.value = parsed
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
fun LedgerHomeScreen(
    quickAddRequest: QuickAddRequest? = null,
    onConsumeQuickAddRequest: () -> Unit = {}
) {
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
                WidgetUpdater.refreshAll(context)
            } else {
                val lastDate = RateCache.loadSyncDate(context)
                rateSyncStatus = if (lastDate != null) {
                    "离线模式 · 缓存汇率 ($lastDate)"
                } else {
                    "离线模式 · 内置参考汇率"
                }
            }
            isSyncingRates = false
        }
    }

    LaunchedEffect(Unit) {
        syncRatesAndSettle()
        if (AutoBookkeepingPrefs.load(context).enabled &&
            AutoBookkeepingPrefs.isNotificationAccessGranted(context)
        ) {
            PaymentNotificationListenerService.requestRebindService(context)
        }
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

    val addCategory: suspend (TransactionType, String, String) -> String? = { type, rawName, rawIcon ->
        val trimmed = rawName.trim()
        val finalIcon = rawIcon.trim().ifEmpty { DefaultLedgerSeed.FALLBACK_CATEGORY_EMOJI }
        when {
            trimmed.isEmpty() -> "分类名称不能为空"
            categoryDao.findByTypeAndName(type, trimmed) != null -> "分类「$trimmed」已存在"
            else -> {
                val nextOrder = (categories.filter { it.type == type }.maxOfOrNull { it.sortOrder } ?: 0) + 1
                categoryDao.upsert(
                    CategoryEntity(
                        name = trimmed,
                        type = type,
                        sortOrder = nextOrder,
                        icon = finalIcon
                    )
                )
                null
            }
        }
    }

    val updateCategory: suspend (CategoryEntity, String, String) -> String? = { category, rawNewName, rawNewIcon ->
        val trimmed = rawNewName.trim()
        val finalIcon = rawNewIcon.trim().ifEmpty { DefaultLedgerSeed.FALLBACK_CATEGORY_EMOJI }
        when {
            trimmed.isEmpty() -> "分类名称不能为空"
            trimmed != category.name && categoryDao.findByTypeAndName(category.type, trimmed) != null ->
                "分类「$trimmed」已存在"
            else -> {
                categoryDao.updateCategory(category, trimmed, finalIcon)
                WidgetUpdater.refreshAll(context)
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
    var showAutoBookkeepingDialog by remember { mutableStateOf(false) }
    var deepLinkPrefillTemplate by remember { mutableStateOf<TransactionTemplateEntity?>(null) }
    var pendingSearchQuery by remember { mutableStateOf<String?>(null) }
    var editingTransaction by remember { mutableStateOf<Transaction?>(null) }
    var selectedTab by remember { mutableStateOf(LedgerTab.LEDGER) }
    val snackbarHostState = remember { SnackbarHostState() }

    // 处理桌面小组件 DeepLink 跳转与模板自动预填
    LaunchedEffect(quickAddRequest) {
        val request = quickAddRequest ?: return@LaunchedEffect
        val prefill = request.templateId?.let { templateDao.getById(it) }
        selectedTab = LedgerTab.LEDGER
        editingTransaction = null
        deepLinkPrefillTemplate = prefill
        showNewTransactionDialog = true
        onConsumeQuickAddRequest()
    }

    val currentYearMonth = remember { YearMonthKey.current() }
    val (monthStart, monthEnd) = remember(currentYearMonth) { currentYearMonth.toMillisRange() }
    val currentMonthReport = remember(transactions, latestRates, monthStart, monthEnd) {
        val monthlyTxs = transactions.filter { it.timestamp in monthStart until monthEnd }
        MonthlyStatsCalculator.calculate(currentYearMonth, monthlyTxs, latestRates)
    }
    val dayGroups = remember(transactions, latestRates) {
        LedgerListGrouping.groupByDay(transactions, latestRates)
    }
    val pendingAutoCount = remember(transactions) {
        transactions.count { it.category == DefaultLedgerSeed.AUTO_BOOKKEEPING_CATEGORY }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.background
                ),
                title = {
                    Text(
                        text = when (selectedTab) {
                            LedgerTab.LEDGER -> "PocketLedger"
                            LedgerTab.REPORTS -> "报表&统计"
                            LedgerTab.SEARCH -> "流水搜索"
                        },
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                actions = {
                    TextButton(
                        onClick = { showAutoBookkeepingDialog = true }
                    ) {
                        Text(
                            text = "自动记账",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    TextButton(
                        onClick = { syncRatesAndSettle() },
                        enabled = !isSyncingRates
                    ) {
                        Text(
                            text = if (isSyncingRates) "同步中..." else "刷新汇率",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            )
        },
        bottomBar = {
            Column {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp
                ) {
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
            }
        },
        floatingActionButton = {
            if (selectedTab == LedgerTab.LEDGER) {
                FloatingActionButton(
                    onClick = {
                        editingTransaction = null
                        deepLinkPrefillTemplate = null
                        showNewTransactionDialog = true
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    elevation = FloatingActionButtonDefaults.elevation(
                        defaultElevation = 0.dp,
                        pressedElevation = 0.dp,
                        focusedElevation = 0.dp,
                        hoveredElevation = 0.dp
                    )
                ) {
                    Text("+", fontSize = 24.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    ) { innerPadding ->
        when (selectedTab) {
            LedgerTab.LEDGER -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 88.dp)
                ) {
                    item(key = "home_monthly_overview") {
                        HomeMonthlyOverviewCard(
                            report = currentMonthReport,
                            rateSyncStatus = rateSyncStatus,
                            onQuickAdd = {
                                editingTransaction = null
                                deepLinkPrefillTemplate = null
                                showNewTransactionDialog = true
                            },
                            onOpenSearch = { selectedTab = LedgerTab.SEARCH }
                        )
                    }

                    if (pendingAutoCount > 0) {
                        item(key = "pending_auto_banner") {
                            LedgerCard(
                                onClick = {
                                    pendingSearchQuery = DefaultLedgerSeed.AUTO_BOOKKEEPING_CATEGORY
                                    selectedTab = LedgerTab.SEARCH
                                }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(text = DefaultLedgerSeed.AUTO_BOOKKEEPING_EMOJI, fontSize = 18.sp)
                                        Text(
                                            text = "有 $pendingAutoCount 笔自动记账待整理",
                                            style = MaterialTheme.typography.titleSmall.tabularNumbers()
                                        )
                                    }
                                    Text(
                                        text = "核对分类 ›",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }

                    if (dayGroups.isEmpty()) {
                        item(key = "home_empty") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 48.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "还没有账单，点「快速记一笔」记录第一笔",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        items(dayGroups, key = { it.dayKey }) { group ->
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                DateSectionHeader(group = group)
                                LedgerCard {
                                    group.transactions.forEachIndexed { idx, item ->
                                        TransactionRowContent(
                                            transaction = item,
                                            latestRates = latestRates,
                                            currencyMap = currencyMap,
                                            categories = categories,
                                            onEdit = { editingTransaction = item },
                                            onDelete = {
                                                scope.launch {
                                                    dao.delete(item)
                                                    WidgetUpdater.refreshAll(context)
                                                }
                                            }
                                        )
                                        if (idx < group.transactions.lastIndex) {
                                            HorizontalDivider(
                                                color = MaterialTheme.colorScheme.outlineVariant,
                                                modifier = Modifier.padding(horizontal = 16.dp)
                                            )
                                        }
                                    }
                                }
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
                    categories = categories,
                    rateSyncStatus = rateSyncStatus,
                    snackbarHostState = snackbarHostState,
                    onEditTransaction = { item -> editingTransaction = item },
                    onDeleteTransaction = { item ->
                        scope.launch {
                            dao.delete(item)
                            WidgetUpdater.refreshAll(context)
                        }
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
                    initialQuery = pendingSearchQuery,
                    onConsumeInitialQuery = { pendingSearchQuery = null },
                    onEditTransaction = { item -> editingTransaction = item },
                    onDeleteTransaction = { item ->
                        scope.launch {
                            dao.delete(item)
                            WidgetUpdater.refreshAll(context)
                        }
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
                initialPrefillTemplate = deepLinkPrefillTemplate,
                onDismiss = {
                    showNewTransactionDialog = false
                    deepLinkPrefillTemplate = null
                },
                onSaveTransaction = { savedTransaction ->
                    scope.launch {
                        dao.upsert(savedTransaction)
                        currencyDao.recordUsage(savedTransaction.currency, System.currentTimeMillis())
                        WidgetUpdater.refreshAll(context)
                    }
                    showNewTransactionDialog = false
                    deepLinkPrefillTemplate = null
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
                        WidgetUpdater.refreshAll(context)
                        showNewTransactionDialog = false
                        deepLinkPrefillTemplate = null
                        snackbarHostState.showSnackbar("已按模板「${template.name}」记账")
                    }
                },
                onSaveTemplate = { template ->
                    templateDao.upsert(template)
                    currencyDao.recordUsage(template.currency, System.currentTimeMillis())
                    WidgetUpdater.refreshAll(context)
                },
                onDeleteTemplate = { template ->
                    templateDao.delete(template)
                    WidgetUpdater.refreshAll(context)
                },
                onSaveCurrency = saveCustomCurrency,
                onDeleteCurrency = deleteCustomCurrency,
                onAddCategory = addCategory,
                onUpdateCategory = updateCategory,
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
                        WidgetUpdater.refreshAll(context)
                    }
                    editingTransaction = null
                },
                onSaveCurrency = saveCustomCurrency,
                onDeleteCurrency = deleteCustomCurrency,
                onAddCategory = addCategory,
                onUpdateCategory = updateCategory,
                onDeleteCategory = deleteCategory
            )
        }

        if (showAutoBookkeepingDialog) {
            AutoBookkeepingDialog(
                onDismiss = { showAutoBookkeepingDialog = false },
                onFeedback = { message ->
                    scope.launch { snackbarHostState.showSnackbar(message) }
                }
            )
        }
    }
}

@Composable
private fun HomeMonthlyOverviewCard(
    report: MonthlyReport,
    rateSyncStatus: String,
    onQuickAdd: () -> Unit,
    onOpenSearch: () -> Unit
) {
    val ledgerColors = LedgerTheme.colors
    LedgerCard {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${report.yearMonth.displayLabel()} 支出总览 (CNY)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "${report.transactions.size} 笔",
                    style = LedgerMoneyStyles.caption,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = formatMoney(report.totalExpenseCents, "¥"),
                style = LedgerMoneyStyles.hero,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "当月收入",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = formatMoney(report.totalIncomeCents, "¥"),
                        style = LedgerMoneyStyles.metric,
                        color = ledgerColors.income
                    )
                }
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "当月结余",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = formatMoney(report.balanceCents, "¥"),
                        style = LedgerMoneyStyles.metric,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = rateSyncStatus,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onQuickAdd,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 10.dp)
                ) {
                    Text("快速记一笔", style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(
                    onClick = onOpenSearch,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 10.dp)
                ) {
                    Text("搜索流水", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
fun TransactionRowContent(
    transaction: Transaction,
    latestRates: Map<String, Double>,
    currencyMap: Map<String, CurrencyEntity>,
    categories: List<CategoryEntity>,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val ledgerColors = LedgerTheme.colors
    val sign = if (transaction.type == TransactionType.EXPENSE) "-" else "+"
    val amountColor = if (transaction.type == TransactionType.EXPENSE) {
        ledgerColors.expense
    } else {
        ledgerColors.income
    }
    val effectiveRate = transaction.effectiveRate(latestRates)
    val baseCents = transaction.effectiveBaseAmountInCents(latestRates)
    val symbol = DefaultLedgerSeed.symbolFor(transaction.currency, currencyMap)
    val avatarColor = categoryAccentColor(transaction.category, ledgerColors.chartPalette)
    val emoji = DefaultLedgerSeed.emojiFor(transaction.type, transaction.category, categories)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CategoryAvatar(
            category = transaction.category,
            color = avatarColor,
            emoji = emoji
        )

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = transaction.category,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            val subtitle = buildString {
                if (transaction.note.isNotBlank()) {
                    append(transaction.note)
                    append(" · ")
                }
                append(formatTime(transaction.timestamp))
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.tabularNumbers(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        Column(horizontalAlignment = Alignment.End) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (transaction.currency != BASE_CURRENCY_CODE) {
                    CurrencyBadge(code = transaction.currency)
                }
                Text(
                    text = "$sign${formatMoney(transaction.amountInCents, symbol)}",
                    color = amountColor,
                    style = LedgerMoneyStyles.rowPrimary
                )
            }
            if (transaction.currency != BASE_CURRENCY_CODE) {
                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    val isEstimated = transaction.rateStatus == RateStatus.ESTIMATED
                    RateStatusBadge(
                        label = if (isEstimated) "预估" else "已锁",
                        isEstimated = isEstimated
                    )
                    Text(
                        text = "≈ ${formatMoney(baseCents, "¥")} (${formatRate(effectiveRate)})",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = LedgerMoneyStyles.rowSecondary
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(2.dp))

        TextButton(
            onClick = onDelete,
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
            modifier = Modifier.defaultMinSize(minWidth = 30.dp)
        ) {
            Text(
                text = "✕",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun LedgerTabIcon() {
    val color = LocalContentColor.current
    Canvas(modifier = Modifier.size(20.dp)) {
        val stroke = 1.8.dp.toPx()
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
        val stroke = 1.8.dp.toPx()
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
        val stroke = 1.8.dp.toPx()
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
