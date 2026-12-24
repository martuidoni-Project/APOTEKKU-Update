package com.example

import com.example.data.remote.Medicine
import com.example.util.ExpiryStatus
import com.example.util.Formatters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class ExampleUnitTest {

    @Test
    fun `rupiah formatting outputs Indonesian grouping`() {
        assertEquals("Rp 28.000", Formatters.formatRupiah(28_000L))
        assertEquals("Rp 0", Formatters.formatRupiah(0L))
        assertEquals("1,5jt", Formatters.formatCompactRupiah(1_500_000L))
    }

    @Test
    fun `expiry status classifies expired critical warning and safe`() {
        val now = 1_750_000_000_000L
        assertEquals(ExpiryStatus.EXPIRED, Formatters.getExpiryStatus(now - TimeUnit.DAYS.toMillis(2), now))
        assertEquals(ExpiryStatus.CRITICAL_30, Formatters.getExpiryStatus(now + TimeUnit.DAYS.toMillis(15), now))
        assertEquals(ExpiryStatus.WARNING_90, Formatters.getExpiryStatus(now + TimeUnit.DAYS.toMillis(60), now))
        assertEquals(ExpiryStatus.SAFE, Formatters.getExpiryStatus(now + TimeUnit.DAYS.toMillis(180), now))
    }

    @Test
    fun `warehouse medicine asset valuation and low stock threshold check`() {
        val med = Medicine(
            id = "med_pcm_500",
            warehouseId = "wh_test",
            memberUids = listOf("uid_test"),
            barcode = "8992761001011",
            name = "Paracetamol 500mg",
            genericName = "Acetaminophen",
            category = "Analgesik",
            unit = "Box",
            rackLocation = "Rak A-01",
            buyPrice = 28_000L,
            stock = 12,
            minStock = 15,
            batchNumber = "PCM-2604A",
            supplierName = "PT Kimia Farma Trading",
            expiryDateMillis = System.currentTimeMillis() + TimeUnit.DAYS.toMillis(120),
            updatedByUid = "uid_test"
        )
        assertEquals(336_000L, med.buyPrice * med.stock)
        assertTrue(med.stock <= med.minStock)
    }

    @Test
    fun `invoice iso date parser handles valid and blank dates`() {
        val parsed = com.example.data.ai.InvoiceAnalyzer.parseIsoDateToMillis("2027-06-15")
        assertTrue(parsed != null && parsed > 0L)
        assertEquals(null, com.example.data.ai.InvoiceAnalyzer.parseIsoDateToMillis(null))
        assertEquals(null, com.example.data.ai.InvoiceAnalyzer.parseIsoDateToMillis("invalid-date"))
    }

    @Test
    fun `medicine matcher deduplicates different PBF abbreviations with same manufacturer`() {
        val catalog = listOf(
            Medicine(
                id = "med_pct_kf",
                name = "Paracetamol 500mg",
                genericName = "Acetaminophen",
                supplierName = "PT Kimia Farma Trading",
                manufacturer = "PT Kimia Farma"
            ),
            Medicine(
                id = "med_sanmol_forte",
                name = "Sanmol Forte 650mg",
                genericName = "Paracetamol 650mg",
                supplierName = "PT Bina San Prima",
                manufacturer = "PT Sanbe Farma"
            )
        )

        // Different PBF writes "PCT 500 TAB (KF)" -> matches existing Kimia Farma Paracetamol 500mg
        val match1 = com.example.util.MedicineMatcher.findBestMatch(
            invoiceItemName = "PCT 500 TAB (KF)",
            invoiceManufacturer = "Kimia Farma",
            catalog = catalog
        )
        assertEquals("med_pct_kf", match1?.id)

        // Different PBF writes "SANMOL FORTE TAB 650 MG SANBE" -> matches existing Sanmol Forte 650mg
        val match2 = com.example.util.MedicineMatcher.findBestMatch(
            invoiceItemName = "SANMOL FORTE TAB 650 MG",
            invoiceManufacturer = "Sanbe Farma",
            catalog = catalog
        )
        assertEquals("med_sanmol_forte", match2?.id)

        // Different manufacturer ("Hexpharm") must NOT merge into Kimia Farma SKU
        val diffFactory = com.example.util.MedicineMatcher.findBestMatch(
            invoiceItemName = "PARACETAMOL 500MG TAB",
            invoiceManufacturer = "PT Hexpharm Jaya",
            catalog = catalog
        )
        assertEquals(null, diffFactory)

        // Different dosage ("500mg" vs "650mg") must NOT merge into Sanmol Forte 650mg
        val diffDosage = com.example.util.MedicineMatcher.findBestMatch(
            invoiceItemName = "SANMOL 500MG TAB",
            invoiceManufacturer = "PT Sanbe Farma",
            catalog = catalog
        )
        assertEquals(null, diffDosage)
    }

    @Test
    fun `medicine matcher formats uppercase invoice names cleanly`() {
        assertEquals(
            "Amoxicillin 500mg Kaplet",
            com.example.util.MedicineMatcher.formatCleanDisplayName("AMOXICILLIN 500MG KAPLET")
        )
        assertEquals(
            "OBH Combi 100ml",
            com.example.util.MedicineMatcher.formatCleanDisplayName("OBH COMBI 100ML")
        )
    }

    @Test
    fun `adding new batch preserves old batch and keeps earliest batch as FEFO primary`() {
        val now = 1_750_000_000_000L
        val oldExpiry = now + TimeUnit.DAYS.toMillis(45)
        val newExpiry = now + TimeUnit.DAYS.toMillis(365)

        // Legacy medicine (empty batches list) receives a new incoming batch
        val med = Medicine(
            id = "med_amox",
            name = "Amoxicillin 500mg",
            stock = 10,
            batchNumber = "AMX-LAMA",
            expiryDateMillis = oldExpiry
        )

        val added = com.example.util.BatchFefoHelper.addStockToBatches(
            medicine = med,
            addQty = 20,
            incomingBatchNumber = "AMX-BARU",
            incomingExpiryMillis = newExpiry
        )

        assertEquals(30, added.totalStock)
        assertEquals(2, added.batches.size)
        assertEquals("AMX-LAMA", added.primaryBatchNumber)
        assertEquals(oldExpiry, added.primaryExpiryMillis)
        assertEquals("AMX-BARU", added.affectedBatchNumber)
    }

    @Test
    fun `FEFO deduction drains earliest batch first and promotes next batch`() {
        val now = 1_750_000_000_000L
        val exp1 = now + TimeUnit.DAYS.toMillis(20)
        val exp2 = now + TimeUnit.DAYS.toMillis(200)
        val med = Medicine(
            id = "med_pcm",
            name = "Paracetamol 500mg",
            stock = 15,
            batchNumber = "PCM-01",
            expiryDateMillis = exp1,
            batches = listOf(
                com.example.data.remote.MedicineBatch("PCM-02", exp2, 10),
                com.example.data.remote.MedicineBatch("PCM-01", exp1, 5)
            )
        )

        val deducted = com.example.util.BatchFefoHelper.deductFefo(med, 7)

        assertEquals(8, deducted.totalStock)
        assertEquals(-7, deducted.actualDelta)
        assertEquals(1, deducted.batches.size)
        assertEquals("PCM-02", deducted.primaryBatchNumber)
        assertEquals(exp2, deducted.primaryExpiryMillis)
        assertEquals("PCM-01 (-5), PCM-02 (-2)", deducted.movementBatchLabel)
    }

    @Test
    fun `withdrawing expired batch leaves newer safe batches untouched`() {
        val now = 1_750_000_000_000L
        val expiredMillis = now - TimeUnit.DAYS.toMillis(5)
        val safeMillis = now + TimeUnit.DAYS.toMillis(300)
        val med = Medicine(
            id = "med_ant",
            name = "Antasida Syrup",
            stock = 24,
            batchNumber = "ANT-EXP",
            expiryDateMillis = expiredMillis,
            batches = listOf(
                com.example.data.remote.MedicineBatch("ANT-EXP", expiredMillis, 4),
                com.example.data.remote.MedicineBatch("ANT-NEW", safeMillis, 20)
            )
        )

        val withdrawn = com.example.util.BatchFefoHelper.withdrawSpecificBatch(
            medicine = med,
            targetBatchNumber = "ANT-EXP",
            targetExpiryMillis = expiredMillis
        )

        assertEquals(4, withdrawn.withdrawnQty)
        assertEquals(20, withdrawn.totalStock)
        assertEquals(1, withdrawn.batches.size)
        assertEquals("ANT-NEW", withdrawn.primaryBatchNumber)
        assertEquals(safeMillis, withdrawn.primaryExpiryMillis)
    }

    @Test
    fun `pharmacy category inference maps drugs to Tablet Kapsul, Sirup, Tetes, and Salep`() {
        assertEquals(
            "Tablet/Kapsul",
            com.example.util.BatchFefoHelper.inferCategory("Amoxicillin 500mg Kaplet")
        )
        assertEquals(
            "Sirup",
            com.example.util.BatchFefoHelper.inferCategory("Cefixime Dry Syrup 60ml")
        )
        assertEquals(
            "Sirup",
            com.example.util.BatchFefoHelper.inferCategory("Antasida Doen Sirup 60ml")
        )
        assertEquals(
            "Tetes",
            com.example.util.BatchFefoHelper.inferCategory("Sanmol Drops 15ml")
        )
        assertEquals(
            "Tetes",
            com.example.util.BatchFefoHelper.inferCategory("Insto Tetes Mata 7.5ml")
        )
        assertEquals(
            "Tetes",
            com.example.util.BatchFefoHelper.inferCategory("Cendo Xitrol Tetes Mata")
        )
        assertEquals(
            "Salep",
            com.example.util.BatchFefoHelper.inferCategory("Chloramphenicol Salep Kulit 5g")
        )
        assertEquals(
            "Salep",
            com.example.util.BatchFefoHelper.inferCategory("Betamethasone 0.1% Cream 5g")
        )
        assertEquals(
            "Salep",
            com.example.util.BatchFefoHelper.inferCategory("Bioplacenton Gel 15g")
        )
        assertEquals(
            "Salep",
            com.example.util.BatchFefoHelper.inferCategory("Cendo Xitrol Salep Mata 3.5g")
        )
        assertEquals(
            "Tablet/Kapsul",
            com.example.util.BatchFefoHelper.inferCategory("Pelindung Lambung Antasida Tablet")
        )
        assertEquals(
            "Tablet/Kapsul",
            com.example.util.BatchFefoHelper.normalizeCategory("Antibiotik Tablet", "Amoxicillin 500mg")
        )
        assertEquals(
            "Sirup",
            com.example.util.BatchFefoHelper.normalizeCategory("Obat Batuk Pilek Sirup", "OBH Combi")
        )
        assertEquals(
            "Salep",
            com.example.util.BatchFefoHelper.normalizeCategory("Salep Kulit", "Kalpanax")
        )
    }

    @Test
    fun `adding batches from different PBFs preserves each PBF and buyPrice`() {
        val now = 1_750_000_000_000L
        val exp1 = now + TimeUnit.DAYS.toMillis(120)
        val exp2 = now + TimeUnit.DAYS.toMillis(300)
        val amox = Medicine(
            id = "med_amox_500",
            name = "Amoxicillin 500mg",
            stock = 10,
            buyPrice = 50_000L,
            batchNumber = "AMX-01",
            supplierName = "PT Kimia Farma Trading",
            expiryDateMillis = exp1
        )

        val updated = com.example.util.BatchFefoHelper.addStockToBatches(
            medicine = amox,
            addQty = 15,
            incomingBatchNumber = "AMX-02",
            incomingExpiryMillis = exp2,
            incomingSupplierName = "PT Enseval Putera",
            incomingBuyPrice = 52_500L
        )

        assertEquals(25, updated.totalStock)
        assertEquals(2, updated.batches.size)
        assertEquals("PT Kimia Farma Trading", updated.batches[0].supplierName)
        assertEquals(50_000L, updated.batches[0].buyPrice)
        assertEquals("PT Enseval Putera", updated.batches[1].supplierName)
        assertEquals(52_500L, updated.batches[1].buyPrice)

        val firestoreMaps = com.example.util.BatchFefoHelper.toFirestoreBatchList(updated.batches)
        assertEquals(5, firestoreMaps[0].size)
        assertEquals("PT Enseval Putera", firestoreMaps[1]["supplierName"])
        assertEquals(52_500L, firestoreMaps[1]["buyPrice"])
    }

    @Test
    fun `canonicalGroupKey groups same drug across factories while separating syrup and tablet`() {
        val tab1 = com.example.util.MedicineMatcher.canonicalGroupKey("Amoxicillin 500mg", "Antibiotik Tablet")
        val tab2 = com.example.util.MedicineMatcher.canonicalGroupKey("AMOXICILLIN 500MG KAPLET (KF)", "Antibiotik Tablet")
        val syr = com.example.util.MedicineMatcher.canonicalGroupKey("Amoxicillin Dry Syrup 60ml", "Antibiotik Sirup")

        assertEquals(tab1, tab2)
        assertTrue(tab1 != syr)
    }

    @Test
    fun `supplier normalization unifies casing dots and extra whitespace`() {
        val key1 = com.example.util.MedicineMatcher.normalizeSupplierKey("PT. PERMATA DEWATA AGUNG")
        val key2 = com.example.util.MedicineMatcher.normalizeSupplierKey("pt. permata dewata agung")
        val key3 = com.example.util.MedicineMatcher.normalizeSupplierKey("PT  Permata   Dewata Agung")
        assertEquals(key1, key2)
        assertEquals(key1, key3)

        assertEquals(
            "PT Permata Dewata Agung",
            com.example.util.MedicineMatcher.formatCleanSupplierName("pt. permata dewata agung")
        )
        assertEquals(
            "PT. PERMATA DEWATA AGUNG",
            com.example.util.MedicineMatcher.resolveCanonicalSupplierName(
                raw = "pt permata dewata agung",
                existingSuppliers = listOf("PT. PERMATA DEWATA AGUNG", "PT Kimia Farma Trading")
            )
        )
    }

    @Test
    fun `medicine matcher formats all-lowercase names cleanly`() {
        assertEquals(
            "Amoxicillin 500mg",
            com.example.util.MedicineMatcher.formatCleanDisplayName("amoxicillin 500mg")
        )
        assertEquals(
            "OBH Combi Batuk 100ml",
            com.example.util.MedicineMatcher.formatCleanDisplayName("obh combi batuk 100ml")
        )
    }

    @Test
    fun `adding stock from same PBF written in lowercase merges into existing batch`() {
        val now = 1_750_000_000_000L
        val exp = now + TimeUnit.DAYS.toMillis(240)
        val med = Medicine(
            id = "med_amox",
            name = "Amoxicillin 500mg",
            stock = 12,
            buyPrice = 45_000L,
            batchNumber = "AMX-01",
            supplierName = "PT. PERMATA DEWATA AGUNG",
            expiryDateMillis = exp,
            batches = listOf(
                com.example.data.remote.MedicineBatch(
                    batchNumber = "AMX-01",
                    expiryDateMillis = exp,
                    stock = 12,
                    supplierName = "PT. PERMATA DEWATA AGUNG",
                    buyPrice = 45_000L
                )
            )
        )

        val added = com.example.util.BatchFefoHelper.addStockToBatches(
            medicine = med,
            addQty = 8,
            incomingBatchNumber = "amx-01",
            incomingExpiryMillis = exp,
            incomingSupplierName = "pt permata dewata agung",
            incomingBuyPrice = 45_000L
        )

        assertEquals(20, added.totalStock)
        assertEquals(1, added.batches.size)
        assertEquals(20, added.batches[0].stock)
    }

    @Test
    fun `package analyzer normalizes expiry dates and filters non-barcode codes`() {
        assertEquals(
            "2027-08-28",
            com.example.data.ai.MedicinePackageAnalyzer.normalizeFlexibleExpiryIso("08/2027")
        )
        assertEquals(
            "2028-12-28",
            com.example.data.ai.MedicinePackageAnalyzer.normalizeFlexibleExpiryIso("DES 28")
        )
        assertEquals(
            "2027-06-15",
            com.example.data.ai.MedicinePackageAnalyzer.normalizeFlexibleExpiryIso("15/06/2027")
        )
        assertEquals(
            "8992761001011",
            com.example.data.ai.MedicinePackageAnalyzer.sanitizeRetailBarcode("8992761001011")
        )
        assertEquals(
            "",
            com.example.data.ai.MedicinePackageAnalyzer.sanitizeRetailBarcode("DKL123456")
        )
    }

    @Test
    fun `package analyzer parses syrup bottle JSON and matches existing warehouse medicine`() {
        val catalog = listOf(
            Medicine(
                id = "med_obh_100",
                barcode = "8991112223334",
                name = "OBH Combi Batuk Plus Flu 100ml",
                genericName = "Succus Liquiritiae",
                category = "Sirup",
                unit = "Botol",
                manufacturer = "PT Combiphar"
            )
        )
        val json = """
            {
              "name": "OBH COMBI BATUK PLUS FLU 100ML",
              "genericName": "succus liquiritiae paracetamol",
              "manufacturer": "PT Combiphar",
              "category": "Sirup",
              "unit": "Botol",
              "packageType": "Botol Sirup",
              "barcode": null,
              "batchNumber": "CB2608A",
              "expiryDateIso": "08/2027",
              "matchedCatalogId": null,
              "detectionNotes": "Terbaca label botol sirup 100ml"
            }
        """.trimIndent()

        val parsed = com.example.data.ai.MedicinePackageAnalyzer().parsePackageJson(json, catalog)
        assertEquals("OBH Combi Batuk Plus Flu 100ml", parsed.name)
        assertEquals("Sirup", parsed.category)
        assertEquals("Botol", parsed.unit)
        assertEquals("CB2608A", parsed.batchNumber)
        assertEquals("2027-08-28", parsed.expiryDateIso)
        assertEquals("med_obh_100", parsed.matchedMedicineId)
    }

    @Test
    fun `app theme mode storage key resolves light dark and system defaults`() {
        assertEquals(
            com.example.data.local.AppThemeMode.DARK,
            com.example.data.local.AppThemeMode.fromStorageKey("dark")
        )
        assertEquals(
            com.example.data.local.AppThemeMode.DARK,
            com.example.data.local.AppThemeMode.fromStorageKey("DARK")
        )
        assertEquals(
            com.example.data.local.AppThemeMode.LIGHT,
            com.example.data.local.AppThemeMode.fromStorageKey("light")
        )
        assertEquals(
            com.example.data.local.AppThemeMode.SYSTEM,
            com.example.data.local.AppThemeMode.fromStorageKey("system")
        )
        assertEquals(
            com.example.data.local.AppThemeMode.SYSTEM,
            com.example.data.local.AppThemeMode.fromStorageKey(null)
        )
        assertEquals(
            com.example.data.local.AppThemeMode.SYSTEM,
            com.example.data.local.AppThemeMode.fromStorageKey("unknown_mode")
        )
    }

    @Test
    fun `different medicines from same manufacturer never merge or overwrite each other`() {
        val catalog = listOf(
            Medicine(
                id = "med_vit_b",
                name = "Vitamin B Complex",
                genericName = "Vitamin B Complex",
                category = "Generik Tablet",
                manufacturer = "PT Kimia Farma"
            ),
            Medicine(
                id = "med_asmef",
                name = "Asam Mefenamat 500mg",
                genericName = "Asam Mefenamat",
                category = "Generik Tablet",
                manufacturer = "PT Hexpharm Jaya"
            ),
            Medicine(
                id = "med_amox_125",
                name = "Amoxicillin 125mg/5ml Dry Syrup",
                genericName = "Amoxicillin",
                category = "Antibiotik Sirup",
                manufacturer = "PT Dexa Medica"
            ),
            Medicine(
                id = "med_dexa_05",
                name = "Dexamethasone 0.5mg",
                genericName = "Dexamethasone",
                category = "Obat Tablet Paten",
                manufacturer = "PT Phapros Tbk"
            ),
            Medicine(
                id = "med_chloro_salep",
                name = "Chloramphenicol Salep Kulit",
                genericName = "Chloramphenicol",
                category = "Salep Kulit",
                manufacturer = "PT Erela"
            ),
            Medicine(
                id = "med_obh_60",
                name = "OBH Combi Batuk 60ml",
                genericName = "Succus Liquiritiae",
                category = "Obat Batuk Pilek Sirup",
                manufacturer = "PT Combiphar"
            )
        )

        assertEquals(
            null,
            com.example.util.MedicineMatcher.findBestMatch("VITAMIN C 500MG TAB", "PT Kimia Farma", catalog)
        )
        assertEquals(
            null,
            com.example.util.MedicineMatcher.findBestMatch("ASAM TRANEKSAMAT 500MG", "PT Hexpharm Jaya", catalog)
        )
        assertEquals(
            null,
            com.example.util.MedicineMatcher.findBestMatch("AMOXICILLIN 250MG/5ML SYR", "PT Dexa Medica", catalog)
        )
        assertEquals(
            null,
            com.example.util.MedicineMatcher.findBestMatch("AMOXICILLIN 500MG KAPLET", "PT Dexa Medica", catalog)
        )
        assertEquals(
            null,
            com.example.util.MedicineMatcher.findBestMatch("DEXAMETHASONE 5MG TAB", "PT Phapros Tbk", catalog)
        )
        assertEquals(
            null,
            com.example.util.MedicineMatcher.findBestMatch("CHLORAMPHENICOL TETES MATA", "PT Erela", catalog)
        )
        assertEquals(
            null,
            com.example.util.MedicineMatcher.findBestMatch("OBH COMBI BATUK 100ML", "PT Combiphar", catalog)
        )
    }

    @Test
    fun `invoice analyzer rejects bogus ai matchedCatalogId when medicine name differs despite same factory`() {
        val catalog = listOf(
            Medicine(
                id = "med_sanmol",
                name = "Sanmol 500mg Tablet",
                genericName = "Paracetamol 500mg",
                category = "Obat Tablet Paten",
                manufacturer = "PT Sanbe Farma"
            )
        )
        val invoiceJson = """
            {
              "invoiceNumber": "FAK-2026-099",
              "supplierName": "PT Bina San Prima",
              "items": [
                {
                  "invoiceItemName": "CEFAT 500MG KAPSUL",
                  "manufacturer": "PT Sanbe Farma",
                  "category": "Antibiotik Tablet",
                  "matchedCatalogId": "med_sanmol",
                  "quantity": 10,
                  "unit": "Box",
                  "buyPricePerUnit": 85000,
                  "batchNumber": "CF2601",
                  "expiryDateIso": "2028-01-31"
                },
                {
                  "invoiceItemName": "SANMOL 500MG TAB SANBE",
                  "manufacturer": "PT Sanbe Farma",
                  "category": "Obat Tablet Paten",
                  "matchedCatalogId": "med_sanmol",
                  "quantity": 5,
                  "unit": "Box",
                  "buyPricePerUnit": 25000,
                  "batchNumber": "SM2602",
                  "expiryDateIso": "2028-02-28"
                }
              ]
            }
        """.trimIndent()

        val parsed = com.example.data.ai.InvoiceAnalyzer().parseInvoiceJson(invoiceJson, catalog)
        assertEquals(2, parsed.items.size)
        // Different medicine from same factory must NOT keep the bogus matchedCatalogId
        assertEquals(null, parsed.items[0].matchedMedicineId)
        // Actual matching medicine keeps its matchedCatalogId
        assertEquals("med_sanmol", parsed.items[1].matchedMedicineId)
    }

    @Test
    fun `invoice analyzer auto-retries transient overload failures with backoff and succeeds`() {
        var attempts = 0
        val retryUpdates = mutableListOf<Int>()

        val result = kotlinx.coroutines.runBlocking {
            com.example.data.ai.InvoiceAnalyzer.executeWithBackoff(
                retryDelaysMs = listOf(10L, 10L),
                onRetry = { nextAttempt, _, _ -> retryUpdates.add(nextAttempt) }
            ) { attemptIdx ->
                attempts++
                if (attemptIdx < 2) {
                    throw IllegalStateException("503 Gemini Overload API: model is currently overloaded")
                }
                "OK"
            }
        }

        assertEquals("OK", result)
        assertEquals(3, attempts)
        assertEquals(listOf(2, 3), retryUpdates)
    }

    @Test
    fun `invoice analyzer does not retry non-transient 403 app check errors`() {
        var attempts = 0
        var thrown: Throwable? = null

        kotlinx.coroutines.runBlocking {
            try {
                com.example.data.ai.InvoiceAnalyzer.executeWithBackoff(
                    retryDelaysMs = listOf(10L, 10L)
                ) {
                    attempts++
                    throw IllegalStateException("HTTP 403 App Check token rejected")
                }
            } catch (e: Throwable) {
                thrown = e
            }
        }

        assertEquals(1, attempts)
        assertTrue(thrown != null)
        val indonesianMsg = com.example.data.ai.InvoiceAnalyzer.formatIndonesianAiError(thrown!!)
        assertTrue(indonesianMsg.contains("Verifikasi keamanan", ignoreCase = true))
    }

    @Test
    fun `indonesian ai error formatter translates overload quota timeout and network errors`() {
        val overloadMsg = com.example.data.ai.InvoiceAnalyzer.formatIndonesianAiError(
            IllegalStateException("Gemini Overload API 503 Unavailable")
        )
        assertTrue(overloadMsg.contains("lonjakan permintaan", ignoreCase = true))
        assertTrue(!overloadMsg.contains("Unavailable"))

        val quotaMsg = com.example.data.ai.InvoiceAnalyzer.formatIndonesianAiError(
            IllegalStateException("429 RESOURCE_EXHAUSTED: rate limit exceeded")
        )
        assertTrue(quotaMsg.contains("Antrean", ignoreCase = true))

        val timeoutMsg = com.example.data.ai.InvoiceAnalyzer.formatIndonesianAiError(
            java.net.SocketTimeoutException("Read timed out")
        )
        assertTrue(timeoutMsg.contains("Waktu pembacaan foto habis", ignoreCase = true))

        val networkMsg = com.example.data.ai.InvoiceAnalyzer.formatIndonesianAiError(
            java.net.UnknownHostException("Unable to resolve host")
        )
        assertTrue(networkMsg.contains("Koneksi internet", ignoreCase = true))
    }

    @Test
    fun `medicine matcher automatically infers manufacturer from brands factory tags and catalog`() {
        val catalog = listOf(
            Medicine(
                id = "med_lansoprazole",
                name = "Lansoprazole 30mg Kapsul",
                genericName = "Lansoprazole",
                category = "Tablet/Kapsul",
                manufacturer = "PTBernoCustom"
            )
        )

        // Known Indonesian branded/paten medicines
        assertEquals(
            "PT Sanbe Farma",
            com.example.util.MedicineMatcher.inferManufacturer("Sanmol 500mg Tablet")
        )
        assertEquals(
            "PT Combiphar",
            com.example.util.MedicineMatcher.inferManufacturer("OBH Combi Batuk 100ml")
        )
        assertEquals(
            "PT Cendo Pharmaceutical",
            com.example.util.MedicineMatcher.inferManufacturer("Cendo Xitrol Tetes Mata 5ml")
        )

        // Explicit factory abbreviation / suffix in medicine name
        assertEquals(
            "PT Ifars",
            com.example.util.MedicineMatcher.inferManufacturer("Amoxicillin 500mg (Ifars)")
        )
        assertEquals(
            "PT Kimia Farma",
            com.example.util.MedicineMatcher.inferManufacturer("PCT 500 Tab KF")
        )

        // Existing catalog fallback
        assertEquals(
            "PTBernoCustom",
            com.example.util.MedicineMatcher.inferManufacturer("Lansoprazole 30mg", "", catalog)
        )

        // Plain generic without factory tag or catalog match stays empty for manual/dropdown pick
        assertEquals(
            "",
            com.example.util.MedicineMatcher.inferManufacturer("Paracetamol 500mg Tablet")
        )
    }

    @Test
    fun `per pbf filter shows only sources and stock from the selected PBF`() {
        val groups = listOf(
            com.example.ui.MedicinePbfGroup(
                key = "amoxicillin|500|solid",
                medicineName = "Amoxicillin 500mg",
                genericName = "Amoxicillin",
                category = "Tablet/Kapsul",
                unit = "Box",
                totalStock = 35,
                minStock = 10,
                pbfSources = listOf(
                    com.example.ui.PbfSourceBreakdown(
                        key = "amox_kf",
                        supplierName = "PT Kimia Farma Trading",
                        manufacturer = "PT Kimia Farma",
                        totalStock = 15,
                        unit = "Box",
                        latestBuyPrice = 48_000L,
                        formattedBuyPrice = "Rp 48.000",
                        earliestExpiryMillis = 1_800_000_000_000L,
                        formattedEarliestExpiry = "14 Jan 2027",
                        earliestExpiryStatus = ExpiryStatus.SAFE,
                        earliestDaysLeft = 180,
                        batchCount = 1,
                        batchesSummary = "Batch AMX-1",
                        rackLocation = "Rak A-01"
                    ),
                    com.example.ui.PbfSourceBreakdown(
                        key = "amox_ens",
                        supplierName = "PT Enseval Putera",
                        manufacturer = "PT Dexa Medica",
                        totalStock = 20,
                        unit = "Box",
                        latestBuyPrice = 52_000L,
                        formattedBuyPrice = "Rp 52.000",
                        earliestExpiryMillis = 1_820_000_000_000L,
                        formattedEarliestExpiry = "01 Sep 2027",
                        earliestExpiryStatus = ExpiryStatus.SAFE,
                        earliestDaysLeft = 360,
                        batchCount = 1,
                        batchesSummary = "Batch AMX-2",
                        rackLocation = "Rak A-02"
                    )
                ),
                pbfCount = 2,
                searchKey = "amoxicillin 500mg pt kimia farma trading pt enseval putera"
            ),
            com.example.ui.MedicinePbfGroup(
                key = "sanmol|500|solid",
                medicineName = "Sanmol 500mg",
                genericName = "Paracetamol",
                category = "Tablet/Kapsul",
                unit = "Box",
                totalStock = 12,
                minStock = 10,
                pbfSources = listOf(
                    com.example.ui.PbfSourceBreakdown(
                        key = "sanmol_bsp",
                        supplierName = "PT Bina San Prima",
                        manufacturer = "PT Sanbe Farma",
                        totalStock = 12,
                        unit = "Box",
                        latestBuyPrice = 25_000L,
                        formattedBuyPrice = "Rp 25.000",
                        earliestExpiryMillis = 1_820_000_000_000L,
                        formattedEarliestExpiry = "01 Sep 2027",
                        earliestExpiryStatus = ExpiryStatus.SAFE,
                        earliestDaysLeft = 360,
                        batchCount = 1,
                        batchesSummary = "Batch SM-1",
                        rackLocation = "Rak B-01"
                    )
                ),
                pbfCount = 1,
                searchKey = "sanmol 500mg pt bina san prima pt sanbe farma"
            )
        )

        val filtered = com.example.ui.screens.filterPbfGroupsForDisplay(
            pbfGroups = groups,
            selectedSupplierName = "PT Kimia Farma Trading",
            multiPbfOnly = false,
            searchQuery = ""
        )

        assertEquals(1, filtered.size)
        assertEquals("amoxicillin|500|solid", filtered[0].key)
        assertEquals(1, filtered[0].pbfSources.size)
        assertEquals("PT Kimia Farma Trading", filtered[0].pbfSources[0].supplierName)
        assertEquals(15, filtered[0].totalStock)

        // Searching for hidden PBF name ("Enseval") while Kimia Farma is selected yields empty
        val hiddenSearch = com.example.ui.screens.filterPbfGroupsForDisplay(
            pbfGroups = groups,
            selectedSupplierName = "PT Kimia Farma Trading",
            multiPbfOnly = false,
            searchQuery = "enseval"
        )
        assertEquals(0, hiddenSearch.size)

        // Multi-word partial search across medicine name and factory ("amox kim" or "amox kf") matches scoped visible source
        val multiWordAll = com.example.ui.screens.filterPbfGroupsForDisplay(
            pbfGroups = groups,
            selectedSupplierName = null,
            multiPbfOnly = false,
            searchQuery = "amox ens"
        )
        assertEquals(1, multiWordAll.size)
        assertEquals("amoxicillin|500|solid", multiWordAll[0].key)

        val multiWordScoped = com.example.ui.screens.filterPbfGroupsForDisplay(
            pbfGroups = groups,
            selectedSupplierName = "PT Kimia Farma Trading",
            multiPbfOnly = false,
            searchQuery = "amox kf"
        )
        assertEquals(1, multiWordScoped.size)
        assertEquals(1, multiWordScoped[0].pbfSources.size)
    }

    @Test
    fun `search matcher handles multi-word fragments out-of-order tokens and abbreviations`() {
        val amoxNova = "Amoxicillin 500 Novapharin Amoxicillin Tablet/Kapsul Rak A-01"
        assertTrue(com.example.util.MedicineMatcher.matchesSearchQuery(amoxNova, "Amox nova"))
        assertTrue(com.example.util.MedicineMatcher.matchesSearchQuery(amoxNova, "nova amox 500"))
        assertTrue(!com.example.util.MedicineMatcher.matchesSearchQuery(amoxNova, "amox kalbe"))

        val pctKf = "Paracetamol 500 mg PT Kimia Farma PT Kimia Farma Trading"
        assertTrue(com.example.util.MedicineMatcher.matchesSearchQuery(pctKf, "pct kf"))
        assertTrue(com.example.util.MedicineMatcher.matchesSearchQuery(pctKf, "pct 500mg"))

        val asmefHex = "Asam Mefenamat 500mg Tablet/Kapsul PT Hexpharm Jaya"
        assertTrue(com.example.util.MedicineMatcher.matchesSearchQuery(asmefHex, "asmef hex"))
        assertTrue(com.example.util.MedicineMatcher.matchesSearchQuery(asmefHex, "asmef hxp"))

        val prepared = com.example.util.MedicineMatcher.prepareSearchQuery("amox nova")
        assertTrue(com.example.util.MedicineMatcher.matchesPreparedQuery(amoxNova, prepared))
        assertTrue(!com.example.util.MedicineMatcher.matchesPreparedQuery(asmefHex, prepared))
    }

    @Test
    fun `invoice analyzer assigns new items automatically across all four warehouse categories`() {
        val invoiceJson = """
            {
              "invoiceNumber": "FAK-2026-404",
              "supplierName": "PT Bina San Prima",
              "items": [
                {
                  "invoiceItemName": "AMOXICILLIN 500MG KAPLET",
                  "manufacturer": "PT Novapharin",
                  "category": null,
                  "matchedCatalogId": null,
                  "quantity": 10,
                  "unit": "Box",
                  "buyPricePerUnit": 45000,
                  "batchNumber": "AMX01",
                  "expiryDateIso": "2028-01-31"
                },
                {
                  "invoiceItemName": "OBH COMBI BATUK 100ML",
                  "manufacturer": "PT Combiphar",
                  "category": "Sirup",
                  "matchedCatalogId": null,
                  "quantity": 12,
                  "unit": "Botol",
                  "buyPricePerUnit": 14000,
                  "batchNumber": "OBH02",
                  "expiryDateIso": "2028-03-31"
                },
                {
                  "invoiceItemName": "INSTO TETES MATA 7.5ML",
                  "manufacturer": "PT Combiphar",
                  "category": null,
                  "matchedCatalogId": null,
                  "quantity": 6,
                  "unit": "Botol",
                  "buyPricePerUnit": 15500,
                  "batchNumber": "INS03",
                  "expiryDateIso": "2028-05-31"
                },
                {
                  "invoiceItemName": "HYDROCORTISONE 2.5% CREAM 5G",
                  "manufacturer": "PT Kimia Farma",
                  "category": null,
                  "matchedCatalogId": null,
                  "quantity": 24,
                  "unit": "",
                  "buyPricePerUnit": 8000,
                  "batchNumber": "HYD04",
                  "expiryDateIso": "2028-06-30"
                }
              ]
            }
        """.trimIndent()

        val parsed = com.example.data.ai.InvoiceAnalyzer().parseInvoiceJson(invoiceJson, emptyList())
        assertEquals(4, parsed.items.size)
        assertEquals("Tablet/Kapsul", parsed.items[0].category)
        assertEquals("Sirup", parsed.items[1].category)
        assertEquals("Tetes", parsed.items[2].category)
        assertEquals("Salep", parsed.items[3].category)
        assertEquals("Tube", parsed.items[3].unit)
    }

    @Test
    fun `invoice analyzer normalizes formats validates and converts expiry dates accurately`() {
        assertEquals(
            "2027-06-15",
            com.example.data.ai.InvoiceAnalyzer.normalizeFlexibleExpiryToIso("15/06/2027")
        )
        assertEquals(
            "2028-08-31",
            com.example.data.ai.InvoiceAnalyzer.normalizeFlexibleExpiryToIso("08/2028")
        )
        assertEquals(
            "2028-12-31",
            com.example.data.ai.InvoiceAnalyzer.normalizeFlexibleExpiryToIso("DES 28")
        )
        assertEquals(
            "2028-08-15",
            com.example.data.ai.InvoiceAnalyzer.normalizeFlexibleExpiryToIso("15 Agu 2028")
        )
        assertEquals(
            "2028-02-29",
            com.example.data.ai.InvoiceAnalyzer.normalizeFlexibleExpiryToIso("02/2028")
        )
        assertEquals(
            null,
            com.example.data.ai.InvoiceAnalyzer.normalizeFlexibleExpiryToIso("31/02/2027")
        )
        assertEquals(
            null,
            com.example.data.ai.InvoiceAnalyzer.normalizeFlexibleExpiryToIso("32/13/2028")
        )
        assertEquals(
            null,
            com.example.data.ai.InvoiceAnalyzer.normalizeFlexibleExpiryToIso("15/08")
        )

        assertTrue(com.example.data.ai.InvoiceAnalyzer.isValidOrBlankExpiry(null))
        assertTrue(com.example.data.ai.InvoiceAnalyzer.isValidOrBlankExpiry("  "))
        assertTrue(com.example.data.ai.InvoiceAnalyzer.isValidOrBlankExpiry("15/06/2027"))
        assertTrue(!com.example.data.ai.InvoiceAnalyzer.isValidOrBlankExpiry("31/02/2027"))

        assertEquals(
            "15/06/2027",
            com.example.data.ai.InvoiceAnalyzer.formatIsoToDisplayInput("2027-06-15")
        )
        assertEquals(
            "31/08/2028",
            com.example.data.ai.InvoiceAnalyzer.formatIsoToDisplayInput("08/2028")
        )
        assertEquals(
            "31/02/2027",
            com.example.data.ai.InvoiceAnalyzer.formatIsoToDisplayInput("31/02/2027")
        )

        val dmyMillis = com.example.data.ai.InvoiceAnalyzer.parseIsoDateToMillis("15/06/2027")
        val isoMillis = com.example.data.ai.InvoiceAnalyzer.parseIsoDateToMillis("2027-06-15")
        assertTrue(dmyMillis != null && dmyMillis == isoMillis)
        assertEquals(null, com.example.data.ai.InvoiceAnalyzer.parseIsoDateToMillis("31/02/2027"))

        val utcMillis = com.example.data.ai.InvoiceAnalyzer.isoToUtcPickerMillis("15/06/2027")
        assertTrue(utcMillis != null)
        assertEquals(
            "2027-06-15",
            com.example.data.ai.InvoiceAnalyzer.utcPickerMillisToIso(utcMillis!!)
        )

        val invoiceJson = """
            {
              "invoiceNumber": "FAK-ED-01",
              "supplierName": "PT Bina San Prima",
              "items": [
                {
                  "invoiceItemName": "PARACETAMOL 500MG",
                  "manufacturer": "PT Kimia Farma",
                  "category": null,
                  "matchedCatalogId": null,
                  "quantity": 5,
                  "unit": "Box",
                  "buyPricePerUnit": 25000,
                  "batchNumber": "PCM27",
                  "expiryDateIso": "DES 28"
                }
              ]
            }
        """.trimIndent()
        val parsed = com.example.data.ai.InvoiceAnalyzer().parseInvoiceJson(invoiceJson, emptyList())
        assertEquals("2028-12-31", parsed.items[0].expiryDateIso)
    }

    @Test
    fun `withdrawn or zero-stock expired items leave Expiry tab and appear in Restock tab`() {
        val now = 1_750_000_000_000L
        val pastExpiry = now - TimeUnit.DAYS.toMillis(10)
        val safeExpiry = now + TimeUnit.DAYS.toMillis(300)

        val activeExpiredMed = Medicine(
            id = "med_ant_exp",
            name = "Antasida Doen Syrup 60ml",
            genericName = "Al(OH)3 + Mg(OH)2",
            category = "Sirup",
            unit = "Botol",
            stock = 8,
            minStock = 5,
            batchNumber = "ANT-2412Z",
            supplierName = "PT Kimia Farma Trading",
            manufacturer = "PT Indofarma",
            expiryDateMillis = pastExpiry,
            batches = listOf(
                com.example.data.remote.MedicineBatch(
                    batchNumber = "ANT-2412Z",
                    expiryDateMillis = pastExpiry,
                    stock = 8,
                    supplierName = "PT Kimia Farma Trading",
                    buyPrice = 5_500L
                )
            )
        )

        val beforeSummary = com.example.ui.ApotekViewModel.summarizeWarehouseCatalog(
            medicines = listOf(activeExpiredMed),
            now = now
        )
        assertEquals(1, beforeSummary.expiredBatchCount)
        assertEquals(1, beforeSummary.batchExpiryItems.size)
        assertEquals(1, beforeSummary.expiredMedicines.size)
        assertTrue(beforeSummary.lowStockMedicines.isEmpty())

        val withdrawn = com.example.util.BatchFefoHelper.withdrawSpecificBatch(
            medicine = activeExpiredMed,
            targetBatchNumber = "ANT-2412Z",
            targetExpiryMillis = pastExpiry
        )
        val afterWithdrawMed = activeExpiredMed.copy(
            stock = withdrawn.totalStock,
            batchNumber = withdrawn.primaryBatchNumber,
            expiryDateMillis = withdrawn.primaryExpiryMillis,
            batches = withdrawn.batches
        )

        val afterWithdrawSummary = com.example.ui.ApotekViewModel.summarizeWarehouseCatalog(
            medicines = listOf(afterWithdrawMed),
            now = now
        )
        assertEquals(0, afterWithdrawSummary.expiredBatchCount)
        assertTrue(afterWithdrawSummary.batchExpiryItems.isEmpty())
        assertTrue(afterWithdrawSummary.expiredMedicines.isEmpty())
        assertEquals(1, afterWithdrawSummary.lowStockMedicines.size)
        assertEquals("med_ant_exp", afterWithdrawSummary.lowStockMedicines[0].id)
        assertEquals(1, afterWithdrawSummary.pbfMedicineItems.size)

        // Also ensure an item with minStock = 0 and stock = 0 (already habis) stays out of Expiry and enters Restock
        val zeroMinExpiredMed = activeExpiredMed.copy(
            id = "med_zero_min",
            stock = 0,
            minStock = 0,
            batches = listOf(
                com.example.data.remote.MedicineBatch(
                    batchNumber = "EXP-00",
                    expiryDateMillis = pastExpiry,
                    stock = 0,
                    supplierName = "PT Bina San Prima"
                )
            )
        )
        val zeroSummary = com.example.ui.ApotekViewModel.summarizeWarehouseCatalog(
            medicines = listOf(zeroMinExpiredMed),
            now = now
        )
        assertEquals(0, zeroSummary.expiredBatchCount)
        assertTrue(zeroSummary.batchExpiryItems.isEmpty())
        assertEquals(1, zeroSummary.lowStockMedicines.size)

        // Restocking with a new safe batch clears Restock and keeps old expired batch out of Expiry
        val restocked = com.example.util.BatchFefoHelper.addStockToBatches(
            medicine = afterWithdrawMed,
            addQty = 12,
            incomingBatchNumber = "ANT-2701A",
            incomingExpiryMillis = safeExpiry,
            incomingSupplierName = "PT Kimia Farma Trading",
            incomingBuyPrice = 5_800L
        )
        val restockedMed = afterWithdrawMed.copy(
            stock = restocked.totalStock,
            batchNumber = restocked.primaryBatchNumber,
            expiryDateMillis = restocked.primaryExpiryMillis,
            batches = restocked.batches
        )
        val restockedSummary = com.example.ui.ApotekViewModel.summarizeWarehouseCatalog(
            medicines = listOf(restockedMed),
            now = now
        )
        assertEquals(0, restockedSummary.expiredBatchCount)
        assertEquals(1, restockedSummary.safeBatchCount)
        assertEquals(1, restockedSummary.batchExpiryItems.size)
        assertEquals("ANT-2701A", restockedSummary.batchExpiryItems[0].batchNumber)
        assertTrue(restockedSummary.lowStockMedicines.isEmpty())
    }

    @Test
    fun `purchase order helper groups low stock items by PBF and prioritizes preferred supplier`() {
        val meds = listOf(
            Medicine(
                id = "m1",
                name = "Amoxicillin 500mg",
                manufacturer = "PT Novapharin",
                unit = "Box",
                stock = 3,
                minStock = 10,
                buyPrice = 45_000L,
                supplierName = "PT Bina San Prima"
            ),
            Medicine(
                id = "m2",
                name = "Paracetamol 500mg",
                manufacturer = "PT Kimia Farma",
                unit = "Box",
                stock = 0,
                minStock = 5,
                buyPrice = 25_000L,
                supplierName = "PT Kimia Farma Trading"
            ),
            Medicine(
                id = "m3",
                name = "Cetirizine 10mg",
                manufacturer = "PT Hexpharm Jaya",
                unit = "Box",
                stock = 25,
                minStock = 10,
                buyPrice = 30_000L,
                supplierName = "PT Kimia Farma Trading"
            )
        )

        val groups = com.example.util.PurchaseOrderHelper.buildDefaultOrderGroups(
            medicines = meds,
            lowStockOnly = true,
            preferredSupplier = "pt. kimia farma trading"
        )
        assertEquals(2, groups.size)
        assertEquals("PT Kimia Farma Trading", groups[0].supplierName)
        assertEquals(1, groups[0].items.size)
        assertEquals(10, groups[0].items[0].suggestedQty)

        assertEquals("PT Bina San Prima", groups[1].supplierName)
        assertEquals(17, groups[1].items[0].suggestedQty)

        val poText = com.example.util.PurchaseOrderHelper.formatPurchaseOrderText(
            supplierName = groups[0].supplierName,
            poNumber = "SP-FF-20261217-101",
            orderDateText = "17 Des 2026",
            items = groups[0].items,
            note = "Mohon kirim pagi",
            warehouseSubtitle = "Gudang Utama"
        )
        assertTrue(poText.contains("Apotek Firdaus Farma"))
        assertTrue(poText.contains("PT Kimia Farma Trading"))
        assertTrue(poText.contains("Paracetamol 500mg"))
        assertTrue(poText.contains("10 Box"))
        assertTrue(poText.contains("SP-FF-20261217-101"))
    }

    @Test
    fun `pbf price comparison merges catalog with newer invoice archives and sorts cheapest first`() {
        val pbfGroups = listOf(
            com.example.ui.MedicinePbfGroup(
                key = "amoxicillin|500|solid",
                medicineName = "Amoxicillin 500mg",
                genericName = "Amoxicillin",
                category = "Tablet/Kapsul",
                unit = "Box",
                totalStock = 20,
                minStock = 10,
                pbfSources = listOf(
                    com.example.ui.PbfSourceBreakdown(
                        key = "src_kf",
                        supplierName = "PT Kimia Farma Trading",
                        manufacturer = "PT Kimia Farma",
                        totalStock = 10,
                        unit = "Box",
                        latestBuyPrice = 50_000L,
                        formattedBuyPrice = "Rp 50.000",
                        earliestExpiryMillis = 1_800_000_000_000L,
                        formattedEarliestExpiry = "14 Jan 2027",
                        earliestExpiryStatus = ExpiryStatus.SAFE,
                        earliestDaysLeft = 180,
                        batchCount = 1,
                        batchesSummary = "Batch A1",
                        rackLocation = "Rak A-01"
                    ),
                    com.example.ui.PbfSourceBreakdown(
                        key = "src_ens",
                        supplierName = "PT Enseval Putera",
                        manufacturer = "PT Dexa Medica",
                        totalStock = 10,
                        unit = "Box",
                        latestBuyPrice = 48_000L,
                        formattedBuyPrice = "Rp 48.000",
                        earliestExpiryMillis = 1_800_000_000_000L,
                        formattedEarliestExpiry = "14 Jan 2027",
                        earliestExpiryStatus = ExpiryStatus.SAFE,
                        earliestDaysLeft = 180,
                        batchCount = 1,
                        batchesSummary = "Batch A2",
                        rackLocation = "Rak A-02"
                    )
                ),
                pbfCount = 2,
                searchKey = "amoxicillin"
            )
        )

        val archives = listOf(
            com.example.data.remote.InvoiceArchiveRecord(
                id = "inv1",
                invoiceNumber = "FAK-2026-88",
                supplierName = "PT Kimia Farma Trading",
                createdAt = com.google.firebase.Timestamp(java.util.Date(1_760_000_000_000L)),
                items = listOf(
                    com.example.data.remote.InvoiceArchiveLine(
                        medicineName = "Amoxicillin 500mg",
                        manufacturer = "PT Kimia Farma",
                        quantity = 10,
                        unit = "Box",
                        buyPrice = 42_000L,
                        batchNumber = "AMX-NEW"
                    )
                )
            )
        )

        val rows = com.example.util.PurchaseOrderHelper.buildPbfPriceComparisons(
            pbfGroups = pbfGroups,
            invoiceArchives = archives
        )
        assertEquals(1, rows.size)
        val row = rows[0]
        assertEquals(2, row.offers.size)
        assertEquals(42_000L, row.cheapestPrice)
        assertEquals(48_000L, row.highestPrice)
        assertEquals(6_000L, row.savingsPerUnit)
        assertEquals("PT Kimia Farma Trading", row.offers[0].supplierName)
        assertEquals("Faktur FAK-2026-88", row.offers[0].sourceLabel)
    }

    @Test
    fun `report export helper generates branded CSV reports with escaping`() {
        val now = 1_750_000_000_000L
        val meds = listOf(
            Medicine(
                id = "m_csv",
                name = "Paracetamol 500mg, Tablet",
                genericName = "Acetaminophen",
                category = "Tablet/Kapsul",
                unit = "Box",
                rackLocation = "Rak A-01",
                buyPrice = 25_000L,
                stock = 10,
                minStock = 5,
                batchNumber = "PCM-01",
                supplierName = "PT Kimia Farma Trading",
                manufacturer = "PT Kimia Farma",
                expiryDateMillis = now + TimeUnit.DAYS.toMillis(200)
            )
        )
        val stockCsv = com.example.util.ReportExportHelper.generateStockCsv(
            medicines = meds,
            warehouseName = "Gudang Utama",
            nowMillis = now
        )
        assertTrue(stockCsv.contains("Apotek Firdaus Farma"))
        assertTrue(stockCsv.contains("\"Paracetamol 500mg, Tablet\""))
        assertTrue(stockCsv.contains("250000"))

        val mvCsv = com.example.util.ReportExportHelper.generateMovementsCsv(
            movements = listOf(
                com.example.data.remote.StockMovement(
                    id = "mv1",
                    medicineName = "Paracetamol 500mg",
                    delta = -3,
                    batchNumber = "PCM-01",
                    reason = "Scan Keluar Multi, \"Resep\"",
                    actorName = "Apoteker",
                    createdAt = com.google.firebase.Timestamp(java.util.Date(now))
                )
            ),
            warehouseName = "Gudang Utama",
            nowMillis = now
        )
        assertTrue(mvCsv.contains("Apotek Firdaus Farma"))
        assertTrue(mvCsv.contains("\"Scan Keluar Multi, \"\"Resep\"\"\""))
    }

    @Test
    fun `invoice intelligence parses HNA discount PPN pack conversion and verifies grand total`() {
        val catalog = listOf(
            Medicine(
                id = "med_amox_syr",
                name = "Amoxicillin 500mg Kaplet",
                genericName = "Amoxicillin",
                category = "Tablet/Kapsul",
                unit = "Strip",
                manufacturer = "PT Kimia Farma",
                supplierName = "PT Kimia Farma Trading"
            )
        )
        val archives = listOf(
            com.example.data.remote.InvoiceArchiveRecord(
                id = "arch_1",
                invoiceNumber = "INV-OLD-1",
                supplierName = "PT Kimia Farma Trading",
                items = listOf(
                    com.example.data.remote.InvoiceArchiveLine(
                        medicineId = "med_amox_syr",
                        medicineName = "AMOX 500 KPL KF BOX@10",
                        quantity = 2,
                        unit = "Box",
                        buyPrice = 45_000L
                    )
                )
            )
        )

        val invoiceJson = """
            {
              "invoiceNumber": "INV-NEW-99",
              "supplierName": "PT Kimia Farma Trading",
              "invoiceDateIso": "2026-12-10",
              "dueDateIso": "2027-01-09",
              "statedTaxAmount": 9900,
              "statedGrandTotal": 99900,
              "ppnIncludedInLinePrices": false,
              "items": [
                {
                  "invoiceItemName": "AMOX 500 KPL KF BOX@10",
                  "manufacturer": "PT Kimia Farma",
                  "category": "Tablet/Kapsul",
                  "matchedCatalogId": null,
                  "quantity": 2,
                  "unit": "Box",
                  "packContentsCount": 10,
                  "packContentsUnit": "Strip",
                  "hnaPerUnit": 50000,
                  "discountPercent": 10.0,
                  "bonusQuantity": 1,
                  "lineTotalPrinted": 90000,
                  "buyPricePerUnit": 50000,
                  "batchNumber": "AMX2612",
                  "expiryDateIso": "2028-12-31"
                }
              ]
            }
        """.trimIndent()

        val parsed = com.example.data.ai.InvoiceAnalyzer().parseInvoiceJson(invoiceJson, catalog, archives)
        assertEquals("2026-12-10", parsed.invoiceDateIso)
        assertEquals("2027-01-09", parsed.dueDateIso)
        assertEquals(1, parsed.items.size)
        val item = parsed.items[0]
        // Historical PBF archive alias matched even though AI returned null
        assertEquals("med_amox_syr", item.matchedMedicineId)
        // Net unit price resolved from HNA 50,000 - 10% = 45,000 matching lineTotalPrinted 90,000 / 2
        assertEquals(45_000L, item.buyPricePerUnit)
        assertEquals(10, item.packContentsCount)
        assertEquals("Strip", item.packContentsUnit)
        assertEquals(1, item.bonusQuantity)
        assertEquals(null, item.mathWarning)
        // Invoice total cross-check: 90,000 + 9,900 PPN = 99,900 matches statedGrandTotal
        val report = parsed.crossCheckReport
        assertTrue(report != null)
        assertEquals(false, report!!.hasSignificantDiscrepancy)
        assertEquals(true, report.ppnApplied)
    }

    @Test
    fun `invoice intelligence flags math discrepancy when printed total does not match`() {
        val invoiceJson = """
            {
              "invoiceNumber": "INV-ERR-01",
              "supplierName": "PT Enseval",
              "statedGrandTotal": 250000,
              "ppnIncludedInLinePrices": true,
              "items": [
                {
                  "invoiceItemName": "Sanmol Tablet",
                  "quantity": 2,
                  "unit": "Box",
                  "buyPricePerUnit": 25000,
                  "lineTotalPrinted": 95000,
                  "batchNumber": "SM01",
                  "expiryDateIso": "2028-06-30"
                }
              ]
            }
        """.trimIndent()

        val parsed = com.example.data.ai.InvoiceAnalyzer().parseInvoiceJson(invoiceJson, emptyList())
        assertTrue(parsed.items[0].mathWarning != null)
        assertTrue(parsed.crossCheckReport != null)
        assertEquals(true, parsed.crossCheckReport!!.hasSignificantDiscrepancy)
    }

    @Test
    fun `invoice cleaner strips Box Botol and packaging specs while preserving dosage and form`() {
        val helper = com.example.data.ai.InvoiceIntelligenceHelper

        val c1 = helper.cleanInvoiceItemNameAndPackaging("PARACETAMOL 500MG BOX")
        assertEquals("Paracetamol 500mg", c1.cleanName)
        assertEquals("Box", c1.detectedUnit)

        val c2 = helper.cleanInvoiceItemNameAndPackaging("SANMOL SYRUP 60ML BOTOL")
        assertEquals("Sanmol Syrup 60ml", c2.cleanName)
        assertEquals("Botol", c2.detectedUnit)

        val c3 = helper.cleanInvoiceItemNameAndPackaging("AMOXICILLIN 500MG KAP BOX @10 STR")
        assertEquals("Amoxicillin 500mg Kap", c3.cleanName)
        assertEquals("Box", c3.detectedUnit)
        assertEquals(10, c3.detectedPackCount)
        assertEquals("Strip", c3.detectedPackUnit)

        val c4 = helper.cleanInvoiceItemNameAndPackaging("OBH COMBI BATUK 100ML - BOTOL")
        assertEquals("OBH Combi Batuk 100ml", c4.cleanName)
        assertEquals("Botol", c4.detectedUnit)

        val c5 = helper.cleanInvoiceItemNameAndPackaging("ANTASIDA DOEN SYR BOTOL 60ML")
        assertEquals("Antasida Doen Syr 60ml", c5.cleanName)
        assertEquals("Botol", c5.detectedUnit)

        val c6 = helper.cleanInvoiceItemNameAndPackaging("BOX PARACETAMOL 500MG KAPLET")
        assertEquals("Paracetamol 500mg Kaplet", c6.cleanName)
        assertEquals("Box", c6.detectedUnit)

        val c7 = helper.cleanInvoiceItemNameAndPackaging("CETIRIZINE 10MG TAB (BOX/100)")
        assertEquals("Cetirizine 10mg Tab", c7.cleanName)
        assertEquals("Box", c7.detectedUnit)
        assertEquals(100, c7.detectedPackCount)

        val c8 = helper.cleanInvoiceItemNameAndPackaging("MOMETASONE 0.1% KRIM 10GR TUBE")
        assertEquals("Mometasone 0.1% Krim 10gr", c8.cleanName)
        assertEquals("Tube", c8.detectedUnit)

        val c9 = helper.cleanInvoiceItemNameAndPackaging("VITAMIN C 500MG TAB BOX 10x10")
        assertEquals("Vitamin C 500mg Tab", c9.cleanName)
        assertEquals("Box", c9.detectedUnit)
        assertEquals(100, c9.detectedPackCount)

        val c10 = helper.cleanInvoiceItemNameAndPackaging("Box")
        assertEquals("Box", c10.cleanName)

        // End-to-end JSON parsing for PT Pangestu Farmindo Muliatama style invoice + older archive match
        val catalog = listOf(
            Medicine(
                id = "med_sanmol_syr",
                name = "Sanmol Syrup 60ml",
                genericName = "Paracetamol",
                category = "Sirup",
                unit = "Botol",
                manufacturer = "PT Sanbe Farma",
                supplierName = "PT Pangestu Farmindo Muliatama"
            )
        )
        val archives = listOf(
            com.example.data.remote.InvoiceArchiveRecord(
                id = "arch_pfm_1",
                invoiceNumber = "PFM-001",
                supplierName = "PT Pangestu Farmindo Muliatama",
                items = listOf(
                    com.example.data.remote.InvoiceArchiveLine(
                        medicineId = "med_sanmol_syr",
                        medicineName = "SANMOL SYRUP 60ML BOTOL",
                        quantity = 6,
                        unit = "Botol",
                        buyPrice = 16_000L
                    )
                )
            )
        )
        val json = """
            {
              "invoiceNumber": "PFM-002",
              "supplierName": "PT Pangestu Farmindo Muliatama",
              "items": [
                {
                  "invoiceItemName": "SANMOL SYRUP 60ML BOTOL",
                  "manufacturer": "PT Sanbe Farma",
                  "category": "Sirup",
                  "matchedCatalogId": null,
                  "quantity": 10,
                  "unit": "btl",
                  "buyPricePerUnit": 16500,
                  "batchNumber": "SM2609",
                  "expiryDateIso": "2028-09-30"
                },
                {
                  "invoiceItemName": "AMOXICILLIN 500MG KAPLET BOX @10 STR",
                  "manufacturer": "PT Kimia Farma",
                  "category": "Tablet/Kapsul",
                  "matchedCatalogId": null,
                  "quantity": 5,
                  "unit": "",
                  "buyPricePerUnit": 45000,
                  "batchNumber": "AMX2610",
                  "expiryDateIso": "2028-10-31"
                }
              ]
            }
        """.trimIndent()

        val parsed = com.example.data.ai.InvoiceAnalyzer().parseInvoiceJson(json, catalog, archives)
        assertEquals(2, parsed.items.size)
        assertEquals("Sanmol Syrup 60ml", parsed.items[0].invoiceItemName)
        assertEquals("Botol", parsed.items[0].unit)
        assertEquals("med_sanmol_syr", parsed.items[0].matchedMedicineId)

        assertEquals("Amoxicillin 500mg Kaplet", parsed.items[1].invoiceItemName)
        assertEquals("Box", parsed.items[1].unit)
        assertEquals(10, parsed.items[1].packContentsCount)
        assertEquals("Strip", parsed.items[1].packContentsUnit)
    }
}


