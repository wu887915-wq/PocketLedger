package com.example.pocketledger

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

object CsvReportExporter {
    private const val UTF8_BOM = "\uFEFF"
    private const val CRLF = "\r\n"

    fun defaultFileName(yearMonth: YearMonthKey): String =
        "PocketLedger_${yearMonth.fileKey()}.csv"

    fun defaultYearlyFileName(year: YearKey): String =
        "PocketLedger_${year.fileKey()}.csv"

    fun formatCentsPlain(cents: Long): String {
        val negative = cents < 0L
        val absCents = if (cents == Long.MIN_VALUE) Long.MAX_VALUE else abs(cents)
        val whole = absCents / 100L
        val fraction = (absCents % 100L).toString().padStart(2, '0')
        return if (negative) "-$whole.$fraction" else "$whole.$fraction"
    }

    fun escapeCsvField(value: String): String {
        val needsQuotes = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuotes) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }

    fun buildMonthlyCsv(
        report: MonthlyReport,
        latestRates: Map<String, Double>,
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val sb = StringBuilder()
        sb.append(UTF8_BOM)
        sb.appendTransactionTable(report.transactions, latestRates, timeZone)

        sb.append(CRLF)
        sb.appendCsvRow("月度汇总", report.yearMonth.displayLabel())
        sb.appendCsvRow("总支出(CNY)", formatCentsPlain(report.totalExpenseCents))
        sb.appendCsvRow("总收入(CNY)", formatCentsPlain(report.totalIncomeCents))
        sb.appendCsvRow("月度结余(CNY)", formatCentsPlain(report.balanceCents))
        sb.appendCsvRow("账单笔数", report.transactions.size.toString())

        sb.appendCategorySections(report.expenseCategories, report.incomeCategories)
        return sb.toString()
    }

    fun buildYearlyCsv(
        report: YearlyReport,
        latestRates: Map<String, Double>,
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val sb = StringBuilder()
        sb.append(UTF8_BOM)
        sb.appendTransactionTable(report.transactions, latestRates, timeZone)

        sb.append(CRLF)
        sb.appendCsvRow("年度汇总", report.year.displayLabel())
        sb.appendCsvRow("总支出(CNY)", formatCentsPlain(report.totalExpenseCents))
        sb.appendCsvRow("总收入(CNY)", formatCentsPlain(report.totalIncomeCents))
        sb.appendCsvRow("年度结余(CNY)", formatCentsPlain(report.balanceCents))
        sb.appendCsvRow("账单笔数", report.transactions.size.toString())

        sb.append(CRLF)
        sb.appendCsvRow("月度收支趋势", "支出(CNY)", "收入(CNY)", "结余(CNY)")
        for (point in report.monthlyTrends) {
            sb.appendCsvRow(
                "${point.month}月",
                formatCentsPlain(point.expenseCents),
                formatCentsPlain(point.incomeCents),
                formatCentsPlain(point.balanceCents)
            )
        }

        sb.appendCategorySections(report.expenseCategories, report.incomeCategories)
        return sb.toString()
    }

    suspend fun writeCsvToUri(
        context: Context,
        uri: Uri,
        csvContent: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val stream = context.contentResolver.openOutputStream(uri, "wt")
                ?: context.contentResolver.openOutputStream(uri)
                ?: error("无法打开导出文件")
            stream.use { out ->
                out.write(csvContent.toByteArray(Charsets.UTF_8))
                out.flush()
            }
        }
    }

    private fun StringBuilder.appendTransactionTable(
        transactions: List<Transaction>,
        latestRates: Map<String, Double>,
        timeZone: TimeZone
    ) {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply {
            this.timeZone = timeZone
        }
        appendCsvRow(
            "日期时间",
            "类型",
            "分类",
            "原币种",
            "原币种金额",
            "折算汇率(->CNY)",
            "汇率状态",
            "折合人民币(CNY)",
            "备注"
        )

        for (tx in transactions) {
            val effectiveRate = tx.effectiveRate(latestRates)
            val baseCents = tx.effectiveBaseAmountInCents(latestRates)
            val typeLabel = if (tx.type == TransactionType.EXPENSE) "支出" else "收入"
            val statusLabel = when {
                tx.currency == BASE_CURRENCY_CODE -> "基准币种"
                tx.rateStatus == RateStatus.ESTIMATED -> "实时预估"
                else -> "已锁定"
            }

            appendCsvRow(
                dateFormat.format(Date(tx.timestamp)),
                typeLabel,
                tx.category,
                tx.currency,
                formatCentsPlain(tx.amountInCents),
                String.format(Locale.US, "%.4f", effectiveRate),
                statusLabel,
                formatCentsPlain(baseCents),
                tx.note
            )
        }
    }

    private fun StringBuilder.appendCategorySections(
        expenseCategories: List<CategoryStat>,
        incomeCategories: List<CategoryStat>
    ) {
        if (expenseCategories.isNotEmpty()) {
            append(CRLF)
            appendCsvRow("支出分类统计", "笔数", "折合人民币(CNY)", "占比")
            for (stat in expenseCategories) {
                appendCsvRow(
                    stat.category,
                    stat.count.toString(),
                    formatCentsPlain(stat.amountInCents),
                    String.format(Locale.US, "%.1f%%", stat.percentage)
                )
            }
        }

        if (incomeCategories.isNotEmpty()) {
            append(CRLF)
            appendCsvRow("收入分类统计", "笔数", "折合人民币(CNY)", "占比")
            for (stat in incomeCategories) {
                appendCsvRow(
                    stat.category,
                    stat.count.toString(),
                    formatCentsPlain(stat.amountInCents),
                    String.format(Locale.US, "%.1f%%", stat.percentage)
                )
            }
        }
    }

    private fun StringBuilder.appendCsvRow(vararg fields: String) {
        fields.forEachIndexed { index, field ->
            if (index > 0) append(',')
            append(escapeCsvField(field))
        }
        append(CRLF)
    }
}
