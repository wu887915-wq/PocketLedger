package com.example.pocketledger

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
                label = { Text(currency.code) }
            )
        }
        item(key = "more_currencies") {
            AssistChip(
                onClick = { showPicker = true },
                label = { Text("更多 / 管理") }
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
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("选择 / 管理币种")
                TextButton(
                    onClick = {
                        editingCurrency = null
                        showFormDialog = true
                    }
                ) {
                    Text("+ 自定义")
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "快捷栏自动保留最常用的 3 种币种",
                    fontSize = 11.sp,
                    color = Color.Gray
                )
                if (errorMsg != null) {
                    Text(
                        text = errorMsg ?: "",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(currencies, key = { it.code }) { currency ->
                        val isSelected = currency.code == selectedCode
                        Surface(
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                            },
                            shape = MaterialTheme.shapes.medium,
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
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${currency.code} · ${currency.name} (${currency.symbol})",
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 14.sp
                                    )
                                    val meta = buildString {
                                        if (currency.code == BASE_CURRENCY_CODE) {
                                            append("基准币种")
                                        } else {
                                            append("默认汇率 ${formatRate(currency.defaultRateToBase)}")
                                            if (currency.isCustom) append(" · 自定义")
                                        }
                                    }
                                    Text(text = meta, fontSize = 11.sp, color = Color.Gray)
                                }
                                if (currency.isCustom && currency.code != BASE_CURRENCY_CODE) {
                                    TextButton(
                                        onClick = {
                                            editingCurrency = currency
                                            showFormDialog = true
                                        },
                                        contentPadding = PaddingValues(horizontal = 6.dp)
                                    ) {
                                        Text("改", fontSize = 12.sp)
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
                                        Text("删", fontSize = 12.sp, color = Color(0xFFD32F2F))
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
                Text("关闭")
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
        title = { Text(if (isEditing) "编辑自定义币种" else "新增自定义币种") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (validationError != null) {
                    Text(
                        text = validationError ?: "",
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 12.sp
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
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

@Composable
fun CategorySelectorSection(
    type: TransactionType,
    categories: List<CategoryEntity>,
    selectedCategory: String,
    onSelectCategory: (String) -> Unit,
    onAddCategory: suspend (TransactionType, String) -> String?,
    onRenameCategory: suspend (CategoryEntity, String) -> String?,
    onDeleteCategory: suspend (CategoryEntity) -> String?
) {
    var showManager by remember { mutableStateOf(false) }

    val typedCategories = remember(categories, type) {
        categories.filter { it.type == type }
    }

    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items(typedCategories, key = { it.id }) { category ->
            FilterChip(
                selected = selectedCategory == category.name,
                onClick = { onSelectCategory(category.name) },
                label = { Text(category.name) }
            )
        }
        item(key = "manage_categories") {
            AssistChip(
                onClick = { showManager = true },
                label = { Text("+ 管理分类") }
            )
        }
    }

    if (showManager) {
        CategoryManagerDialog(
            initialType = type,
            allCategories = categories,
            onAddCategory = { targetType, name ->
                val err = onAddCategory(targetType, name)
                if (err == null && targetType == type) {
                    onSelectCategory(name.trim())
                }
                err
            },
            onRenameCategory = { category, newName ->
                val err = onRenameCategory(category, newName)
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
    onAddCategory: suspend (TransactionType, String) -> String?,
    onRenameCategory: suspend (CategoryEntity, String) -> String?,
    onDeleteCategory: suspend (CategoryEntity) -> String?,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var activeType by remember { mutableStateOf(initialType) }
    var newCategoryName by remember { mutableStateOf("") }
    var renamingTarget by remember { mutableStateOf<CategoryEntity?>(null) }
    var renameText by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val visibleCategories = remember(allCategories, activeType) {
        allCategories.filter { it.type == activeType }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("自定义分类管理") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = activeType == TransactionType.EXPENSE,
                        onClick = {
                            activeType = TransactionType.EXPENSE
                            errorMsg = null
                        },
                        label = { Text("支出分类") }
                    )
                    FilterChip(
                        selected = activeType == TransactionType.INCOME,
                        onClick = {
                            activeType = TransactionType.INCOME
                            errorMsg = null
                        },
                        label = { Text("收入分类") }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = newCategoryName,
                        onValueChange = {
                            newCategoryName = it
                            errorMsg = null
                        },
                        label = { Text("新增分类名") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            scope.launch {
                                val err = onAddCategory(activeType, newCategoryName)
                                errorMsg = err
                                if (err == null) {
                                    newCategoryName = ""
                                }
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp)
                    ) {
                        Text("添加")
                    }
                }

                if (errorMsg != null) {
                    Text(
                        text = errorMsg ?: "",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(visibleCategories, key = { it.id }) { category ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = category.name,
                                    modifier = Modifier.weight(1f),
                                    fontSize = 14.sp
                                )
                                TextButton(
                                    onClick = {
                                        renamingTarget = category
                                        renameText = category.name
                                    },
                                    contentPadding = PaddingValues(horizontal = 6.dp)
                                ) {
                                    Text("重命名", fontSize = 12.sp)
                                }
                                TextButton(
                                    onClick = {
                                        scope.launch {
                                            errorMsg = onDeleteCategory(category)
                                        }
                                    },
                                    enabled = visibleCategories.size > 1,
                                    contentPadding = PaddingValues(horizontal = 6.dp)
                                ) {
                                    Text(
                                        text = "删除",
                                        fontSize = 12.sp,
                                        color = if (visibleCategories.size > 1) Color(0xFFD32F2F) else Color.Gray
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
                Text("完成")
            }
        }
    )

    val target = renamingTarget
    if (target != null) {
        AlertDialog(
            onDismissRequest = { renamingTarget = null },
            title = { Text("重命名分类") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = { Text("新分类名") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            val err = onRenameCategory(target, renameText)
                            errorMsg = err
                            if (err == null) {
                                renamingTarget = null
                            }
                        }
                    }
                ) {
                    Text("确定")
                }
            },
            dismissButton = {
                TextButton(onClick = { renamingTarget = null }) {
                    Text("取消")
                }
            }
        )
    }
}
