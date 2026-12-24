package com.example.util

import com.example.data.remote.Medicine

/**
 * Deterministic normalization and catalog matching for Indonesian PBF pharmacy invoices.
 * Matches existing warehouse SKUs even when different PBF distributors abbreviate item names
 * differently, while respecting manufacturer (Nama Pabrik / Prinsipal) identity to prevent duplicates.
 */
object MedicineMatcher {

    private val NON_ALNUM_KEEP_DOT_REGEX = Regex("[^a-z0-9.]+")
    private val NON_ALNUM_REGEX = Regex("[^a-z0-9]+")
    private val DOSAGE_JOIN_REGEX = Regex("(\\d+(?:\\.\\d+)?)\\s+(mg|ml|mcg|g|gr|iu|%)")
    private val STRENGTH_TOKEN_REGEX = Regex("^(\\d+(?:\\.\\d+)?)(mg|mcg|g|gr|iu|%)$")
    private val VOLUME_TOKEN_REGEX = Regex("^(\\d+(?:\\.\\d+)?)ml$")
    private val PURE_NUMBER_REGEX = Regex("^\\d+(?:\\.\\d+)?$")

    private val PACKAGING_NOISE_TOKENS = setOf(
        "tab", "tablet", "tbl", "kap", "kapl", "kaplet", "kaps", "kapsul", "cap", "caps",
        "syr", "syrup", "sirup", "susp", "suspensi", "dry",
        "bot", "btl", "botol", "box", "dus", "dos", "str", "strip",
        "blister", "fls", "tube", "sup", "supp", "suppositoria", "inj", "injeksi",
        "drop", "drops", "tetes", "salep", "krim", "cream", "gel", "amp", "ampul", "vial",
        "sach", "sachet", "pcs", "isi", "biji", "ogb", "generik", "gen", "pt", "tbk", "cv"
    )

    private val SOLID_ORAL_FORM_TOKENS = setOf("tab", "tablet", "tbl", "kap", "kapl", "kaplet", "kaps", "kapsul", "cap", "caps")
    private val LIQUID_ORAL_FORM_TOKENS = setOf("syr", "syrup", "sirup", "susp", "suspensi")
    private val TOPICAL_FORM_TOKENS = setOf("salep", "krim", "cream", "gel", "ointment", "ung")
    private val DROPS_FORM_TOKENS = setOf("drop", "drops", "tetes")
    private val INJECTION_FORM_TOKENS = setOf("inj", "injeksi", "amp", "ampul", "vial", "infus")
    private val SUPP_FORM_TOKENS = setOf("sup", "supp", "suppositoria")

    private enum class DosageFormFamily {
        UNSPECIFIED,
        SOLID_ORAL,
        LIQUID_ORAL,
        TOPICAL,
        DROPS,
        INJECTION,
        SUPPOSITORY
    }

    private val FORM_VARIANT_TOKENS = setOf(
        "forte", "extra", "junior", "kids", "anak", "dewasa", "sr", "xr", "er", "ds"
    )

    private val DRUG_SYNONYMS = mapOf(
        "pct" to "paracetamol",
        "parasetamol" to "paracetamol",
        "acetaminophen" to "paracetamol",
        "amox" to "amoxicillin",
        "amoksisilin" to "amoxicillin",
        "omp" to "omeprazole",
        "omeprazol" to "omeprazole",
        "ctz" to "cetirizine",
        "setirizin" to "cetirizine",
        "antasid" to "antasida",
        "vit" to "vitamin",
        "sol" to "solution"
    )

    private val MANUFACTURER_NOISE = setOf(
        "pt", "cv", "tbk", "farma", "pharma", "pharmaceutical", "pharmaceuticals",
        "medica", "laboratories", "laboratorium", "lab", "labs", "industri",
        "indonesia", "trading", "dist", "distribusi", "putera", "jaya", "utama"
    )

    private val MANUFACTURER_ALIASES = IndonesianManufacturers.MANUFACTURER_ALIASES

