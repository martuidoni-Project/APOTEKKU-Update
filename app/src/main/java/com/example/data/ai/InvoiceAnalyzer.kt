package com.example.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Log
import com.example.data.remote.InvoiceArchiveRecord
import com.example.data.remote.Medicine
import com.example.util.BatchFefoHelper
import com.example.util.MedicineMatcher
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

private const val TAG = "InvoiceAnalyzer"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 18_000L
private const val FINAL_RETRY_TIMEOUT_MS = 16_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|500|502|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403|404)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "overload",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
    "timed out",
    "timeout",
    "temporarily",
    "try again",
    "busy",
    "server error"
)

data class ExtractedInvoiceItem(
    val invoiceItemName: String,
    val matchedMedicineId: String?,
    val quantity: Int,
    val unit: String,
    val buyPricePerUnit: Long,
    val batchNumber: String,
    val manufacturer: String,
    val category: String,
    val expiryDateIso: String?,
    val hnaPerUnit: Long = 0L,
    val discountPercent: Double = 0.0,
    val bonusQuantity: Int = 0,
    val lineTotalPrinted: Long = 0L,
    val packContentsCount: Int = 1,
    val packContentsUnit: String = "",
    val mathWarning: String? = null,
    val manufacturerInferred: Boolean = false,
    val manufacturerSource: String = "",
    val priceIncludesPpn: Boolean = false
)

data class ExtractedInvoiceResult(
    val invoiceNumber: String,
    val supplierName: String,
    val items: List<ExtractedInvoiceItem>,
    val invoiceDateIso: String? = null,
    val dueDateIso: String? = null,
    val statedTaxAmount: Long? = null,
    val statedGrandTotal: Long? = null,
    val ppnIncludedInLinePrices: Boolean? = null,
    val crossCheckReport: InvoiceCrossCheckReport? = null
)

@Serializable
private data class InvoiceJsonItemPayload(
    val invoiceItemName: String? = null,
    val manufacturer: String? = null,
    val manufacturerSource: String? = null,
    val category: String? = null,
    val matchedCatalogId: String? = null,
    val quantity: Int? = null,
    val unit: String? = null,
    val packContentsCount: Int? = null,
    val packContentsUnit: String? = null,
    val hnaPerUnit: Long? = null,
    val discountPercent: Double? = null,
    val bonusQuantity: Int? = null,
    val lineTotalPrinted: Long? = null,
    val buyPricePerUnit: Long? = null,
    val batchNumber: String? = null,
    val expiryDateIso: String? = null
)

@Serializable
private data class InvoiceJsonPayload(
    val invoiceNumber: String? = null,
    val supplierName: String? = null,
    val invoiceDateIso: String? = null,
    val dueDateIso: String? = null,
    val statedTaxAmount: Long? = null,
    val statedGrandTotal: Long? = null,
    val ppnIncludedInLinePrices: Boolean? = null,
    val items: List<InvoiceJsonItemPayload> = emptyList()
)

class InvoiceAnalyzer {

