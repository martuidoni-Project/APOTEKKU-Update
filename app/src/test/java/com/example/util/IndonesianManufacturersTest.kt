package com.example.util

import com.example.data.ai.InvoiceAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IndonesianManufacturersTest {

    @Test
    fun commonManufacturers_isExpandedAndHasNoNormalizedDuplicates() {
        assertTrue(MedicineMatcher.COMMON_MANUFACTURERS.size >= 80)
        val keys = MedicineMatcher.COMMON_MANUFACTURERS.map { MedicineMatcher.normalizeManufacturer(it) }
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun aliasDisambiguation_separatesIfarsFromIndofarmaAndAvoidsGenericWords() {
        // IF / IFR / IFRS must never collide with Indofarma (INAF)
        assertNotEquals(
            MedicineMatcher.normalizeManufacturer("PT Ifars"),
            MedicineMatcher.normalizeManufacturer("PT Indofarma")
        )
        assertEquals("PT Ifars", MedicineMatcher.inferManufacturer("Amoxicillin 500mg (IF)"))
        assertEquals("PT Ifars", MedicineMatcher.inferManufacturer("Paracetamol 500mg IFR"))
        assertEquals("PT Indofarma", MedicineMatcher.inferManufacturer("Paracetamol 500mg INAF"))
        assertEquals("PT Ifars", MedicineMatcher.resolveCanonicalManufacturer("IFARS"))
        assertEquals("PT Indofarma", MedicineMatcher.resolveCanonicalManufacturer("INAF"))

        // Generic word "first" must not misfire as PT First Medipharma
        assertEquals("", MedicineMatcher.inferManufacturer("First Aid Plaster"))
        assertEquals("PT First Medipharma", MedicineMatcher.inferManufacturer("Amoxicillin 500mg FMP"))
    }

    @Test
    fun inferManufacturer_recognizesExpandedIndonesianBrandsAndCanonicalizesCodes() {
        val cases = mapOf(
            "Renalyte 200ml" to "PT Pratapa Nirmala (Fahrenheit)",
            "Molagit Tablet" to "PT Molex Ayus",
            "Demacolin Sirup 60ml" to "PT Coronet Crown",
            "Counterpain Cream 30g" to "PT Taisho Pharmaceutical",
            "Betadine Antiseptic 30ml" to "PT Mahakam Beta Farma",
            "FG Troches Tablet" to "PT Meiji Indonesia",
            "Silex Sirup 100ml" to "PT Darya-Varia Laboratoria",
            "Biogesic 500mg" to "PT Darya-Varia Laboratoria",
            "Caladine Lotion 95ml" to "PT Galenium Pharmasia",
            "Vitacid Cream 0.05%" to "PT Surya Dermato Medica",
            "Erphamol 500mg" to "PT Erlimpex",
            "Dumin 500mg" to "PT Actavis Indonesia",
            "Ponstan 500mg" to "PT Pfizer Indonesia",
            "Bisolvon Extra 60ml" to "PT Sanofi Aventis",
            "Nexium 40mg" to "PT AstraZeneca Indonesia",
            "Micardis 80mg" to "PT Boehringer Ingelheim",
            "Mucosta 100mg" to "PT Otsuka Indonesia",
            "Cataflam 50mg" to "PT Novartis Indonesia",
            "Braito Original 5ml" to "PT Konimex",
            "Decadryl Expectorant 60ml" to "PT Harsen Laboratories"
        )
        for ((drugName, expectedMfg) in cases) {
            val result = MedicineMatcher.inferManufacturerWithSource(drugName)
            assertEquals("Failed for $drugName", expectedMfg, result.name)
            assertEquals("Expected brand source for $drugName", "brand", result.source)
        }

        // Unambiguous invoice short codes resolve cleanly
        assertEquals("PT Pratapa Nirmala (Fahrenheit)", MedicineMatcher.resolveCanonicalManufacturer("FHR"))
        assertEquals("PT Mahakam Beta Farma", MedicineMatcher.resolveCanonicalManufacturer("MHB"))
        assertEquals("PT Molex Ayus", MedicineMatcher.resolveCanonicalManufacturer("MLX"))
        assertEquals("PT Dexa Medica", MedicineMatcher.resolveCanonicalManufacturer("DXM"))
    }

    @Test
    fun invoiceAnalyzer_flagsAiRecognizedAndBrandInferredManufacturersWhileLeavingPrintedUnflagged() {
        val analyzer = InvoiceAnalyzer()
        val json = """
            {
              "invoiceNumber": "FAK-TEST-01",
              "supplierName": "PT Pangestu Farmindo Muliatama",
              "items": [
                {
                  "invoiceItemName": "Molagit Tablet Box",
                  "manufacturer": "PT Molex Ayus",
                  "manufacturerSource": "ai_recognized",
                  "quantity": 2,
                  "unit": "Box",
                  "buyPricePerUnit": 45000
                },
                {
                  "invoiceItemName": "Amoxicillin 500mg (IF)",
                  "manufacturer": null,
                  "quantity": 3,
                  "unit": "Box",
                  "buyPricePerUnit": 32000
                },
                {
                  "invoiceItemName": "Demacolin Tablet",
                  "manufacturer": null,
                  "quantity": 1,
                  "unit": "Box",
                  "buyPricePerUnit": 28000
                },
                {
                  "invoiceItemName": "Cefadroxil 500mg Kapsul",
                  "manufacturer": "DXM",
                  "manufacturerSource": "printed",
                  "quantity": 2,
                  "unit": "Box",
                  "buyPricePerUnit": 55000
                },
                {
                  "invoiceItemName": "Paracetamol 500mg Tablet",
                  "manufacturer": null,
                  "quantity": 5,
                  "unit": "Box",
                  "buyPricePerUnit": 15000
                }
              ]
            }
        """.trimIndent()

        val result = analyzer.parseInvoiceJson(json, existingCatalog = emptyList())
        assertEquals(5, result.items.size)

        val molagit = result.items[0]
        assertEquals("PT Molex Ayus", molagit.manufacturer)
        assertTrue(molagit.manufacturerInferred)
        assertEquals("ai_recognized", molagit.manufacturerSource)

        val amoxIf = result.items[1]
        assertEquals("PT Ifars", amoxIf.manufacturer)
        assertFalse(amoxIf.manufacturerInferred)
        assertEquals("tag", amoxIf.manufacturerSource)

        val demacolin = result.items[2]
        assertEquals("PT Coronet Crown", demacolin.manufacturer)
        assertTrue(demacolin.manufacturerInferred)
        assertEquals("brand", demacolin.manufacturerSource)

        val cefadroxil = result.items[3]
        assertEquals("PT Dexa Medica", cefadroxil.manufacturer)
        assertFalse(cefadroxil.manufacturerInferred)
        assertEquals("printed", cefadroxil.manufacturerSource)

        val genericPct = result.items[4]
        assertEquals("", genericPct.manufacturer)
        assertFalse(genericPct.manufacturerInferred)
    }
}