    private val UPPERCASE_ACRONYMS = setOf("obh", "iv", "im", "sr", "xr", "er", "ds", "b1", "b6", "b12")
    private val LOWERCASE_UNITS = setOf("mg", "ml", "mcg", "gr", "g", "iu")
    private val SUPPLIER_UPPERCASE_WORDS = setOf("pt", "cv", "ud", "fa", "tbk", "pbf", "pd")

    val COMMON_MANUFACTURERS = IndonesianManufacturers.COMMON_MANUFACTURERS
    private val TOKEN_TO_MANUFACTURER = IndonesianManufacturers.TOKEN_TO_MANUFACTURER
    private val EXPLICIT_TAG_REGEX_MAP = IndonesianManufacturers.EXPLICIT_TAG_REGEX_MAP
    private val BRAND_PHRASE_TO_MANUFACTURER = IndonesianManufacturers.BRAND_PHRASE_TO_MANUFACTURER

    fun normalizeManufacturer(raw: String): String {
        val cleaned = raw.lowercase()
            .replace(NON_ALNUM_REGEX, " ")
            .trim()
        if (cleaned.isEmpty()) return ""

        val aliasDirect = MANUFACTURER_ALIASES[cleaned.replace(" ", "")]
        if (aliasDirect != null) return aliasDirect

        val tokens = cleaned.split(" ")
            .filter { it.isNotBlank() && it !in MANUFACTURER_NOISE }
            .map { MANUFACTURER_ALIASES[it] ?: it }
            .distinct()

        return tokens.joinToString(" ")
    }

    /**
     * Extracts a canonical drug token set and dosage numbers, removing packaging noise and
     * stripping embedded manufacturer tags (e.g. "PARACETAMOL 500MG (KF)" -> tokens=["paracetamol"], strengths=["500"]).
     */
    private data class ParsedDrugSignature(
        val coreTokens: Set<String>,
        val strengthNums: Set<String>,
        val volumeNums: Set<String>,
        val unitlessNums: Set<String>,
        val variantTokens: Set<String>,
        val formFamily: DosageFormFamily,
        val embeddedManufacturer: String
    ) {
        val dosageTokens: Set<String>
            get() = strengthNums + volumeNums + unitlessNums
    }

    private fun normalizeNumericString(rawNum: String): String {
        val trimmed = rawNum.trim('.')
        return if ('.' in trimmed) trimmed.trimEnd('0').trimEnd('.').ifBlank { "0" } else trimmed
    }

    private fun detectFormFamily(tokens: List<String>, category: String = ""): DosageFormFamily {
        val catLower = category.lowercase()
        return when {
            tokens.any { it in DROPS_FORM_TOKENS } || "drop" in catLower || "tetes" in catLower -> DosageFormFamily.DROPS
            tokens.any { it in TOPICAL_FORM_TOKENS } || "salep" in catLower || "krim" in catLower -> DosageFormFamily.TOPICAL
            tokens.any { it in INJECTION_FORM_TOKENS } || "injeksi" in catLower -> DosageFormFamily.INJECTION
            tokens.any { it in SUPP_FORM_TOKENS } || "supp" in catLower -> DosageFormFamily.SUPPOSITORY
            tokens.any { it in LIQUID_ORAL_FORM_TOKENS } || "sirup" in catLower || "syrup" in catLower -> DosageFormFamily.LIQUID_ORAL
            tokens.any { it in SOLID_ORAL_FORM_TOKENS } || "tablet" in catLower || "kapsul" in catLower -> DosageFormFamily.SOLID_ORAL
            else -> DosageFormFamily.UNSPECIFIED
        }
    }

