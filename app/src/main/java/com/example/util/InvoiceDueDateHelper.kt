package com.example.util

import com.example.data.remote.InvoiceArchiveRecord
import java.util.Calendar
import java.util.Locale

enum class InvoiceDueStatus {
    PAID,
    OVERDUE,
    DUE_SOON,
    UPCOMING,
    NO_DUE_DATE
}

data class InvoiceDueInfo(
    val status: InvoiceDueStatus,
    val daysUntilDue: Int?,
    val badgeLabel: String
)

object InvoiceDueDateHelper {

    const val DUE_SOON_WINDOW_DAYS = 7

    fun parseIsoDateToDayStartMillis(rawDate: String): Long? {
        val clean = rawDate.trim()
        if (clean.isEmpty()) return null
        val isoRegex = Regex("""^(\d{4})-(\d{1,2})-(\d{1,2})""")
        val dmyRegex = Regex("""^(\d{1,2})[/\-](\d{1,2})[/\-](\d{4})$""")

        val (year, month, day) = when {
            isoRegex.containsMatchIn(clean) -> {
                val m = isoRegex.find(clean) ?: return null
                Triple(
                    m.groupValues[1].toIntOrNull() ?: return null,
                    m.groupValues[2].toIntOrNull() ?: return null,
                    m.groupValues[3].toIntOrNull() ?: return null
                )
            }
            dmyRegex.matches(clean) -> {
                val m = dmyRegex.find(clean) ?: return null
                Triple(
                    m.groupValues[3].toIntOrNull() ?: return null,
                    m.groupValues[2].toIntOrNull() ?: return null,
                    m.groupValues[1].toIntOrNull() ?: return null
                )
            }
            else -> return null
        }

        if (month !in 1..12 || day !in 1..31 || year !in 2000..2100) return null

        val cal = Calendar.getInstance().apply {
            isLenient = false
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return runCatching { cal.timeInMillis }.getOrNull()
    }

    fun startOfTodayMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        return Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun daysBetweenDayStarts(todayStartMillis: Long, dueStartMillis: Long): Int {
        val diffMs = dueStartMillis - todayStartMillis
        val oneDayMs = 86_400_000L
        return if (diffMs >= 0L) {
            ((diffMs + oneDayMs / 2) / oneDayMs).toInt()
        } else {
            ((diffMs - oneDayMs / 2) / oneDayMs).toInt()
        }
    }

    fun evaluate(
        dueDateIso: String,
        isPaid: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ): InvoiceDueInfo {
        if (isPaid) {
            return InvoiceDueInfo(
                status = InvoiceDueStatus.PAID,
                daysUntilDue = null,
                badgeLabel = "Lunas"
            )
        }
        val dueStart = parseIsoDateToDayStartMillis(dueDateIso)
            ?: return InvoiceDueInfo(
                status = InvoiceDueStatus.NO_DUE_DATE,
                daysUntilDue = null,
                badgeLabel = "Belum Lunas"
            )

        val todayStart = startOfTodayMillis(nowMillis)
        val days = daysBetweenDayStarts(todayStart, dueStart)
        return when {
            days < 0 -> InvoiceDueInfo(
                status = InvoiceDueStatus.OVERDUE,
                daysUntilDue = days,
                badgeLabel = "Lewat ${-days} hari"
            )
            days == 0 -> InvoiceDueInfo(
                status = InvoiceDueStatus.DUE_SOON,
                daysUntilDue = 0,
                badgeLabel = "Jatuh tempo hari ini"
            )
            days <= DUE_SOON_WINDOW_DAYS -> InvoiceDueInfo(
                status = InvoiceDueStatus.DUE_SOON,
                daysUntilDue = days,
                badgeLabel = "H-$days jatuh tempo"
            )
            else -> InvoiceDueInfo(
                status = InvoiceDueStatus.UPCOMING,
                daysUntilDue = days,
                badgeLabel = "H-$days"
            )
        }
    }

    fun evaluate(
        invoice: InvoiceArchiveRecord,
        nowMillis: Long = System.currentTimeMillis()
    ): InvoiceDueInfo = evaluate(invoice.dueDateIso, invoice.isPaid, nowMillis)

    data class SupplierDueSummary(
        val overdueCount: Int = 0,
        val dueSoonCount: Int = 0,
        val unpaidCount: Int = 0
    ) {
        val alertCount: Int get() = overdueCount + dueSoonCount
    }

    fun buildSupplierDueMap(
        invoices: List<InvoiceArchiveRecord>,
        nowMillis: Long = System.currentTimeMillis()
    ): Map<String, SupplierDueSummary> {
        val grouped = HashMap<String, MutableList<InvoiceDueInfo>>()
        for (inv in invoices) {
            if (inv.isPaid) continue
            val supKey = MedicineMatcher.normalizeSupplierKey(inv.supplierName)
                .ifBlank { inv.supplierName.trim().lowercase(Locale.ROOT) }
            if (supKey.isBlank()) continue
            grouped.getOrPut(supKey) { mutableListOf() }.add(evaluate(inv, nowMillis))
        }
        return grouped.mapValues { (_, list) ->
            SupplierDueSummary(
                overdueCount = list.count { it.status == InvoiceDueStatus.OVERDUE },
                dueSoonCount = list.count { it.status == InvoiceDueStatus.DUE_SOON },
                unpaidCount = list.size
            )
        }
    }
}
