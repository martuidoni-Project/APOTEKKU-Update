package com.example.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Log
import com.example.data.remote.Medicine
import com.example.util.BatchFefoHelper
import com.example.util.MedicineMatcher
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Locale

private const val TAG = "PackageAnalyzer"
private const val PRIMARY_TIMEOUT_MS = 18_000L
private const val FALLBACK_TIMEOUT_MS = 18_000L
private const val FINAL_RETRY_TIMEOUT_MS = 20_000L

data class ExtractedPackageResult(
    val name: String,
    val genericName: String,
    val manufacturer: String,
    val category: String,
    val unit: String,
    val barcode: String,
    val batchNumber: String,
    val expiryDateIso: String?,
    val packageType: String,
    val matchedMedicineId: String?,
    val detectionNotes: String
)

@Serializable
private data class PackageJsonPayload(
    val name: String? = null,
    val genericName: String? = null,
    val manufacturer: String? = null,
    val category: String? = null,
    val unit: String? = null,
    val packageType: String? = null,
    val barcode: String? = null,
    val batchNumber: String? = null,
    val expiryDateIso: String? = null,
    val matchedCatalogId: String? = null,
    val detectionNotes: String? = null
)

class MedicinePackageAnalyzer {

    private val jsonParser = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val packageSchema = Schema.obj(
        properties = mapOf(
            "name" to Schema.string(
                description = "Nama dagang/produk lengkap beserta kekuatan dosis atau volume kemasan pada box/botol (contoh: Sanmol Sirup 60ml, Amoxicillin 500mg Kaplet, OBH Combi Batuk Plus Flu 100ml)"
            ),
            "genericName" to Schema.string(
                description = "Kandungan zat aktif dan kekuatannya (contoh: Paracetamol 120mg/5ml, Amoxicillin Trihydrate 500mg)",
                nullable = true
            ),
            "manufacturer" to Schema.string(
                description = "Nama pabrik / produsen yang tercetak di kemasan (contoh: PT Sanbe Farma, PT Combiphar, PT Kalbe Farma, PT Kimia Farma, PT Dexa Medica). Kosongkan atau null jika tidak terbaca",
                nullable = true
            ),
            "category" to Schema.enumeration(
                values = BatchFefoHelper.PHARMACY_CATEGORIES,
                description = "Kategori rak apotek yang paling tepat untuk obat ini"
            ),
            "unit" to Schema.string(
                description = "Satuan kemasan yang difoto: Botol (untuk sirup/suspensi/drop), Box (untuk dus tablet/kaplet/sachet), Tube (untuk salep/krim), atau Strip"
            ),
            "packageType" to Schema.string(
                description = "Jenis kemasan fisik yang terlihat (misal: Botol Sirup, Box Tablet, Box Kapsul, Botol Tetes, Tube Salep)"
            ),
            "barcode" to Schema.string(
                description = "Angka barcode EAN-13/EAN-8 di bawah garis barcode jika tercetak jelas (bukan nomor izin edar BPOM DKL/GKL). Null jika tidak terlihat",
                nullable = true
            ),
            "batchNumber" to Schema.string(
                description = "Nomor batch / lot yang tertera di dekat tulisan BATCH, BN, atau LOT. Kosongkan jika tidak terlihat di foto",
                nullable = true
            ),
            "expiryDateIso" to Schema.string(
                description = "Tanggal kadaluarsa format YYYY-MM-DD dari tulisan EXP/ED/Baik Digunakan Sebelum (jika hanya bulan & tahun misal 08/2027, isi 2027-08-28). Null jika tidak terlihat di foto",
                nullable = true
            ),
            "matchedCatalogId" to Schema.string(
                description = "ID string obat dari daftar katalog gudang jika produk + dosis/volume + pabriknya cocok dengan stok yang sudah ada, atau null jika barang baru",
                nullable = true
            ),
            "detectionNotes" to Schema.string(
                description = "Ringkasan singkat Bahasa Indonesia mengenai detail apa saja yang berhasil dibaca atau apakah sisi batch/ED tidak terlihat di foto"
            )
        ),
        optionalProperties = listOf(
            "genericName",
            "manufacturer",
            "barcode",
            "batchNumber",
            "expiryDateIso",
            "matchedCatalogId"
        )
    )

