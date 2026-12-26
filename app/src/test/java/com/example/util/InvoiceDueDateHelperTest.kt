package com.example.util

import com.example.data.remote.InvoiceArchiveRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class InvoiceDueDateHelperTest {

    private fun localDayMillis(year: Int, month1Based: Int, day: Int, hour: Int = 10): Long {
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month1Based - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun paidInvoiceAlwaysReturnsPaidStatus() {
        val now = localDayMillis(2026, 12, 26)
        val result = InvoiceDueDateHelper.evaluate(
            dueDateIso = "2026-12-01",
            isPaid = true,
            nowMillis = now
        )
        assertEquals(InvoiceDueStatus.PAID, result.status)
        assertEquals("Lunas", result.badgeLabel)
    }

    @Test
    fun overdueAndDueSoonAndUpcomingAreClassifiedCorrectly() {
        val now = localDayMillis(2026, 12, 26)

        val overdue = InvoiceDueDateHelper.evaluate("2026-12-23", isPaid = false, nowMillis = now)
        assertEquals(InvoiceDueStatus.OVERDUE, overdue.status)
        assertEquals(-3, overdue.daysUntilDue)
        assertEquals("Lewat 3 hari", overdue.badgeLabel)

        val dueToday = InvoiceDueDateHelper.evaluate("2026-12-26", isPaid = false, nowMillis = now)
        assertEquals(InvoiceDueStatus.DUE_SOON, dueToday.status)
        assertEquals(0, dueToday.daysUntilDue)

        val dueInFiveDays = InvoiceDueDateHelper.evaluate("2026-12-31", isPaid = false, nowMillis = now)
        assertEquals(InvoiceDueStatus.DUE_SOON, dueInFiveDays.status)
        assertEquals(5, dueInFiveDays.daysUntilDue)

        val upcoming = InvoiceDueDateHelper.evaluate("2027-01-15", isPaid = false, nowMillis = now)
        assertEquals(InvoiceDueStatus.UPCOMING, upcoming.status)
        assertEquals(20, upcoming.daysUntilDue)
    }

    @Test
    fun supplierDueMapAggregatesUnpaidOnly() {
        val now = localDayMillis(2026, 12, 26)
        val invoices = listOf(
            InvoiceArchiveRecord(id = "1", supplierName = "PT Kimia Farma", dueDateIso = "2026-12-20", isPaid = false),
            InvoiceArchiveRecord(id = "2", supplierName = "PT. Kimia Farma", dueDateIso = "2026-12-28", isPaid = false),
            InvoiceArchiveRecord(id = "3", supplierName = "pt kimia farma", dueDateIso = "2026-12-01", isPaid = true),
            InvoiceArchiveRecord(id = "4", supplierName = "PT Mensa", dueDateIso = "2027-02-01", isPaid = false)
        )
        val map = InvoiceDueDateHelper.buildSupplierDueMap(invoices, nowMillis = now)
        val kfKey = MedicineMatcher.normalizeSupplierKey("PT Kimia Farma")
        val mensaKey = MedicineMatcher.normalizeSupplierKey("PT Mensa")

        assertEquals(1, map[kfKey]?.overdueCount)
        assertEquals(1, map[kfKey]?.dueSoonCount)
        assertEquals(2, map[kfKey]?.alertCount)
        assertEquals(0, map[mensaKey]?.alertCount)
        assertEquals(1, map[mensaKey]?.unpaidCount)
    }

    @Test
    fun dailyAlertSchedulerSchedulesNextFutureMorning() {
        val evening = localDayMillis(2026, 12, 26, hour = 20)
        val trigger = DailyAlertScheduler.nextMorningTriggerMillis(evening)
        assertTrue(trigger > evening)
        val cal = Calendar.getInstance().apply { timeInMillis = trigger }
        assertEquals(27, cal.get(Calendar.DAY_OF_MONTH))
        assertEquals(8, cal.get(Calendar.HOUR_OF_DAY))
    }
}
