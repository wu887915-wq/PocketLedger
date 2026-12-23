package com.example.pocketledger

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.pocketledger.ui.components.CategoryAvatar
import com.example.pocketledger.ui.components.CurrencyBadge
import com.example.pocketledger.ui.components.LedgerCard
import com.example.pocketledger.ui.components.RateStatusBadge
import com.example.pocketledger.ui.components.categoryAccentColor
import com.example.pocketledger.ui.theme.LedgerMoneyStyles
import com.example.pocketledger.ui.theme.LedgerTheme
import com.example.pocketledger.ui.theme.tabularNumbers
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
    initialPrefillTemplate: TransactionTemplateEntity? = null,
    onDismiss: () -> Unit,
    onSaveTransaction: (Transaction) -> Unit,
    onQuickRecordTemplate: (TransactionTemplateEntity) -> Unit,
    onSaveTemplate: suspend (TransactionTemplateEntity) -> Unit,
    onDeleteTemplate: suspend (TransactionTemplateEntity) -> Unit,
    onSaveCurrency: suspend (CurrencyEntity) -> String?,
    onDeleteCurrency: suspend (CurrencyEntity) -> String?,
    onAddCategory: suspend (TransactionType, String, String) -> String?,
    onUpdateCategory: suspend (CategoryEntity, String, String) -> String?,
    onDeleteCategory: suspend (CategoryEntity) -> String?
) {
    val scope = rememberCoroutineScope()
    // 第 0 页为左侧「模板」，第 1 页为默认打开的「记一笔」表单
    val pagerState = rememberPagerState(initialPage = 1, pageCount = { 2 })

    var prefillTemplate by remember(initialPrefillTemplate) {
        mutableStateOf(initialPrefillTemplate)
    }
    var prefillVersion by remember(initialPrefillTemplate) {
        mutableIntStateOf(if (initialPrefillTemplate != null) 1 else 0)
    }
    var showTemplateEditor by remember { mutableStateOf(false) }
    var editingTemplate by remember { mutableStateOf<TransactionTemplateEntity?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.86f)
                .imePadding()
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 18.dp)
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
                            label = {
                                Text(
                                    text = "← 模板 (${templates.size})",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        )
                        FilterChip(
                            selected = pagerState.currentPage == 1,
                            onClick = { scope.launch { pagerState.animateScrollToPage(1) } },
                            label = {
                                Text(
                                    text = "记一笔",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        )
                    }
                    TextButton(
                        onClick = onDismiss,
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Text(
                            text = "关闭",
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(modifier = Modifier.height(14.dp))

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) { page ->
                    if (page == 0) {
                        TemplateListPane(
                            templates = templates,
                            categories = categories,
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
                            onUpdateCategory = onUpdateCategory,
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
            onUpdateCategory = onUpdateCategory,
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
    onAddCategory: suspend (TransactionType, String, String) -> String?,
    onUpdateCategory: suspend (CategoryEntity, String, String) -> String?,
    onDeleteCategory: suspend (CategoryEntity) -> String?
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.84f)
                .imePadding()
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "编辑账单",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    TextButton(onClick = onDismiss) {
                        Text(
                            text = "关闭",
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(modifier = Modifier.height(14.dp))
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
                    onUpdateCategory = onUpdateCategory,
                    onDeleteCategory = onDeleteCategory,
                    onDismiss = onDismiss,
                    onConfirm = onConfirm,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun TemplateListPane(
    templates: List<TransactionTemplateEntity>,
    categories: List<CategoryEntity>,
    currencyMap: Map<String, CurrencyEntity>,
    onAddTemplate: () -> Unit,
    onEditTemplate: (TransactionTemplateEntity) -> Unit,
    onDeleteTemplate: (TransactionTemplateEntity) -> Unit,
    onQuickRecord: (TransactionTemplateEntity) -> Unit,
    onPrefill: (TransactionTemplateEntity) -> Unit
) {
    val ledgerColors = LedgerTheme.colors

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "常用开销模板",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold
            )
            OutlinedButton(
                onClick = onAddTemplate,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text("+ 新增模板", fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (templates.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "还没有常用模板\n点击右上角「+ 新增模板」添加每日通勤等高频条目",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                items(templates, key = { it.id }) { tpl ->
                    val sign = if (tpl.type == TransactionType.EXPENSE) "-" else "+"
                    val amountColor = if (tpl.type == TransactionType.EXPENSE) {
                        ledgerColors.expense
                    } else {
                        ledgerColors.income
                    }
                    val symbol = DefaultLedgerSeed.symbolFor(tpl.currency, currencyMap)
                    val avatarColor = categoryAccentColor(tpl.category, ledgerColors.chartPalette)
                    val emoji = DefaultLedgerSeed.emojiFor(tpl.type, tpl.category, categories)

                    LedgerCard(
                        onClick = { onPrefill(tpl) },
                        containerColor = MaterialTheme.colorScheme.background
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CategoryAvatar(
                                    category = tpl.category,
                                    color = avatarColor,
                                    emoji = emoji,
                                    size = 42.dp
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tpl.name,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.SemiBold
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
                                    Text(
                                        text = sub,
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (tpl.currency != BASE_CURRENCY_CODE) {
                                        CurrencyBadge(code = tpl.currency)
                                    }
                                    Text(
                                        text = "$sign${formatMoney(tpl.amountInCents, symbol)}",
                                        color = amountColor,
                                        style = LedgerMoneyStyles.rowPrimary.copy(fontSize = 17.sp)
                                    )
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    TextButton(
                                        onClick = { onEditTemplate(tpl) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = "编辑",
                                            fontSize = 14.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    TextButton(
                                        onClick = { onDeleteTemplate(tpl) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = "删除",
                                            fontSize = 14.sp,
                                            color = ledgerColors.expense
                                        )
                                    }
                                }
                                Button(
                                    onClick = { onQuickRecord(tpl) },
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                                ) {
                                    Text("一键记账", fontSize = 15.sp, fontWeight = FontWeight.Medium)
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
    onAddCategory: suspend (TransactionType, String, String) -> String?,
    onUpdateCategory: suspend (CategoryEntity, String, String) -> String?,
    onDeleteCategory: suspend (CategoryEntity) -> String?,
    onDismiss: () -> Unit,
    onConfirm: (TransactionTemplateEntity) -> Unit
) {
    val isEditing = initial != null

    var nameText by remember { mutableStateOf(initial?.name ?: "") }
    var selectedType by remember { mutableStateOf(initial?.type ?: TransactionType.EXPENSE) }
    var selectedCurrency by remember { mutableStateOf(initial?.currency ?: BASE_CURRENCY_CODE) }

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
    var showCategoryPicker by remember { mutableStateOf(false) }

    val currentEmoji = DefaultLedgerSeed.emojiFor(selectedType, selectedCategory, categories)
    val parsedAmount = amountText.toDoubleOrNull()
    val canSave = nameText.trim().isNotEmpty() &&
            parsedAmount != null &&
            parsedAmount > 0.0 &&
            selectedCategory.isNotBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = if (isEditing) "编辑模板" else "新增常用模板",
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = nameText,
                    onValueChange = { nameText = it },
                    label = { Text("模板名称（如 每日通勤）") },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                TypeSegmentedSelector(
                    selectedType = selectedType,
                    onSelectType = { selectedType = it }
                )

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
                    textStyle = LedgerMoneyStyles.metric.copy(fontSize = 20.sp),
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                FormRowTile(
                    title = "分类",
                    primaryValue = "$currentEmoji  $selectedCategory",
                    secondaryValue = "点击选择或自定义分类",
                    onClick = { showCategoryPicker = true }
                )

                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text("默认备注（可选）") },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
                    shape = RoundedCornerShape(12.dp),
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
                Text(if (isEditing) "更新模板" else "保存模板", fontSize = 15.sp)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", fontSize = 15.sp)
            }
        }
    )

    if (showCategoryPicker) {
        CategoryPickerDialog(
            type = selectedType,
            categories = categories,
            selectedCategory = selectedCategory,
            onSelectCategory = { selectedCategory = it },
            onAddCategory = onAddCategory,
            onUpdateCategory = onUpdateCategory,
            onDeleteCategory = onDeleteCategory,
            onDismiss = { showCategoryPicker = false }
        )
    }
}

@Composable
private fun TypeSegmentedSelector(
    selectedType: TransactionType,
    onSelectType: (TransactionType) -> Unit
) {
    val ledgerColors = LedgerTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val isExpense = selectedType == TransactionType.EXPENSE
        Surface(
            onClick = { onSelectType(TransactionType.EXPENSE) },
            modifier = Modifier
                .weight(1f)
                .height(50.dp),
            shape = RoundedCornerShape(14.dp),
            color = if (isExpense) ledgerColors.expenseContainer else MaterialTheme.colorScheme.background,
            border = BorderStroke(
                width = if (isExpense) 1.5.dp else 1.dp,
                color = if (isExpense) ledgerColors.expense else MaterialTheme.colorScheme.outlineVariant
            )
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = "支出",
                    fontSize = 18.sp,
                    fontWeight = if (isExpense) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isExpense) ledgerColors.expense else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        val isIncome = selectedType == TransactionType.INCOME
        Surface(
            onClick = { onSelectType(TransactionType.INCOME) },
            modifier = Modifier
                .weight(1f)
                .height(50.dp),
            shape = RoundedCornerShape(14.dp),
            color = if (isIncome) ledgerColors.incomeContainer else MaterialTheme.colorScheme.background,
            border = BorderStroke(
                width = if (isIncome) 1.5.dp else 1.dp,
                color = if (isIncome) ledgerColors.income else MaterialTheme.colorScheme.outlineVariant
            )
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = "收入",
                    fontSize = 18.sp,
                    fontWeight = if (isIncome) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isIncome) ledgerColors.income else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun FormRowTile(
    title: String,
    primaryValue: String,
    secondaryValue: String? = null,
    badge: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.background,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.End
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (badge != null) badge()
                    Text(
                        text = primaryValue,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.titleMedium.tabularNumbers(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!secondaryValue.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = secondaryValue,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall.tabularNumbers(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "›",
                fontSize = 20.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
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
    onAddCategory: suspend (TransactionType, String, String) -> String?,
    onUpdateCategory: suspend (CategoryEntity, String, String) -> String?,
    onDeleteCategory: suspend (CategoryEntity) -> String?,
    onDismiss: () -> Unit,
    onConfirm: (Transaction) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val isEditing = initialTransaction != null

    var selectedType by remember {
        mutableStateOf(
            initialTransaction?.type ?: prefillTemplate?.type ?: TransactionType.EXPENSE
        )
    }
    var selectedCurrency by remember {
        mutableStateOf(
            initialTransaction?.currency ?: prefillTemplate?.currency ?: BASE_CURRENCY_CODE
        )
    }

    val typedCategories = remember(categories, selectedType) {
        categories.filter { it.type == selectedType }
    }
    var selectedCategory by remember {
        mutableStateOf(
            initialTransaction?.category
                ?: prefillTemplate?.category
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
            when {
                initialTransaction != null -> String.format(Locale.US, "%.2f", initialTransaction.amountInCents / 100.0)
                prefillTemplate != null -> String.format(Locale.US, "%.2f", prefillTemplate.amountInCents / 100.0)
                else -> ""
            }
        )
    }
    var noteText by remember {
        mutableStateOf(
            when {
                initialTransaction != null -> initialTransaction.note
                prefillTemplate != null -> TemplateTransactionBuilder.resolveNote(prefillTemplate)
                else -> ""
            }
        )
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

    var showCurrencyRateDialog by remember { mutableStateOf(false) }
    var showDateTimeDialog by remember { mutableStateOf(false) }
    var showCategoryNoteDialog by remember { mutableStateOf(false) }
    var showCategoryPickerDialog by remember { mutableStateOf(false) }

    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    val selectedDateKey = remember(selectedTimestamp) { formatDateKey(selectedTimestamp) }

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
    val currencySymbol = DefaultLedgerSeed.symbolFor(selectedCurrency, currencyMap)
    val currencyName = currencyMap[selectedCurrency]?.name ?: selectedCurrency
    val currentCategoryEmoji = DefaultLedgerSeed.emojiFor(selectedType, selectedCategory, categories)

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. 支出 / 收入选择
            TypeSegmentedSelector(
                selectedType = selectedType,
                onSelectType = { selectedType = it }
            )

            // 2. 金额输入
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.background,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "金额 ($selectedCurrency)",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { input ->
                            if (input.isEmpty() || input.matches(Regex("^\\d*\\.?\\d{0,2}$"))) {
                                amountText = input
                            }
                        },
                        placeholder = {
                            Text(
                                text = "0.00",
                                style = LedgerMoneyStyles.hero.copy(fontSize = 30.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                            )
                        },
                        prefix = {
                            Text(
                                text = "$currencySymbol ",
                                style = LedgerMoneyStyles.hero.copy(fontSize = 26.sp),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        },
                        textStyle = LedgerMoneyStyles.hero.copy(
                            fontSize = 30.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        shape = RoundedCornerShape(12.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (selectedCurrency != BASE_CURRENCY_CODE && previewBaseCents != null) {
                        Text(
                            text = "折合 ≈ ${formatMoney(previewBaseCents, "¥")}",
                            style = LedgerMoneyStyles.metric.copy(fontSize = 15.sp),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // 3. 币种（默认人民币，点进修改币种与汇率）
            FormRowTile(
                title = "币种",
                primaryValue = if (selectedCurrency == BASE_CURRENCY_CODE) {
                    "$selectedCurrency · $currencyName"
                } else {
                    "$selectedCurrency · ${if (isFetchingRate) "获取中..." else rateText}"
                },
                secondaryValue = if (selectedCurrency == BASE_CURRENCY_CODE) {
                    "默认基准币种，点击可切换外币与汇率"
                } else {
                    if (rateStatus == RateStatus.ESTIMATED) "浮动预估 · 点此修改汇率或锁定"
                    else "已锁定汇率 · 点此查看或修改"
                },
                badge = if (selectedCurrency != BASE_CURRENCY_CODE) {
                    {
                        RateStatusBadge(
                            label = if (rateStatus == RateStatus.ESTIMATED) "预估" else "已锁",
                            isEstimated = rateStatus == RateStatus.ESTIMATED
                        )
                    }
                } else null,
                onClick = { showCurrencyRateDialog = true }
            )

            // 4. 时间（点进调整日期与时间）
            FormRowTile(
                title = "时间",
                primaryValue = "${formatDateOnly(selectedTimestamp)}  ${formatHourMinuteOnly(selectedTimestamp)}",
                secondaryValue = if (isFutureDate(selectedTimestamp)) "未来日期 · 点此调整日期与时间" else "点击调整日期与时间",
                onClick = { showDateTimeDialog = true }
            )

            // 5. 分类与备注（点进二级菜单选分类 + 写备注）
            FormRowTile(
                title = "分类",
                primaryValue = if (selectedCategory.isNotBlank()) {
                    "$currentCategoryEmoji  $selectedCategory"
                } else {
                    "请选择分类"
                },
                secondaryValue = if (noteText.isNotBlank()) "备注：${noteText.trim()}" else "点击选择分类或填写备注",
                onClick = { showCategoryNoteDialog = true }
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = onDismiss,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Text("取消", fontSize = 16.sp)
            }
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
                        selectedCategory.isNotBlank() && !isFetchingRate,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1.4f)
                    .height(48.dp)
            ) {
                Text(
                    text = if (isEditing) "更新账单" else "保存账单",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }

    // 子弹窗 1：币种、汇率与锁定设置
    if (showCurrencyRateDialog) {
        AlertDialog(
            onDismissRequest = { showCurrencyRateDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("币种与汇率设置", fontSize = 20.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "选择币种（快捷栏保留最常用 3 种）",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    CurrencySelectorSection(
                        currencies = currencies,
                        selectedCode = selectedCurrency,
                        onSelectCode = { selectedCurrency = it },
                        onSaveCurrency = onSaveCurrency,
                        onDeleteCurrency = onDeleteCurrency
                    )

                    if (selectedCurrency == BASE_CURRENCY_CODE) {
                        Text(
                            text = "当前为基准币种人民币 (CNY)，无需折算汇率。",
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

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
                                textStyle = LedgerMoneyStyles.metric.copy(fontSize = 18.sp),
                                shape = RoundedCornerShape(12.dp),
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
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 16.dp)
                            ) {
                                Text(if (isFetchingRate) "..." else "查当日", fontSize = 14.sp)
                            }
                        }

                        if (rateHint.isNotBlank()) {
                            Text(
                                text = rateHint,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FilterChip(
                                selected = rateStatus == RateStatus.LOCKED,
                                onClick = { rateStatus = RateStatus.LOCKED },
                                label = { Text("锁定汇率", fontSize = 15.sp) },
                                modifier = Modifier.weight(1f)
                            )
                            FilterChip(
                                selected = rateStatus == RateStatus.ESTIMATED,
                                onClick = { rateStatus = RateStatus.ESTIMATED },
                                label = { Text("浮动预估", fontSize = 15.sp) },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Text(
                            text = if (rateStatus == RateStatus.LOCKED) {
                                "已锁定：固定按当前汇率折算，之后不再随市场变动。"
                            } else {
                                "浮动预估：到期前按实时汇率动态折算，到期后自动结算锁定。"
                            },
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (previewBaseCents != null) {
                            Text(
                                text = "预计折合 ≈ ${formatMoney(previewBaseCents, "¥")}",
                                style = LedgerMoneyStyles.metric.copy(fontSize = 16.sp),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showCurrencyRateDialog = false }) {
                    Text("完成", fontSize = 15.sp)
                }
            }
        )
    }

    // 子弹窗 2：调整具体日期与时间
    if (showDateTimeDialog) {
        AlertDialog(
            onDismissRequest = { showDateTimeDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("选择日期与时间", fontSize = 20.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    FormRowTile(
                        title = "日期",
                        primaryValue = formatDateOnly(selectedTimestamp),
                        onClick = { showDatePicker = true }
                    )
                    FormRowTile(
                        title = "时间",
                        primaryValue = formatHourMinuteOnly(selectedTimestamp),
                        onClick = { showTimePicker = true }
                    )
                }
            },
            confirmButton = {
                Button(onClick = { showDateTimeDialog = false }) {
                    Text("完成", fontSize = 15.sp)
                }
            }
        )
    }

    // 子弹窗 3：分类与备注（分类为二级菜单入口）
    if (showCategoryNoteDialog) {
        AlertDialog(
            onDismissRequest = { showCategoryNoteDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("分类与备注", fontSize = 20.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    FormRowTile(
                        title = "分类",
                        primaryValue = "$currentCategoryEmoji  $selectedCategory",
                        secondaryValue = "点击进入分类菜单选择或管理",
                        onClick = { showCategoryPickerDialog = true }
                    )
                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it },
                        label = { Text("备注（可选）") },
                        placeholder = { Text("例如：午饭、地铁通勤") },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = { showCategoryNoteDialog = false }) {
                    Text("完成", fontSize = 15.sp)
                }
            }
        )
    }

    // 二级菜单弹窗：分类选择与自定义管理
    if (showCategoryPickerDialog) {
        CategoryPickerDialog(
            type = selectedType,
            categories = categories,
            selectedCategory = selectedCategory,
            onSelectCategory = { selectedCategory = it },
            onAddCategory = onAddCategory,
            onUpdateCategory = onUpdateCategory,
            onDeleteCategory = onDeleteCategory,
            onDismiss = { showCategoryPickerDialog = false }
        )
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
                    Text("确定", fontSize = 15.sp)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("取消", fontSize = 15.sp)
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
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("选择时间", fontSize = 20.sp, fontWeight = FontWeight.SemiBold) },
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
                    Text("确定", fontSize = 15.sp)
                }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) {
                    Text("取消", fontSize = 15.sp)
                }
            }
        )
    }
}
