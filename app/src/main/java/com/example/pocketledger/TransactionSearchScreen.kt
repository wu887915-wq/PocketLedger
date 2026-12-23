package com.example.pocketledger

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun TransactionSearchScreen(
    transactions: List<Transaction>,
    categories: List<CategoryEntity>,
    latestRates: Map<String, Double>,
    currencyMap: Map<String, CurrencyEntity>,
    onEditTransaction: (Transaction) -> Unit,
    onDeleteTransaction: (Transaction) -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }
    var typeFilter by remember { mutableStateOf(SearchTypeFilter.ALL) }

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
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("搜索分类或备注") },
            placeholder = { Text("例如：餐饮、通勤、机票") },
            singleLine = true,
            trailingIcon = {
                if (query.isNotEmpty()) {
                    TextButton(
                        onClick = { query = "" },
                        contentPadding = PaddingValues(horizontal = 6.dp)
                    ) {
                        Text("✕", color = Color.Gray)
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
                    AssistChip(
                        onClick = { query = categoryName },
                        label = { Text(categoryName, fontSize = 12.sp) }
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
                    color = Color.Gray,
                    fontSize = 13.sp
                )
            }
        } else {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "找到 ${searchResult.matches.size} 笔",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                    Text(
                        text = "支出 ${formatMoney(searchResult.totalExpenseCents, "¥")} · 收入 ${formatMoney(searchResult.totalIncomeCents, "¥")}",
                        fontSize = 12.sp,
                        color = Color.Gray
                    )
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
                        color = Color.Gray,
                        fontSize = 13.sp
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(searchResult.matches, key = { it.id }) { item ->
                        TransactionRow(
                            transaction = item,
                            latestRates = latestRates,
                            currencyMap = currencyMap,
                            onEdit = { onEditTransaction(item) },
                            onDelete = { onDeleteTransaction(item) }
                        )
                    }
                }
            }
        }
    }
}