    private fun parseSignature(
        rawName: String,
        explicitManufacturer: String = "",
        categoryHint: String = ""
    ): ParsedDrugSignature {
        val normalizedText = rawName.lowercase()
            .replace(DOSAGE_JOIN_REGEX, "$1$2")
            .replace(NON_ALNUM_KEEP_DOT_REGEX, " ")
            .trim()

        val rawTokens = normalizedText.split(" ")
            .map { it.trim('.') }
            .filter { it.isNotBlank() }
        val explicitMfgNorm = normalizeManufacturer(explicitManufacturer)
        val formFamily = detectFormFamily(rawTokens, categoryHint)

        val coreTokens = LinkedHashSet<String>()
        val strengthNums = LinkedHashSet<String>()
        val volumeNums = LinkedHashSet<String>()
        val unitlessNums = LinkedHashSet<String>()
        val variantTokens = LinkedHashSet<String>()
        val detectedMfgTokens = LinkedHashSet<String>()

        for (rawTok in rawTokens) {
            val tok = DRUG_SYNONYMS[rawTok] ?: rawTok
            val strengthMatch = STRENGTH_TOKEN_REGEX.matchEntire(tok)
            val volumeMatch = VOLUME_TOKEN_REGEX.matchEntire(tok)
            when {
                strengthMatch != null -> strengthNums.add(normalizeNumericString(strengthMatch.groupValues[1]))
                volumeMatch != null -> volumeNums.add(normalizeNumericString(volumeMatch.groupValues[1]))
                PURE_NUMBER_REGEX.matches(tok) -> unitlessNums.add(normalizeNumericString(tok))
                tok in FORM_VARIANT_TOKENS -> {
                    variantTokens.add(tok)
                    coreTokens.add(tok)
                }
                tok in PACKAGING_NOISE_TOKENS -> Unit
                tok in MANUFACTURER_ALIASES -> {
                    detectedMfgTokens.add(MANUFACTURER_ALIASES.getValue(tok))
                }
                else -> coreTokens.add(tok)
            }
        }

        // Remove manufacturer words from coreTokens if also mentioned as explicit manufacturer
        val finalMfg = explicitMfgNorm.ifBlank { detectedMfgTokens.joinToString(" ") }
        if (finalMfg.isNotBlank()) {
            val mfgParts = finalMfg.split(" ").toSet()
            coreTokens.removeAll(mfgParts)
        }

        return ParsedDrugSignature(
            coreTokens = coreTokens,
            strengthNums = strengthNums,
            volumeNums = volumeNums,
            unitlessNums = unitlessNums,
            variantTokens = variantTokens,
            formFamily = formFamily,
            embeddedManufacturer = finalMfg
        )
    }

    private fun hasDosageConflict(query: ParsedDrugSignature, cand: ParsedDrugSignature): Boolean {
        val qEffectiveStrength = query.strengthNums.ifEmpty { query.unitlessNums }
        val cEffectiveStrength = cand.strengthNums.ifEmpty { cand.unitlessNums }
        if (qEffectiveStrength.isNotEmpty() && cEffectiveStrength.isNotEmpty() &&
            qEffectiveStrength != cEffectiveStrength
        ) {
            return true
        }
        if (query.volumeNums.isNotEmpty() && cand.volumeNums.isNotEmpty() &&
            query.volumeNums != cand.volumeNums
        ) {
            return true
        }
        return false
    }

    private fun scoreTokenMatch(queryTokens: Set<String>, candTokens: Set<String>): Double {
        if (queryTokens.isEmpty() || candTokens.isEmpty()) return 0.0
        val overlap = queryTokens.intersect(candTokens).size
        if (overlap == 0) return 0.0

        val unmatchedQuery = queryTokens - candTokens
        val unmatchedCand = candTokens - queryTokens
        // Reject when BOTH names contain differing distinguishing tokens (e.g., "Vitamin C" vs "Vitamin B Complex",
        // "Asam Mefenamat" vs "Asam Traneksamat", "Calcium Lactate" vs "Calcium Gluconate").
        if (unmatchedQuery.isNotEmpty() && unmatchedCand.isNotEmpty()) {
            return 0.0
        }

        val qCov = overlap.toDouble() / queryTokens.size.toDouble()
        val cCov = overlap.toDouble() / candTokens.size.toDouble()
        // Require the shorter/superset name to cover at least 2/3 of the longer name so e.g.
        // "OBH Combi" does not merge into "OBH Combi Plus Flu" or "Vitamin" into "Vitamin C".
        if (minOf(qCov, cCov) < 0.66) {
            return 0.0
        }
        return (qCov * 0.55) + (cCov * 0.45)
    }

