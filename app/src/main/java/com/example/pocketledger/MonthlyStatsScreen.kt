package com.example.pocketledger

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.example.pocketledger.ui.components.LedgerCard
import com.example.pocketledger.ui.theme.LedgerMoneyStyles
import com.example.pocketledger.ui.theme.LedgerTheme
import com.example.pocketledger.ui.theme.tabularNumbers
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun MonthlyStatsScreen(
    dao: TransactionDao,
    latestRates: Map<String, Double>,
    currencyMap: Map<String, CurrencyEntity>,
    categories: List<CategoryEntity>,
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
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(top = 6.dp, bottom = 28.dp)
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
            OutlinedButton(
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
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (isExporting) {
                        "正在导出 CSV..."
                    } else {
                        "导出 ${report.yearMonth.fileKey()} 月度报表 (CSV)"
                    },
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }

        item(key = "category_breakdown") {
            CategoryBreakdownCard(
                selectedType = selectedStatType,
                onSelectType = { selectedStatType = it },
                totalCents = activeTypeTotalCents,
                categories = activeCategories,
                allCategories = categories,
                periodPrefix = "当月"
            )
        }

        item(key = "monthly_list_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, start = 4.dp, end = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "当月明细 (${report.transactions.size})",
                    style = MaterialTheme.typography.titleMedium.tabularNumbers()
                )
                Text(
                    text = "点击条目可修改",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (report.transactions.isEmpty()) {
            item(key = "empty_month") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${report.yearMonth.displayLabel()}暂无账单记录",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            item(key = "monthly_transactions_card") {
                LedgerCard {
                    report.transactions.forEachIndexed { idx, item ->
                        TransactionRowContent(
                            transaction = item,
                            latestRates = latestRates,
                            currencyMap = currencyMap,
                            categories = categories,
                            onEdit = { onEditTransaction(item) },
                            onDelete = { onDeleteTransaction(item) }
                        )
                        if (idx < report.transactions.lastIndex) {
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
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text("< 上月", style = MaterialTheme.typography.labelMedium)
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onOpenPicker) {
                Text(
                    text = "${selectedYearMonth.displayLabel()} ▾",
                    style = MaterialTheme.typography.titleMedium.tabularNumbers(),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (!isCurrentMonth) {
                TextButton(
                    onClick = onResetCurrent,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text("本月", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        OutlinedButton(
            onClick = onNext,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text("下月 >", style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun MonthlySummaryCard(
    report: MonthlyReport,
    rateSyncStatus: String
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
                    text = "${report.yearMonth.displayLabel()} 折合结余 (CNY)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "共 ${report.transactions.size} 笔",
                    style = LedgerMoneyStyles.caption,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = formatMoney(report.balanceCents, "¥"),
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
                        text = "当月支出",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = formatMoney(report.totalExpenseCents, "¥"),
                        style = LedgerMoneyStyles.metric,
                        color = ledgerColors.expense
                    )
                }
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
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
            }
            if (report.estimatedCount > 0) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "含 ${report.estimatedCount} 笔未来预估账单，按当前实时汇率折算",
                    style = MaterialTheme.typography.bodySmall,
                    color = ledgerColors.estimated
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = rateSyncStatus,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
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
    allCategories: List<CategoryEntity>,
    periodPrefix: String = "当月"
) {
    val typeLabel = if (selectedType == TransactionType.EXPENSE) "支出" else "收入"
    val chartPalette = LedgerTheme.colors.chartPalette

    LedgerCard {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "分类占比",
                    style = MaterialTheme.typography.titleMedium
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
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${periodPrefix}暂无${typeLabel}记录",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CategoryDonutChart(
                        categories = categories,
                        palette = chartPalette,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        centerLabel = "${periodPrefix}总$typeLabel",
                        centerAmount = formatMoney(totalCents, "¥")
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    categories.forEachIndexed { index, stat ->
                        val color = chartPalette[index % chartPalette.size]
                        val emoji = DefaultLedgerSeed.emojiFor(selectedType, stat.category, allCategories)
                        CategoryStatItem(stat = stat, emoji = emoji, color = color)
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryDonutChart(
    categories: List<CategoryStat>,
    palette: List<Color>,
    trackColor: Color,
    centerLabel: String,
    centerAmount: String
) {
    Box(
        modifier = Modifier.size(172.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 20.dp.toPx()
            val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                style = stroke
            )
            var startAngle = -90f
            categories.forEachIndexed { index, stat ->
                val sweep = (stat.ratio * 360.0).toFloat()
                if (sweep > 0f) {
                    drawArc(
                        color = palette[index % palette.size],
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
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = centerAmount,
                style = LedgerMoneyStyles.metric,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CategoryStatItem(
    stat: CategoryStat,
    emoji: String,
    color: Color
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = emoji,
                fontSize = 15.sp
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stat.category,
                style = MaterialTheme.typography.titleSmall
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "${stat.count} 笔",
                style = LedgerMoneyStyles.rowSecondary,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = formatMoney(stat.amountInCents, "¥"),
                style = LedgerMoneyStyles.rowPrimary,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = String.format(Locale.US, "%5.1f%%", stat.percentage),
                style = LedgerMoneyStyles.caption,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        LinearProgressIndicator(
            progress = { stat.ratio.toFloat().coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(3.dp)),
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
        containerColor = MaterialTheme.colorScheme.surface,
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
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text("-")
                    }
                    Text(
                        text = "${pickingYear}年",
                        style = MaterialTheme.typography.titleLarge.tabularNumbers()
                    )
                    OutlinedButton(
                        onClick = { pickingYear += 1 },
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
                                label = { Text("${month}月", style = MaterialTheme.typography.labelMedium) },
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
