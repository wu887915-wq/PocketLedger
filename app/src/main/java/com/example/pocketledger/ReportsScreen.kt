package com.example.pocketledger

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pocketledger.ui.components.LedgerCard
import com.example.pocketledger.ui.theme.LedgerMoneyStyles
import com.example.pocketledger.ui.theme.LedgerTheme
import com.example.pocketledger.ui.theme.tabularNumbers
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun ReportsScreen(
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
    val scope = rememberCoroutineScope()
    // 第 0 页默认月度统计，左滑至第 1 页切换年度统计
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = pagerState.currentPage == 0,
                    onClick = { scope.launch { pagerState.animateScrollToPage(0) } },
                    label = { Text("月度统计") }
                )
                FilterChip(
                    selected = pagerState.currentPage == 1,
                    onClick = { scope.launch { pagerState.animateScrollToPage(1) } },
                    label = { Text("年度统计") }
                )
            }
            Text(
                text = "左右滑动切换",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) { page ->
            if (page == 0) {
                MonthlyStatsScreen(
                    dao = dao,
                    latestRates = latestRates,
                    currencyMap = currencyMap,
                    categories = categories,
                    rateSyncStatus = rateSyncStatus,
                    snackbarHostState = snackbarHostState,
                    onEditTransaction = onEditTransaction,
                    onDeleteTransaction = onDeleteTransaction
                )
            } else {
                YearlyStatsScreen(
                    dao = dao,
                    latestRates = latestRates,
                    currencyMap = currencyMap,
                    categories = categories,
                    rateSyncStatus = rateSyncStatus,
                    snackbarHostState = snackbarHostState,
                    onEditTransaction = onEditTransaction,
                    onDeleteTransaction = onDeleteTransaction
                )
            }
        }
    }
}

