package com.example.pocketledger

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToLong

@Composable
fun NewTransactionPagerDialog(
    templates: List<TransactionTemplateEntity>,
    currencies: List<CurrencyEntity>,
    currencyMap: Map<String, CurrencyEntity>,
    categories: List<CategoryEntity>,
    latestRates: Map<String, Double>,
    onDismiss: () -> Unit,
    onSaveTransaction: (Transaction) -> Unit,
    onQuickRecordTemplate: (TransactionTemplateEntity) -> Unit,
    onSaveTemplate: suspend (TransactionTemplateEntity) -> Unit,
    onDeleteTemplate: suspend (TransactionTemplateEntity) -> Unit,
    onSaveCurrency: suspend (CurrencyEntity) -> String?,
    onDeleteCurrency: suspend (CurrencyEntity) -> String?,
    onAddCategory: suspend (TransactionType, String) -> String?,
    onRenameCategory: suspend (CategoryEntity, String) -> String?,
    onDeleteCategory: suspend (CategoryEntity) -> String?
) {
    val scope = rememberCoroutineScope()
    // 第 0 页为左侧「模板」，第 1 页为默认打开的「记一笔」表单
    val pagerState = rememberPagerState(initialPage = 1, pageCount = { 2 })

    var prefillTemplate by remember { mutableStateOf<TransactionTemplateEntity?>(null) }
    var prefillVersion by remember { mutableIntStateOf(0) }
    var showTemplateEditor by remember { mutableStateOf(false) }
    var editingTemplate by remember { mutableStateOf<TransactionTemplateEntity?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.86f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = pagerState.currentPage == 0,
                            onClick = { scope.launch { pagerState.animateScrollToPage(0) } },
                            label = { Text("← 模板 (${templates.size})") }
                        )
                        FilterChip(
                            selected = pagerState.currentPage == 1,
                            onClick = { scope.launch { pagerState.animateScrollToPage(1) } },
                            label = { Text("记一笔") }
                        )
                    }
                    TextButton(
                        onClick = onDismiss,
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Text("关闭")
                    }
                }

                Text(
                    text = if (pagerState.currentPage == 1) {
                        "向右滑动可切到左侧「常用模板」一键记账"
                    } else {
                        "点击「一键记账」直接入库，点卡片带入编辑"
                    },
                    fontSize = 11.sp,
                    color = Color.Gray
                )

                Spacer(modifier = Modifier.height(8.dp))

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) { page ->
                    if (page == 0) {
                        TemplateListPane(
                            templates = templates,
                            currencyMap = currencyMap,
                            onAddTemplate = {
                                editingTemplate = null
                                showTemplateEditor = true
                            },
                            onEditTemplate = { tpl ->
                                editingTemplate = tpl
                                showTemplateEditor = true
                            },
                            onDeleteTemplate = { tpl ->
                                scope.launch { onDeleteTemplate(tpl) }
                            },
                            onQuickRecord = onQuickRecordTemplate,
                            onPrefill = { tpl ->
                                prefillTemplate = tpl
                                prefillVersion += 1
                                scope.launch { pagerState.animateScrollToPage(1) }
                            }
                        )
                    } else {
                        TransactionFormBody(
                            initialTransaction = null,
                            prefillTemplate = prefillTemplate,
                            prefillVersion = prefillVersion,
                            currencies = currencies,
                            currencyMap = currencyMap,
                            categories = categories,
                            latestRates = latestRates,
                            onSaveCurrency = onSaveCurrency,
                            onDeleteCurrency = onDeleteCurrency,
                            onAddCategory = onAddCategory,
                            onRenameCategory = onRenameCategory,
                            onDeleteCategory = onDeleteCategory,
                            onDismiss = onDismiss,
                            onConfirm = onSaveTransaction
                        )
                    }
                }
            }
        }
    }

    if (showTemplateEditor) {
        TemplateEditorDialog(
            initial = editingTemplate,
            currencies = currencies,
            categories = categories,
            onSaveCurrency = onSaveCurrency,
            onDeleteCurrency = onDeleteCurrency,
            onAddCategory = onAddCategory,
            onRenameCategory = onRenameCategory,
            onDeleteCategory = onDeleteCategory,
            onDismiss = {
                showTemplateEditor = false
                editingTemplate = null
            },
            onConfirm = { savedTemplate ->
                scope.launch {
                    onSaveTemplate(savedTemplate)
                    showTemplateEditor = false
                    editingTemplate = null
                }
            }
        )
    }
}

