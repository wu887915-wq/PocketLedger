package com.example.pocketledger

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.util.Locale

private val CategoryChartPalette = listOf(
    Color(0xFF3F51B5),
    Color(0xFFE91E63),
    Color(0xFF009688),
    Color(0xFFFF9800),
    Color(0xFF9C27B0),
    Color(0xFF2196F3),
    Color(0xFF4CAF50),
    Color(0xFF795548)
)

@Composable
fun MonthlyStatsScreen(
    dao: TransactionDao,
    latestRates: Map<String, Double>,
    currencyMap: Map<String, CurrencyEntity>,
    rateSyncStatus: String,
    snackbarHostState: SnackbarHostState,
    onEditTransaction: (Transaction) -> Unit,
    onDeleteTransaction: (Transaction) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val currentYearMonth = remember { YearMonthKey.current() }
    var selectedYearMonth by remember { mutableStateOf(currentYearMonth) }
    var showMonthPicker by remember { mutableStateOf(false) }
    var selectedStatType by remember { mutableStateOf(TransactionType.EXPENSE) }
    var isExporting by remember { mutableStateOf(false) }

    val (startMillis, endMillis) = remember(selectedYearMonth) {
        selectedYearMonth.toMillisRange()
    }
    val monthlyFlow = remember(dao, startMillis, endMillis) {
        dao.observeByDateRange(startMillis, endMillis)
    }
    val monthlyTransactions by monthlyFlow.collectAsState(initial = emptyList())

    val report = remember(selectedYearMonth, monthlyTransactions, latestRates) {
        MonthlyStatsCalculator.calculate(
            yearMonth = selectedYearMonth,
            transactions = monthlyTransactions,
            latestRates = latestRates
        )
    }

    val currentReport by rememberUpdatedState(report)
    val currentRates by rememberUpdatedState(latestRates)

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isExporting = true
            val snapshot = currentReport
            val csv = CsvReportExporter.buildMonthlyCsv(snapshot, currentRates)
            val result = CsvReportExporter.writeCsvToUri(context, uri, csv)
            isExporting = false
            val message = if (result.isSuccess) {
                "已导出 ${CsvReportExporter.defaultFileName(snapshot.yearMonth)}"
            } else {
                "导出失败：${result.exceptionOrNull()?.localizedMessage ?: "未知错误"}"
            }
            snackbarHostState.showSnackbar(message)
        }
    }

    val activeCategories = if (selectedStatType == TransactionType.EXPENSE) {
        report.expenseCategories
    } else {
        report.incomeCategories
    }
    val activeTypeTotalCents = if (selectedStatType == TransactionType.EXPENSE) {
        report.totalExpenseCents
    } else {
        report.totalIncomeCents
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp)
    ) {
        item(key = "month_selector") {
            MonthSelectorBar(
                selectedYearMonth = selectedYearMonth,
                isCurrentMonth = selectedYearMonth == currentYearMonth,
                onPrevious = { selectedYearMonth = selectedYearMonth.previous() },
                onNext = { selectedYearMonth = selectedYearMonth.next() },
                onOpenPicker = { showMonthPicker = true },
                onResetCurrent = { selectedYearMonth = currentYearMonth }
            )
        }

        item(key = "monthly_summary") {
            MonthlySummaryCard(
                report = report,
                rateSyncStatus = rateSyncStatus
            )
        }

        item(key = "export_action") {
            Button(
                onClick = {
                    if (report.transactions.isEmpty()) {
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                "${report.yearMonth.displayLabel()}暂无账单可导出"
                            )
                        }
                    } else {
                        createDocumentLauncher.launch(
                            CsvReportExporter.defaultFileName(selectedYearMonth)
                        )
                    }
                },
                enabled = !isExporting,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (isExporting) {
                        "正在导出 CSV..."
                    } else {
                        "一键导出 ${report.yearMonth.fileKey()} 月度报表 (CSV)"
                    }
                )
            }
        }

        item(key = "category_breakdown") {
            CategoryBreakdownCard(
                selectedType = selectedStatType,
                onSelectType = { selectedStatType = it },
                totalCents = activeTypeTotalCents,
                categories = activeCategories
            )
        }

        item(key = "monthly_list_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "当月明细 (${report.transactions.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "点击条目可修改",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.Gray
                )
            }
        }

        if (report.transactions.isEmpty()) {
            item(key = "empty_month") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${report.yearMonth.displayLabel()}暂无账单记录",
                        color = Color.Gray
                    )
                }
            }
        } else {
            items(report.transactions, key = { it.id }) { item ->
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

    if (showMonthPicker) {
        YearMonthPickerDialog(
            initial = selectedYearMonth,
            onDismiss = { showMonthPicker = false },
            onConfirm = { picked ->
                selectedYearMonth = picked
                showMonthPicker = false
            }
        )
    }
}

@Composable
private fun MonthSelectorBar(
    selectedYearMonth: YearMonthKey,
    isCurrentMonth: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onOpenPicker: () -> Unit,
    onResetCurrent: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        OutlinedButton(
            onClick = onPrevious,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text("< 上月", fontSize = 13.sp)
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onOpenPicker) {
                Text(
                    text = "${selectedYearMonth.displayLabel()} ▾",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            if (!isCurrentMonth) {
                TextButton(
                    onClick = onResetCurrent,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text("本月", fontSize = 12.sp)
                }
            }
        }

        OutlinedButton(
            onClick = onNext,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text("下月 >", fontSize = 13.sp)
        }
    }
}

@Composable
private fun MonthlySummaryCard(
    report: MonthlyReport,
    rateSyncStatus: String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${report.yearMonth.displayLabel()} 折合结余 (CNY)",
                    style = MaterialTheme.typography.labelMedium
                )
                Text(
                    text = "共 ${report.transactions.size} 笔",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                )
            }
            Text(
                text = formatMoney(report.balanceCents, "¥"),
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("当月支出：${formatMoney(report.totalExpenseCents, "¥")}")
                Text("当月收入：${formatMoney(report.totalIncomeCents, "¥")}")
            }
            if (report.estimatedCount > 0) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "含 ${report.estimatedCount} 笔未来预估账单，按当前实时汇率折算",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = rateSyncStatus,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f)
            )
        }
    }
}