@Composable
fun YearlyStatsScreen(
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

    val currentYear = remember { YearKey.current() }
    var selectedYear by remember { mutableStateOf(currentYear) }
    var selectedStatType by remember { mutableStateOf(TransactionType.EXPENSE) }
    var isExporting by remember { mutableStateOf(false) }

    val (startMillis, endMillis) = remember(selectedYear) {
        selectedYear.toMillisRange()
    }
    val yearlyFlow = remember(dao, startMillis, endMillis) {
        dao.observeByDateRange(startMillis, endMillis)
    }
    val yearlyTransactions by yearlyFlow.collectAsState(initial = emptyList())

    val report = remember(selectedYear, yearlyTransactions, latestRates) {
        YearlyStatsCalculator.calculate(
            year = selectedYear,
            transactions = yearlyTransactions,
            latestRates = latestRates
        )
    }

    var selectedTrendMonth by remember(selectedYear) {
        mutableIntStateOf(YearMonthKey.current().month)
    }
    LaunchedEffect(report) {
        val currentPoint = report.monthlyTrends.getOrNull(selectedTrendMonth - 1)
        if (currentPoint == null || (currentPoint.expenseCents == 0L && currentPoint.incomeCents == 0L)) {
            val latestActive = report.monthlyTrends.lastOrNull {
                it.expenseCents > 0L || it.incomeCents > 0L
            }
            if (latestActive != null) {
                selectedTrendMonth = latestActive.month
            }
        }
    }

    val currentReport by rememberUpdatedState(report)
    val currentRates by rememberUpdatedState(latestRates)

    val exportYearlyLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isExporting = true
            val snapshot = currentReport
            val csv = CsvReportExporter.buildYearlyCsv(snapshot, currentRates)
            val result = CsvReportExporter.writeCsvToUri(context, uri, csv)
            isExporting = false
            val message = if (result.isSuccess) {
                "已导出 ${CsvReportExporter.defaultYearlyFileName(snapshot.year)}"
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
        item(key = "year_selector") {
            YearSelectorBar(
                selectedYear = selectedYear,
                isCurrentYear = selectedYear == currentYear,
                onPrevious = { selectedYear = selectedYear.previous() },
                onNext = { selectedYear = selectedYear.next() },
                onResetCurrent = { selectedYear = currentYear }
            )
        }

        item(key = "yearly_summary") {
            YearlySummaryCard(
                report = report,
                rateSyncStatus = rateSyncStatus
            )
        }

        item(key = "yearly_export") {
            OutlinedButton(
                onClick = {
                    if (report.transactions.isEmpty()) {
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                "${report.year.displayLabel()}暂无账单可导出"
                            )
                        }
                    } else {
                        exportYearlyLauncher.launch(
                            CsvReportExporter.defaultYearlyFileName(selectedYear)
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
                        "正在导出年度 CSV..."
                    } else {
                        "导出 ${report.year.fileKey()} 年度报表 (CSV)"
                    },
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }

        item(key = "yearly_line_chart") {
            YearlyTrendLineChartCard(
                trends = report.monthlyTrends,
                selectedMonth = selectedTrendMonth,
                onSelectMonth = { selectedTrendMonth = it }
            )
        }

        item(key = "yearly_category_breakdown") {
            CategoryBreakdownCard(
                selectedType = selectedStatType,
                onSelectType = { selectedStatType = it },
                totalCents = activeTypeTotalCents,
                categories = activeCategories,
                allCategories = categories,
                periodPrefix = "当年"
            )
        }

        item(key = "yearly_list_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, start = 4.dp, end = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "当年明细 (${report.transactions.size})",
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
            item(key = "empty_year") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${report.year.displayLabel()}暂无账单记录",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            item(key = "yearly_transactions_card") {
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
}

@Composable
private fun YearSelectorBar(
    selectedYear: YearKey,
    isCurrentYear: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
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
            Text("< 上年", style = MaterialTheme.typography.labelMedium)
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = selectedYear.displayLabel(),
                style = MaterialTheme.typography.titleMedium.tabularNumbers()
            )
            if (!isCurrentYear) {
                TextButton(
                    onClick = onResetCurrent,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text("今年", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        OutlinedButton(
            onClick = onNext,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text("下年 >", style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun YearlySummaryCard(
    report: YearlyReport,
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
                    text = "${report.year.displayLabel()} 折合结余 (CNY)",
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
                        text = "当年支出",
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
                        text = "当年收入",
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
private fun YearlyTrendLineChartCard(
    trends: List<MonthlyTrendPoint>,
    selectedMonth: Int,
    onSelectMonth: (Int) -> Unit
) {
    val ledgerColors = LedgerTheme.colors
    val expenseLineColor = ledgerColors.expense
    val incomeLineColor = ledgerColors.income
    val maxCents = remember(trends) {
        trends.maxOfOrNull { maxOf(it.expenseCents, it.incomeCents) } ?: 0L
    }
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val highlightColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
    val selectedPoint = trends.getOrNull(selectedMonth - 1) ?: MonthlyTrendPoint(selectedMonth, 0L, 0L)

    LedgerCard {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "月度收支折线图",
                    style = MaterialTheme.typography.titleMedium
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LegendDot(color = expenseLineColor, label = "支出")
                    LegendDot(color = incomeLineColor, label = "收入")
                }
            }

            if (maxCents == 0L) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "当年暂无收支趋势数据",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(172.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .width(56.dp)
                            .fillMaxHeight()
                            .padding(end = 6.dp, top = 4.dp, bottom = 4.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.End
                    ) {
                        Text(
                            text = formatCompactCny(maxCents),
                            style = LedgerMoneyStyles.rowSecondary.copy(fontSize = 10.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = formatCompactCny(maxCents / 2L),
                            style = LedgerMoneyStyles.rowSecondary.copy(fontSize = 10.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "¥0",
                            style = LedgerMoneyStyles.rowSecondary.copy(fontSize = 10.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Canvas(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        val padV = 10.dp.toPx()
                        val padH = 8.dp.toPx()
                        val plotW = (size.width - padH * 2).coerceAtLeast(1f)
                        val plotH = (size.height - padV * 2).coerceAtLeast(1f)

                        listOf(0f, 0.5f, 1f).forEach { frac ->
                            val y = padV + plotH * frac
                            drawLine(
                                color = gridColor,
                                start = Offset(padH, y),
                                end = Offset(padH + plotW, y),
                                strokeWidth = 1.dp.toPx()
                            )
                        }

                        fun xForMonth(index: Int): Float =
                            padH + plotW * (index / 11f)

                        fun yForCents(cents: Long): Float {
                            val ratio = (cents.toDouble() / maxCents.toDouble()).toFloat().coerceIn(0f, 1f)
                            return padV + plotH * (1f - ratio)
                        }

                        val selectedIdx = (selectedMonth - 1).coerceIn(0, 11)
                        val selX = xForMonth(selectedIdx)
                        drawLine(
                            color = highlightColor,
                            start = Offset(selX, padV),
                            end = Offset(selX, padV + plotH),
                            strokeWidth = 8.dp.toPx()
                        )

                        val expensePath = Path()
                        val incomePath = Path()
                        trends.forEachIndexed { idx, point ->
                            val x = xForMonth(idx)
                            val yExp = yForCents(point.expenseCents)
                            val yInc = yForCents(point.incomeCents)
                            if (idx == 0) {
                                expensePath.moveTo(x, yExp)
                                incomePath.moveTo(x, yInc)
                            } else {
                                expensePath.lineTo(x, yExp)
                                incomePath.lineTo(x, yInc)
                            }
                        }

                        val lineStroke = Stroke(
                            width = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                        drawPath(path = expensePath, color = expenseLineColor, style = lineStroke)
                        drawPath(path = incomePath, color = incomeLineColor, style = lineStroke)

                        trends.forEachIndexed { idx, point ->
                            val x = xForMonth(idx)
                            val dotRadius = if (idx == selectedIdx) 4.dp.toPx() else 2.5.dp.toPx()
                            drawCircle(
                                color = expenseLineColor,
                                radius = dotRadius,
                                center = Offset(x, yForCents(point.expenseCents))
                            )
                            drawCircle(
                                color = incomeLineColor,
                                radius = dotRadius,
                                center = Offset(x, yForCents(point.incomeCents))
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 56.dp)
                ) {
                    for (m in 1..12) {
                        Text(
                            text = "$m",
                            style = LedgerMoneyStyles.rowSecondary.copy(
                                fontSize = 10.sp,
                                fontWeight = if (m == selectedMonth) FontWeight.Bold else FontWeight.Normal
                            ),
                            color = if (m == selectedMonth) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.background,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "${selectedPoint.month}月对比 · 结余 ${formatMoney(selectedPoint.balanceCents, "¥")}",
                            style = MaterialTheme.typography.labelLarge.tabularNumbers()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "支出：${formatMoney(selectedPoint.expenseCents, "¥")}",
                                style = LedgerMoneyStyles.caption,
                                color = expenseLineColor
                            )
                            Text(
                                text = "收入：${formatMoney(selectedPoint.incomeCents, "¥")}",
                                style = LedgerMoneyStyles.caption,
                                color = incomeLineColor
                            )
                        }
                    }
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items((1..12).toList(), key = { it }) { m ->
                        FilterChip(
                            selected = selectedMonth == m,
                            onClick = { onSelectMonth(m) },
                            label = { Text("${m}月", style = MaterialTheme.typography.labelMedium) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun formatCompactCny(cents: Long): String {
    val yuan = cents / 100.0
    return when {
        yuan >= 10_000.0 -> String.format(Locale.US, "¥%.1fw", yuan / 10_000.0)
        yuan >= 1_000.0 -> String.format(Locale.US, "¥%.1fk", yuan / 1_000.0)
        else -> String.format(Locale.US, "¥%.0f", yuan)
    }
}