    private fun createConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = packageSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = createConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = createConfig(ThinkingLevel.MINIMAL)
        )
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        val attemptConfigs = listOf(
            primaryModel to PRIMARY_TIMEOUT_MS,
            fallbackModel to FALLBACK_TIMEOUT_MS,
            fallbackModel to FINAL_RETRY_TIMEOUT_MS
        )
        return InvoiceAnalyzer.executeWithBackoff(
            retryDelaysMs = listOf(1_200L, 2_400L),
            onRetry = { nextAttempt, maxAttempts, _ ->
                Log.w(TAG, "Retrying package AI request automatically (attempt $nextAttempt/$maxAttempts)")
            }
        ) { attemptIndex ->
            val (model, timeoutMs) = attemptConfigs[attemptIndex.coerceIn(0, attemptConfigs.lastIndex)]
            withTimeout(timeoutMs) { block(model) }
        }
    }

    suspend fun analyzePackagePhotos(
        primaryBitmap: Bitmap,
        secondaryBitmap: Bitmap? = null,
        existingCatalog: List<Medicine>
    ): ExtractedPackageResult {
        val catalogLines = if (existingCatalog.isEmpty()) {
            "(Katalog gudang masih kosong)"
        } else {
            existingCatalog.take(80).joinToString("\n") { med ->
                val mfgLabel = med.manufacturer.ifBlank { med.supplierName }
                val genPart = med.genericName.takeIf { it.isNotBlank() && !it.equals(med.name, ignoreCase = true) }
                    ?.let { " ($it)" } ?: ""
                val bcPart = med.barcode.takeIf { it.isNotBlank() }?.let { "|$it" } ?: ""
                "${med.id}|${med.name}$genPart|${med.category}|$mfgLabel|${med.unit}$bcPart"
            }
        }

        val multiPhotoNote = if (secondaryBitmap != null) {
            "Tersedia 2 foto kemasan obat ini (sisi depan dan sisi samping/tutup untuk Batch & ED). Gabungkan seluruh informasi dari kedua foto."
        } else {
            "Periksa seluruh tulisan pada foto kemasan box obat atau label botol sirup dengan sangat teliti."
        }

        val promptText = """
            Anda adalah apoteker dan asisten gudang farmasi Indonesia yang sangat teliti.
            $multiPhotoNote

            Tugas Anda:
            1. Baca nama merek/obat lengkap beserta dosis (mg/mcg) atau volume bersih botol (ml), misalnya "Sanmol Sirup 60ml", "OBH Combi Batuk Plus Flu 100ml", "Amoxicillin 500mg Kaplet", "Antasida Doen Suspensi 60ml".
            2. Baca komposisi / zat aktif (`genericName`) beserta kekuatannya (misal "Paracetamol 120mg/5ml").
            3. Baca nama pabrik / produsen (`manufacturer`) yang memproduksi obat (misal PT Sanbe Farma, PT Combiphar, PT Kalbe Farma, PT Kimia Farma).
            4. Tentukan kategori rak yang paling sesuai (`category`) dari 4 kategori apotek: Tablet/Kapsul, Sirup, Tetes, Salep.
            5. Tentukan satuan kemasan (`unit`): gunakan "Botol" jika berbentuk botol sirup/suspensi/tetes, "Box" jika dus tablet/kapsul/sachet, atau "Tube" jika salep/krim.
            6. Baca dengan sangat teliti cetakan dot-matrix / emboss untuk `batchNumber` (dekat tulisan BATCH, BN, LOT) dan `expiryDateIso` (dekat tulisan EXP, ED, EXP DATE, Baik Digunakan Sebelum). Jangan mengarang jika tidak terlihat: isi kosong/null dan catat di `detectionNotes`.
            7. Jika terdapat angka barcode retail (EAN-13 / EAN-8, biasanya berawalan 899...) di bawah garis batang, masukkan ke `barcode`. JANGAN memasukkan nomor registrasi BPOM (seperti DKL/GKL/DBL) ke kolom `barcode`.
            8. Cocokkan (`matchedCatalogId`) dengan katalog gudang di bawah ini apabila nama obat + dosis/volume + pabriknya merujuk ke item yang sama. Jika tidak cocok, isi null.

            Katalog Gudang Saat Ini:
            $catalogLines
        """.trimIndent()

        val inputContent = content {
            image(primaryBitmap)
            if (secondaryBitmap != null) {
                image(secondaryBitmap)
            }
            text(promptText)
        }

        val rawJson = runWithFallback { model ->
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
            throw IllegalStateException("AI tidak mengembalikan hasil pembacaan kemasan obat.")
        }

        return parsePackageJson(rawJson, existingCatalog)
    }

    internal fun parsePackageJson(
        rawJson: String,
        existingCatalog: List<Medicine>
    ): ExtractedPackageResult {
        val payload = jsonParser.decodeFromString<PackageJsonPayload>(rawJson)
        val rawName = payload.name.orEmpty().trim()
        if (rawName.isBlank() || rawName == "null") {
            throw IllegalStateException("Nama obat tidak terbaca pada foto. Pastikan label kemasan terlihat jelas.")
        }

        val cleanName = MedicineMatcher.formatCleanDisplayName(rawName).take(120)
        val rawGeneric = payload.genericName?.trim()?.takeUnless { it.isBlank() || it == "null" }
        val cleanGeneric = rawGeneric?.let { MedicineMatcher.formatCleanDisplayName(it) }?.take(120) ?: cleanName

        val manufacturer = payload.manufacturer?.trim()
            ?.takeUnless { it.isBlank() || it == "null" }
            .orEmpty()
            .ifBlank { MedicineMatcher.inferManufacturer(cleanName, cleanGeneric, existingCatalog) }
            .take(100)

        val rawCategory = payload.category?.trim()?.takeUnless { it.isBlank() || it == "null" }
        val resolvedCategory = BatchFefoHelper.inferCategory(cleanName, rawCategory)

        val rawUnit = payload.unit?.trim()?.takeUnless { it.isBlank() || it == "null" }
        val packageType = payload.packageType?.trim()?.takeUnless { it.isBlank() || it == "null" }
            ?: when (resolvedCategory) {
                BatchFefoHelper.CATEGORY_SIRUP -> "Botol Sirup"
                BatchFefoHelper.CATEGORY_TETES -> "Botol Tetes"
                BatchFefoHelper.CATEGORY_SALEP -> "Tube Salep"
                else -> "Box Obat"
            }
        val resolvedUnit = rawUnit ?: when {
            resolvedCategory == BatchFefoHelper.CATEGORY_SALEP ||
                packageType.contains("Tube", ignoreCase = true) ||
                packageType.contains("Salep", ignoreCase = true) -> "Tube"
            resolvedCategory == BatchFefoHelper.CATEGORY_SIRUP ||
                resolvedCategory == BatchFefoHelper.CATEGORY_TETES ||
                packageType.contains("Botol", ignoreCase = true) -> "Botol"
            else -> "Box"
        }

        val rawBarcode = payload.barcode?.trim()
            ?.takeUnless { it.isBlank() || it == "null" }
            .orEmpty()
        val cleanBarcode = sanitizeRetailBarcode(rawBarcode)

        val batchNumber = payload.batchNumber?.trim()
            ?.takeUnless { it.isBlank() || it == "null" }
            .orEmpty()
            .take(60)

        val rawExpiry = payload.expiryDateIso?.trim()?.takeUnless { it.isBlank() || it == "null" }
        val expiryIso = normalizeFlexibleExpiryIso(rawExpiry)

        val catalogById = existingCatalog.associateBy { it.id }
        val aiMatchedId = payload.matchedCatalogId?.trim()?.takeIf { it.isNotBlank() && it != "null" }
        val barcodeMatch = cleanBarcode.takeIf { it.isNotBlank() }?.let { code ->
            existingCatalog.firstOrNull { it.barcode.equals(code, ignoreCase = true) }
        }
        val validatedAiMatch = aiMatchedId
            ?.let { catalogById[it] }
            ?.takeIf { candidate ->
                MedicineMatcher.isCompatibleMatch(cleanName, manufacturer, candidate)
            }
        val validMatchedId = barcodeMatch?.id
            ?: validatedAiMatch?.id
            ?: MedicineMatcher.findBestMatch(cleanName, manufacturer, existingCatalog)?.id

        val detectionNotes = payload.detectionNotes?.trim()
            ?.takeUnless { it.isBlank() || it == "null" }
            ?: buildString {
                append("Terbaca: $packageType")
                if (batchNumber.isBlank() || expiryIso == null) {
                    append(" • Jika Batch/ED ada di sisi lain kemasan, tambahkan foto sisi Batch/ED.")
                }
            }

        return ExtractedPackageResult(
            name = cleanName,
            genericName = cleanGeneric,
            manufacturer = manufacturer,
            category = resolvedCategory,
            unit = resolvedUnit.take(30),
            barcode = cleanBarcode,
            batchNumber = batchNumber,
            expiryDateIso = expiryIso,
            packageType = packageType,
            matchedMedicineId = validMatchedId,
            detectionNotes = detectionNotes
        )
    }

    companion object {
        private val INDONESIAN_MONTHS = mapOf(
            "jan" to 1, "januari" to 1, "january" to 1,
            "feb" to 2, "februari" to 2, "february" to 2, "peb" to 2,
            "mar" to 3, "maret" to 3, "march" to 3,
            "apr" to 4, "april" to 4,
            "mei" to 5, "may" to 5,
            "jun" to 6, "juni" to 6, "june" to 6,
            "jul" to 7, "juli" to 7, "july" to 7,
            "agu" to 8, "ags" to 8, "agustus" to 8, "aug" to 8, "august" to 8,
            "sep" to 9, "sept" to 9, "september" to 9,
            "okt" to 10, "oktober" to 10, "oct" to 10, "october" to 10,
            "nov" to 11, "nop" to 11, "november" to 11,
            "des" to 12, "desember" to 12, "dec" to 12, "december" to 12
        )

        suspend fun loadPackageBitmapFromUri(context: Context, uri: Uri, maxDim: Int = 1280): Bitmap =
            withContext(Dispatchers.IO) {
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, boundsOpts)
                }

                var sampleSize = 1
                val longest = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
                if (longest <= 0) {
                    throw IllegalStateException("Ukuran foto kemasan tidak valid atau file rusak.")
                }
                while (longest / sampleSize > maxDim * 2) {
                    sampleSize *= 2
                }

                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, decodeOpts)
                } ?: throw IllegalStateException("Gagal membaca foto kemasan obat")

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
                try {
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
            }

        fun sanitizeRetailBarcode(raw: String): String {
            val digits = raw.filter { it.isDigit() }
            return if (digits.length in 8..14) digits else ""
        }

        fun normalizeFlexibleExpiryIso(raw: String?): String? {
            val clean = raw?.trim().orEmpty()
            if (clean.isEmpty() || clean.equals("null", ignoreCase = true)) return null

            Regex("^(\\d{4})[-/](\\d{1,2})[-/](\\d{1,2})$").matchEntire(clean)?.let { m ->
                val y = m.groupValues[1].toInt()
                val mo = m.groupValues[2].toInt().coerceIn(1, 12)
                val d = m.groupValues[3].toInt().coerceIn(1, 28)
                return String.format(Locale.US, "%04d-%02d-%02d", y, mo, d)
            }

            Regex("^(\\d{1,2})[-/.](\\d{1,2})[-/.](\\d{2,4})$").matchEntire(clean)?.let { m ->
                val d = m.groupValues[1].toInt().coerceIn(1, 28)
                val mo = m.groupValues[2].toInt().coerceIn(1, 12)
                val yRaw = m.groupValues[3].toInt()
                val y = if (yRaw < 100) 2000 + yRaw else yRaw
                return String.format(Locale.US, "%04d-%02d-%02d", y, mo, d)
            }

            Regex("^(\\d{4})[-/.](\\d{1,2})$").matchEntire(clean)?.let { m ->
                val y = m.groupValues[1].toInt()
                val mo = m.groupValues[2].toInt().coerceIn(1, 12)
                return String.format(Locale.US, "%04d-%02d-28", y, mo)
            }

            Regex("^(\\d{1,2})[-/.](\\d{2,4})$").matchEntire(clean)?.let { m ->
                val mo = m.groupValues[1].toInt().coerceIn(1, 12)
                val yRaw = m.groupValues[2].toInt()
                val y = if (yRaw < 100) 2000 + yRaw else yRaw
                return String.format(Locale.US, "%04d-%02d-28", y, mo)
            }

            Regex("^([A-Za-z]+)\\s*[-/.\\s]\\s*(\\d{2,4})$").matchEntire(clean)?.let { m ->
                val month = INDONESIAN_MONTHS[m.groupValues[1].lowercase()] ?: return null
                val yRaw = m.groupValues[2].toInt()
                val y = if (yRaw < 100) 2000 + yRaw else yRaw
                return String.format(Locale.US, "%04d-%02d-28", y, month)
            }

            return null
        }
    }
}
