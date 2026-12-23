package com.example.pocketledger

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.pocketledger.ui.components.LedgerCard
import com.example.pocketledger.ui.theme.LedgerMoneyStyles
import com.example.pocketledger.ui.theme.LedgerTheme
import com.example.pocketledger.ui.theme.tabularNumbers

@Composable
fun TransactionSearchScreen(
    transactions: List<Transaction>,
    categories: List<CategoryEntity>,
    latestRates: Map<String, Double>,
    currencyMap: Map<String, CurrencyEntity>,
    initialQuery: String? = null,
    onConsumeInitialQuery: () -> Unit = {},
    onEditTransaction: (Transaction) -> Unit,
    onDeleteTransaction: (Transaction) -> Unit,
    modifier: Modifier = Modifier
) {
    val ledgerColors = LedgerTheme.colors
    var query by remember { mutableStateOf("") }
    var typeFilter by remember { mutableStateOf(SearchTypeFilter.ALL) }

    LaunchedEffect(initialQuery) {
        if (!initialQuery.isNullOrBlank()) {
            query = initialQuery
            typeFilter = SearchTypeFilter.ALL
            onConsumeInitialQuery()
        }
    }

    val quickCategoryNames = remember(categories, typeFilter) {
        val filtered = when (typeFilter) {
            SearchTypeFilter.ALL -> categories
            SearchTypeFilter.EXPENSE -> categories.filter { it.type == TransactionType.EXPENSE }
            SearchTypeFilter.INCOME -> categories.filter { it.type == TransactionType.INCOME }
        }
        filtered.map { it.name }.distinct()
    }

    val searchResult = remember(transactions, query, typeFilter, latestRates) {
        TransactionSearchLogic.search(
            transactions = transactions,
            query = query,
            typeFilter = typeFilter,
            latestRates = latestRates
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("搜索分类或备注") },
            placeholder = { Text("例如：餐饮、通勤、机票") },
            shape = RoundedCornerShape(14.dp),
            singleLine = true,
            trailingIcon = {
                if (query.isNotEmpty()) {
                    TextButton(
                        onClick = { query = "" },
                        contentPadding = PaddingValues(horizontal = 6.dp)
                    ) {
                        Text("✕", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SearchTypeFilter.entries.forEach { filter ->
                FilterChip(
                    selected = typeFilter == filter,
                    onClick = { typeFilter = filter },
                    label = { Text(filter.label) }
                )
            }
        }

        if (quickCategoryNames.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(quickCategoryNames, key = { it }) { categoryName ->
                    val emoji = DefaultLedgerSeed.emojiForName(categoryName, categories)
                    AssistChip(
                        onClick = { query = categoryName },
                        label = { Text("$emoji $categoryName", style = MaterialTheme.typography.labelMedium) }
                    )
                }
            }
        }

        if (!searchResult.hasActiveQuery) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "输入分类或备注关键词开始搜索\n也可以点上方分类标签快速查找",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "找到 ${searchResult.matches.size} 笔",
                        style = MaterialTheme.typography.labelLarge.tabularNumbers()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "支 ${formatMoney(searchResult.totalExpenseCents, "¥")}",
                            style = LedgerMoneyStyles.caption,
                            color = ledgerColors.expense
                        )
                        Text(
                            text = "收 ${formatMoney(searchResult.totalIncomeCents, "¥")}",
                            style = LedgerMoneyStyles.caption,
                            color = ledgerColors.income
                        )
                    }
                }
            }

            if (searchResult.matches.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "未找到与「${query.trim().ifEmpty { typeFilter.label }}」相关的收支记录",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    item(key = "search_results_card") {
                        LedgerCard {
                            searchResult.matches.forEachIndexed { idx, item ->
                                TransactionRowContent(
                                    transaction = item,
                                    latestRates = latestRates,
                                    currencyMap = currencyMap,
                                    categories = categories,
                                    onEdit = { onEditTransaction(item) },
                                    onDelete = { onDeleteTransaction(item) }
                                )
                                if (idx < searchResult.matches.lastIndex) {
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
}
