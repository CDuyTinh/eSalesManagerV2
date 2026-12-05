package com.tinhcd.myesalesmanager.feature.report

import android.content.Context
import android.content.Intent
import android.content.res.Resources
import androidx.compose.ui.res.stringResource
import androidx.core.content.FileProvider
import com.tinhcd.myesalesmanager.R
import com.tinhcd.myesalesmanager.core.ui.formatDateTime
import com.tinhcd.myesalesmanager.domain.model.ActivitiesReport
import com.tinhcd.myesalesmanager.domain.model.OrdersReport
import com.tinhcd.myesalesmanager.domain.model.ReportData
import com.tinhcd.myesalesmanager.domain.model.ReportKind
import com.tinhcd.myesalesmanager.domain.model.ReportPeriod
import com.tinhcd.myesalesmanager.domain.model.SalesReport
import com.tinhcd.myesalesmanager.domain.model.SkuReport
import com.tinhcd.myesalesmanager.domain.model.TrackingReport
import com.tinhcd.myesalesmanager.domain.model.TradeReport
import com.tinhcd.myesalesmanager.domain.model.TrainingReport
import com.tinhcd.myesalesmanager.domain.model.WorkReport
import com.tinhcd.myesalesmanager.feature.common.title
import com.tinhcd.myesalesmanager.feature.common.titleRes
import java.io.File

/**
 * The report's main table, header first — what a manager pastes into a
 * spreadsheet or sends up the line. Amounts stay plain numbers so the
 * spreadsheet can add them up.
 */
fun ReportData.table(res: Resources): List<List<String>> = when (this) {
    is ActivitiesReport -> listOf(
        res.getStringArray(R.array.csv_activities).toList(),
    ) + rows.map {
        listOf(
            it.salesperson?.name.orEmpty(), it.customerCode, it.customerName, res.getString(if (it.planned) R.string.csv_yes else R.string.csv_no),
            it.status, formatDateTime(it.checkInAt), formatDateTime(it.checkOutAt), it.minutes?.toString().orEmpty(),
            it.orderAmount.toString(),
        )
    }
    is SalesReport -> listOf(res.getStringArray(R.array.csv_sales).toList()) +
        members.map { listOf(it.code, it.name, it.orders.toString(), it.revenue.toString(), it.target?.toString().orEmpty()) }
    is OrdersReport -> listOf(res.getStringArray(R.array.csv_orders).toList()) +
        items.map {
            listOf(
                it.orderNo, it.orderDate, it.salesperson?.name.orEmpty(), it.customerCode, it.customerName, it.status,
                it.lineCount.toString(), it.totalAmount.toString(),
            )
        }
    is SkuReport -> listOf(res.getStringArray(R.array.csv_sku).toList()) +
        items.map {
            listOf(
                it.code, it.name, it.uom, it.qtyConfirmed.toString(), it.qtyPending.toString(), it.qtyTotal.toString(),
                it.amountTotal.toString(),
            )
        }
    is TradeReport -> listOf(res.getStringArray(R.array.csv_trade).toList()) +
        items.map {
            listOf(
                it.kind, it.salesperson?.name.orEmpty(), it.registeredAt, it.status, it.portion.toString(), it.customerCode,
                it.customerName, "${it.programCode} – ${it.programName}", it.levelName.orEmpty(),
            )
        }
    is WorkReport -> listOf(res.getStringArray(R.array.csv_work).toList()) +
        items.map {
            listOf(
                it.salesperson?.name.orEmpty(), it.content, it.categoryName, it.status, formatDateTime(it.fromAt),
                formatDateTime(it.toAt), it.objectCount.toString(), it.outcome.orEmpty(),
            )
        }
    is TrainingReport -> listOf(res.getStringArray(R.array.csv_training).toList()) +
        members.map {
            listOf(it.code, it.name, it.plans.toString(), it.trained.toString(), it.untrained.toString(), it.score?.toString().orEmpty())
        }
    is TrackingReport -> listOf(res.getStringArray(R.array.csv_tracking).toList()) +
        members.map {
            listOf(
                it.code, it.name, formatDateTime(it.clockIn), formatDateTime(it.clockOut), it.planned.toString(),
                it.visited.toString(), it.orders.toString(), it.revenue.toString(), it.batteryPct?.toString().orEmpty(),
            )
        }
}

/** RFC 4180: quote every cell, double the quotes inside. */
private fun csv(rows: List<List<String>>): String =
    rows.joinToString("\r\n") { row -> row.joinToString(",") { "\"" + it.replace("\"", "\"\"") + "\"" } }

/**
 * Writes the report as CSV and opens the share sheet (Zalo, mail, Drive…).
 * The byte-order mark is what makes Excel read the Vietnamese as UTF-8.
 */
fun shareReport(context: Context, kind: ReportKind, period: ReportPeriod, data: ReportData) {
    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
    val span = if (period.from == period.to) period.from else "${period.from}_${period.to}"
    val file = File(dir, "bao-cao-${kind.code}-$span.csv")
    file.writeText("\uFEFF" + csv(data.table(context.resources)), Charsets.UTF_8)

    val uri = FileProvider.getUriForFile(context, "${context.packageName}.photos", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/csv")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_SUBJECT, "${context.getString(kind.titleRes())} ($span)")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, context.getString(R.string.share_report)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
