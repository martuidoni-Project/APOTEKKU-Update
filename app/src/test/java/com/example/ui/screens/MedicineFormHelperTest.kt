package com.example.ui.screens

import com.example.data.remote.Medicine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class MedicineFormHelperTest {

    @Test
    fun maxDayOfMonth_handlesLeapYearsAndLongMonths() {
        assertEquals(31, MedicineFormHelper.maxDayOfMonth(2027, 1))
        assertEquals(28, MedicineFormHelper.maxDayOfMonth(2027, 2))
        assertEquals(29, MedicineFormHelper.maxDayOfMonth(2028, 2))
        assertEquals(30, MedicineFormHelper.maxDayOfMonth(2027, 4))
        assertEquals(31, MedicineFormHelper.maxDayOfMonth(2027, 12))
    }

    @Test
    fun parseValidatedExpiryMillis_preservesDays29Through31AndRejectsInvalidDates() {
        val dec31 = MedicineFormHelper.parseValidatedExpiryMillis("31", "12", "2027")
        assertNotNull(dec31)
        val cal = Calendar.getInstance().apply { timeInMillis = dec31!! }
        assertEquals(31, cal.get(Calendar.DAY_OF_MONTH))
        assertEquals(11, cal.get(Calendar.MONTH))
        assertEquals(2027, cal.get(Calendar.YEAR))

        val apr30 = MedicineFormHelper.parseValidatedExpiryMillis("30", "4", "2027")
        assertNotNull(apr30)
        assertEquals(30, Calendar.getInstance().apply { timeInMillis = apr30!! }.get(Calendar.DAY_OF_MONTH))

        val leapFeb29 = MedicineFormHelper.parseValidatedExpiryMillis("29", "2", "2028")
        assertNotNull(leapFeb29)

        assertNull(MedicineFormHelper.parseValidatedExpiryMillis("29", "2", "2027"))
        assertNull(MedicineFormHelper.parseValidatedExpiryMillis("31", "4", "2027"))
        assertNull(MedicineFormHelper.parseValidatedExpiryMillis("15", "13", "2027"))
        assertNull(MedicineFormHelper.parseValidatedExpiryMillis("", "12", "2027"))
        assertNull(MedicineFormHelper.parseValidatedExpiryMillis("15", "12", "2020"))
    }

    @Test
    fun utcPickerRoundTrip_matchesExactDate() {
        val utcMillis = MedicineFormHelper.localYmdToUtcPickerMillis(2028, 2, 29)
        val (y, m, d) = MedicineFormHelper.utcPickerMillisToYmd(utcMillis)
        assertEquals(Triple(2028, 2, 29), Triple(y, m, d))
    }

    @Test
    fun defaultAutoBatchCode_usesCurrentYearMonth() {
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 19, 10, 0, 0)
        }
        assertEquals("BCH-2612", MedicineFormHelper.defaultAutoBatchCode(cal.timeInMillis))
    }

    @Test
    fun findDuplicateMedicine_detectsBarcodeExactAndFuzzyMatches() {
        val catalog = listOf(
            Medicine(id = "m1", barcode = "8991234567890", name = "Amoxicillin 500mg", stock = 12, unit = "Box"),
            Medicine(id = "m2", barcode = "8999999999999", name = "Paracetamol 500mg", stock = 5, unit = "Strip")
        )

        val barcodeDup = MedicineFormHelper.findDuplicateMedicine("", "8991234567890", catalog)
        assertEquals("m1", barcodeDup?.medicine?.id)

        val exactDup = MedicineFormHelper.findDuplicateMedicine("amoxicillin 500mg", "", catalog)
        assertEquals("m1", exactDup?.medicine?.id)

        val fuzzyDup = MedicineFormHelper.findDuplicateMedicine("Paracetamol 500 mg", "", catalog)
        assertEquals("m2", fuzzyDup?.medicine?.id)

        val excluded = MedicineFormHelper.findDuplicateMedicine("Amoxicillin 500mg", "8991234567890", catalog, excludeId = "m1")
        assertNull(excluded)

        val unique = MedicineFormHelper.findDuplicateMedicine("Ibuprofen 400mg", "8990000111222", catalog)
        assertNull(unique)
    }

    @Test
    fun missingFieldHints_listsOnlyUnfilledRequiredFields() {
        val validDate = MedicineFormHelper.parseValidatedExpiryMillis("31", "12", "2027")
        assertTrue(MedicineFormHelper.missingFieldHints("OBH Combi", "5", validDate).isEmpty())
        assertEquals(
            listOf("Nama Obat", "Stok Total", "Tanggal ED valid"),
            MedicineFormHelper.missingFieldHints("", "", null)
        )
        assertEquals(
            listOf("Tanggal ED valid"),
            MedicineFormHelper.missingFieldHints("OBH Combi", "5", null)
        )
    }
}