    private fun scoreCandidate(
        query: ParsedDrugSignature,
        med: Medicine
    ): Double? {
        val candMfgRaw = med.manufacturer.ifBlank { med.supplierName }
        val candPrimary = parseSignature(med.name, candMfgRaw, med.category)
        val candGeneric = if (med.genericName.isNotBlank()) {
            parseSignature(med.genericName, candMfgRaw, med.category)
        } else {
            candPrimary
        }

        if (candPrimary.coreTokens.isEmpty() && candGeneric.coreTokens.isEmpty()) return null

        // Form variants like "forte", "junior", "kids", "sr" must align
        if (query.variantTokens != candPrimary.variantTokens) {
            return null
        }

        // Broad dosage form families (Solid Oral vs Syrup vs Topical vs Drops vs Injection) must not conflict
        if (query.formFamily != DosageFormFamily.UNSPECIFIED &&
            candPrimary.formFamily != DosageFormFamily.UNSPECIFIED &&
            query.formFamily != candPrimary.formFamily
        ) {
            return null
        }

        // Dosage strength & volume conflict check (e.g. 125mg/5ml vs 250mg/5ml, 0.5mg vs 5mg, 60ml vs 100ml)
        if (hasDosageConflict(query, candPrimary)) {
            return null
        }

        // Manufacturer compatibility check: same manufacturer NEVER overrides a mismatched drug name,
        // while two explicitly different manufacturers stay separate.
        val qMfg = query.embeddedManufacturer
        val cMfg = normalizeManufacturer(med.manufacturer)
        val cMfgFallback = normalizeManufacturer(candMfgRaw)
        val mfgMatched = qMfg.isNotBlank() && cMfgFallback.isNotBlank() &&
            (qMfg == cMfgFallback || qMfg.contains(cMfgFallback) || cMfgFallback.contains(qMfg))
        val mfgExplicitConflict = qMfg.isNotBlank() && cMfg.isNotBlank() && !mfgMatched
        if (mfgExplicitConflict) {
            return null
        }

        val primaryNameScore = scoreTokenMatch(query.coreTokens, candPrimary.coreTokens)
        val genericNameScore = if (med.genericName.isNotBlank()) {
            scoreTokenMatch(query.coreTokens, candGeneric.coreTokens)
        } else {
            0.0
        }
        val bestNameScore = maxOf(primaryNameScore, genericNameScore)
        if (bestNameScore <= 0.0) {
            return null
        }

        var totalScore = bestNameScore
        if (query.strengthNums.isNotEmpty() && query.strengthNums == candPrimary.strengthNums) {
            totalScore += 0.15
        }
        if (mfgMatched) {
            totalScore += 0.10
        }
        return totalScore
    }

    /**
     * Verifies whether an AI-suggested catalog match is actually the same medicine SKU
     * (prevents AI from merging two differently named drugs just because they share a factory/PBF).
     */
    fun isCompatibleMatch(
        invoiceItemName: String,
        invoiceManufacturer: String,
        candidate: Medicine
    ): Boolean {
        if (invoiceItemName.isBlank()) return false
        val query = parseSignature(invoiceItemName, invoiceManufacturer)
        if (query.coreTokens.isEmpty()) return false
        return scoreCandidate(query, candidate) != null
    }

    fun findBestMatch(
        invoiceItemName: String,
        invoiceManufacturer: String,
        catalog: List<Medicine>
    ): Medicine? {
        if (invoiceItemName.isBlank() || catalog.isEmpty()) return null
        val query = parseSignature(invoiceItemName, invoiceManufacturer)
        if (query.coreTokens.isEmpty()) return null

        var bestMed: Medicine? = null
        var bestScore = 0.0

        for (med in catalog) {
            val score = scoreCandidate(query, med) ?: continue
            if (score > bestScore) {
                bestScore = score
                bestMed = med
            }
        }

        return bestMed
    }

