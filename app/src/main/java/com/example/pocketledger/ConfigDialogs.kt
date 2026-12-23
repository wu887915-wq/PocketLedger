package com.example.pocketledger

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pocketledger.ui.components.CategoryAvatar
import com.example.pocketledger.ui.components.CurrencyBadge
import com.example.pocketledger.ui.components.categoryAccentColor
import com.example.pocketledger.ui.theme.LedgerMoneyStyles
import com.example.pocketledger.ui.theme.LedgerTheme
import kotlinx.coroutines.launch

@Composable
fun CurrencySelectorSection(
    currencies: List<CurrencyEntity>,
    selectedCode: String,
    onSelectCode: (String) -> Unit,
    onSaveCurrency: suspend (CurrencyEntity) -> String?,
    onDeleteCurrency: suspend (CurrencyEntity) -> String?
) {
    var showPicker by remember { mutableStateOf(false) }

    val quickCurrencies = remember(currencies, selectedCode) {
        CurrencySelectorLogic.topCurrencies(
            allCurrencies = currencies,
            selectedCode = selectedCode,
            topCount = 3
        )
    }

    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items(quickCurrencies, key = { it.code }) { currency ->
            FilterChip(
                selected = selectedCode == currency.code,
                onClick = { onSelectCode(currency.code) },
                label = { Text(currency.code, fontSize = 15.sp, fontWeight = FontWeight.Medium) }
            )
        }
        item(key = "more_currencies") {
            AssistChip(
                onClick = { showPicker = true },
                label = { Text("更多 / 管理", fontSize = 14.sp) }
            )
        }
    }

    if (showPicker) {
        CurrencyPickerDialog(
            currencies = currencies,
            selectedCode = selectedCode,
            onSelect = { code ->
                onSelectCode(code)
                showPicker = false
            },
            onSaveCurrency = onSaveCurrency,
            onDeleteCurrency = onDeleteCurrency,
            onDismiss = { showPicker = false }
        )
    }
}