    private val jsonParser = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val invoiceSchema = Schema.obj(
        properties = mapOf(
            "invoiceNumber" to Schema.string(description = "Nomor faktur atau surat jalan jika terbaca, atau FAK-BARU jika tidak terlihat"),
            "supplierName" to Schema.string(description = "Nama PBF / distributor pengirim faktur (misal Enseval, Kimia Farma Trading, Anugerah Argon)"),
            "invoiceDateIso" to Schema.string(
                description = "Tanggal faktur format YYYY-MM-DD jika terlihat, atau null",
                nullable = true
            ),
            "dueDateIso" to Schema.string(
                description = "Tanggal jatuh tempo pembayaran (TOP) format YYYY-MM-DD jika terlihat, atau null",
                nullable = true
            ),
            "statedTaxAmount" to Schema.integer(
                description = "Nominal PPN (11%) yang tercetak di bagian bawah faktur dalam Rupiah bulat, atau null jika tidak terpisah/tidak terlihat",
                nullable = true
            ),
            "statedGrandTotal" to Schema.integer(
                description = "Grand Total / Total Tagihan akhir yang tercetak di bagian bawah faktur dalam Rupiah bulat, atau null jika tidak terlihat",
                nullable = true
            ),
            "ppnIncludedInLinePrices" to Schema.boolean(
                description = "true jika kolom harga satuan / jumlah per baris sudah termasuk PPN, false jika PPN baru ditambahkan di bagian bawah faktur, null jika tidak pasti",
                nullable = true
            ),
            "items" to Schema.array(
                description = "Daftar obat-obatan yang tercantum dalam faktur (gabungkan seluruh halaman jika ada lebih dari 1 foto tanpa duplikasi)",
                items = Schema.obj(
                    properties = mapOf(
                        "invoiceItemName" to Schema.string(description = "Nama obat BERSIH (merek/zat aktif + dosis + bentuk sediaan seperti Tablet/Kaplet/Kapsul/Sirup/Salep/Tetes) TANPA kata kemasan seperti Box, Botol, Btl, Dus, Dos, Tube, Strip, Fls, Pack, Pcs, @10 STR, atau ISI 100"),
                        "manufacturer" to Schema.string(
                            description = "Nama pabrik / prinsipal pembuat obat (berbeda dari nama PBF distributor). Jika tercetak di faktur/singkatan (KF, SN, IF, FH, HXP, DX, NVL, CMB, dll.), tulis nama lengkap pabriknya. Jika TIDAK tercetak di faktur namun ini merek obat paten Indonesia yang sudah jelas (contoh Sanmol -> PT Sanbe Farma, OBH Combi -> PT Combiphar, Molagit -> PT Molex Ayus, Demacolin -> PT Coronet Crown, Farsifen -> PT Ifars, Renalyte -> PT Pratapa Nirmala (Fahrenheit), Hufagripp -> PT Gratia Husada Farma, Flucadex -> PT Graha Farma, Betadine -> PT Mahakam Beta Farma, Counterpain -> PT Taisho Pharmaceutical, FG Troches -> PT Meiji Indonesia), isi pabrik resminya. Jika obat generik polos tanpa kode pabrik, kosongkan (null)",
                            nullable = true
                        ),
                        "manufacturerSource" to Schema.string(
                            description = "Isi 'printed' jika nama/kode pabrik tertulis langsung di faktur, atau 'ai_recognized' jika pabrik tidak tercetak di faktur tetapi dikenali dari merek obat resmi Indonesia",
                            nullable = true
                        ),
                        "category" to Schema.string(
                            description = "Wajib pilih kategori rak paling sesuai dari: Tablet/Kapsul, Sirup, Tetes, Salep",
                            nullable = true
                        ),
                        "matchedCatalogId" to Schema.string(
                            description = "ID string obat dari daftar katalog gudang jika ini produk obat & pabrik yang sama (meski disingkat berbeda oleh PBF), atau null jika benar-benar obat/pabrik baru",
                            nullable = true
                        ),
                        "quantity" to Schema.integer(description = "Jumlah unit obat yang masuk sesuai faktur (bilangan bulat positif)"),
                        "unit" to Schema.string(description = "Satuan kemasan luar obat pada faktur (dipisahkan dari nama obat), misal: Box, Botol, Strip, Tube, Vial, Ampul, Sachet"),
                        "packContentsCount" to Schema.integer(
                            description = "Isi kemasan per 1 unit jika tertulis di nama/keterangan faktur (misal @10 STR -> 10, BOX 100 TAB -> 100, 10x10 -> 100), atau 1 jika tidak ada",
                            nullable = true
                        ),
                        "packContentsUnit" to Schema.string(
                            description = "Satuan isi di dalam kemasan jika packContentsCount > 1 (misal Strip, Tablet, Kapsul, Botol, Sachet), atau null",
                            nullable = true
                        ),
                        "hnaPerUnit" to Schema.integer(
                            description = "Harga kotor / HNA per satuan faktur sebelum diskon dalam Rupiah bulat, atau null jika tidak tercantum",
                            nullable = true
                        ),
                        "discountPercent" to Schema.double(
                            description = "Persentase diskon baris item (misal 5.0 atau 2.5), atau 0.0 jika tidak ada",
                            nullable = true
                        ),
                        "bonusQuantity" to Schema.integer(
                            description = "Jumlah bonus / free goods bila tercetak pada baris ini, atau 0",
                            nullable = true
                        ),
                        "lineTotalPrinted" to Schema.integer(
                            description = "Total / subtotal harga tercetak pada kolom paling kanan baris ini (Rupiah bulat), atau null jika tidak terlihat",
                            nullable = true
                        ),
                        "buyPricePerUnit" to Schema.integer(description = "Harga beli netto per satuan faktur setelah diskon dalam Rupiah (angka bulat tanpa titik), 0 jika tidak tercantum"),
                        "batchNumber" to Schema.string(description = "Nomor batch / lot jika tercantum, atau string kosong"),
                        "expiryDateIso" to Schema.string(
                            description = "Tanggal kadaluarsa format YYYY-MM-DD jika tercantum (jika hanya MM/YYYY gunakan hari terakhir bulan tsb), atau null",
                            nullable = true
                        )
                    ),
                    optionalProperties = listOf(
                        "manufacturer",
                        "manufacturerSource",
                        "category",
                        "matchedCatalogId",
                        "packContentsCount",
                        "packContentsUnit",
                        "hnaPerUnit",
                        "discountPercent",
                        "bonusQuantity",
                        "lineTotalPrinted",
                        "batchNumber",
                        "expiryDateIso"
                    )
                )
            )
        ),
        optionalProperties = listOf(
            "invoiceDateIso",
            "dueDateIso",
            "statedTaxAmount",
            "statedGrandTotal",
            "ppnIncludedInLinePrices"
        )
    )

