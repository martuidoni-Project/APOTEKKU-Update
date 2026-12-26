package com.example.util

import androidx.compose.runtime.Immutable
import com.example.data.remote.InvoiceArchiveLine
import com.example.data.remote.InvoiceArchiveRecord
import com.example.data.remote.MedicineBatch

@Immutable
data class ResolvedBatchProvenance(
    val invoiceNumber: String = "",
    val invoiceDateIso: String = "",
    val dueDateIso: String = "",
    val fallbackInputMillis: Long = 0L,
    val actorName: String = "",
    val pageCount: Int = 1,
    val statedTaxAmount: Long = 0L,
    val statedGrandTotal: Long = 0L,
    val ppnIncludedInLinePrices: Boolean = false,
    val line: InvoiceArchiveLine? = null
) {
    val hasInvoiceInfo: Boolean
        get() = invoiceNumber.isNotBlank() || invoiceDateIso.isNotBlank() || fallbackInputMillis > 0L

    fun formattedDateLabel(): String {
        val invShort = Formatters.formatIsoDateShort(invoiceDateIso)
        return when {
            invShort.isNotEmpty() -> "Tgl Faktur $invShort"
            fallbackInputMillis > 0L -> "Tgl Input ${Formatters.formatDateShort(fallbackInputMillis)}"
            else -> ""
        }
    }

    fun formattedCompactBadge(): String = buildString {
        if (invoiceNumber.isNotBlank()) {
            append("Faktur ")
            append(invoiceNumber)
        } else {
            append("Faktur Masuk")
        }
        val dateLabel = formattedDateLabel()
        if (dateLabel.isNotEmpty()) {
            append(" • ")
            append(dateLabel)
        }
    }
}

@Immutable
data class MatchedInvoiceSourceEntry(
    val archive: InvoiceArchiveRecord,
    val line: InvoiceArchiveLine
)

object PbfInvoiceProvenanceHelper {

    fun resolveForBatch(
        batch: MedicineBatch,
        matchedArchives: List<MatchedInvoiceSourceEntry>
    ): ResolvedBatchProvenance? {
        val cleanBatchNum = batch.batchNumber.trim()
        val batchSupKey = MedicineMatcher.normalizeSupplierKey(batch.supplierName)
        val batchInvNum = batch.invoiceNumber.trim()

        // Prefer archive entry matching both batch number and invoice number (if known)
        val exactMatch = matchedArchives.firstOrNull { entry ->
            val numMatch = batchInvNum.isNotBlank() &&
                entry.archive.invoiceNumber.trim().equals(batchInvNum, ignoreCase = true)
            val batchMatch = cleanBatchNum.isNotBlank() &&
                entry.line.batchNumber.trim().equals(cleanBatchNum, ignoreCase = true)
            numMatch && batchMatch
        } ?: matchedArchives.firstOrNull { entry ->
            val batchMatch = cleanBatchNum.isNotBlank() &&
                entry.line.batchNumber.trim().equals(cleanBatchNum, ignoreCase = true)
            if (!batchMatch) return@firstOrNull false
            if (batchSupKey.isBlank()) true
            else MedicineMatcher.normalizeSupplierKey(entry.archive.supplierName) == batchSupKey
        } ?: matchedArchives.firstOrNull { entry ->
            cleanBatchNum.isNotBlank() &&
                entry.line.batchNumber.trim().equals(cleanBatchNum, ignoreCase = true)
        }

        val resolvedInvNumber = batchInvNum.ifBlank { exactMatch?.archive?.invoiceNumber?.trim().orEmpty() }
        val resolvedInvDate = batch.invoiceDateIso.trim().ifBlank {
            exactMatch?.archive?.invoiceDateIso?.trim().orEmpty()
        }
        val resolvedDueDate = batch.dueDateIso.trim().ifBlank {
            exactMatch?.archive?.dueDateIso?.trim().orEmpty()
        }
        val fallbackMillis = exactMatch?.archive?.timestampMillis ?: 0L

        if (resolvedInvNumber.isBlank() && resolvedInvDate.isBlank() && fallbackMillis <= 0L) {
            return null
        }

        return ResolvedBatchProvenance(
            invoiceNumber = resolvedInvNumber,
            invoiceDateIso = resolvedInvDate,
            dueDateIso = resolvedDueDate,
            fallbackInputMillis = fallbackMillis,
            actorName = exactMatch?.archive?.actorName?.trim().orEmpty(),
            pageCount = exactMatch?.archive?.pageCount ?: 1,
            statedTaxAmount = exactMatch?.archive?.statedTaxAmount ?: 0L,
            statedGrandTotal = exactMatch?.archive?.statedGrandTotal ?: 0L,
            ppnIncludedInLinePrices = exactMatch?.archive?.ppnIncludedInLinePrices ?: false,
            line = exactMatch?.line
        )
    }

    /**
     * Builds a fast lookup index mapping `(canonicalMedKey, normalizedSupplierKey)` -> latest
     * invoice provenance string for displaying directly on the "Per PBF" list cards.
     */
    fun buildLatestSourcePreviewMap(
        invoiceArchives: List<InvoiceArchiveRecord>
    ): Map<Pair<String, String>, ResolvedBatchProvenance> {
        if (invoiceArchives.isEmpty()) return emptyMap()
        val sorted = invoiceArchives.sortedByDescending { it.timestampMillis }
        val result = HashMap<Pair<String, String>, ResolvedBatchProvenance>()
        for (archive in sorted) {
            val supKey = MedicineMatcher.normalizeSupplierKey(archive.supplierName)
                .ifBlank { archive.supplierName.trim().lowercase() }
            for (line in archive.items) {
                val medKey = MedicineMatcher.canonicalGroupKey(line.medicineName)
                if (medKey.isBlank()) continue
                val key = medKey to supKey
                if (!result.containsKey(key)) {
                    result[key] = ResolvedBatchProvenance(
                        invoiceNumber = archive.invoiceNumber.trim(),
                        invoiceDateIso = archive.invoiceDateIso.trim(),
                        dueDateIso = archive.dueDateIso.trim(),
                        fallbackInputMillis = archive.timestampMillis,
                        actorName = archive.actorName.trim(),
                        pageCount = archive.pageCount,
                        statedTaxAmount = archive.statedTaxAmount,
                        statedGrandTotal = archive.statedGrandTotal,
                        ppnIncludedInLinePrices = archive.ppnIncludedInLinePrices,
                        line = line
                    )
                }
            }
        }
        return result
    }
}