@Composable
internal fun CategoryBreakdownCard(
    selectedType: TransactionType,
    onSelectType: (TransactionType) -> Unit,
    totalCents: Long,
    categories: List<CategoryStat>,
    periodPrefix: String = "当月"
) {
    val typeLabel = if (selectedType == TransactionType.EXPENSE) "支出" else "收入"

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "分类构成",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedType == TransactionType.EXPENSE,
                        onClick = { onSelectType(TransactionType.EXPENSE) },
                        label = { Text("支出") }
                    )
                    FilterChip(
                        selected = selectedType == TransactionType.INCOME,
                        onClick = { onSelectType(TransactionType.INCOME) },
                        label = { Text("收入") }
                    )
                }
            }

            if (categories.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("${periodPrefix}暂无${typeLabel}记录", color = Color.Gray, fontSize = 13.sp)
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CategoryDonutChart(
                        categories = categories,
                        centerLabel = "${periodPrefix}总$typeLabel",
                        centerAmount = formatMoney(totalCents, "¥")
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    categories.forEachIndexed { index, stat ->
                        val color = CategoryChartPalette[index % CategoryChartPalette.size]
                        CategoryStatItem(stat = stat, color = color)
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryDonutChart(
    categories: List<CategoryStat>,
    centerLabel: String,
    centerAmount: String
) {
    Box(
        modifier = Modifier.size(164.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 22.dp.toPx()
            val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
            var startAngle = -90f
            categories.forEachIndexed { index, stat ->
                val sweep = (stat.ratio * 360.0).toFloat()
                if (sweep > 0f) {
                    drawArc(
                        color = CategoryChartPalette[index % CategoryChartPalette.size],
                        startAngle = startAngle,
                        sweepAngle = sweep,
                        useCenter = false,
                        style = stroke
                    )
                    startAngle += sweep
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = centerLabel,
                fontSize = 11.sp,
                color = Color.Gray
            )
            Text(
                text = centerAmount,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CategoryStatItem(
    stat: CategoryStat,
    color: Color
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stat.category,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "${stat.count} 笔",
                fontSize = 12.sp,
                color = Color.Gray
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = formatMoney(stat.amountInCents, "¥"),
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = String.format(Locale.US, "%.1f%%", stat.percentage),
                fontSize = 12.sp,
                color = Color.Gray
            )
        }
        LinearProgressIndicator(
            progress = { stat.ratio.toFloat().coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp),
            color = color,
            trackColor = MaterialTheme.colorScheme.surfaceVariant
        )
    }
}

@Composable
private fun YearMonthPickerDialog(
    initial: YearMonthKey,
    onDismiss: () -> Unit,
    onConfirm: (YearMonthKey) -> Unit
) {
    var pickingYear by remember { mutableIntStateOf(initial.year) }
    var pickingMonth by remember { mutableIntStateOf(initial.month) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择统计月份") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { pickingYear -= 1 },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text("-")
                    }
                    Text(
                        text = "${pickingYear}年",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    OutlinedButton(
                        onClick = { pickingYear += 1 },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text("+")
                    }
                }

                for (row in 0 until 3) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        for (col in 1..4) {
                            val month = row * 4 + col
                            FilterChip(
                                selected = pickingMonth == month,
                                onClick = { pickingMonth = month },
                                label = { Text("${month}月", fontSize = 12.sp) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(YearMonthKey(pickingYear, pickingMonth)) }) {
                Text("确定")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}