@Composable
fun EditTransactionDialog(
    initialTransaction: Transaction,
    currencies: List<CurrencyEntity>,
    currencyMap: Map<String, CurrencyEntity>,
    categories: List<CategoryEntity>,
    latestRates: Map<String, Double>,
    onDismiss: () -> Unit,
    onConfirm: (Transaction) -> Unit,
    onSaveCurrency: suspend (CurrencyEntity) -> String?,
    onDeleteCurrency: suspend (CurrencyEntity) -> String?,
    onAddCategory: suspend (TransactionType, String) -> String?,
    onRenameCategory: suspend (CategoryEntity, String) -> String?,
    onDeleteCategory: suspend (CategoryEntity) -> String?
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.84f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "编辑账单",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    TextButton(onClick = onDismiss) {
                        Text("关闭")
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                TransactionFormBody(
                    initialTransaction = initialTransaction,
                    prefillTemplate = null,
                    prefillVersion = 0,
                    currencies = currencies,
                    currencyMap = currencyMap,
                    categories = categories,
                    latestRates = latestRates,
                    onSaveCurrency = onSaveCurrency,
                    onDeleteCurrency = onDeleteCurrency,
                    onAddCategory = onAddCategory,
                    onRenameCategory = onRenameCategory,
                    onDeleteCategory = onDeleteCategory,
                    onDismiss = onDismiss,
                    onConfirm = onConfirm,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TemplateListPane(
    templates: List<TransactionTemplateEntity>,
    currencyMap: Map<String, CurrencyEntity>,
    onAddTemplate: () -> Unit,
    onEditTemplate: (TransactionTemplateEntity) -> Unit,
    onDeleteTemplate: (TransactionTemplateEntity) -> Unit,
    onQuickRecord: (TransactionTemplateEntity) -> Unit,
    onPrefill: (TransactionTemplateEntity) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "常用开销模板",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            FilledTonalButton(
                onClick = onAddTemplate,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text("+ 新增模板", fontSize = 13.sp)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (templates.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "还没有常用模板\n点击右上角「+ 新增模板」添加每日通勤等高频条目",
                    color = Color.Gray,
                    fontSize = 13.sp
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                items(templates, key = { it.id }) { tpl ->
                    val sign = if (tpl.type == TransactionType.EXPENSE) "-" else "+"
                    val amountColor = if (tpl.type == TransactionType.EXPENSE) {
                        Color(0xFFD32F2F)
                    } else {
                        Color(0xFF2E7D32)
                    }
                    val symbol = DefaultLedgerSeed.symbolFor(tpl.currency, currencyMap)

                    Card(
                        onClick = { onPrefill(tpl) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tpl.name,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 15.sp
                                    )
                                    val sub = buildString {
                                        append(if (tpl.type == TransactionType.EXPENSE) "支出" else "收入")
                                        append(" · ")
                                        append(tpl.category)
                                        if (tpl.note.isNotBlank()) {
                                            append(" · ")
                                            append(tpl.note)
                                        }
                                    }
                                    Text(text = sub, fontSize = 12.sp, color = Color.Gray)
                                }
                                Text(
                                    text = "$sign${formatMoney(tpl.amountInCents, symbol)}",
                                    color = amountColor,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(
                                        onClick = { onEditTemplate(tpl) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text("编辑", fontSize = 12.sp)
                                    }
                                    TextButton(
                                        onClick = { onDeleteTemplate(tpl) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text("删除", fontSize = 12.sp, color = Color(0xFFD32F2F))
                                    }
                                }
                                Button(
                                    onClick = { onQuickRecord(tpl) },
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                ) {
                                    Text("一键记账", fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TemplateEditorDialog(
    initial: TransactionTemplateEntity?,
    currencies: List<CurrencyEntity>,
    categories: List<CategoryEntity>,
    onSaveCurrency: suspend (CurrencyEntity) -> String?,
    onDeleteCurrency: suspend (CurrencyEntity) -> String?,
    onAddCategory: suspend (TransactionType, String) -> String?,
    onRenameCategory: suspend (CategoryEntity, String) -> String?,
    onDeleteCategory: suspend (CategoryEntity) -> String?,
    onDismiss: () -> Unit,
    onConfirm: (TransactionTemplateEntity) -> Unit
) {
    val isEditing = initial != null
    val defaultCurrency = CurrencySelectorLogic.topCurrencies(currencies, topCount = 3)
        .firstOrNull()?.code ?: BASE_CURRENCY_CODE

    var nameText by remember { mutableStateOf(initial?.name ?: "") }
    var selectedType by remember { mutableStateOf(initial?.type ?: TransactionType.EXPENSE) }
    var selectedCurrency by remember { mutableStateOf(initial?.currency ?: defaultCurrency) }

    val availableCategories = remember(categories, selectedType) {
        categories.filter { it.type == selectedType }
    }
    var selectedCategory by remember {
        mutableStateOf(
            initial?.category
                ?: availableCategories.firstOrNull()?.name
                ?: DefaultLedgerSeed.expenseCategories.first()
        )
    }

    LaunchedEffect(selectedType, availableCategories) {
        if (availableCategories.isNotEmpty() && availableCategories.none { it.name == selectedCategory }) {
            selectedCategory = availableCategories.first().name
        }
    }

    var amountText by remember {
        mutableStateOf(
            if (initial != null) {
                String.format(Locale.US, "%.2f", initial.amountInCents / 100.0)
            } else {
                ""
            }
        )
    }
    var noteText by remember { mutableStateOf(initial?.note ?: "") }

    val parsedAmount = amountText.toDoubleOrNull()
    val canSave = nameText.trim().isNotEmpty() &&
            parsedAmount != null &&
            parsedAmount > 0.0 &&
            selectedCategory.isNotBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isEditing) "编辑模板" else "新增常用模板") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = nameText,
                    onValueChange = { nameText = it },
                    label = { Text("模板名称（如 每日通勤）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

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

                CurrencySelectorSection(
                    currencies = currencies,
                    selectedCode = selectedCurrency,
                    onSelectCode = { selectedCurrency = it },
                    onSaveCurrency = onSaveCurrency,
                    onDeleteCurrency = onDeleteCurrency
                )

                OutlinedTextField(
                    value = amountText,
                    onValueChange = { input ->
                        if (input.isEmpty() || input.matches(Regex("^\\d*\\.?\\d{0,2}$"))) {
                            amountText = input
                        }
                    },
                    label = { Text("默认金额 ($selectedCurrency)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                CategorySelectorSection(
                    type = selectedType,
                    categories = categories,
                    selectedCategory = selectedCategory,
                    onSelectCategory = { selectedCategory = it },
                    onAddCategory = onAddCategory,
                    onRenameCategory = onRenameCategory,
                    onDeleteCategory = onDeleteCategory
                )

                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text("默认备注（可选）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val value = amountText.toDoubleOrNull() ?: return@Button
                    onConfirm(
                        TransactionTemplateEntity(
                            id = initial?.id ?: 0L,
                            name = nameText.trim(),
                            type = selectedType,
                            amountInCents = (value * 100.0).roundToLong(),
                            currency = selectedCurrency,
                            category = selectedCategory,
                            note = noteText.trim(),
                            sortOrder = initial?.sortOrder ?: 0
                        )
                    )
                },
                enabled = canSave
            ) {
                Text(if (isEditing) "更新模板" else "保存模板")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TransactionFormBody(
    initialTransaction: Transaction?,
    prefillTemplate: TransactionTemplateEntity?,
    prefillVersion: Int,
    currencies: List<CurrencyEntity>,
    currencyMap: Map<String, CurrencyEntity>,
    categories: List<CategoryEntity>,
    latestRates: Map<String, Double>,
    onSaveCurrency: suspend (CurrencyEntity) -> String?,
    onDeleteCurrency: suspend (CurrencyEntity) -> String?,
    onAddCategory: suspend (TransactionType, String) -> String?,
    onRenameCategory: suspend (CategoryEntity, String) -> String?,
    onDeleteCategory: suspend (CategoryEntity) -> String?,
    onDismiss: () -> Unit,
    onConfirm: (Transaction) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val isEditing = initialTransaction != null

    val defaultCurrency = remember(currencies) {
        CurrencySelectorLogic.topCurrencies(currencies, topCount = 3)
            .firstOrNull()?.code ?: BASE_CURRENCY_CODE
    }

    var selectedType by remember {
        mutableStateOf(initialTransaction?.type ?: TransactionType.EXPENSE)
    }
    var selectedCurrency by remember {
        mutableStateOf(initialTransaction?.currency ?: defaultCurrency)
    }

    val typedCategories = remember(categories, selectedType) {
        categories.filter { it.type == selectedType }
    }
    var selectedCategory by remember {
        mutableStateOf(
            initialTransaction?.category
                ?: typedCategories.firstOrNull()?.name
                ?: DefaultLedgerSeed.expenseCategories.first()
        )
    }

    LaunchedEffect(selectedType, typedCategories) {
        if (typedCategories.isNotEmpty() && typedCategories.none { it.name == selectedCategory }) {
            selectedCategory = typedCategories.first().name
        }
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
        ?: currencyMap[selectedCurrency]?.defaultRateToBase
        ?: 1.0

    var rateText by remember { mutableStateOf(formatRate(initialRate)) }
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

    // 从模板页带入数据时回填表单字段
    LaunchedEffect(prefillVersion) {
        if (prefillVersion > 0 && prefillTemplate != null) {
            selectedType = prefillTemplate.type
            selectedCurrency = prefillTemplate.currency
            selectedCategory = prefillTemplate.category
            amountText = String.format(Locale.US, "%.2f", prefillTemplate.amountInCents / 100.0)
            noteText = TemplateTransactionBuilder.resolveNote(prefillTemplate)
            val rate = if (prefillTemplate.currency == BASE_CURRENCY_CODE) {
                1.0
            } else {
                latestRates[prefillTemplate.currency]
                    ?: currencyMap[prefillTemplate.currency]?.defaultRateToBase
                    ?: 1.0
            }
            rateText = formatRate(rate)
        }
    }

    suspend fun fetchOnlineRate(currencyCode: String, timestamp: Long, autoAdjustStatus: Boolean) {
        if (currencyCode == BASE_CURRENCY_CODE) {
            rateText = "1.0000"
            rateStatus = RateStatus.LOCKED
            rateHint = "基准币种"
            return
        }
        val future = isFutureDate(timestamp)
        if (autoAdjustStatus) {
            rateStatus = if (future) RateStatus.ESTIMATED else RateStatus.LOCKED
        }
        if (!ExchangeRateService.isSupportedOnline(currencyCode)) {
            val fallback = latestRates[currencyCode]
                ?: currencyMap[currencyCode]?.defaultRateToBase
                ?: 1.0
            rateText = formatRate(fallback)
            rateHint = "该币种暂不支持在线汇率，已使用默认汇率，也可手动填写"
            return
        }

        isFetchingRate = true
        rateHint = if (future) "正在获取最新预估汇率..." else "正在查询 $selectedDateKey 汇率..."

        val result = ExchangeRateService.fetchRateToCnyForDate(currencyCode, timestamp)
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
            val fallback = latestRates[currencyCode]
                ?: currencyMap[currencyCode]?.defaultRateToBase
                ?: 1.0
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
    val parsedRate = if (selectedCurrency == BASE_CURRENCY_CODE) 1.0 else rateText.toDoubleOrNull()
    val previewBaseCents = if (parsedAmount != null && parsedAmount > 0 && parsedRate != null && parsedRate > 0) {
        (parsedAmount * 100 * parsedRate).roundToLong()
    } else null

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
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

            CurrencySelectorSection(
                currencies = currencies,
                selectedCode = selectedCurrency,
                onSelectCode = { selectedCurrency = it },
                onSaveCurrency = onSaveCurrency,
                onDeleteCurrency = onDeleteCurrency
            )

            OutlinedTextField(
                value = amountText,
                onValueChange = { input ->
                    if (input.isEmpty() || input.matches(Regex("^\\d*\\.?\\d{0,2}$"))) {
                        amountText = input
                    }
                },
                label = { Text("金额 ($selectedCurrency)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (selectedCurrency != BASE_CURRENCY_CODE) {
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
                        label = { Text("汇率 (1 $selectedCurrency = ? CNY)") },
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

            CategorySelectorSection(
                type = selectedType,
                categories = categories,
                selectedCategory = selectedCategory,
                onSelectCategory = { selectedCategory = it },
                onAddCategory = onAddCategory,
                onRenameCategory = onRenameCategory,
                onDeleteCategory = onDeleteCategory
            )

            OutlinedTextField(
                value = noteText,
                onValueChange = { noteText = it },
                label = { Text("备注（可选）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = {
                    val value = amountText.toDoubleOrNull()
                    val finalRate = if (selectedCurrency == BASE_CURRENCY_CODE) 1.0 else rateText.toDoubleOrNull()
                    if (value != null && value > 0 && finalRate != null && finalRate > 0) {
                        onConfirm(
                            Transaction(
                                id = initialTransaction?.id ?: 0L,
                                type = selectedType,
                                amountInCents = (value * 100).roundToLong(),
                                currency = selectedCurrency,
                                exchangeRateToBase = finalRate,
                                rateStatus = if (selectedCurrency == BASE_CURRENCY_CODE) RateStatus.LOCKED else rateStatus,
                                category = selectedCategory,
                                note = noteText.trim(),
                                timestamp = selectedTimestamp
                            )
                        )
                    }
                },
                enabled = parsedAmount != null && parsedAmount > 0 &&
                        parsedRate != null && parsedRate > 0 &&
                        selectedCategory.isNotBlank() && !isFetchingRate
            ) {
                Text(if (isEditing) "更新" else "保存")
            }
        }
    }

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