    private val MULTI_SPACE_REGEX = Regex("\\s+")
    private val COMPACT_DOSAGE_UNIT_REGEX = Regex("^\\d+(mg|ml|mcg|gr|g|iu)$")
    private val SALEP_GEL_REGEX = Regex("\\bgel\\b")

    /**
     * Converts ALL-CAPS or all-lowercase medicine names into clean, readable warehouse catalog names
     * while preserving units (mg, ml) and pharmacy acronyms (OBH, SR, XR).
     */
    fun formatCleanDisplayName(raw: String): String {
        val trimmed = raw.trim().replace(MULTI_SPACE_REGEX, " ")
        if (trimmed.isEmpty()) return ""
        val isSingleCase = trimmed.none { it.isLowerCase() } || trimmed.none { it.isUpperCase() }
        if (!isSingleCase) return trimmed

        return trimmed.split(" ").joinToString(" ") { word ->
            val lower = word.lowercase()
            when {
                lower in UPPERCASE_ACRONYMS -> word.uppercase()
                lower in LOWERCASE_UNITS -> lower
                COMPACT_DOSAGE_UNIT_REGEX.matches(lower) -> lower
                else -> lower.replaceFirstChar { it.uppercaseChar() }
            }
        }
    }

    /**
     * Canonical comparison key for PBF distributor names so casing, dots ("PT." vs "PT"),
     * and extra whitespace all resolve to the exact same supplier identity.
     */
    fun normalizeSupplierKey(raw: String): String {
        return raw.lowercase()
            .replace(NON_ALNUM_REGEX, " ")
            .trim()
    }

    /**
     * Formats all-lowercase or ALL-CAPS PBF names cleanly (e.g. "pt. permata dewata agung" -> "PT Permata Dewata Agung").
     */
    fun formatCleanSupplierName(raw: String): String {
        val collapsed = raw.trim().replace(MULTI_SPACE_REGEX, " ")
        if (collapsed.isEmpty()) return ""
        val isSingleCase = collapsed.none { it.isLowerCase() } || collapsed.none { it.isUpperCase() }
        val normalizedWords = collapsed.split(" ").mapNotNull { token ->
            val cleanTok = token.trim().trimEnd('.', ',').trim()
            if (cleanTok.isEmpty()) return@mapNotNull null
            val lower = cleanTok.lowercase()
            when {
                lower in SUPPLIER_UPPERCASE_WORDS -> lower.uppercase()
                isSingleCase -> lower.replaceFirstChar { it.uppercaseChar() }
                else -> cleanTok
            }
        }
        return normalizedWords.joinToString(" ").take(100)
    }

    /**
     * Reuses the existing catalog display name if a matching PBF already exists under a different casing/punctuation,
     * otherwise returns a cleanly formatted PBF name.
     */
    fun resolveCanonicalSupplierName(raw: String, existingSuppliers: Collection<String>): String {
        val key = normalizeSupplierKey(raw)
        if (key.isBlank()) return ""
        val existingMatch = existingSuppliers.firstOrNull { normalizeSupplierKey(it) == key }
        return existingMatch?.trim()?.take(100) ?: formatCleanSupplierName(raw)
    }

    /**
     * Groups the same medicine (e.g. Amoxicillin 500mg) together even if stored as separate SKUs
     * from different factories/PBFs, while keeping distinct dosages and liquid vs solid forms separate.
     */
    fun canonicalGroupKey(name: String, category: String = ""): String {
        val sig = parseSignature(name)
        if (sig.coreTokens.isEmpty()) return name.trim().lowercase()
        val lowerName = name.lowercase()
        val lowerCat = category.lowercase()
        val isSalep = lowerCat.contains("salep") ||
            lowerName.contains("salep") ||
            lowerName.contains("krim") ||
            lowerName.contains("cream") ||
            lowerName.contains("ointment") ||
            lowerName.contains("zalf") ||
            SALEP_GEL_REGEX.containsMatchIn(lowerName)
        val isDrops = !isSalep && (
            lowerCat.contains("tetes") ||
                lowerName.contains("tetes") ||
                lowerName.contains("drop")
            )
        val isLiquid = !isSalep && !isDrops && (
            lowerCat.contains("sirup") ||
                lowerName.contains("sirup") ||
                lowerName.contains("syrup") ||
                lowerName.contains(" syr") ||
                lowerName.contains("susp")
            )
        val core = sig.coreTokens.sorted().joinToString(" ")
        val dose = sig.dosageTokens.sorted().joinToString(" ")
        val form = when {
            isSalep -> "salep"
            isDrops -> "drops"
            isLiquid -> "liquid"
            else -> "solid"
        }
        return "$core|$dose|$form"
    }