    private fun createConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = invoiceSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = createConfig(ThinkingLevel.MEDIUM)
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = createConfig(ThinkingLevel.MINIMAL)
        )
    }

    private suspend fun <T> runWithFallback(
        onRetryStatus: ((String) -> Unit)? = null,
        block: suspend (GenerativeModel) -> T
    ): T {
        val attemptConfigs = listOf(
            primaryModel to PRIMARY_TIMEOUT_MS,
            fallbackModel to FALLBACK_TIMEOUT_MS,
            fallbackModel to FINAL_RETRY_TIMEOUT_MS
        )
        return executeWithBackoff(
            retryDelaysMs = listOf(1_200L, 2_400L),
            onRetry = { nextAttempt, maxAttempts, _ ->
                val statusText = if (nextAttempt == 2) {
                    "Server AI sedang padat, beralih ke jalur cadangan ($nextAttempt/$maxAttempts)..."
                } else {
                    "Lonjakan permintaan terdeteksi, mencoba ulang otomatis ($nextAttempt/$maxAttempts)..."
                }
                Log.w(TAG, "Retrying AI request automatically (attempt $nextAttempt/$maxAttempts)")
                onRetryStatus?.invoke(statusText)
            }
        ) { attemptIndex ->
            val (model, timeoutMs) = attemptConfigs[attemptIndex.coerceIn(0, attemptConfigs.lastIndex)]
            withTimeout(timeoutMs) { block(model) }
        }
    }

    suspend fun analyzeInvoicePhoto(
        bitmap: Bitmap,
        existingCatalog: List<Medicine>,
        onRetryStatus: ((String) -> Unit)? = null
    ): ExtractedInvoiceResult = analyzeInvoicePhotos(
        bitmaps = listOf(bitmap),
        existingCatalog = existingCatalog,
        invoiceArchives = emptyList(),
        onRetryStatus = onRetryStatus
    )

    suspend fun analyzeInvoicePhotos(
        bitmaps: List<Bitmap>,
        existingCatalog: List<Medicine>,
        invoiceArchives: List<InvoiceArchiveRecord> = emptyList(),
        onRetryStatus: ((String) -> Unit)? = null
    ): ExtractedInvoiceResult {
        require(bitmaps.isNotEmpty()) { "Minimal 1 foto faktur diperlukan." }

        val catalogLines = InvoiceIntelligenceHelper.buildCatalogPromptLines(
            catalog = existingCatalog,
            maxItems = 250
        )
        val aliasHints = InvoiceIntelligenceHelper.extractPbfAliasHints(
            archives = invoiceArchives,
            catalog = existingCatalog,
            limit = 60
        )
        val aliasSection = if (aliasHints.isEmpty()) {
            ""
        } else {
            val formattedAliases = aliasHints.joinToString("\n") { hint ->
                "${hint.supplierName}: \"${hint.invoiceItemName}\" -> ${hint.medicineId} (${hint.medicineName})"
            }
            """

            Riwayat Alias Faktur PBF Sebelumnya (gunakan sebagai referensi kuat jika PBF menulis singkatan yang sama):
            $formattedAliases
            """.trimIndent()
        }

        val multiPageHint = if (bitmaps.size > 1) {
            "PERHATIAN MULTI-HALAMAN: Foto-foto di atas (${bitmaps.size} halaman) adalah lembar berurutan dari SATU faktur yang sama. Baca semua halaman dan gabungkan seluruh baris item secara berurutan tanpa menduplikasi item yang sama jika terpotong di pergantian halaman."
        } else {
            ""
        }

        val promptText = """
            Anda adalah apoteker & auditor faktur gudang farmasi apotek di Indonesia.
            Tugas Anda: baca foto faktur pembelian / surat jalan PBF ini dengan sangat teliti kolom demi kolom, lalu ekstrak:
            1. Header faktur: `invoiceNumber`, `supplierName` (PBF pengirim), `invoiceDateIso` (tgl faktur), `dueDateIso` (jatuh tempo), `statedTaxAmount` (nominal PPN), `statedGrandTotal` (total tagihan akhir), dan `ppnIncludedInLinePrices`.
            2. Setiap baris item obat: `invoiceItemName`, `manufacturer` (pabrik prinsipal, BUKAN nama PBF), `category`, `matchedCatalogId`, `quantity`, `unit`, `packContentsCount` & `packContentsUnit` (jika tertulis isi kemasan seperti "@10 STR" atau "BOX 100 TAB"), `hnaPerUnit` (harga sebelum diskon), `discountPercent`, `bonusQuantity`, `lineTotalPrinted` (jumlah harga tercetak di kolom kanan baris), `buyPricePerUnit` (harga netto satuan setelah diskon), `batchNumber`, dan `expiryDateIso` (YYYY-MM-DD).
            $multiPageHint

            ATURAN KETELITIAN TABEL, PEMBERSIHAN NAMA OBAT, ANTI-DUPLIKASI & PENCOCOKAN KATALOG:
            - WAJIB BERSIHKAN `invoiceItemName` DARI KATA KEMASAN: Banyak faktur PBF (termasuk format seperti PT Pangestu Farmindo Muliatama dan sejenisnya) mencantumkan kata kemasan seperti `Box`, `Botol`, `Btl`, `Dus`, `Dos`, `Fls`, `Tube`, `Strip`, `Str`, `Pack`, `Pcs`, `Vial`, `Amp`, `@10 STR`, `BOX/100`, atau `ISI 10` tepat di kolom nama barang.
              JANGAN masukkan kata-kata kemasan tersebut ke `invoiceItemName`! Pindahkan kemasan luar ke kolom `unit` (`Box`, `Botol`, `Tube`, dll.) dan isi kemasan ke `packContentsCount` + `packContentsUnit`.
              Contoh benar:
              * Tertulis `"PARACETAMOL 500MG BOX"` -> `invoiceItemName="Paracetamol 500mg"`, `unit="Box"`
              * Tertulis `"OBH COMBI 100ML BOTOL"` -> `invoiceItemName="OBH Combi 100ml"`, `unit="Botol"`
              * Tertulis `"AMOXICILLIN 500MG KAP BOX @10 STR"` -> `invoiceItemName="Amoxicillin 500mg Kaplet"`, `unit="Box"`, `packContentsCount=10`, `packContentsUnit="Strip"`
              * Tertulis `"GENTAMICIN SALEP 5GR TUBE"` -> `invoiceItemName="Gentamicin Salep 5gr"`, `unit="Tube"`
              * Tetap pertahankan nama obat, dosis (mg/ml/gr/%), volume (60ml/100ml), dan bentuk sediaan (Tablet/Kaplet/Kapsul/Sirup/Suspensi/Salep/Krim/Tetes).
            - Periksa sejajar per baris agar nomor batch, tanggal ED, qty, dan harga tidak tertukar dengan baris atas/bawahnya.
            - Jika ada keterangan isi kemasan (misal "2 BOX @10 STR" atau "1 DUS 100 KAP"), isi `quantity=2`, `unit="Box"`, `packContentsCount=10`, `packContentsUnit="Strip"`.
            - Wajib isi `category` untuk setiap item dari 4 kategori gudang: **Tablet/Kapsul**, **Sirup**, **Tetes**, atau **Salep**.
            - Bedakan Nama PBF Distributor dengan Nama Pabrik/Prinsipal pembuat obat (`manufacturer`).
              * Jika nama/singkatan pabrik tercetak di faktur (mis. KF, SN, KLB, DX, HXP, HJ, NVL, BRN, CMB, PHP, INAF, IF/IFR, FH/FHR, FRN, DNK, GDN, ACT, PYD, CRN, MLX, ERL, PRM, GRF, HFA, MRS, ITB, MPR, LPI, MJI, TKD, TSH, HLN/GSK, SNF, PFZ, NVT, OTS, ABT, MNR, BRL, YRN, SMC, MHB), tulis nama resmi pabriknya dan isi `manufacturerSource="printed"`.
              * Jika faktur TIDAK mencetak kolom pabrik, tetapi obatnya adalah merek/paten Indonesia yang jelas dan pasti (contoh: Sanmol, Amoxsan, Mefinal -> PT Sanbe Farma; OBH Combi, Insto -> PT Combiphar; Promag, Entrostop, Woods -> PT Kalbe Farma; Proris, Polysilane, Microlax, Praxion -> PT Pharos Indonesia; Rhinos, Stimuno, Vometa -> PT Dexa Medica; Molagit -> PT Molex Ayus; Demacolin -> PT Coronet Crown; Farsifen, Fasidol -> PT Ifars; Hufagripp, Grantusif -> PT Gratia Husada Farma; Flucadex -> PT Graha Farma; Renalyte, Farmadol -> PT Pratapa Nirmala (Fahrenheit); Counterpain, Tempra -> PT Taisho Pharmaceutical; Betadine -> PT Mahakam Beta Farma; FG Troches -> PT Meiji Indonesia; Biogesic, Decolgen, Diatabs, Degirol, Silex -> PT Darya-Varia Laboratoria), isi nama pabrik resminya dan WAJIB isi `manufacturerSource="ai_recognized"` agar apoteker bisa mengecek sebelum disimpan.
              * PENTING: Untuk obat **generik polos** (mis. Paracetamol 500mg, Amoxicillin 500mg, Omeprazole 20mg) yang TIDAK punya nama/kode pabrik di faktur, JANGAN menebak pabrik — kosongkan `manufacturer` (null).
            - Cocokkan (`matchedCatalogId`) ke item katalog gudang di bawah ini HANYA apabila **nama obat/zat aktif + dosis + bentuk sediaan + pabriknya benar-benar produk yang sama**, meskipun cara penulisan/singkatan di faktur berbeda.
            - PERINGATAN KERAS: Nama pabrik (`manufacturer`) atau PBF yang sama BUKAN berarti obatnya sama! Jika nama obat, zat aktif, dosis (mg/ml), atau bentuk sediaan (Tablet vs Sirup vs Salep vs Tetes) berbeda meskipun pabriknya sama, WAJIB isi `matchedCatalogId` dengan null agar tersimpan sebagai obat baru dan tidak menimpa obat lain.
            $aliasSection

            Katalog Gudang Saat Ini:
            $catalogLines
        """.trimIndent()

        val inputContent = content {
            bitmaps.forEach { bmp ->
                image(bmp)
            }
            text(promptText)
        }

        val rawJson = runWithFallback(onRetryStatus = onRetryStatus) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(inputContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (rawJson.isBlank()) {
            throw IllegalStateException("AI tidak mengembalikan hasil pembacaan faktur.")
        }

        return parseInvoiceJson(rawJson, existingCatalog, invoiceArchives)
    }

    internal fun parseInvoiceJson(
        rawJson: String,
        existingCatalog: List<Medicine>,
        invoiceArchives: List<InvoiceArchiveRecord> = emptyList()
    ): ExtractedInvoiceResult {
        val payload = jsonParser.decodeFromString<InvoiceJsonPayload>(rawJson)
        val invoiceNumber = payload.invoiceNumber?.trim()?.takeUnless { it.isBlank() || it == "null" } ?: "FAK-BARU"
        val supplierName = payload.supplierName?.trim()?.takeUnless { it.isBlank() || it == "null" } ?: "Supplier Umum"
        val invoiceDateIso = normalizeFlexibleExpiryToIso(payload.invoiceDateIso)
        val dueDateIso = normalizeFlexibleExpiryToIso(payload.dueDateIso)
        val statedTaxAmount = payload.statedTaxAmount?.takeIf { it > 0L }
        val statedGrandTotal = payload.statedGrandTotal?.takeIf { it > 0L }
        val ppnIncludedInLinePrices = payload.ppnIncludedInLinePrices
        val catalogById = existingCatalog.associateBy { it.id }

        val parsedItems = mutableListOf<ExtractedInvoiceItem>()
        for (itemObj in payload.items) {
            val rawName = itemObj.invoiceItemName?.trim()?.takeUnless { it.isBlank() || it == "null" } ?: continue
            val cleanedNameInfo = InvoiceIntelligenceHelper.cleanInvoiceItemNameAndPackaging(rawName)
            val cleanName = cleanedNameInfo.cleanName.ifBlank { rawName }
            val aiRawManufacturer = itemObj.manufacturer?.trim()
                ?.takeUnless { it.isBlank() || it == "null" }
                .orEmpty()
            val aiMfgSourceRaw = itemObj.manufacturerSource?.trim()?.lowercase().orEmpty()
            val resolvedMfgPair: Pair<String, String> = if (aiRawManufacturer.isNotBlank()) {
                val canonical = MedicineMatcher.resolveCanonicalManufacturer(aiRawManufacturer, existingCatalog)
                val source = if (aiMfgSourceRaw == "ai_recognized" || aiMfgSourceRaw == "recognized" || aiMfgSourceRaw == "inferred") {
                    "ai_recognized"
                } else {
                    "printed"
                }
                canonical to source
            } else {
                val fromClean = MedicineMatcher.inferManufacturerWithSource(cleanName, "", existingCatalog)
                val fromRaw = if (fromClean.name.isBlank()) {
                    MedicineMatcher.inferManufacturerWithSource(rawName, "", existingCatalog)
                } else {
                    fromClean
                }
                fromRaw.name to fromRaw.source
            }
            val manufacturer = resolvedMfgPair.first
            val manufacturerSource = resolvedMfgPair.second
            val manufacturerInferred = manufacturer.isNotBlank() &&
                manufacturerSource in setOf("ai_recognized", "brand", "catalog")
            val rawCategory = itemObj.category?.trim()?.takeUnless { it.isBlank() || it == "null" }
            val resolvedCategory = BatchFefoHelper.inferCategory(cleanName, rawCategory)

            val aiMatchedId = itemObj.matchedCatalogId?.trim()?.takeIf { it.isNotBlank() && it != "null" }
            val validatedAiMatch = aiMatchedId
                ?.let { catalogById[it] }
                ?.takeIf { candidate ->
                    MedicineMatcher.isCompatibleMatch(cleanName, manufacturer, candidate) ||
                        MedicineMatcher.isCompatibleMatch(rawName, manufacturer, candidate)
                }
            val validMatchedId = validatedAiMatch?.id
                ?: InvoiceIntelligenceHelper.findArchiveAliasMatchId(
                    rawName = rawName,
                    supplierName = supplierName,
                    manufacturer = manufacturer,
                    archives = invoiceArchives,
                    catalog = existingCatalog
                )
                ?: MedicineMatcher.findBestMatch(cleanName, manufacturer, existingCatalog)?.id

            val qty = (itemObj.quantity ?: 1).coerceAtLeast(1)
            val unit = InvoiceIntelligenceHelper.normalizeInvoiceUnit(itemObj.unit)
                ?: cleanedNameInfo.detectedUnit
                ?: when (resolvedCategory) {
                    BatchFefoHelper.CATEGORY_SALEP -> "Tube"
                    BatchFefoHelper.CATEGORY_SIRUP, BatchFefoHelper.CATEGORY_TETES -> "Botol"
                    else -> "Box"
                }
            val hnaPerUnit = (itemObj.hnaPerUnit ?: 0L).coerceAtLeast(0L)
            val discountPercent = (itemObj.discountPercent ?: 0.0).coerceIn(0.0, 95.0)
            val bonusQuantity = (itemObj.bonusQuantity ?: 0).coerceAtLeast(0)
            val lineTotalPrinted = (itemObj.lineTotalPrinted ?: 0L).coerceAtLeast(0L)
            val aiPackCount = (itemObj.packContentsCount ?: 1).coerceAtLeast(1)
            val packContentsCount = if (aiPackCount > 1) {
                aiPackCount
            } else {
                cleanedNameInfo.detectedPackCount ?: 1
            }
            val aiPackUnit = InvoiceIntelligenceHelper.normalizeInvoiceUnit(itemObj.packContentsUnit).orEmpty()
            val packContentsUnit = aiPackUnit.ifBlank {
                if (packContentsCount > 1) cleanedNameInfo.detectedPackUnit.orEmpty() else ""
            }

            val resolvedPriceMeta = InvoiceIntelligenceHelper.resolveNetUnitPriceWithMeta(
                quantity = qty,
                buyPricePerUnit = (itemObj.buyPricePerUnit ?: 0L).coerceAtLeast(0L),
                hnaPerUnit = hnaPerUnit,
                discountPercent = discountPercent,
                lineTotalPrinted = lineTotalPrinted,
                ppnIncludedInLinePrices = ppnIncludedInLinePrices
            )
            val effectiveBuyPrice = resolvedPriceMeta.unitPrice

            val batch = itemObj.batchNumber?.trim()?.takeUnless { it == "null" }.orEmpty()
            val rawExpiry = itemObj.expiryDateIso?.trim()?.takeUnless { it.isBlank() || it == "null" }
            val expiryIso = normalizeFlexibleExpiryToIso(rawExpiry) ?: rawExpiry

            val mathWarning = InvoiceIntelligenceHelper.buildLineMathWarning(
                quantity = qty,
                effectiveUnitPrice = effectiveBuyPrice,
                hnaPerUnit = hnaPerUnit,
                discountPercent = discountPercent,
                lineTotalPrinted = lineTotalPrinted,
                expiryDateIso = expiryIso
            )

            parsedItems.add(
                ExtractedInvoiceItem(
                    invoiceItemName = cleanName,
                    matchedMedicineId = validMatchedId,
                    quantity = qty,
                    unit = unit,
                    buyPricePerUnit = effectiveBuyPrice,
                    batchNumber = batch,
                    manufacturer = manufacturer,
                    category = resolvedCategory,
                    expiryDateIso = expiryIso,
                    hnaPerUnit = hnaPerUnit,
                    discountPercent = discountPercent,
                    bonusQuantity = bonusQuantity,
                    lineTotalPrinted = lineTotalPrinted,
                    packContentsCount = packContentsCount,
                    packContentsUnit = packContentsUnit,
                    mathWarning = mathWarning,
                    manufacturerInferred = manufacturerInferred,
                    manufacturerSource = manufacturerSource,
                    priceIncludesPpn = resolvedPriceMeta.includesPpn
                )
            )
        }

        val crossCheckReport = InvoiceIntelligenceHelper.verifyInvoiceTotals(
            items = parsedItems,
            statedTaxAmount = statedTaxAmount,
            statedGrandTotal = statedGrandTotal,
            ppnIncludedInLinePrices = ppnIncludedInLinePrices
        )

        return ExtractedInvoiceResult(
            invoiceNumber = invoiceNumber,
            supplierName = supplierName,
            items = parsedItems,
            invoiceDateIso = invoiceDateIso,
            dueDateIso = dueDateIso,
            statedTaxAmount = statedTaxAmount,
            statedGrandTotal = statedGrandTotal,
            ppnIncludedInLinePrices = ppnIncludedInLinePrices,
            crossCheckReport = crossCheckReport
        )
    }

    companion object {
        suspend fun loadScaledBitmapFromUri(
            context: Context,
            uri: Uri,
            maxDim: Int = 1800,
            enhanceForOcr: Boolean = true
        ): Bitmap =
            withContext(Dispatchers.IO) {
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, boundsOpts)
                }

                var sampleSize = 1
                val longest = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
                if (longest <= 0) {
                    throw IllegalStateException("Ukuran gambar faktur tidak valid atau file rusak.")
                }
                while (longest / sampleSize > maxDim * 2) {
                    sampleSize *= 2
                }

                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = if (enhanceForOcr) Bitmap.Config.ARGB_8888 else Bitmap.Config.RGB_565
                }
                val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, decodeOpts)
                } ?: throw IllegalStateException("Gagal membaca gambar faktur")

                val rotationDegrees = context.contentResolver.openInputStream(uri)?.use { stream ->
                    val exif = ExifInterface(stream)
                    when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                        else -> 0f
                    }
                } ?: 0f

                val decodedMax = maxOf(decoded.width, decoded.height).coerceAtLeast(1)
                val scale = (maxDim.toFloat() / decodedMax.toFloat()).coerceAtMost(1f)
                val oriented = try {
                    if (scale < 1f || rotationDegrees != 0f) {
                        val matrix = Matrix().apply {
                            if (scale < 1f) postScale(scale, scale)
                            if (rotationDegrees != 0f) postRotate(rotationDegrees)
                        }
                        val transformed = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
                        if (transformed !== decoded) {
                            decoded.recycle()
                        }
                        transformed
                    } else {
                        decoded
                    }
                } catch (e: Throwable) {
                    if (!decoded.isRecycled) decoded.recycle()
                    throw e
                }

                if (enhanceForOcr) {
                    try {
                        val enhanced = InvoiceIntelligenceHelper.enhanceBitmapForInvoiceOcr(oriented)
                        if (enhanced !== oriented) {
                            oriented.recycle()
                        }
                        enhanced
                    } catch (e: Throwable) {
                        if (!oriented.isRecycled) oriented.recycle()
                        throw e
                    }
                } else {
                    oriented
                }
            }

        private val ISO_DATE_FORMAT_TL = object : ThreadLocal<SimpleDateFormat>() {
            override fun initialValue(): SimpleDateFormat =
                SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
        }
        private val EXPIRY_YMD_REGEX = Regex("^(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})$")
        private val EXPIRY_DMY_REGEX = Regex("^(\\d{1,2})[-/.](\\d{1,2})[-/.](\\d{2}|\\d{4})$")
        private val EXPIRY_DM_NAME_Y_REGEX = Regex("^(\\d{1,2})\\s*[-/.\\s]\\s*([A-Za-z]+)\\s*[-/.\\s]\\s*(\\d{2}|\\d{4})$")
        private val EXPIRY_YM_REGEX = Regex("^(\\d{4})[-/.](\\d{1,2})$")
        private val EXPIRY_MY_REGEX = Regex("^(\\d{1,2})[-/.](\\d{2}|\\d{4})$")
        private val EXPIRY_MONTH_NAME_Y_REGEX = Regex("^([A-Za-z]+)\\s*[-/.\\s]\\s*(\\d{2}|\\d{4})$")
        private val INVOICE_EXPIRY_MONTHS = mapOf(
            "jan" to 1, "januari" to 1, "january" to 1,
            "feb" to 2, "februari" to 2, "february" to 2,
            "mar" to 3, "maret" to 3, "march" to 3,
            "apr" to 4, "april" to 4,
            "mei" to 5, "may" to 5,
            "jun" to 6, "juni" to 6, "june" to 6,
            "jul" to 7, "juli" to 7, "july" to 7,
            "agu" to 8, "agt" to 8, "agustus" to 8, "aug" to 8, "august" to 8,
            "sep" to 9, "sept" to 9, "september" to 9,
            "okt" to 10, "oktober" to 10, "oct" to 10, "october" to 10,
            "nov" to 11, "november" to 11,
            "des" to 12, "desember" to 12, "dec" to 12, "december" to 12
        )
        private val HTTP_401_REGEX = Regex("\\b401\\b")
        private val HTTP_403_REGEX = Regex("\\b403\\b")
        private val HTTP_404_REGEX = Regex("\\b404\\b")
        private val HTTP_SERVER_BUSY_REGEX = Regex("\\b(?:500|502|503|504)\\b")
        private val HTTP_429_REGEX = Regex("\\b429\\b")
        private val HTTP_400_REGEX = Regex("\\b400\\b")
        private val SAFE_ERROR_REASON_REGEX = Regex(
            "\\b(?:PERMISSION_DENIED|UNAUTHENTICATED|API_KEY_[A-Z_]+|SERVICE_DISABLED|BILLING_DISABLED|APP_CHECK_[A-Z_]+|FIREBASE_APP_CHECK[A-Z_]*|RECAPTCHA_[A-Z_]+|KEY_TYPE_INVALID|PACKAGE_NAME_MISMATCH|SITE_KEY_INVALID|INVALID_APP_CHECK|TOO_MANY_ATTEMPTS|RESOURCE_EXHAUSTED|NOT_FOUND)\\b"
        )

        private fun daysInMonth(year: Int, month: Int): Int {
            return when (month) {
                1, 3, 5, 7, 8, 10, 12 -> 31
                4, 6, 9, 11 -> 30
                2 -> if ((year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)) 29 else 28
                else -> 0
            }
        }

        private fun isValidCalendarDate(year: Int, month: Int, day: Int): Boolean {
            if (year !in 2000..2100 || month !in 1..12) return false
            return day in 1..daysInMonth(year, month)
        }

        fun normalizeFlexibleExpiryToIso(raw: String?): String? {
            val clean = raw?.trim().orEmpty()
            if (clean.isEmpty() || clean.equals("null", ignoreCase = true)) return null

            EXPIRY_YMD_REGEX.matchEntire(clean)?.let { m ->
                val y = m.groupValues[1].toIntOrNull() ?: return null
                val mo = m.groupValues[2].toIntOrNull() ?: return null
                val d = m.groupValues[3].toIntOrNull() ?: return null
                return if (isValidCalendarDate(y, mo, d)) {
                    String.format(Locale.US, "%04d-%02d-%02d", y, mo, d)
                } else null
            }

            EXPIRY_DMY_REGEX.matchEntire(clean)?.let { m ->
                val d = m.groupValues[1].toIntOrNull() ?: return null
                val mo = m.groupValues[2].toIntOrNull() ?: return null
                val yStr = m.groupValues[3]
                val yRaw = yStr.toIntOrNull() ?: return null
                val y = if (yStr.length == 2) 2000 + yRaw else yRaw
                return if (isValidCalendarDate(y, mo, d)) {
                    String.format(Locale.US, "%04d-%02d-%02d", y, mo, d)
                } else null
            }

            EXPIRY_DM_NAME_Y_REGEX.matchEntire(clean)?.let { m ->
                val d = m.groupValues[1].toIntOrNull() ?: return null
                val mo = INVOICE_EXPIRY_MONTHS[m.groupValues[2].lowercase(Locale.US)] ?: return null
                val yStr = m.groupValues[3]
                val yRaw = yStr.toIntOrNull() ?: return null
                val y = if (yStr.length == 2) 2000 + yRaw else yRaw
                return if (isValidCalendarDate(y, mo, d)) {
                    String.format(Locale.US, "%04d-%02d-%02d", y, mo, d)
                } else null
            }

            EXPIRY_YM_REGEX.matchEntire(clean)?.let { m ->
                val y = m.groupValues[1].toIntOrNull() ?: return null
                val mo = m.groupValues[2].toIntOrNull() ?: return null
                if (y !in 2000..2100 || mo !in 1..12) return null
                val d = daysInMonth(y, mo)
                return String.format(Locale.US, "%04d-%02d-%02d", y, mo, d)
            }

            EXPIRY_MY_REGEX.matchEntire(clean)?.let { m ->
                val mo = m.groupValues[1].toIntOrNull() ?: return null
                val yStr = m.groupValues[2]
                val yRaw = yStr.toIntOrNull() ?: return null
                if (yStr.length == 2 && yRaw !in 20..99) return null
                val y = if (yStr.length == 2) 2000 + yRaw else yRaw
                if (y !in 2000..2100 || mo !in 1..12) return null
                val d = daysInMonth(y, mo)
                return String.format(Locale.US, "%04d-%02d-%02d", y, mo, d)
            }

            EXPIRY_MONTH_NAME_Y_REGEX.matchEntire(clean)?.let { m ->
                val mo = INVOICE_EXPIRY_MONTHS[m.groupValues[1].lowercase(Locale.US)] ?: return null
                val yStr = m.groupValues[2]
                val yRaw = yStr.toIntOrNull() ?: return null
                val y = if (yStr.length == 2) 2000 + yRaw else yRaw
                if (y !in 2000..2100) return null
                val d = daysInMonth(y, mo)
                return String.format(Locale.US, "%04d-%02d-%02d", y, mo, d)
            }

            return null
        }

        fun isValidOrBlankExpiry(raw: String?): Boolean {
            return raw.isNullOrBlank() || normalizeFlexibleExpiryToIso(raw) != null
        }

        fun formatIsoToDisplayInput(raw: String?): String {
            val clean = raw?.trim().orEmpty()
            if (clean.isEmpty() || clean.equals("null", ignoreCase = true)) return ""
            val iso = normalizeFlexibleExpiryToIso(clean) ?: return clean
            val parts = iso.split("-")
            if (parts.size != 3) return clean
            return "${parts[2]}/${parts[1]}/${parts[0]}"
        }

        fun isoToUtcPickerMillis(raw: String?): Long? {
            val iso = normalizeFlexibleExpiryToIso(raw) ?: return null
            val parts = iso.split("-")
            if (parts.size != 3) return null
            val y = parts[0].toIntOrNull() ?: return null
            val mo = parts[1].toIntOrNull() ?: return null
            val d = parts[2].toIntOrNull() ?: return null
            return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                clear()
                set(y, mo - 1, d, 0, 0, 0)
            }.timeInMillis
        }

        fun utcPickerMillisToIso(utcMillis: Long): String {
            val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                timeInMillis = utcMillis
            }
            val y = cal.get(Calendar.YEAR)
            val mo = cal.get(Calendar.MONTH) + 1
            val d = cal.get(Calendar.DAY_OF_MONTH)
            return String.format(Locale.US, "%04d-%02d-%02d", y, mo, d)
        }

        fun parseIsoDateToMillis(iso: String?): Long? {
            val normalizedIso = normalizeFlexibleExpiryToIso(iso) ?: return null
            return try {
                ISO_DATE_FORMAT_TL.get()?.parse(normalizedIso)?.time
            } catch (_: Exception) {
                null
            }
        }

        internal fun isTransientErrorDetails(className: String, message: String?): Boolean {
            val lowerClass = className.lowercase(Locale.US)
            val lowerMsg = message.orEmpty().lowercase(Locale.US)

            if ("app check" in lowerMsg ||
                "invalid argument" in lowerMsg ||
                "permission denied" in lowerMsg ||
                "api key" in lowerMsg ||
                NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(lowerMsg)
            ) {
                return false
            }

            if (lowerClass == "requesttimeoutexception" ||
                lowerClass == "quotaexceededexception" ||
                lowerClass == "timeoutcancellationexception" ||
                lowerClass == "sockettimeoutexception" ||
                lowerClass == "serviceunavailableexception"
            ) {
                return true
            }

            if (TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(lowerMsg) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in lowerMsg }
            ) {
                return true
            }

            return lowerClass == "serverexception" && lowerMsg.isBlank()
        }

        fun isTransientAiFailure(error: Throwable): Boolean {
            val chain = generateSequence(error) { it.cause }.take(5).toList()
            for (cause in chain) {
                if (cause is RequestTimeoutException ||
                    cause is QuotaExceededException ||
                    cause is TimeoutCancellationException ||
                    cause is java.net.SocketTimeoutException
                ) {
                    return true
                }
                if (isTransientErrorDetails(cause::class.java.simpleName, cause.message)) {
                    return true
                }
            }
            return false
        }

        suspend fun <T> executeWithBackoff(
            retryDelaysMs: List<Long> = listOf(1_200L, 2_400L),
            onRetry: ((nextAttempt: Int, maxAttempts: Int, error: Throwable) -> Unit)? = null,
            attemptBlock: suspend (attemptIndex: Int) -> T
        ): T {
            val maxAttempts = 1 + retryDelaysMs.size
            var lastFailure: Throwable? = null
            for (attemptIndex in 0 until maxAttempts) {
                try {
                    return attemptBlock(attemptIndex)
                } catch (e: TimeoutCancellationException) {
                    currentCoroutineContext().ensureActive()
                    lastFailure = e
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    if (!isTransientAiFailure(e)) {
                        throw e
                    }
                    lastFailure = e
                }

                if (attemptIndex < retryDelaysMs.size) {
                    onRetry?.invoke(attemptIndex + 2, maxAttempts, lastFailure!!)
                    val waitMs = retryDelaysMs[attemptIndex].coerceAtLeast(0L)
                    if (waitMs > 0L) {
                        delay(waitMs)
                    }
                }
            }
            throw lastFailure ?: IllegalStateException("Permintaan AI gagal setelah $maxAttempts percobaan.")
        }

        private fun extractSafeAiErrorCode(
            rawCombined: String,
            lowerCombined: String,
            chain: List<Throwable>
        ): String? {
            val matchedReason = SAFE_ERROR_REASON_REGEX.find(rawCombined)?.value
            if (matchedReason != null) return matchedReason

            return when {
                "recaptcha" in lowerCombined && ("too many" in lowerCombined || "throttle" in lowerCombined) -> "RECAPTCHA_THROTTLE"
                "recaptcha" in lowerCombined && ("invalid" in lowerCombined || "mismatch" in lowerCombined) -> "RECAPTCHA_KEY_INVALID"
                "recaptcha" in lowerCombined -> "RECAPTCHA_ERROR"
                "app check" in lowerCombined || "appcheck" in lowerCombined -> {
                    when {
                        "too many" in lowerCombined || "throttle" in lowerCombined -> "APP_CHECK_THROTTLE"
                        "expired" in lowerCombined -> "APP_CHECK_EXPIRED"
                        "invalid" in lowerCombined -> "APP_CHECK_INVALID"
                        HTTP_403_REGEX.containsMatchIn(lowerCombined) -> "APP_CHECK_403"
                        else -> "APP_CHECK_ERROR"
                    }
                }
                HTTP_403_REGEX.containsMatchIn(lowerCombined) -> "HTTP_403"
                HTTP_401_REGEX.containsMatchIn(lowerCombined) -> "HTTP_401"
                HTTP_404_REGEX.containsMatchIn(lowerCombined) -> "HTTP_404"
                "permission denied" in lowerCombined -> "PERMISSION_DENIED"
                "api key" in lowerCombined || "api_key" in lowerCombined -> "API_KEY_ERROR"
                chain.any { it::class.java.simpleName.contains("AppCheck", ignoreCase = true) } -> "APP_CHECK_EXCEPTION"
                else -> null
            }
        }

        fun formatIndonesianAiError(
            error: Throwable,
            defaultMessage: String = "Gagal membaca foto faktur. Pastikan tulisan terlihat jelas lalu coba lagi."
        ): String {
            val chain = generateSequence(error) { it.cause }.take(5).toList()
            val rawCombined = chain.joinToString(" | ") { it.message.orEmpty() }
            val combinedMsg = rawCombined.lowercase(Locale.US)
            val firstRawMessage = chain.firstNotNullOfOrNull { it.message?.trim()?.takeIf { m -> m.isNotEmpty() } }.orEmpty()
            val safeCode = extractSafeAiErrorCode(rawCombined, combinedMsg, chain)
            val codeSuffix = safeCode?.let { " (Kode: $it)" }.orEmpty()

            if ("tidak ada daftar obat" in combinedMsg ||
                "nama obat tidak terbaca" in combinedMsg ||
                "gagal membaca gambar" in combinedMsg ||
                "gagal membaca foto" in combinedMsg ||
                "ai tidak mengembalikan hasil" in combinedMsg
            ) {
                return firstRawMessage.ifBlank { defaultMessage }
            }

            val isAppCheckOrRecaptcha = "app check" in combinedMsg ||
                "appcheck" in combinedMsg ||
                "recaptcha" in combinedMsg ||
                "attestation" in combinedMsg ||
                chain.any {
                    val name = it::class.java.simpleName.lowercase(Locale.US)
                    "appcheck" in name || "recaptcha" in name
                }

            if (isAppCheckOrRecaptcha) {
                if ("too many" in combinedMsg || "throttle" in combinedMsg || "rate" in combinedMsg || "429" in combinedMsg) {
                    return "Verifikasi keamanan sementara dibatasi karena terlalu banyak percobaan. Tunggu beberapa menit lalu coba lagi.$codeSuffix"
                }
                if ("network" in combinedMsg ||
                    "unable to resolve host" in combinedMsg ||
                    "failed to connect" in combinedMsg ||
                    "timeout" in combinedMsg ||
                    "timed out" in combinedMsg ||
                    "unavailable" in combinedMsg
                ) {
                    return "Verifikasi keamanan gagal menjangkau server Google karena koneksi internet terganggu. Periksa jaringan lalu coba lagi.$codeSuffix"
                }
                return "Verifikasi keamanan aplikasi (App Check/reCAPTCHA) ditolak. Pastikan tanggal & waktu HP otomatis, Google Play Services terbaru, dan aplikasi memakai versi APK terbaru.$codeSuffix"
            }

            if ("permission denied" in combinedMsg ||
                "permission_denied" in combinedMsg ||
                "service_disabled" in combinedMsg ||
                "billing_disabled" in combinedMsg ||
                "api_key" in combinedMsg ||
                "api key" in combinedMsg ||
                "blocked" in combinedMsg ||
                HTTP_403_REGEX.containsMatchIn(combinedMsg)
            ) {
                return "Akses aplikasi ke layanan AI ditolak server (bukan masalah sementara, menutup lalu membuka aplikasi tidak akan memperbaikinya). Laporkan kode berikut agar konfigurasi keamanan/layanan diperiksa.$codeSuffix"
            }

            if ("unauthenticated" in combinedMsg || HTTP_401_REGEX.containsMatchIn(combinedMsg)) {
                return "Otorisasi aplikasi ke layanan AI ditolak. Pastikan tanggal & waktu HP otomatis dan perbarui aplikasi ke versi terbaru.$codeSuffix"
            }

            if (HTTP_404_REGEX.containsMatchIn(combinedMsg) || "model not found" in combinedMsg) {
                return "Model layanan AI sementara tidak ditemukan atau sedang diperbarui. Perbarui aplikasi ke versi terbaru lalu coba lagi.$codeSuffix"
            }

            if (chain.any {
                    it is TimeoutCancellationException ||
                        it is RequestTimeoutException ||
                        it is java.net.SocketTimeoutException
                } ||
                "deadline exceeded" in combinedMsg ||
                "timed out" in combinedMsg ||
                "timeout" in combinedMsg
            ) {
                return "Waktu pembacaan foto habis karena jaringan atau server AI melambat. Silakan ketuk Coba Analisis Lagi."
            }

            if ("overload" in combinedMsg ||
                "high demand" in combinedMsg ||
                "unavailable" in combinedMsg ||
                "busy" in combinedMsg ||
                HTTP_SERVER_BUSY_REGEX.containsMatchIn(combinedMsg)
            ) {
                return "Server AI sedang mengalami lonjakan permintaan (sibuk sementara). Aplikasi sudah mencoba ulang otomatis—tunggu 10–20 detik lalu ketuk Coba Analisis Lagi."
            }

            if (chain.any { it is QuotaExceededException } ||
                "quota" in combinedMsg ||
                "rate limit" in combinedMsg ||
                "resource exhausted" in combinedMsg ||
                "resource_exhausted" in combinedMsg ||
                "too many requests" in combinedMsg ||
                HTTP_429_REGEX.containsMatchIn(combinedMsg)
            ) {
                return "Antrean permintaan ke server AI sedang penuh sementara. Tunggu sebentar lalu ketuk Coba Analisis Lagi."
            }

            if (chain.any {
                    it is java.net.UnknownHostException ||
                        it is java.net.ConnectException
                } ||
                "unable to resolve host" in combinedMsg ||
                "failed to connect" in combinedMsg ||
                "no address associated" in combinedMsg ||
                "network" in combinedMsg
            ) {
                return "Koneksi internet sedang terganggu. Periksa Wi-Fi atau data seluler Anda lalu ketuk Coba Analisis Lagi."
            }

            if (HTTP_400_REGEX.containsMatchIn(combinedMsg) || "invalid argument" in combinedMsg) {
                return "Format foto atau permintaan tidak dapat diproses oleh server AI. Coba ambil foto ulang yang lebih terang dan jelas."
            }

            return defaultMessage
        }
    }
}
