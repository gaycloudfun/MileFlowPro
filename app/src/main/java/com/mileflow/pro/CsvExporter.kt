package com.mileflow.pro

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Generates separate CSV files for Schedule C expenses, business mileage logs,
 * and gross earnings for a given tax year, then shares them via Android's share sheet.
 */
object CsvExporter {

    private val isoTimestampFormatter: DateTimeFormatter = DateTimeFormatter.ISO_OFFSET_DATE_TIME

    fun exportAndShare(
        context: Context,
        expenses: List<ExpenseEntity>,
        mileageLogs: List<MileageLogEntity>,
        earnings: List<EarningsEntity>,
        year: Int = 2026
    ) {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }

        val expensesFile = File(exportDir, "mileflow_expenses_${year}.csv").apply {
            writeText(buildExpensesCsv(expenses.filter { TaxEngine.isInYear(it.timestamp, year) }))
        }
        val mileageFile = File(exportDir, "mileflow_mileage_${year}.csv").apply {
            writeText(buildMileageCsv(mileageLogs.filter { TaxEngine.isInYear(it.timestamp, year) }))
        }
        val earningsFile = File(exportDir, "mileflow_earnings_${year}.csv").apply {
            writeText(buildEarningsCsv(earnings.filter { TaxEngine.isInYear(it.tripCompletionTimestamp, year) }))
        }

        val authority = "${context.packageName}.fileprovider"
        val uris = arrayListOf<Uri>(
            FileProvider.getUriForFile(context, authority, expensesFile),
            FileProvider.getUriForFile(context, authority, mileageFile),
            FileProvider.getUriForFile(context, authority, earningsFile)
        )

        val shareIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "text/csv"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            putExtra(Intent.EXTRA_SUBJECT, "MileFlow Pro $year Tax Export (CSVs)")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        val chooser = Intent.createChooser(shareIntent, "Export MileFlow Pro $year CSVs").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    internal fun buildExpensesCsv(expenses: List<ExpenseEntity>): String {
        return buildString {
            appendLine("id,timestamp,amount,category,irs_bucket,vendor,platform_tag,receipt_uri")
            expenses.forEach { e ->
                append(e.id).append(',')
                append(csvCell(formatTimestamp(e.timestamp))).append(',')
                append(String.format(Locale.US, "%.2f", e.amount)).append(',')
                append(csvCell(e.category)).append(',')
                append(csvCell(e.irsBucket.name)).append(',')
                append(csvCell(e.vendor)).append(',')
                append(csvCell(e.platformTag.displayName)).append(',')
                append(csvCell(e.receiptUri.orEmpty()))
                appendLine()
            }
        }
    }

    internal fun buildMileageCsv(logs: List<MileageLogEntity>): String {
        return buildString {
            appendLine("id,timestamp,ended_at,miles,rate_period,platform_tag,notes")
            logs.forEach { m ->
                append(m.id).append(',')
                append(csvCell(formatTimestamp(m.timestamp))).append(',')
                append(csvCell(m.endedAtMillis?.let { formatTimestamp(it) }.orEmpty())).append(',')
                append(String.format(Locale.US, "%.2f", m.miles)).append(',')
                append(csvCell(m.period.name)).append(',')
                append(csvCell(m.platformTag.displayName)).append(',')
                append(csvCell(m.notes.orEmpty()))
                appendLine()
            }
        }
    }

    internal fun buildEarningsCsv(earnings: List<EarningsEntity>): String {
        return buildString {
            appendLine("id,trip_completion_timestamp,gross_amount,platform_tag,notes")
            earnings.forEach { g ->
                append(g.id).append(',')
                append(csvCell(formatTimestamp(g.tripCompletionTimestamp))).append(',')
                append(String.format(Locale.US, "%.2f", g.grossAmount)).append(',')
                append(csvCell(g.platformTag.displayName)).append(',')
                append(csvCell(g.notes.orEmpty()))
                appendLine()
            }
        }
    }

    private fun formatTimestamp(epochMillis: Long): String {
        return Instant.ofEpochMilli(epochMillis)
            .atZone(BenefitWeekHelper.CALIFORNIA_ZONE)
            .format(isoTimestampFormatter)
    }

    private fun csvCell(value: String): String {
        val escaped = value.replace("\"", "\"\"")
        return "\"$escaped\""
    }
}