    /**
     * Infers the pharmaceutical manufacturer (Nama Pabrik / Prinsipal) from:
     * 1. Explicit factory suffix/abbreviation inside the drug name (e.g. "Amoxicillin 500mg (Ifars)", "PCT 500 KF"),
     * 2. Known Indonesian patented/branded medicine names (e.g. "Sanmol" -> "PT Sanbe Farma"),
     * 3. Existing warehouse catalog items with the same medicine & recorded manufacturer.
     */
    data class InferredManufacturer(
        val name: String,
        /** "tag" (explicit code in name), "brand" (known Indonesian brand), "catalog" (existing SKU), or "" */
        val source: String
    )

    /**
     * Resolves an AI-read or user-typed manufacturer string against the canonical Indonesian list
     * and existing catalog display names so abbreviations like "IFARS", "FHR", or "Sanbe" unify cleanly.
     */
    fun resolveCanonicalManufacturer(
        raw: String,
        catalog: List<Medicine> = emptyList()
    ): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        val existingMfgList = catalog.mapNotNull { it.manufacturer.trim().takeIf { m -> m.isNotBlank() } }
        val compactLower = trimmed.lowercase().replace(NON_ALNUM_REGEX, "")
        val tokenMatch = TOKEN_TO_MANUFACTURER[compactLower]
        if (tokenMatch != null) {
            val tokenNorm = normalizeManufacturer(tokenMatch)
            return existingMfgList.firstOrNull { normalizeManufacturer(it) == tokenNorm } ?: tokenMatch
        }
        val normKey = normalizeManufacturer(trimmed)
        if (normKey.isNotBlank()) {
            val catalogExact = existingMfgList.firstOrNull { normalizeManufacturer(it) == normKey }
            if (catalogExact != null) return catalogExact
            val commonExact = COMMON_MANUFACTURERS.firstOrNull { normalizeManufacturer(it) == normKey }
            if (commonExact != null) return commonExact
        }
        return resolveCanonicalSupplierName(trimmed, existingMfgList).ifBlank { trimmed }
    }

    /**
     * Infers the pharmaceutical manufacturer (Nama Pabrik / Prinsipal) and reports the detection source:
     * 1. Explicit factory suffix/abbreviation inside the drug name (e.g. "(Ifars)", "(IF)", "PCT 500 KF"),
     * 2. Known Indonesian patented/branded medicine names (e.g. "Sanmol" -> "PT Sanbe Farma"),
     * 3. Existing warehouse catalog items with the same medicine & recorded manufacturer.
     */
    fun inferManufacturerWithSource(
        name: String,
        genericName: String = "",
        catalog: List<Medicine> = emptyList()
    ): InferredManufacturer {
        val combinedRaw = listOf(name, genericName)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .joinToString(" ")
        if (combinedRaw.isBlank()) return InferredManufacturer("", "")

        val normalizedSpace = combinedRaw.lowercase()
            .replace(NON_ALNUM_REGEX, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
        val padded = " $normalizedSpace "

        val existingMfgList = catalog.mapNotNull { it.manufacturer.trim().takeIf { m -> m.isNotBlank() } }

        fun canonicalize(rawMfg: String): String {
            return resolveCanonicalSupplierName(rawMfg, existingMfgList).ifBlank { rawMfg }
        }

        // 1. Check multi-word and single-word known Indonesian brands
        for ((phrase, factory) in BRAND_PHRASE_TO_MANUFACTURER) {
            if (" $phrase " in padded) {
                return InferredManufacturer(canonicalize(factory), "brand")
            }
        }

        // 2. Check explicit short parenthesized/trailing invoice codes (e.g. "(IF)", "(FH)", "/AZ")
        val trimmedName = name.trim()
        for ((regex, factory) in EXPLICIT_TAG_REGEX_MAP) {
            if (regex.containsMatchIn(trimmedName) || regex.containsMatchIn(combinedRaw)) {
                return InferredManufacturer(canonicalize(factory), "tag")
            }
        }

        // 3. Check explicit manufacturer tokens or unambiguous abbreviations inside name (e.g., "(KF)", "Ifars", "Sanbe")
        val tokens = normalizedSpace.split(" ")
        for (tok in tokens.reversed()) {
            val mapped = TOKEN_TO_MANUFACTURER[tok]
            if (mapped != null) {
                return InferredManufacturer(canonicalize(mapped), "tag")
            }
        }

        // 4. Check existing catalog for matching medicine with a known manufacturer
        if (catalog.isNotEmpty()) {
            val querySig = parseSignature(name)
            if (querySig.coreTokens.isNotEmpty()) {
                val catalogMatch = catalog
                    .asSequence()
                    .filter { it.manufacturer.isNotBlank() }
                    .mapNotNull { med ->
                        val candSig = parseSignature(med.name, med.manufacturer, med.category)
                        if (querySig.formFamily != DosageFormFamily.UNSPECIFIED &&
                            candSig.formFamily != DosageFormFamily.UNSPECIFIED &&
                            querySig.formFamily != candSig.formFamily
                        ) {
                            return@mapNotNull null
                        }
                        if (hasDosageConflict(querySig, candSig)) {
                            return@mapNotNull null
                        }
                        val nameScore = scoreTokenMatch(querySig.coreTokens, candSig.coreTokens)
                        val genericScore = if (med.genericName.isNotBlank()) {
                            scoreTokenMatch(
                                querySig.coreTokens,
                                parseSignature(med.genericName, med.manufacturer, med.category).coreTokens
                            )
                        } else 0.0
                        val best = maxOf(nameScore, genericScore)
                        if (best > 0.0) med to best else null
                    }
                    .maxByOrNull { it.second }
                    ?.first

                if (catalogMatch != null) {
                    return InferredManufacturer(catalogMatch.manufacturer.trim(), "catalog")
                }
            }
        }

        return InferredManufacturer("", "")
    }

    fun inferManufacturer(
        name: String,
        genericName: String = "",
        catalog: List<Medicine> = emptyList()
    ): String {
        return inferManufacturerWithSource(name, genericName, catalog).name
    }

    private val SEARCH_QUERY_ALIASES = mapOf(
        "pct" to listOf("paracetamol", "parasetamol", "acetaminophen"),
        "parasetamol" to listOf("paracetamol"),
        "amox" to listOf("amoxicillin", "amoksisilin"),
        "amoksisilin" to listOf("amoxicillin"),
        "asmef" to listOf("asam mefenamat", "mefenamic"),
        "omp" to listOf("omeprazole", "omeprazol"),
        "omeprazol" to listOf("omeprazole"),
        "lanso" to listOf("lansoprazole"),
        "ctz" to listOf("cetirizine", "setirizin"),
        "setirizin" to listOf("cetirizine"),
        "dexa" to listOf("dexamethasone"),
        "cefix" to listOf("cefixime"),
        "cipro" to listOf("ciprofloxacin"),
        "metro" to listOf("metronidazole"),
        "azit" to listOf("azithromycin"),
        "ambrox" to listOf("ambroxol"),
        "antasid" to listOf("antasida"),
        "vit" to listOf("vitamin"),
        "tab" to listOf("tablet"),
        "kap" to listOf("kapsul", "kaplet"),
        "kaps" to listOf("kapsul"),
        "syr" to listOf("sirup", "syrup"),
        "sirup" to listOf("sirup", "syrup"),
        "syrup" to listOf("sirup", "syrup"),
        "drop" to listOf("drop", "drops", "tetes"),
        "drops" to listOf("drop", "drops", "tetes"),
        "tetes" to listOf("tetes", "drop", "drops"),
        "kf" to listOf("kimia farma", "kimia"),
        "sn" to listOf("sanbe"),
        "klb" to listOf("kalbe"),
        "dx" to listOf("dexa"),
        "hxp" to listOf("hexpharm"),
        "hj" to listOf("hexpharm"),
        "nvl" to listOf("novell"),
        "brn" to listOf("bernofarm"),
        "cmb" to listOf("combiphar"),
        "php" to listOf("phapros"),
        "mrk" to listOf("merck"),
        "inaf" to listOf("indofarma"),
        "bsp" to listOf("bina san prima"),
        "ens" to listOf("enseval"),
        "apl" to listOf("anugerah pharmindo lestari"),
        "mbs" to listOf("mensa bina sukses")
    )

    data class PreparedSearchToken(
        val raw: String,
        val norm: String,
        val compact: String,
        val aliases: List<String>
    )

    data class PreparedSearchQuery(
        val tokens: List<PreparedSearchToken>
    ) {
        val isEmpty: Boolean get() = tokens.isEmpty()
    }

    fun prepareSearchQuery(query: String): PreparedSearchQuery {
        val trimmedQuery = query.trim()
        if (trimmedQuery.isEmpty()) return PreparedSearchQuery(emptyList())
        val rawQueryTokens = trimmedQuery.lowercase()
            .split(MULTI_SPACE_REGEX)
            .filter { it.isNotBlank() }
        if (rawQueryTokens.isEmpty()) return PreparedSearchQuery(emptyList())

        val tokens = rawQueryTokens.map { rawTok ->
            val normTok = rawTok
                .replace(NON_ALNUM_KEEP_DOT_REGEX, " ")
                .replace(DOSAGE_JOIN_REGEX, "$1$2")
                .replace(MULTI_SPACE_REGEX, " ")
                .trim()
            val compactTok = normTok.replace(" ", "")
            val aliases = SEARCH_QUERY_ALIASES[rawTok]
                ?: SEARCH_QUERY_ALIASES[normTok]
                ?: emptyList()
            PreparedSearchToken(
                raw = rawTok,
                norm = normTok,
                compact = compactTok,
                aliases = aliases
            )
        }
        return PreparedSearchQuery(tokens)
    }

    fun matchesPreparedQuery(searchableText: String, prepared: PreparedSearchQuery): Boolean {
        if (prepared.isEmpty) return true
        if (searchableText.isBlank()) return false

        val rawLower = searchableText.lowercase()
        // Fast path: when every raw token appears directly as a substring, skip regex normalization
        if (prepared.tokens.all { it.raw in rawLower }) return true

        val normSpace = rawLower
            .replace(NON_ALNUM_KEEP_DOT_REGEX, " ")
            .replace(DOSAGE_JOIN_REGEX, "$1$2")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
        val compact by lazy(LazyThreadSafetyMode.NONE) { normSpace.replace(" ", "") }

        return prepared.tokens.all { tok ->
            if (tok.raw in rawLower) return@all true
            if (tok.norm.isNotEmpty() && tok.norm in normSpace) return@all true
            if (tok.compact.length >= 5 && tok.compact in compact) return@all true
            tok.aliases.any { alias -> alias in normSpace }
        }
    }

    /**
     * Multi-token, order-independent, abbreviation-aware search matcher.
     * Supports partial multi-word queries such as "amox nova" -> "Amoxicillin 500 Novapharin"
     * and common Indonesian pharmacy/manufacturer abbreviations such as "pct kf".
     */
    fun matchesSearchQuery(searchableText: String, query: String): Boolean {
        if (query.isBlank()) return true
        return matchesPreparedQuery(searchableText, prepareSearchQuery(query))
    }
}