@Composable
private fun CurrencyPickerDialog(
    currencies: List<CurrencyEntity>,
    selectedCode: String,
    onSelect: (String) -> Unit,
    onSaveCurrency: suspend (CurrencyEntity) -> String?,
    onDeleteCurrency: suspend (CurrencyEntity) -> String?,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var showFormDialog by remember { mutableStateOf(false) }
    var editingCurrency by remember { mutableStateOf<CurrencyEntity?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("选择 / 管理币种", style = MaterialTheme.typography.titleLarge)
                TextButton(
                    onClick = {
                        editingCurrency = null
                        showFormDialog = true
                    }
                ) {
                    Text("+ 自定义", fontSize = 15.sp)
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "快捷栏自动保留最常用的 3 种币种",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (errorMsg != null) {
                    Text(
                        text = errorMsg ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(currencies, key = { it.code }) { currency ->
                        val isSelected = currency.code == selectedCode
                        Surface(
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                }
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(currency.code) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CurrencyBadge(code = currency.code)
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${currency.name} (${currency.symbol})",
                                        fontSize = 15.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                    val meta = buildString {
                                        if (currency.code == BASE_CURRENCY_CODE) {
                                            append("基准币种")
                                        } else {
                                            append("默认汇率 ${formatRate(currency.defaultRateToBase)}")
                                            if (currency.isCustom) append(" · 自定义")
                                        }
                                    }
                                    Text(
                                        text = meta,
                                        style = LedgerMoneyStyles.rowSecondary,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (currency.isCustom && currency.code != BASE_CURRENCY_CODE) {
                                    TextButton(
                                        onClick = {
                                            editingCurrency = currency
                                            showFormDialog = true
                                        },
                                        contentPadding = PaddingValues(horizontal = 6.dp)
                                    ) {
                                        Text("改", style = MaterialTheme.typography.labelMedium)
                                    }
                                    TextButton(
                                        onClick = {
                                            scope.launch {
                                                errorMsg = onDeleteCurrency(currency)
                                                if (errorMsg == null && selectedCode == currency.code) {
                                                    onSelect(BASE_CURRENCY_CODE)
                                                }
                                            }
                                        },
                                        contentPadding = PaddingValues(horizontal = 6.dp)
                                    ) {
                                        Text(
                                            text = "删",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = LedgerTheme.colors.expense
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭", fontSize = 15.sp)
            }
        }
    )

    if (showFormDialog) {
        CustomCurrencyFormDialog(
            initial = editingCurrency,
            existingCodes = currencies.map { it.code }.toSet(),
            onDismiss = { showFormDialog = false },
            onSave = { entity ->
                scope.launch {
                    val err = onSaveCurrency(entity)
                    if (err == null) {
                        showFormDialog = false
                        onSelect(entity.code)
                    } else {
                        errorMsg = err
                    }
                }
            }
        )
    }
}

@Composable
private fun CustomCurrencyFormDialog(
    initial: CurrencyEntity?,
    existingCodes: Set<String>,
    onDismiss: () -> Unit,
    onSave: (CurrencyEntity) -> Unit
) {
    val isEditing = initial != null
    var codeText by remember { mutableStateOf(initial?.code ?: "") }
    var nameText by remember { mutableStateOf(initial?.name ?: "") }
    var symbolText by remember { mutableStateOf(initial?.symbol ?: "") }
    var rateText by remember {
        mutableStateOf(if (initial != null) formatRate(initial.defaultRateToBase) else "1.0000")
    }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(if (isEditing) "编辑自定义币种" else "新增自定义币种") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = codeText,
                    onValueChange = { input ->
                        if (!isEditing) {
                            codeText = input.uppercase().filter { it.isLetter() }.take(6)
                            validationError = null
                        }
                    },
                    enabled = !isEditing,
                    label = { Text("币种代码（如 MOP / TWD）") },
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = nameText,
                    onValueChange = {
                        nameText = it
                        validationError = null
                    },
                    label = { Text("币种名称（如 澳门元）") },
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = symbolText,
                    onValueChange = {
                        symbolText = it
                        validationError = null
                    },
                    label = { Text("货币符号（如 MOP$）") },
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = rateText,
                    onValueChange = { input ->
                        if (input.isEmpty() || input.matches(Regex("^\\d*\\.?\\d{0,6}$"))) {
                            rateText = input
                            validationError = null
                        }
                    },
                    label = { Text("默认汇率（1 单位 = ? CNY）") },
                    textStyle = LedgerMoneyStyles.rowPrimary,
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (validationError != null) {
                    Text(
                        text = validationError ?: "",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val normalizedCode = CurrencySelectorLogic.normalizeCurrencyCode(codeText)
                    val trimmedName = nameText.trim()
                    val trimmedSymbol = symbolText.trim()
                    val parsedRate = rateText.toDoubleOrNull()

                    validationError = when {
                        !CurrencySelectorLogic.isValidCurrencyCode(normalizedCode) ->
                            "币种代码需为 2~6 位英文字母"
                        !isEditing && normalizedCode in existingCodes ->
                            "币种 $normalizedCode 已存在"
                        trimmedName.isEmpty() ->
                            "请输入币种名称"
                        trimmedSymbol.isEmpty() ->
                            "请输入货币符号"
                        parsedRate == null || parsedRate <= 0.0 ->
                            "请输入大于 0 的默认汇率"
                        else -> null
                    }

                    if (validationError == null && parsedRate != null) {
                        onSave(
                            CurrencyEntity(
                                code = normalizedCode,
                                name = trimmedName,
                                symbol = trimmedSymbol,
                                defaultRateToBase = parsedRate,
                                isCustom = true,
                                usageCount = initial?.usageCount ?: 0,
                                lastUsedAt = initial?.lastUsedAt ?: System.currentTimeMillis()
                            )
                        )
                    }
                }
            ) {
                Text("保存", fontSize = 15.sp)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", fontSize = 15.sp)
            }
        }
    )
}

/**
 * 二级分类选择菜单弹窗：大字号 Emoji + 分类名，便于清晰阅读选择，内置「+ 管理」自定义入口
 */
@Composable
fun CategoryPickerDialog(
    type: TransactionType,
    categories: List<CategoryEntity>,
    selectedCategory: String,
    onSelectCategory: (String) -> Unit,
    onAddCategory: suspend (TransactionType, String, String) -> String?,
    onUpdateCategory: suspend (CategoryEntity, String, String) -> String?,
    onDeleteCategory: suspend (CategoryEntity) -> String?,
    onDismiss: () -> Unit
) {
    val ledgerColors = LedgerTheme.colors
    var showManager by remember { mutableStateOf(false) }

    val typedCategories = remember(categories, type) {
        categories.filter { it.type == type }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (type == TransactionType.EXPENSE) "选择支出分类" else "选择收入分类",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold
                )
                TextButton(onClick = { showManager = true }) {
                    Text("+ 管理", fontSize = 15.sp)
                }
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(typedCategories, key = { it.id }) { category ->
                    val isSelected = category.name == selectedCategory
                    val emoji = category.icon.ifBlank { DefaultLedgerSeed.defaultEmojiFor(category.name) }
                    val accent = categoryAccentColor(category.name, ledgerColors.chartPalette)

                    Surface(
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.background
                        },
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            }
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelectCategory(category.name)
                                onDismiss()
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CategoryAvatar(
                                category = category.name,
                                color = accent,
                                emoji = emoji,
                                size = 40.dp
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Text(
                                text = category.name,
                                fontSize = 17.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.weight(1f)
                            )
                            if (isSelected) {
                                Text(
                                    text = "✓",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭", fontSize = 15.sp)
            }
        }
    )

    if (showManager) {
        CategoryManagerDialog(
            initialType = type,
            allCategories = categories,
            onAddCategory = { targetType, name, icon ->
                val err = onAddCategory(targetType, name, icon)
                if (err == null && targetType == type) {
                    onSelectCategory(name.trim())
                }
                err
            },
            onUpdateCategory = { category, newName, newIcon ->
                val err = onUpdateCategory(category, newName, newIcon)
                if (err == null && category.type == type && selectedCategory == category.name) {
                    onSelectCategory(newName.trim())
                }
                err
            },
            onDeleteCategory = { category ->
                val err = onDeleteCategory(category)
                if (err == null && category.type == type && selectedCategory == category.name) {
                    val remaining = typedCategories.firstOrNull { it.id != category.id }
                    if (remaining != null) {
                        onSelectCategory(remaining.name)
                    }
                }
                err
            },
            onDismiss = { showManager = false }
        )
    }
}

@Composable
private fun CategoryManagerDialog(
    initialType: TransactionType,
    allCategories: List<CategoryEntity>,
    onAddCategory: suspend (TransactionType, String, String) -> String?,
    onUpdateCategory: suspend (CategoryEntity, String, String) -> String?,
    onDeleteCategory: suspend (CategoryEntity) -> String?,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var activeType by remember { mutableStateOf(initialType) }
    var editingTarget by remember { mutableStateOf<CategoryEntity?>(null) }
    var showCreateForm by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val visibleCategories = remember(allCategories, activeType) {
        allCategories.filter { it.type == activeType }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("自定义分类管理", fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                TextButton(onClick = { showCreateForm = true }) {
                    Text("+ 新增", fontSize = 15.sp)
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = activeType == TransactionType.EXPENSE,
                        onClick = {
                            activeType = TransactionType.EXPENSE
                            errorMsg = null
                        },
                        label = { Text("支出分类", fontSize = 14.sp) }
                    )
                    FilterChip(
                        selected = activeType == TransactionType.INCOME,
                        onClick = {
                            activeType = TransactionType.INCOME
                            errorMsg = null
                        },
                        label = { Text("收入分类", fontSize = 14.sp) }
                    )
                }

                if (errorMsg != null) {
                    Text(
                        text = errorMsg ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(visibleCategories, key = { it.id }) { category ->
                        val emoji = category.icon.ifBlank { DefaultLedgerSeed.defaultEmojiFor(category.name) }
                        Surface(
                            color = MaterialTheme.colorScheme.background,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(text = emoji, fontSize = 20.sp)
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = category.name,
                                    modifier = Modifier.weight(1f),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                TextButton(
                                    onClick = { editingTarget = category },
                                    contentPadding = PaddingValues(horizontal = 8.dp)
                                ) {
                                    Text("编辑", fontSize = 14.sp)
                                }
                                TextButton(
                                    onClick = {
                                        scope.launch {
                                            errorMsg = onDeleteCategory(category)
                                        }
                                    },
                                    enabled = visibleCategories.size > 1,
                                    contentPadding = PaddingValues(horizontal = 8.dp)
                                ) {
                                    Text(
                                        text = "删除",
                                        fontSize = 14.sp,
                                        color = if (visibleCategories.size > 1) {
                                            LedgerTheme.colors.expense
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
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

    if (showCreateForm) {
        CategoryEditFormDialog(
            title = if (activeType == TransactionType.EXPENSE) "新增支出分类" else "新增收入分类",
            initialName = "",
            initialEmoji = DefaultLedgerSeed.FALLBACK_CATEGORY_EMOJI,
            onDismiss = { showCreateForm = false },
            onConfirm = { name, emoji ->
                scope.launch {
                    val err = onAddCategory(activeType, name, emoji)
                    errorMsg = err
                    if (err == null) {
                        showCreateForm = false
                    }
                }
            }
        )
    }

    val target = editingTarget
    if (target != null) {
        CategoryEditFormDialog(
            title = "编辑分类与图标",
            initialName = target.name,
            initialEmoji = target.icon.ifBlank { DefaultLedgerSeed.defaultEmojiFor(target.name) },
            onDismiss = { editingTarget = null },
            onConfirm = { newName, newEmoji ->
                scope.launch {
                    val err = onUpdateCategory(target, newName, newEmoji)
                    errorMsg = err
                    if (err == null) {
                        editingTarget = null
                    }
                }
            }
        )
    }
}

@Composable
private fun CategoryEditFormDialog(
    title: String,
    initialName: String,
    initialEmoji: String,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit
) {
    var nameText by remember { mutableStateOf(initialName) }
    var emojiText by remember { mutableStateOf(initialEmoji) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(title, fontSize = 19.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = emojiText,
                        onValueChange = { input ->
                            emojiText = input.trim().take(4)
                        },
                        label = { Text("Emoji") },
                        textStyle = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp),
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true,
                        modifier = Modifier.width(88.dp)
                    )
                    OutlinedTextField(
                        value = nameText,
                        onValueChange = { nameText = it },
                        label = { Text("分类名称") },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Text(
                    text = "常用图标（也可在左侧框内自行输入任意 Emoji）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                val rows = remember { DefaultLedgerSeed.emojiPresets.chunked(7) }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    rows.forEach { rowEmojis ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            rowEmojis.forEach { preset ->
                                val isPicked = emojiText == preset
                                Surface(
                                    onClick = { emojiText = preset },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isPicked) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.background
                                    },
                                    border = BorderStroke(
                                        width = 1.dp,
                                        color = if (isPicked) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.outlineVariant
                                        }
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(38.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(text = preset, fontSize = 18.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val finalEmoji = emojiText.trim().ifEmpty { DefaultLedgerSeed.FALLBACK_CATEGORY_EMOJI }
                    onConfirm(nameText.trim(), finalEmoji)
                },
                enabled = nameText.trim().isNotEmpty()
            ) {
                Text("确定", fontSize = 15.sp)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", fontSize = 15.sp)
            }
        }
    )
}
