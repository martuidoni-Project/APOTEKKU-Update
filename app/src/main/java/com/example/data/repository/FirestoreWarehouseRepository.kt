package com.example.data.repository

import android.content.Context
import android.util.Log
import com.example.R
import com.example.data.local.AppThemeMode
import com.example.data.local.SessionPreferences
import com.example.data.remote.InvoiceArchiveRecord
import com.example.data.remote.InvoiceIntakeRequestItem
import com.example.data.remote.Medicine
import com.example.data.remote.MedicineBatch
import com.example.data.remote.MultiScanOutItem
import com.example.data.remote.OperationType
import com.example.data.remote.StockMovement
import com.example.data.remote.StockOpnameEntry
import com.example.data.remote.UserConfig
import com.example.data.remote.Warehouse
import com.example.data.remote.handleFirestoreError
import com.example.util.BatchFefoHelper
import com.example.util.MedicineMatcher
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.persistentCacheSettings
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

private const val TAG = "WarehouseRepo"
private const val CACHE_SIZE_20MB = 20L * 1024L * 1024L
const val MOVEMENT_QUERY_LIMIT = 150L
const val MOVEMENT_QUERY_MAX_LIMIT = 1050L
const val INVOICE_QUERY_LIMIT = 100L
const val INVOICE_QUERY_MAX_LIMIT = 600L

enum class MovementCleanupMode {
    KEEP_LATEST_50,
    OLDER_THAN_30_DAYS
}

class FirestoreWarehouseRepository(
    private val db: FirebaseFirestore,
    private val sessionPrefs: SessionPreferences,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        db = createConfiguredFirestore(context.applicationContext),
        sessionPrefs = SessionPreferences(context.applicationContext)
    )

    val autoLowStockNotification: Flow<Boolean> = sessionPrefs.autoLowStockNotification
    val themeMode: Flow<AppThemeMode> = sessionPrefs.themeMode

    suspend fun setAutoLowStockNotification(enabled: Boolean) {
        sessionPrefs.setAutoLowStockNotification(enabled)
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        sessionPrefs.setThemeMode(mode)
    }

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Silakan masuk dengan akun Google terlebih dahulu.")
    }

    private fun sanitizeMemberUids(memberUids: List<String>, uid: String): List<String> =
        FirestoreWarehouseMappers.sanitizeMemberUids(memberUids, uid)

    private fun sanitizeId(raw: String, maxLen: Int = 64): String =
        FirestoreWarehouseMappers.sanitizeId(raw, maxLen)

    private fun safeName(raw: String?, fallback: String = "Petugas Gudang"): String =
        FirestoreWarehouseMappers.safeName(raw, fallback)

    fun observeUserConfig(uid: String): Flow<UserConfig?> = flow {
        val activeUid = requireUserId()
        check(activeUid == uid) { "Sesi akun berubah." }
        val docRef = db.collection("users").document(uid)
        emitAll(
            docRef.snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(UserConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(firestoreError ?: error, OperationType.GET, docRef.path)
                    }
                    throw error
                }
        )
    }

    fun observeWarehouse(warehouseId: String, uid: String): Flow<Warehouse?> = flow {
        val activeUid = requireUserId()
        check(activeUid == uid) { "Sesi akun berubah." }
        val docRef = db.collection("warehouses").document(warehouseId)
        emitAll(
            docRef.snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(Warehouse::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(firestoreError ?: error, OperationType.GET, docRef.path)
                    }
                    throw error
                }
        )
    }

    fun observeMedicines(warehouseId: String, uid: String): Flow<List<Medicine>> = flow {
        val activeUid = requireUserId()
        check(activeUid == uid) { "Sesi akun berubah." }
        val colRef = db.collection("warehouses").document(warehouseId).collection("medicines")
        emitAll(
            colRef.whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(Medicine::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.name.lowercase() }
                }
                .distinctUntilChanged()
                .flowOn(Dispatchers.Default)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(firestoreError ?: error, OperationType.LIST, colRef.path)
                    }
                    throw error
                }
        )
    }

    fun observeStockMovements(
        warehouseId: String,
        uid: String,
        limit: Long = MOVEMENT_QUERY_LIMIT
    ): Flow<List<StockMovement>> = flow {
        val activeUid = requireUserId()
        check(activeUid == uid) { "Sesi akun berubah." }
        val safeLimit = limit.coerceIn(1L, MOVEMENT_QUERY_MAX_LIMIT)
        val colRef = db.collection("warehouses").document(warehouseId).collection("stock_movements")
        emitAll(
            // Dokumen menggunakan ID reverse-timestamp (0_<reverseTs>_<suffix>) sehingga urutan
            // documentId ASC selalu mengambil riwayat paling baru terlebih dahulu tanpa composite index.
            colRef.whereArrayContains("memberUids", uid)
                .orderBy(FieldPath.documentId(), Query.Direction.ASCENDING)
                .limit(safeLimit)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(StockMovement::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.timestampMillis }
                }
                .distinctUntilChanged()
                .flowOn(Dispatchers.Default)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(firestoreError ?: error, OperationType.LIST, colRef.path)
                    }
                    throw error
                }
        )
    }

    fun observeInvoices(
        warehouseId: String,
        uid: String,
        limit: Long = INVOICE_QUERY_LIMIT
    ): Flow<List<InvoiceArchiveRecord>> = flow {
        val activeUid = requireUserId()
        check(activeUid == uid) { "Sesi akun berubah." }
        val safeLimit = limit.coerceIn(1L, INVOICE_QUERY_MAX_LIMIT)
        val colRef = db.collection("warehouses").document(warehouseId).collection("invoices")
        emitAll(
            // Dokumen menggunakan ID reverse-timestamp agar limit selalu mengambil faktur terbaru.
            colRef.whereArrayContains("memberUids", uid)
                .orderBy(FieldPath.documentId(), Query.Direction.ASCENDING)
                .limit(safeLimit)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(InvoiceArchiveRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.timestampMillis }
                }
                .distinctUntilChanged()
                .flowOn(Dispatchers.Default)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(firestoreError ?: error, OperationType.LIST, colRef.path)
                    }
                    throw error
                }
        )
    }

    suspend fun bootstrapUserWarehouse(uid: String, displayName: String): Result<String> {
        var currentPath = "users/$uid"
        var currentOp = OperationType.GET
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid) { "Sesi akun berubah." }
            val cleanDisplayName = safeName(displayName)

            val userRef = db.collection("users").document(uid)
            val userSnap = userRef.get().await()
            if (userSnap.exists()) {
                val activeWhId = userSnap.getString("activeWarehouseId").orEmpty()
                if (activeWhId.isNotBlank()) {
                    currentPath = "warehouses/$activeWhId"
                    currentOp = OperationType.GET
                    val whSnap = try {
                        db.collection("warehouses").document(activeWhId).get().await()
                    } catch (_: FirebaseFirestoreException) {
                        null
                    }
                    val members = (whSnap?.get("memberUids") as? List<*>)?.filterIsInstance<String>().orEmpty()
                    if (whSnap != null && whSnap.exists() && uid in members) {
                        currentPath = "warehouses/$activeWhId/medicines"
                        currentOp = OperationType.WRITE
                        ensureMedicinesSeededIfBrandNew(activeWhId, members, uid, cleanDisplayName)
                        return Result.success(activeWhId)
                    }
                }
            }

            ensurePersonalWarehouse(uid, cleanDisplayName)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, currentOp, currentPath)
            Result.failure(e)
        }
    }

    suspend fun ensurePersonalWarehouse(uid: String, displayName: String): Result<String> {
        val personalWhId = "wh_${sanitizeId(uid, 32)}"
        var currentPath = "warehouses/$personalWhId"
        var currentOp = OperationType.GET
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid) { "Sesi akun berubah." }
            val cleanDisplayName = safeName(displayName)
            val whRef = db.collection("warehouses").document(personalWhId)
            val existingWh = whRef.get().await()

            val whName = "Gudang $cleanDisplayName".take(80)
            val members = if (existingWh.exists()) {
                (existingWh.get("memberUids") as? List<*>)?.filterIsInstance<String>().orEmpty().ifEmpty { listOf(uid) }
            } else {
                val inviteCode = generateInviteCode(uid)
                currentPath = "warehouses/$personalWhId"
                currentOp = OperationType.CREATE
                whRef.set(
                    mapOf(
                        "name" to whName,
                        "ownerId" to uid,
                        "inviteCode" to inviteCode,
                        "memberUids" to listOf(uid),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()

                currentPath = "warehouse_invites/$inviteCode"
                currentOp = OperationType.CREATE
                db.collection("warehouse_invites").document(inviteCode).set(
                    mapOf(
                        "warehouseId" to personalWhId,
                        "warehouseName" to whName,
                        "ownerId" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                listOf(uid)
            }

            currentPath = "users/$uid"
            currentOp = OperationType.GET
            val userRef = db.collection("users").document(uid)
            val userExists = userRef.get().await().exists()
            if (userExists) {
                currentOp = OperationType.UPDATE
                userRef.update(
                    mapOf(
                        "displayName" to cleanDisplayName,
                        "activeWarehouseId" to personalWhId,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                currentOp = OperationType.CREATE
                userRef.set(
                    mapOf(
                        "userId" to uid,
                        "displayName" to cleanDisplayName,
                        "activeWarehouseId" to personalWhId,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            currentPath = "warehouses/$personalWhId/medicines"
            currentOp = OperationType.WRITE
            ensureMedicinesSeededIfBrandNew(personalWhId, members, uid, cleanDisplayName)
            Result.success(personalWhId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, currentOp, currentPath)
            Result.failure(e)
        }
    }

    private suspend fun ensureMedicinesSeededIfBrandNew(
        warehouseId: String,
        memberUids: List<String>,
        uid: String,
        displayName: String
    ) {
        val medCol = db.collection("warehouses").document(warehouseId).collection("medicines")
        val existingSnap = medCol.whereArrayContains("memberUids", uid).limit(1).get().await()
        if (!existingSnap.isEmpty) return

        val movCol = db.collection("warehouses").document(warehouseId).collection("stock_movements")
        val safeMembers = sanitizeMemberUids(memberUids, uid)
        val starterMedicines = FirestoreWarehouseMappers.buildStarterMedicines()

        val batch = db.batch()
        val seededDocIds = ArrayList<String>(starterMedicines.size)
        starterMedicines.forEach { med ->
            val docRef = medCol.document("seed_${med.barcode}")
            seededDocIds.add(docRef.id)
            batch.set(docRef, buildMedicineCreateMap(warehouseId, safeMembers, med, uid))
        }

        val starterMovements = listOf(
            Triple(0, 50, "Stok Masuk Supplier (${starterMedicines[0].supplierName})"),
            Triple(1, -9, "Distribusi Resep & Etalase"),
            Triple(2, 25, "Stok Masuk Supplier (${starterMedicines[2].supplierName})"),
            Triple(6, -6, "Distribusi Cabang / Etalase")
        )
        starterMovements.forEachIndexed { idx, (medIndex, delta, reason) ->
            val med = starterMedicines[medIndex]
            val movRef = movCol.document("seed_mov_$idx")
            batch.set(
                movRef,
                buildMovementCreateMap(
                    warehouseId = warehouseId,
                    memberUids = safeMembers,
                    medicineId = seededDocIds[medIndex],
                    medicineName = med.name,
                    delta = delta,
                    reason = reason,
                    batchNumber = med.batchNumber,
                    actorUid = uid,
                    actorName = displayName
                )
            )
        }

        batch.commit().await()
    }

    suspend fun syncMemberUids(
        warehouseId: String,
        warehouseMembers: List<String>,
        actorUid: String
    ) {
        if (warehouseId.isBlank() || warehouseMembers.size <= 1) return
        withContext(Dispatchers.IO) {
            try {
                val activeUid = auth.currentUser?.uid ?: return@withContext
                if (activeUid != actorUid || activeUid !in warehouseMembers) return@withContext
                val targetMembers = sanitizeMemberUids(warehouseMembers, activeUid)

                val medCol = db.collection("warehouses").document(warehouseId).collection("medicines")
                val movCol = db.collection("warehouses").document(warehouseId).collection("stock_movements")
                val invCol = db.collection("warehouses").document(warehouseId).collection("invoices")

                val medsToSync = medCol.whereArrayContains("memberUids", activeUid).get().await()
                    .documents.filter { doc ->
                        val existing = (doc.get("memberUids") as? List<*>)?.filterIsInstance<String>().orEmpty()
                        !existing.containsAll(targetMembers)
                    }

                val movsToSync = movCol.whereArrayContains("memberUids", activeUid).get().await()
                    .documents.filter { doc ->
                        val existing = (doc.get("memberUids") as? List<*>)?.filterIsInstance<String>().orEmpty()
                        !existing.containsAll(targetMembers)
                    }

                val invsToSync = invCol.whereArrayContains("memberUids", activeUid).get().await()
                    .documents.filter { doc ->
                        val existing = (doc.get("memberUids") as? List<*>)?.filterIsInstance<String>().orEmpty()
                        !existing.containsAll(targetMembers)
                    }

                val allRefs = (medsToSync + movsToSync + invsToSync).map { it.reference }
                if (allRefs.isEmpty()) return@withContext

                allRefs.chunked(400).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { ref ->
                        batch.update(
                            ref,
                            mapOf(
                                "memberUids" to targetMembers,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                    batch.commit().await()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Member UID backfill deferred or skipped: ${e.message}")
            }
        }
    }

    suspend fun joinWarehouseByInviteCode(
        rawCode: String,
        uid: String,
        displayName: String
    ): Result<String> {
        val code = rawCode.trim().uppercase()
        var currentPath = "warehouse_invites/$code"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid) { "Sesi akun berubah." }
            require(code.length in 4..32 && code.matches(Regex("^[A-Za-z0-9_\\-]+$"))) {
                "Format kode gabung tidak valid (minimal 4 karakter huruf/angka)."
            }

            val inviteSnap = db.collection("warehouse_invites").document(code).get().await()
            if (!inviteSnap.exists()) {
                return Result.failure(IllegalArgumentException("Kode undangan $code tidak ditemukan."))
            }

            val warehouseId = inviteSnap.getString("warehouseId").orEmpty()
            val warehouseName = inviteSnap.getString("warehouseName").orEmpty().ifBlank { "Gudang Bersama" }
            if (warehouseId.isBlank()) {
                return Result.failure(IllegalStateException("Data undangan tidak lengkap."))
            }

            currentPath = "warehouses/$warehouseId"
            val whRef = db.collection("warehouses").document(warehouseId)
            try {
                whRef.update(
                    mapOf(
                        "memberUids" to FieldValue.arrayUnion(uid),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } catch (e: FirebaseFirestoreException) {
                if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    val alreadyMemberCheck = try {
                        whRef.get().await()
                    } catch (_: Exception) {
                        null
                    }
                    val members = (alreadyMemberCheck?.get("memberUids") as? List<*>)
                        ?.filterIsInstance<String>().orEmpty()
                    if (alreadyMemberCheck == null || !alreadyMemberCheck.exists() || uid !in members) {
                        throw e
                    }
                } else {
                    throw e
                }
            }

            currentPath = "users/$uid"
            db.collection("users").document(uid).update(
                mapOf(
                    "displayName" to safeName(displayName),
                    "activeWarehouseId" to warehouseId,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(warehouseName)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, currentPath)
            Result.failure(e)
        }
    }

    suspend fun findMedicineByBarcode(
        warehouseId: String,
        uid: String,
        barcode: String
    ): Medicine? {
        val clean = barcode.trim()
        val path = "warehouses/$warehouseId/medicines"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid) { "Sesi akun berubah." }
            db.collection("warehouses")
                .document(warehouseId)
                .collection("medicines")
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
                .toObjects(Medicine::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .firstOrNull { it.barcode.equals(clean, ignoreCase = true) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            null
        }
    }

    private suspend fun fetchCatalogMedicines(
        warehouseId: String,
        activeUid: String
    ): List<Medicine> {
        val query = db.collection("warehouses")
            .document(warehouseId)
            .collection("medicines")
            .whereArrayContains("memberUids", activeUid)
        return try {
            // Gunakan cache offline terlebih dahulu karena observeMedicines sudah aktif menyinkronkan katalog.
            val cached = runCatching { query.get(Source.CACHE).await() }.getOrNull()
            if (cached != null && !cached.isEmpty) {
                return cached.toObjects(Medicine::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            query.get(Source.DEFAULT)
                .await()
                .toObjects(Medicine::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun saveMedicine(
        warehouseId: String,
        memberUids: List<String>,
        medicine: Medicine,
        actorUid: String,
        actorName: String,
        cachedCatalog: List<Medicine>? = null
    ): Result<Medicine> {
        var currentPath = "warehouses/$warehouseId/medicines"
        return try {
            val activeUid = requireUserId()
            check(activeUid == actorUid) { "Sesi akun berubah." }
            val safeMembers = sanitizeMemberUids(memberUids, activeUid)
            val cleanBarcode = medicine.barcode.trim().take(64).ifBlank {
                throw IllegalArgumentException("Barcode wajib diisi.")
            }
            val rawName = medicine.name.trim().take(120).ifBlank {
                throw IllegalArgumentException("Nama obat wajib diisi.")
            }
            val cleanName = MedicineMatcher.formatCleanDisplayName(rawName).take(120)
            val cleanGeneric = medicine.genericName.trim().let {
                if (it.isBlank()) cleanName else MedicineMatcher.formatCleanDisplayName(it)
            }.take(120)

            val currentCatalog = if (cachedCatalog != null && cachedCatalog.isNotEmpty()) {
                cachedCatalog
            } else {
                fetchCatalogMedicines(warehouseId, activeUid)
            }
            val knownSuppliers = currentCatalog
                .flatMap { listOf(it.supplierName) + it.batches.map { b -> b.supplierName } }
                .filter { it.isNotBlank() }
            val cleanSupplier = MedicineMatcher.resolveCanonicalSupplierName(
                raw = medicine.supplierName,
                existingSuppliers = knownSuppliers
            ).ifBlank { "PBF Umum" }.take(100)

            val preparedMed = medicine.copy(
                supplierName = cleanSupplier,
                name = cleanName,
                genericName = cleanGeneric
            )
            val initialNormalizedBatches = BatchFefoHelper.normalizeBatches(preparedMed)
            val normalizedMed = preparedMed.copy(
                warehouseId = warehouseId,
                memberUids = safeMembers,
                barcode = cleanBarcode,
                category = medicine.category.trim().ifBlank { BatchFefoHelper.CATEGORY_TABLET_KAPSUL }.take(60),
                unit = medicine.unit.trim().ifBlank { "Box" }.take(30),
                rackLocation = medicine.rackLocation.trim().ifBlank { "Rak A-01" }.take(60),
                buyPrice = medicine.buyPrice.coerceIn(0L, 1_000_000_000L),
                stock = medicine.stock.coerceIn(0, 10_000_000),
                minStock = medicine.minStock.coerceIn(0, 1_000_000),
                batchNumber = medicine.batchNumber.trim().ifBlank { "BCH-01" }.take(60),
                manufacturer = medicine.manufacturer.trim().take(100),
                expiryDateMillis = medicine.expiryDateMillis.coerceAtLeast(1L),
                batches = initialNormalizedBatches,
                updatedByUid = activeUid
            )

            val medCol = db.collection("warehouses").document(warehouseId).collection("medicines")
            val movCol = db.collection("warehouses").document(warehouseId).collection("stock_movements")

            if (normalizedMed.id.isBlank()) {
                val existingByBarcode = currentCatalog.firstOrNull {
                    it.barcode.equals(cleanBarcode, ignoreCase = true)
                }
                if (existingByBarcode != null) {
                    val isSameDrug = MedicineMatcher.findBestMatch(
                        invoiceItemName = normalizedMed.name,
                        invoiceManufacturer = normalizedMed.manufacturer,
                        catalog = listOf(existingByBarcode)
                    ) != null
                    if (!isSameDrug) {
                        return Result.failure(
                            IllegalArgumentException("Barcode $cleanBarcode sudah terdaftar untuk ${existingByBarcode.name}")
                        )
                    }
                }

                val existingMatch = existingByBarcode ?: MedicineMatcher.findBestMatch(
                    invoiceItemName = normalizedMed.name,
                    invoiceManufacturer = normalizedMed.manufacturer,
                    catalog = currentCatalog
                )

                if (existingMatch != null) {
                    val existingRef = medCol.document(existingMatch.id)
                    currentPath = existingRef.path
                    val mergedMed = db.runTransaction { tx ->
                        val liveSnap = tx.get(existingRef)
                        val liveMed = liveSnap.takeIf { it.exists() }
                            ?.toObject(Medicine::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?: throw IllegalStateException("Obat tidak ditemukan di gudang.")
                        val finalBuyPrice = if (normalizedMed.buyPrice > 0L) normalizedMed.buyPrice else liveMed.buyPrice
                        val finalManufacturer = normalizedMed.manufacturer.ifBlank { liveMed.manufacturer }.take(100)
                        val batchAdded = BatchFefoHelper.addStockToBatches(
                            medicine = liveMed,
                            addQty = normalizedMed.stock,
                            incomingBatchNumber = normalizedMed.batchNumber,
                            incomingExpiryMillis = normalizedMed.expiryDateMillis,
                            incomingSupplierName = normalizedMed.supplierName,
                            incomingBuyPrice = finalBuyPrice
                        )
                        val updateMap = mutableMapOf<String, Any>(
                            "stock" to batchAdded.totalStock,
                            "batchNumber" to batchAdded.primaryBatchNumber,
                            "expiryDateMillis" to batchAdded.primaryExpiryMillis,
                            "supplierName" to normalizedMed.supplierName,
                            "manufacturer" to finalManufacturer,
                            "buyPrice" to finalBuyPrice,
                            "batches" to BatchFefoHelper.toFirestoreBatchList(batchAdded.batches),
                            "memberUids" to safeMembers,
                            "updatedByUid" to activeUid,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                        if (normalizedMed.unitsPerPack > 1) {
                            updateMap["unitsPerPack"] = normalizedMed.unitsPerPack.coerceIn(1, 5000)
                            updateMap["retailUnitName"] = normalizedMed.retailUnitName.trim().ifBlank { "Strip" }.take(24)
                        }
                        if (normalizedMed.pricingUpdatedAtMillis > 0L) {
                            updateMap["sellPrice"] = normalizedMed.sellPrice.coerceIn(0L, 1_000_000_000L)
                            updateMap["hasCustomSellPrice"] = normalizedMed.hasCustomSellPrice
                            updateMap["buyDiscountPercent"] = normalizedMed.buyDiscountPercent.coerceIn(0.0, 95.0)
                            updateMap["includeTax11"] = normalizedMed.includeTax11
                            updateMap["marginPercent"] = normalizedMed.marginPercent.coerceIn(0.0, 500.0)
                            updateMap["unitsPerPack"] = normalizedMed.unitsPerPack.coerceIn(1, 5000)
                            updateMap["retailUnitName"] = normalizedMed.retailUnitName.trim().ifBlank { "Strip" }.take(24)
                            updateMap["retailSellPrice"] = normalizedMed.retailSellPrice.coerceIn(0L, 1_000_000_000L)
                            updateMap["hasCustomRetailPrice"] = normalizedMed.hasCustomRetailPrice
                            updateMap["pricingUpdatedAtMillis"] = normalizedMed.pricingUpdatedAtMillis.coerceAtLeast(0L)
                        }
                        val hasIncomingPbfDiscount = normalizedMed.pbfDiscountUpdatedAtMillis > 0L
                        val safePbfStatus = when (normalizedMed.pbfDiscountStatus.uppercase()) {
                            "DISCOUNTED", "NO_DISCOUNT", "UNRECORDED" -> normalizedMed.pbfDiscountStatus.uppercase()
                            else -> "UNRECORDED"
                        }
                        val safePbfDiscPct = if (safePbfStatus == "DISCOUNTED") {
                            normalizedMed.pbfDiscountPercent.coerceIn(0.0, 95.0)
                        } else {
                            0.0
                        }
                        val safePbfHna = normalizedMed.pbfHnaPerUnit.coerceIn(0L, 1_000_000_000L)
                        val safePbfSupplier = normalizedMed.pbfDiscountSupplier.trim().ifBlank { normalizedMed.supplierName }.take(100)
                        if (hasIncomingPbfDiscount) {
                            updateMap["pbfDiscountStatus"] = safePbfStatus
                            updateMap["pbfDiscountPercent"] = safePbfDiscPct
                            updateMap["pbfHnaPerUnit"] = safePbfHna
                            updateMap["pbfDiscountSupplier"] = safePbfSupplier
                            updateMap["pbfDiscountUpdatedAtMillis"] = normalizedMed.pbfDiscountUpdatedAtMillis.coerceAtLeast(0L)
                        }
                        tx.update(existingRef, updateMap)
                        val addedDelta = batchAdded.totalStock - liveMed.stock
                        if (addedDelta != 0) {
                            val movRef = movCol.document(generateOrderedMovementId())
                            tx.set(
                                movRef,
                                buildMovementCreateMap(
                                    warehouseId = warehouseId,
                                    memberUids = safeMembers,
                                    medicineId = liveMed.id,
                                    medicineName = liveMed.name,
                                    delta = addedDelta,
                                    reason = "Tambah Stok Manual (${normalizedMed.supplierName})".take(160),
                                    batchNumber = batchAdded.affectedBatchNumber,
                                    actorUid = activeUid,
                                    actorName = actorName
                                )
                            )
                        }
                        liveMed.copy(
                            stock = batchAdded.totalStock,
                            batchNumber = batchAdded.primaryBatchNumber,
                            expiryDateMillis = batchAdded.primaryExpiryMillis,
                            supplierName = normalizedMed.supplierName,
                            manufacturer = finalManufacturer,
                            buyPrice = finalBuyPrice,
                            batches = batchAdded.batches,
                            unitsPerPack = if (normalizedMed.unitsPerPack > 1 || normalizedMed.pricingUpdatedAtMillis > 0L) {
                                normalizedMed.unitsPerPack.coerceIn(1, 5000)
                            } else liveMed.unitsPerPack,
                            retailUnitName = if (normalizedMed.unitsPerPack > 1 || normalizedMed.pricingUpdatedAtMillis > 0L) {
                                normalizedMed.retailUnitName.trim().ifBlank { "Strip" }.take(24)
                            } else liveMed.retailUnitName,
                            includeTax11 = if (normalizedMed.pricingUpdatedAtMillis > 0L) normalizedMed.includeTax11 else liveMed.includeTax11,
                            sellPrice = if (normalizedMed.pricingUpdatedAtMillis > 0L) normalizedMed.sellPrice else liveMed.sellPrice,
                            hasCustomSellPrice = if (normalizedMed.pricingUpdatedAtMillis > 0L) normalizedMed.hasCustomSellPrice else liveMed.hasCustomSellPrice,
                            buyDiscountPercent = if (normalizedMed.pricingUpdatedAtMillis > 0L) normalizedMed.buyDiscountPercent else liveMed.buyDiscountPercent,
                            marginPercent = if (normalizedMed.pricingUpdatedAtMillis > 0L) normalizedMed.marginPercent else liveMed.marginPercent,
                            retailSellPrice = if (normalizedMed.pricingUpdatedAtMillis > 0L) normalizedMed.retailSellPrice else liveMed.retailSellPrice,
                            hasCustomRetailPrice = if (normalizedMed.pricingUpdatedAtMillis > 0L) normalizedMed.hasCustomRetailPrice else liveMed.hasCustomRetailPrice,
                            pricingUpdatedAtMillis = if (normalizedMed.pricingUpdatedAtMillis > 0L) normalizedMed.pricingUpdatedAtMillis else liveMed.pricingUpdatedAtMillis,
                            pbfDiscountStatus = if (hasIncomingPbfDiscount) safePbfStatus else liveMed.pbfDiscountStatus,
                            pbfDiscountPercent = if (hasIncomingPbfDiscount) safePbfDiscPct else liveMed.pbfDiscountPercent,
                            pbfHnaPerUnit = if (hasIncomingPbfDiscount) safePbfHna else liveMed.pbfHnaPerUnit,
                            pbfDiscountSupplier = if (hasIncomingPbfDiscount) safePbfSupplier else liveMed.pbfDiscountSupplier,
                            pbfDiscountUpdatedAtMillis = if (hasIncomingPbfDiscount) normalizedMed.pbfDiscountUpdatedAtMillis else liveMed.pbfDiscountUpdatedAtMillis,
                            memberUids = safeMembers,
                            updatedByUid = activeUid
                        )
                    }.await()
                    Result.success(mergedMed)
                } else {
                    val newDocRef = medCol.document()
                    currentPath = newDocRef.path
                    val batch = db.batch()
                    batch.set(newDocRef, buildMedicineCreateMap(warehouseId, safeMembers, normalizedMed, activeUid))
                    if (normalizedMed.stock > 0) {
                        val movRef = movCol.document(generateOrderedMovementId())
                        batch.set(
                            movRef,
                            buildMovementCreateMap(
                                warehouseId = warehouseId,
                                memberUids = safeMembers,
                                medicineId = newDocRef.id,
                                medicineName = normalizedMed.name,
                                delta = normalizedMed.stock,
                                reason = "Stok Awal Gudang",
                                batchNumber = normalizedMed.batchNumber,
                                actorUid = activeUid,
                                actorName = actorName
                            )
                        )
                    }
                    batch.commit().await()
                    Result.success(normalizedMed.copy(id = newDocRef.id))
                }
            } else {
                val docRef = medCol.document(normalizedMed.id)
                currentPath = docRef.path
                val savedMed = db.runTransaction { tx ->
                    val oldSnap = tx.get(docRef)
                    val oldMed = oldSnap.takeIf { it.exists() }
                        ?.toObject(Medicine::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?: throw IllegalStateException("Obat tidak ditemukan di gudang.")
                    val batchSync = BatchFefoHelper.syncBatchesOnManualEdit(
                        existingBatches = oldMed.batches,
                        existingFallbackBatch = oldMed.batchNumber,
                        existingFallbackExpiry = oldMed.expiryDateMillis,
                        existingFallbackStock = oldMed.stock,
                        editedMedicine = normalizedMed,
                        existingFallbackSupplier = oldMed.supplierName,
                        existingFallbackBuyPrice = oldMed.buyPrice
                    )
                    val editMap = mutableMapOf<String, Any>(
                        "barcode" to normalizedMed.barcode,
                        "name" to normalizedMed.name,
                        "genericName" to normalizedMed.genericName,
                        "category" to normalizedMed.category,
                        "unit" to normalizedMed.unit,
                        "rackLocation" to normalizedMed.rackLocation,
                        "buyPrice" to normalizedMed.buyPrice,
                        "stock" to batchSync.totalStock,
                        "minStock" to normalizedMed.minStock,
                        "batchNumber" to batchSync.primaryBatchNumber,
                        "supplierName" to normalizedMed.supplierName,
                        "manufacturer" to normalizedMed.manufacturer,
                        "expiryDateMillis" to batchSync.primaryExpiryMillis,
                        "batches" to BatchFefoHelper.toFirestoreBatchList(batchSync.batches),
                        "memberUids" to safeMembers,
                        "updatedByUid" to activeUid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (normalizedMed.unitsPerPack > 1) {
                        editMap["unitsPerPack"] = normalizedMed.unitsPerPack.coerceIn(1, 5000)
                        editMap["retailUnitName"] = normalizedMed.retailUnitName.trim().ifBlank { "Strip" }.take(24)
                    }
                    if (normalizedMed.pricingUpdatedAtMillis > 0L) {
                        editMap["sellPrice"] = normalizedMed.sellPrice.coerceIn(0L, 1_000_000_000L)
                        editMap["hasCustomSellPrice"] = normalizedMed.hasCustomSellPrice
                        editMap["buyDiscountPercent"] = normalizedMed.buyDiscountPercent.coerceIn(0.0, 95.0)
                        editMap["includeTax11"] = normalizedMed.includeTax11
                        editMap["marginPercent"] = normalizedMed.marginPercent.coerceIn(0.0, 500.0)
                        editMap["unitsPerPack"] = normalizedMed.unitsPerPack.coerceIn(1, 5000)
                        editMap["retailUnitName"] = normalizedMed.retailUnitName.trim().ifBlank { "Strip" }.take(24)
                        editMap["retailSellPrice"] = normalizedMed.retailSellPrice.coerceIn(0L, 1_000_000_000L)
                        editMap["hasCustomRetailPrice"] = normalizedMed.hasCustomRetailPrice
                        editMap["pricingUpdatedAtMillis"] = normalizedMed.pricingUpdatedAtMillis.coerceAtLeast(0L)
                    }
                    val hasIncomingPbfDiscount = normalizedMed.pbfDiscountUpdatedAtMillis > 0L
                    val safePbfStatus = when (normalizedMed.pbfDiscountStatus.uppercase()) {
                        "DISCOUNTED", "NO_DISCOUNT", "UNRECORDED" -> normalizedMed.pbfDiscountStatus.uppercase()
                        else -> "UNRECORDED"
                    }
                    val safePbfDiscPct = if (safePbfStatus == "DISCOUNTED") {
                        normalizedMed.pbfDiscountPercent.coerceIn(0.0, 95.0)
                    } else {
                        0.0
                    }
                    val safePbfHna = normalizedMed.pbfHnaPerUnit.coerceIn(0L, 1_000_000_000L)
                    val safePbfSupplier = normalizedMed.pbfDiscountSupplier.trim().ifBlank { normalizedMed.supplierName }.take(100)
                    if (hasIncomingPbfDiscount) {
                        editMap["pbfDiscountStatus"] = safePbfStatus
                        editMap["pbfDiscountPercent"] = safePbfDiscPct
                        editMap["pbfHnaPerUnit"] = safePbfHna
                        editMap["pbfDiscountSupplier"] = safePbfSupplier
                        editMap["pbfDiscountUpdatedAtMillis"] = normalizedMed.pbfDiscountUpdatedAtMillis.coerceAtLeast(0L)
                    }
                    tx.update(docRef, editMap)
                    val delta = batchSync.totalStock - oldMed.stock
                    if (delta != 0) {
                        val movRef = movCol.document(generateOrderedMovementId())
                        tx.set(
                            movRef,
                            buildMovementCreateMap(
                                warehouseId = warehouseId,
                                memberUids = safeMembers,
                                medicineId = docRef.id,
                                medicineName = normalizedMed.name,
                                delta = delta,
                                reason = "Koreksi Data Gudang",
                                batchNumber = batchSync.affectedBatchNumber,
                                actorUid = activeUid,
                                actorName = actorName
                            )
                        )
                    }
                    normalizedMed.copy(
                        stock = batchSync.totalStock,
                        batchNumber = batchSync.primaryBatchNumber,
                        expiryDateMillis = batchSync.primaryExpiryMillis,
                        batches = batchSync.batches,
                        pbfDiscountStatus = if (hasIncomingPbfDiscount) safePbfStatus else oldMed.pbfDiscountStatus,
                        pbfDiscountPercent = if (hasIncomingPbfDiscount) safePbfDiscPct else oldMed.pbfDiscountPercent,
                        pbfHnaPerUnit = if (hasIncomingPbfDiscount) safePbfHna else oldMed.pbfHnaPerUnit,
                        pbfDiscountSupplier = if (hasIncomingPbfDiscount) safePbfSupplier else oldMed.pbfDiscountSupplier,
                        pbfDiscountUpdatedAtMillis = if (hasIncomingPbfDiscount) normalizedMed.pbfDiscountUpdatedAtMillis else oldMed.pbfDiscountUpdatedAtMillis
                    )
                }.await()
                Result.success(savedMed)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, currentPath)
            Result.failure(e)
        }
    }

    suspend fun adjustStock(
        warehouseId: String,
        memberUids: List<String>,
        medicineId: String,
        delta: Int,
        reason: String,
        actorUid: String,
        actorName: String,
        newBatchNumber: String? = null,
        newExpiryMillis: Long? = null,
        newSupplierName: String? = null,
        knownSuppliers: List<String> = emptyList()
    ): Result<Medicine> {
        val docPath = "warehouses/$warehouseId/medicines/$medicineId"
        return try {
            val activeUid = requireUserId()
            check(activeUid == actorUid) { "Sesi akun berubah." }
            require(medicineId.isNotBlank()) { "ID obat tidak valid." }
            val safeMembers = sanitizeMemberUids(memberUids, activeUid)
            val medRef = db.collection("warehouses").document(warehouseId).collection("medicines").document(medicineId)
            val movCol = db.collection("warehouses").document(warehouseId).collection("stock_movements")
            val rawIncomingSupplier = newSupplierName?.trim()?.takeIf { it.isNotBlank() }?.take(100)
            val catalogSuppliers = if (delta >= 0 && rawIncomingSupplier != null) {
                if (knownSuppliers.isNotEmpty()) {
                    knownSuppliers
                } else {
                    fetchCatalogMedicines(warehouseId, activeUid)
                        .flatMap { listOf(it.supplierName) + it.batches.map { b -> b.supplierName } }
                        .filter { it.isNotBlank() }
                }
            } else {
                emptyList()
            }

            val updated = db.runTransaction { tx ->
                val snap = tx.get(medRef)
                val med = snap.toObject(Medicine::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: throw IllegalStateException("Obat tidak ditemukan di gudang.")

                val currentNormalized = BatchFefoHelper.normalizeBatches(med)
                val medForOp = med.copy(
                    batches = currentNormalized,
                    stock = currentNormalized.sumOf { it.stock }
                )

                val updatedBatches: List<MedicineBatch>
                val newStock: Int
                val actualDelta: Int
                val finalBatch: String
                val finalExpiry: Long
                val movementBatchLabel: String
                val finalSupplier = if (delta >= 0 && rawIncomingSupplier != null) {
                    val docSuppliers = listOf(med.supplierName) + med.batches.map { it.supplierName }
                    MedicineMatcher.resolveCanonicalSupplierName(
                        raw = rawIncomingSupplier,
                        existingSuppliers = catalogSuppliers + docSuppliers
                    ).ifBlank { med.supplierName }.take(100)
                } else {
                    med.supplierName
                }

                if (delta >= 0) {
                    val added = BatchFefoHelper.addStockToBatches(
                        medicine = medForOp,
                        addQty = delta,
                        incomingBatchNumber = newBatchNumber,
                        incomingExpiryMillis = newExpiryMillis,
                        incomingSupplierName = finalSupplier,
                        incomingBuyPrice = med.buyPrice
                    )
                    updatedBatches = added.batches
                    newStock = added.totalStock
                    actualDelta = newStock - medForOp.stock
                    finalBatch = added.primaryBatchNumber
                    finalExpiry = added.primaryExpiryMillis
                    movementBatchLabel = added.affectedBatchNumber
                } else {
                    val deducted = BatchFefoHelper.deductFefo(
                        medicine = medForOp,
                        deductQty = -delta
                    )
                    updatedBatches = deducted.batches
                    newStock = deducted.totalStock
                    actualDelta = deducted.actualDelta
                    finalBatch = deducted.primaryBatchNumber
                    finalExpiry = deducted.primaryExpiryMillis
                    movementBatchLabel = deducted.movementBatchLabel
                }

                tx.update(
                    medRef,
                    mapOf(
                        "stock" to newStock,
                        "batchNumber" to finalBatch,
                        "expiryDateMillis" to finalExpiry,
                        "supplierName" to finalSupplier,
                        "batches" to BatchFefoHelper.toFirestoreBatchList(updatedBatches),
                        "memberUids" to safeMembers,
                        "updatedByUid" to activeUid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                if (actualDelta != 0) {
                    val movRef = movCol.document(generateOrderedMovementId())
                    tx.set(
                        movRef,
                        buildMovementCreateMap(
                            warehouseId = warehouseId,
                            memberUids = safeMembers,
                            medicineId = med.id,
                            medicineName = med.name,
                            delta = actualDelta,
                            reason = reason,
                            batchNumber = movementBatchLabel,
                            actorUid = activeUid,
                            actorName = actorName
                        )
                    )
                }

                med.copy(
                    stock = newStock,
                    batchNumber = finalBatch,
                    expiryDateMillis = finalExpiry,
                    supplierName = finalSupplier,
                    batches = updatedBatches,
                    memberUids = safeMembers,
                    updatedByUid = activeUid
                )
            }.await()

            Result.success(updated)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun withdrawSpecificBatch(
        warehouseId: String,
        memberUids: List<String>,
        medicineId: String,
        targetBatchNumber: String,
        targetExpiryMillis: Long,
        actorUid: String,
        actorName: String
    ): Result<Medicine> {
        val docPath = "warehouses/$warehouseId/medicines/$medicineId"
        return try {
            val activeUid = requireUserId()
            check(activeUid == actorUid) { "Sesi akun berubah." }
            require(medicineId.isNotBlank()) { "ID obat tidak valid." }
            val safeMembers = sanitizeMemberUids(memberUids, activeUid)
            val medRef = db.collection("warehouses").document(warehouseId).collection("medicines").document(medicineId)
            val movCol = db.collection("warehouses").document(warehouseId).collection("stock_movements")

            val updated = db.runTransaction { tx ->
                val snap = tx.get(medRef)
                val med = snap.toObject(Medicine::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: throw IllegalStateException("Obat tidak ditemukan di gudang.")
                val withdrawn = BatchFefoHelper.withdrawSpecificBatch(
                    medicine = med,
                    targetBatchNumber = targetBatchNumber,
                    targetExpiryMillis = targetExpiryMillis
                )
                tx.update(
                    medRef,
                    mapOf(
                        "stock" to withdrawn.totalStock,
                        "batchNumber" to withdrawn.primaryBatchNumber,
                        "expiryDateMillis" to withdrawn.primaryExpiryMillis,
                        "batches" to BatchFefoHelper.toFirestoreBatchList(withdrawn.batches),
                        "memberUids" to safeMembers,
                        "updatedByUid" to activeUid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                if (withdrawn.withdrawnQty > 0) {
                    val movRef = movCol.document(generateOrderedMovementId())
                    tx.set(
                        movRef,
                        buildMovementCreateMap(
                            warehouseId = warehouseId,
                            memberUids = safeMembers,
                            medicineId = med.id,
                            medicineName = med.name,
                            delta = -withdrawn.withdrawnQty,
                            reason = "Penarikan Batch Kadaluarsa (${withdrawn.withdrawnBatchNumber})",
                            batchNumber = withdrawn.withdrawnBatchNumber,
                            actorUid = activeUid,
                            actorName = actorName
                        )
                    )
                }
                med.copy(
                    stock = withdrawn.totalStock,
                    batchNumber = withdrawn.primaryBatchNumber,
                    expiryDateMillis = withdrawn.primaryExpiryMillis,
                    batches = withdrawn.batches,
                    memberUids = safeMembers,
                    updatedByUid = activeUid
                )
            }.await()

            Result.success(updated)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun applyInvoiceIntake(
        warehouseId: String,
        memberUids: List<String>,
        invoiceNumber: String,
        supplierName: String,
        items: List<InvoiceIntakeRequestItem>,
        actorUid: String,
        actorName: String,
        invoiceDateIso: String? = null,
        dueDateIso: String? = null,
        statedTaxAmount: Long? = null,
        statedGrandTotal: Long? = null,
        ppnIncludedInLinePrices: Boolean = false,
        pageCount: Int = 1
    ): Result<Int> {
        val colPath = "warehouses/$warehouseId/medicines"
        return try {
            val activeUid = requireUserId()
            check(activeUid == actorUid) { "Sesi akun berubah." }
            val safeMembers = sanitizeMemberUids(memberUids, activeUid)
            val validItems = items.filter { it.quantity > 0 && it.name.isNotBlank() }.take(40)
            if (validItems.isEmpty()) return Result.success(0)

            val medCol = db.collection("warehouses").document(warehouseId).collection("medicines")
            val movCol = db.collection("warehouses").document(warehouseId).collection("stock_movements")
            val invCol = db.collection("warehouses").document(warehouseId).collection("invoices")
            val cleanInv = invoiceNumber.trim().ifBlank { "BARU" }.take(60)
            val cleanInvoiceDateIso = invoiceDateIso?.trim().orEmpty().take(20)
            val cleanDueDateIso = dueDateIso?.trim().orEmpty().take(20)
            val cleanStatedTax = (statedTaxAmount ?: 0L).coerceAtLeast(0L)
            val cleanStatedGrandTotal = (statedGrandTotal ?: 0L).coerceAtLeast(0L)
            val cleanPageCount = pageCount.coerceIn(1, 10)

            // Fetch active catalog once so even items without explicit matchedMedicineId
            // are deduplicated by name + dosage + manufacturer (Pabrik) across different PBFs.
            val currentCatalog = medCol.whereArrayContains("memberUids", activeUid)
                .get()
                .await()
                .toObjects(Medicine::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)

            val catalogSuppliers = currentCatalog
                .flatMap { listOf(it.supplierName) + it.batches.map { b -> b.supplierName } }
                .filter { it.isNotBlank() }
            val cleanSupplier = MedicineMatcher.resolveCanonicalSupplierName(
                raw = supplierName,
                existingSuppliers = catalogSuppliers
            ).ifBlank { "Supplier Faktur" }.take(100)
            val movementReason = "Faktur $cleanInv • $cleanSupplier".take(160)

            val resolvedItems = FirestoreWarehouseMappers.resolveInvoiceIntakeItems(validItems, currentCatalog)

            val processedCount = db.runTransaction { tx ->
                // Read all distinct matched docs BEFORE any write in Firestore transaction
                val distinctMatchIds = resolvedItems.mapNotNull { it.matchedMedicineId }.distinct()
                val liveMatchedMap = HashMap<String, Medicine>()
                for (id in distinctMatchIds) {
                    val snap = tx.get(medCol.document(id))
                    val med = snap.takeIf { it.exists() }
                        ?.toObject(Medicine::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    if (med != null) {
                        liveMatchedMap[id] = med
                    }
                }

                var count = 0
                val newlyCreatedMap = HashMap<String, Pair<com.google.firebase.firestore.DocumentReference, Medicine>>()
                val archivedLines = ArrayList<Map<String, Any>>(resolvedItems.size)
                var totalArchiveUnits = 0
                var totalArchiveAmount = 0L

                resolvedItems.forEachIndexed { idx, item ->
                    val matchedMed = item.matchedMedicineId?.let { liveMatchedMap[it] }

                    if (matchedMed != null) {
                        val incomingBatch = item.batchNumber.trim().ifBlank { "FAK-$cleanInv" }.take(60)
                        val newBuyPrice = if (item.buyPrice > 0L) item.buyPrice.coerceAtMost(1_000_000_000L) else matchedMed.buyPrice
                        val newSupplier = cleanSupplier.ifBlank { matchedMed.supplierName }.take(100)
                        val newManufacturer = item.manufacturer.trim().ifBlank { matchedMed.manufacturer }.take(100)
                        val batchAdded = BatchFefoHelper.addStockToBatches(
                            medicine = matchedMed,
                            addQty = item.quantity,
                            incomingBatchNumber = incomingBatch,
                            incomingExpiryMillis = item.expiryDateMillis,
                            incomingSupplierName = newSupplier,
                            incomingBuyPrice = newBuyPrice,
                            incomingInvoiceNumber = cleanInv,
                            incomingInvoiceDateIso = cleanInvoiceDateIso,
                            incomingDueDateIso = cleanDueDateIso
                        )

                        val updateFields = mutableMapOf<String, Any>(
                            "stock" to batchAdded.totalStock,
                            "batchNumber" to batchAdded.primaryBatchNumber,
                            "expiryDateMillis" to batchAdded.primaryExpiryMillis,
                            "batches" to BatchFefoHelper.toFirestoreBatchList(batchAdded.batches),
                            "buyPrice" to newBuyPrice,
                            "supplierName" to newSupplier,
                            "manufacturer" to newManufacturer,
                            "memberUids" to safeMembers,
                            "updatedByUid" to activeUid,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                        val syncNow = System.currentTimeMillis()
                        var nextUnitsPerPack = matchedMed.unitsPerPack
                        var nextRetailUnitName = matchedMed.retailUnitName
                        var nextHasCustomRetail = matchedMed.hasCustomRetailPrice
                        var nextRetailSellPrice = matchedMed.retailSellPrice
                        if (item.retailUnitsPerPack > 1) {
                            val safeRetailCount = item.retailUnitsPerPack.coerceIn(1, 5000)
                            val safeRetailUnit = item.retailUnitName.trim().ifBlank { "Strip" }.take(24)
                            updateFields["unitsPerPack"] = safeRetailCount
                            updateFields["retailUnitName"] = safeRetailUnit
                            nextUnitsPerPack = safeRetailCount
                            nextRetailUnitName = safeRetailUnit
                            if (matchedMed.unitsPerPack != safeRetailCount) {
                                updateFields["hasCustomRetailPrice"] = false
                                updateFields["retailSellPrice"] = 0L
                                nextHasCustomRetail = false
                                nextRetailSellPrice = 0L
                            }
                        }
                        var nextBuyDiscountPct = matchedMed.buyDiscountPercent
                        var nextPbfStatus = matchedMed.pbfDiscountStatus
                        var nextPbfDiscPct = matchedMed.pbfDiscountPercent
                        var nextPbfHna = matchedMed.pbfHnaPerUnit
                        var nextPbfSupplier = matchedMed.pbfDiscountSupplier
                        var nextPbfUpdatedAt = matchedMed.pbfDiscountUpdatedAtMillis
                        if (item.updatePbfDiscountMeta) {
                            val safeDisc = item.pbfDiscountPercent.coerceIn(0.0, 95.0)
                            val safeStatus = if (safeDisc > 0.0) "DISCOUNTED" else "NO_DISCOUNT"
                            val safeHna = item.pbfHnaPerUnit.coerceIn(0L, 1_000_000_000L)
                            updateFields["buyDiscountPercent"] = 0.0
                            updateFields["pbfDiscountStatus"] = safeStatus
                            updateFields["pbfDiscountPercent"] = safeDisc
                            updateFields["pbfHnaPerUnit"] = safeHna
                            updateFields["pbfDiscountSupplier"] = newSupplier
                            updateFields["pbfDiscountUpdatedAtMillis"] = syncNow
                            nextBuyDiscountPct = 0.0
                            nextPbfStatus = safeStatus
                            nextPbfDiscPct = safeDisc
                            nextPbfHna = safeHna
                            nextPbfSupplier = newSupplier
                            nextPbfUpdatedAt = syncNow
                        }
                        var nextSellPrice = matchedMed.sellPrice
                        var nextHasCustomSell = matchedMed.hasCustomSellPrice
                        var nextIncludeTax11 = matchedMed.includeTax11
                        var nextMarginPercent = matchedMed.marginPercent
                        var nextPricingUpdatedAt = matchedMed.pricingUpdatedAtMillis
                        val shouldSyncCashierTaxMode = item.updateCashierTaxMode ||
                            (matchedMed.pricingUpdatedAtMillis > 0L && matchedMed.includeTax11 != item.cashierIncludeTax11)
                        if (shouldSyncCashierTaxMode) {
                            nextIncludeTax11 = item.cashierIncludeTax11
                            nextMarginPercent = 10.0
                            nextHasCustomSell = false
                            nextSellPrice = 0L
                            nextBuyDiscountPct = 0.0
                            nextPricingUpdatedAt = syncNow
                            updateFields["includeTax11"] = nextIncludeTax11
                            updateFields["marginPercent"] = nextMarginPercent
                            updateFields["hasCustomSellPrice"] = false
                            updateFields["sellPrice"] = 0L
                            updateFields["buyDiscountPercent"] = 0.0
                            updateFields["unitsPerPack"] = nextUnitsPerPack.coerceIn(1, 5000)
                            updateFields["retailUnitName"] = nextRetailUnitName.trim().ifBlank { "Strip" }.take(24)
                            updateFields["hasCustomRetailPrice"] = nextHasCustomRetail
                            updateFields["retailSellPrice"] = nextRetailSellPrice.coerceIn(0L, 1_000_000_000L)
                            updateFields["pricingUpdatedAtMillis"] = syncNow
                        }
                        tx.update(medCol.document(matchedMed.id), updateFields)
                        // Keep running state in case the same invoice has multiple lines for this SKU
                        liveMatchedMap[matchedMed.id] = matchedMed.copy(
                            stock = batchAdded.totalStock,
                            batchNumber = batchAdded.primaryBatchNumber,
                            expiryDateMillis = batchAdded.primaryExpiryMillis,
                            batches = batchAdded.batches,
                            buyPrice = newBuyPrice,
                            supplierName = newSupplier,
                            manufacturer = newManufacturer,
                            sellPrice = nextSellPrice,
                            hasCustomSellPrice = nextHasCustomSell,
                            buyDiscountPercent = nextBuyDiscountPct,
                            includeTax11 = nextIncludeTax11,
                            marginPercent = nextMarginPercent,
                            unitsPerPack = nextUnitsPerPack,
                            retailUnitName = nextRetailUnitName,
                            hasCustomRetailPrice = nextHasCustomRetail,
                            retailSellPrice = nextRetailSellPrice,
                            pbfDiscountStatus = nextPbfStatus,
                            pbfDiscountPercent = nextPbfDiscPct,
                            pbfHnaPerUnit = nextPbfHna,
                            pbfDiscountSupplier = nextPbfSupplier,
                            pbfDiscountUpdatedAtMillis = nextPbfUpdatedAt,
                            pricingUpdatedAtMillis = nextPricingUpdatedAt
                        )

                        val movRef = movCol.document(generateOrderedMovementId(System.currentTimeMillis() + idx))
                        tx.set(
                            movRef,
                            buildMovementCreateMap(
                                warehouseId = warehouseId,
                                memberUids = safeMembers,
                                medicineId = matchedMed.id,
                                medicineName = matchedMed.name,
                                delta = item.quantity,
                                reason = movementReason,
                                batchNumber = batchAdded.affectedBatchNumber,
                                actorUid = activeUid,
                                actorName = actorName
                            )
                        )
                        archivedLines.add(
                            buildInvoiceLineMap(
                                medicineId = matchedMed.id,
                                medicineName = matchedMed.name,
                                quantity = item.quantity,
                                unit = item.unit.ifBlank { matchedMed.unit },
                                buyPrice = newBuyPrice,
                                batchNumber = batchAdded.affectedBatchNumber,
                                manufacturer = newManufacturer,
                                expiryDateMillis = item.expiryDateMillis ?: batchAdded.primaryExpiryMillis,
                                hnaPerUnit = item.pbfHnaPerUnit,
                                discountPercent = item.pbfDiscountPercent,
                                bonusQuantity = item.bonusQuantity,
                                lineTotalPrinted = item.lineTotalPrinted,
                                priceIncludesPpn = item.priceIncludesPpn
                            )
                        )
                        totalArchiveUnits += item.quantity
                        totalArchiveAmount += newBuyPrice * item.quantity.toLong()
                        count++
                    } else {
                        // Also deduplicate identical brand-new items appearing twice in the same invoice
                        val existingInBatch = MedicineMatcher.findBestMatch(
                            item.name,
                            item.manufacturer,
                            newlyCreatedMap.values.map { it.second }
                        )
                        if (existingInBatch != null) {
                            val (existingRef, prevNewMed) = newlyCreatedMap.getValue(existingInBatch.id)
                            val incomingBatch = item.batchNumber.trim().ifBlank { "FAK-$cleanInv" }.take(60)
                            val newBuyPrice = if (item.buyPrice > 0L) item.buyPrice.coerceAtMost(1_000_000_000L) else prevNewMed.buyPrice
                            val batchAdded = BatchFefoHelper.addStockToBatches(
                                medicine = prevNewMed,
                                addQty = item.quantity,
                                incomingBatchNumber = incomingBatch,
                                incomingExpiryMillis = item.expiryDateMillis,
                                incomingSupplierName = cleanSupplier,
                                incomingBuyPrice = newBuyPrice,
                                incomingInvoiceNumber = cleanInv,
                                incomingInvoiceDateIso = cleanInvoiceDateIso,
                                incomingDueDateIso = cleanDueDateIso
                            )
                            val updatedNewMed = prevNewMed.copy(
                                stock = batchAdded.totalStock,
                                batchNumber = batchAdded.primaryBatchNumber,
                                expiryDateMillis = batchAdded.primaryExpiryMillis,
                                batches = batchAdded.batches,
                                buyPrice = newBuyPrice
                            )
                            tx.set(existingRef, buildMedicineCreateMap(warehouseId, safeMembers, updatedNewMed, activeUid))
                            newlyCreatedMap[existingInBatch.id] = existingRef to updatedNewMed

                            val movRef = movCol.document(generateOrderedMovementId(System.currentTimeMillis() + idx))
                            tx.set(
                                movRef,
                                buildMovementCreateMap(
                                    warehouseId = warehouseId,
                                    memberUids = safeMembers,
                                    medicineId = existingInBatch.id,
                                    medicineName = updatedNewMed.name,
                                    delta = item.quantity,
                                    reason = movementReason,
                                    batchNumber = batchAdded.affectedBatchNumber,
                                    actorUid = activeUid,
                                    actorName = actorName
                                )
                            )
                            archivedLines.add(
                                buildInvoiceLineMap(
                                    medicineId = existingInBatch.id,
                                    medicineName = updatedNewMed.name,
                                    quantity = item.quantity,
                                    unit = item.unit.ifBlank { updatedNewMed.unit },
                                    buyPrice = newBuyPrice,
                                    batchNumber = batchAdded.affectedBatchNumber,
                                    manufacturer = updatedNewMed.manufacturer,
                                    expiryDateMillis = item.expiryDateMillis ?: batchAdded.primaryExpiryMillis,
                                    hnaPerUnit = item.pbfHnaPerUnit,
                                    discountPercent = item.pbfDiscountPercent,
                                    bonusQuantity = item.bonusQuantity,
                                    lineTotalPrinted = item.lineTotalPrinted,
                                    priceIncludesPpn = item.priceIncludesPpn
                                )
                            )
                            totalArchiveUnits += item.quantity
                            totalArchiveAmount += newBuyPrice * item.quantity.toLong()
                            count++
                        } else {
                            val fallbackExpiry = item.expiryDateMillis?.takeIf { it > 0L }
                                ?: (System.currentTimeMillis() + TimeUnit.DAYS.toMillis(365))
                            val newBatch = item.batchNumber.trim().ifBlank { "FAK-$cleanInv" }.take(60)
                            val genBarcode = "899${(System.currentTimeMillis() % 1_000_000_000L).toString().padStart(9, '0')}$idx".take(64)
                            val cleanItemName = MedicineMatcher.formatCleanDisplayName(item.name).take(120)
                            val cleanManufacturer = item.manufacturer.trim().take(100)
                            val resolvedCategory = BatchFefoHelper.inferCategory(cleanItemName, item.category)
                            val initialQty = item.quantity.coerceIn(0, 10_000_000)
                            val newBuyPrice = item.buyPrice.coerceIn(0L, 1_000_000_000L)
                            val newMedRef = medCol.document()
                            val newSyncNow = System.currentTimeMillis()
                            val newSafeDisc = item.pbfDiscountPercent.coerceIn(0.0, 95.0)
                            val newSafeRetailCount = item.retailUnitsPerPack.coerceIn(1, 5000)
                            val newSafeRetailUnit = item.retailUnitName.trim().ifBlank { "Strip" }.take(24)
                            val newMed = Medicine(
                                id = newMedRef.id,
                                warehouseId = warehouseId,
                                memberUids = safeMembers,
                                barcode = genBarcode,
                                name = cleanItemName,
                                genericName = cleanItemName,
                                category = resolvedCategory,
                                unit = item.unit.trim().ifBlank { "Box" }.take(30),
                                rackLocation = "Rak Penerimaan",
                                buyPrice = newBuyPrice,
                                stock = initialQty,
                                minStock = 0,
                                batchNumber = newBatch,
                                supplierName = cleanSupplier,
                                manufacturer = cleanManufacturer,
                                expiryDateMillis = fallbackExpiry,
                                batches = listOf(
                                    MedicineBatch(
                                        batchNumber = newBatch,
                                        expiryDateMillis = fallbackExpiry,
                                        stock = initialQty,
                                        supplierName = cleanSupplier,
                                        buyPrice = newBuyPrice,
                                        invoiceNumber = cleanInv,
                                        invoiceDateIso = cleanInvoiceDateIso,
                                        dueDateIso = cleanDueDateIso
                                    )
                                ),
                                sellPrice = 0L,
                                hasCustomSellPrice = false,
                                buyDiscountPercent = 0.0,
                                includeTax11 = if (item.updateCashierTaxMode) item.cashierIncludeTax11 else true,
                                marginPercent = 10.0,
                                unitsPerPack = if (newSafeRetailCount > 1) newSafeRetailCount else 1,
                                retailUnitName = newSafeRetailUnit,
                                pbfDiscountStatus = if (item.updatePbfDiscountMeta) {
                                    if (newSafeDisc > 0.0) "DISCOUNTED" else "NO_DISCOUNT"
                                } else {
                                    "UNRECORDED"
                                },
                                pbfDiscountPercent = if (item.updatePbfDiscountMeta) newSafeDisc else 0.0,
                                pbfHnaPerUnit = if (item.updatePbfDiscountMeta) item.pbfHnaPerUnit.coerceIn(0L, 1_000_000_000L) else 0L,
                                pbfDiscountSupplier = if (item.updatePbfDiscountMeta) cleanSupplier else "",
                                pbfDiscountUpdatedAtMillis = if (item.updatePbfDiscountMeta) newSyncNow else 0L,
                                pricingUpdatedAtMillis = if (item.updateCashierTaxMode) newSyncNow else 0L,
                                updatedByUid = activeUid
                            )
                            tx.set(newMedRef, buildMedicineCreateMap(warehouseId, safeMembers, newMed, activeUid))
                            newlyCreatedMap[newMedRef.id] = newMedRef to newMed
                            val movRef = movCol.document(generateOrderedMovementId(System.currentTimeMillis() + idx))
                            tx.set(
                                movRef,
                                buildMovementCreateMap(
                                    warehouseId = warehouseId,
                                    memberUids = safeMembers,
                                    medicineId = newMedRef.id,
                                    medicineName = newMed.name,
                                    delta = item.quantity,
                                    reason = movementReason,
                                    batchNumber = newBatch,
                                    actorUid = activeUid,
                                    actorName = actorName
                                )
                            )
                            archivedLines.add(
                                buildInvoiceLineMap(
                                    medicineId = newMedRef.id,
                                    medicineName = newMed.name,
                                    quantity = item.quantity,
                                    unit = newMed.unit,
                                    buyPrice = newBuyPrice,
                                    batchNumber = newBatch,
                                    manufacturer = cleanManufacturer,
                                    expiryDateMillis = fallbackExpiry,
                                    hnaPerUnit = item.pbfHnaPerUnit,
                                    discountPercent = item.pbfDiscountPercent,
                                    bonusQuantity = item.bonusQuantity,
                                    lineTotalPrinted = item.lineTotalPrinted,
                                    priceIncludesPpn = item.priceIncludesPpn
                                )
                            )
                            totalArchiveUnits += item.quantity
                            totalArchiveAmount += newBuyPrice * item.quantity.toLong()
                            count++
                        }
                    }
                }

                if (archivedLines.isNotEmpty()) {
                    val invRef = invCol.document(generateOrderedMovementId())
                    tx.set(
                        invRef,
                        FirestoreWarehouseMappers.buildInvoiceArchiveMap(
                            warehouseId = warehouseId,
                            memberUids = safeMembers,
                            invoiceNumber = cleanInv,
                            supplierName = cleanSupplier,
                            archivedLines = archivedLines,
                            totalArchiveUnits = totalArchiveUnits,
                            totalArchiveAmount = totalArchiveAmount,
                            actorUid = activeUid,
                            actorName = actorName,
                            invoiceDateIso = cleanInvoiceDateIso,
                            dueDateIso = cleanDueDateIso,
                            statedTaxAmount = cleanStatedTax,
                            statedGrandTotal = cleanStatedGrandTotal,
                            ppnIncludedInLinePrices = ppnIncludedInLinePrices,
                            pageCount = cleanPageCount
                        )
                    )
                }
                count
            }.await()

            Result.success(processedCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, colPath)
            Result.failure(e)
        }
    }

    suspend fun applyStockOpname(
        warehouseId: String,
        memberUids: List<String>,
        entries: List<StockOpnameEntry>,
        note: String,
        actorUid: String,
        actorName: String
    ): Result<Int> = FirestoreWarehouseMaintenanceOps.applyStockOpname(
        db = db,
        requireUserId = ::requireUserId,
        warehouseId = warehouseId,
        memberUids = memberUids,
        entries = entries,
        note = note,
        actorUid = actorUid,
        actorName = actorName
    )

    suspend fun applyMultiItemDeduction(
        warehouseId: String,
        memberUids: List<String>,
        items: List<MultiScanOutItem>,
        reason: String,
        actorUid: String,
        actorName: String
    ): Result<List<Medicine>> = FirestoreWarehouseMaintenanceOps.applyMultiItemDeduction(
        db = db,
        requireUserId = ::requireUserId,
        warehouseId = warehouseId,
        memberUids = memberUids,
        items = items,
        reason = reason,
        actorUid = actorUid,
        actorName = actorName
    )

    suspend fun updateMedicinePricingAndRetail(
        warehouseId: String,
        medicineId: String,
        buyDiscountPercent: Double,
        includeTax11: Boolean,
        marginPercent: Double,
        sellPrice: Long,
        hasCustomSellPrice: Boolean,
        unitsPerPack: Int,
        retailUnitName: String,
        retailSellPrice: Long,
        hasCustomRetailPrice: Boolean
    ): Result<Unit> = FirestoreWarehouseMaintenanceOps.updateMedicinePricingAndRetail(
        db = db,
        requireUserId = ::requireUserId,
        warehouseId = warehouseId,
        medicineId = medicineId,
        buyDiscountPercent = buyDiscountPercent,
        includeTax11 = includeTax11,
        marginPercent = marginPercent,
        sellPrice = sellPrice,
        hasCustomSellPrice = hasCustomSellPrice,
        unitsPerPack = unitsPerPack,
        retailUnitName = retailUnitName,
        retailSellPrice = retailSellPrice,
        hasCustomRetailPrice = hasCustomRetailPrice
    )

    suspend fun updateMedicinePbfDiscountStatus(
        warehouseId: String,
        medicineId: String,
        status: String,
        discountPercent: Double,
        hnaPerUnit: Long? = null,
        supplierName: String? = null,
        resetManualBuyDiscount: Boolean = false
    ): Result<Unit> = FirestoreWarehouseMaintenanceOps.updateMedicinePbfDiscountStatus(
        db = db,
        requireUserId = ::requireUserId,
        warehouseId = warehouseId,
        medicineId = medicineId,
        status = status,
        discountPercent = discountPercent,
        hnaPerUnit = hnaPerUnit,
        supplierName = supplierName,
        resetManualBuyDiscount = resetManualBuyDiscount
    )

    suspend fun setInvoicePaidStatus(
        warehouseId: String,
        invoiceId: String,
        isPaid: Boolean
    ): Result<Unit> {
        val docPath = "warehouses/$warehouseId/invoices/$invoiceId"
        return try {
            requireUserId()
            require(invoiceId.isNotBlank()) { "ID faktur tidak valid." }
            val paidAt = if (isPaid) System.currentTimeMillis() else 0L
            db.collection("warehouses")
                .document(warehouseId)
                .collection("invoices")
                .document(invoiceId)
                .update(
                    mapOf(
                        "isPaid" to isPaid,
                        "paidAtMillis" to paidAt,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteMedicine(warehouseId: String, medicineId: String): Result<Unit> {
        val docPath = "warehouses/$warehouseId/medicines/$medicineId"
        return try {
            requireUserId()
            require(medicineId.isNotBlank()) { "ID obat tidak valid." }
            db.collection("warehouses").document(warehouseId)
                .collection("medicines").document(medicineId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun cleanupOldStockMovements(
        warehouseId: String,
        uid: String,
        mode: MovementCleanupMode
    ): Result<Int> = FirestoreWarehouseMaintenanceOps.cleanupOldStockMovements(
        db = db,
        requireUserId = ::requireUserId,
        warehouseId = warehouseId,
        uid = uid,
        mode = mode
    )

    private fun generateOrderedMovementId(timestampMs: Long = System.currentTimeMillis()): String =
        FirestoreWarehouseMappers.generateOrderedMovementId(timestampMs)

    private fun buildMedicineCreateMap(
        warehouseId: String,
        memberUids: List<String>,
        med: Medicine,
        actorUid: String
    ): Map<String, Any> = FirestoreWarehouseMappers.buildMedicineCreateMap(warehouseId, memberUids, med, actorUid)

    private fun buildMovementCreateMap(
        warehouseId: String,
        memberUids: List<String>,
        medicineId: String,
        medicineName: String,
        delta: Int,
        reason: String,
        batchNumber: String,
        actorUid: String,
        actorName: String
    ): Map<String, Any> = FirestoreWarehouseMappers.buildMovementCreateMap(
        warehouseId = warehouseId,
        memberUids = memberUids,
        medicineId = medicineId,
        medicineName = medicineName,
        delta = delta,
        reason = reason,
        batchNumber = batchNumber,
        actorUid = actorUid,
        actorName = actorName
    )

    private fun buildInvoiceLineMap(
        medicineId: String,
        medicineName: String,
        quantity: Int,
        unit: String,
        buyPrice: Long,
        batchNumber: String,
        manufacturer: String,
        expiryDateMillis: Long,
        hnaPerUnit: Long = 0L,
        discountPercent: Double = 0.0,
        bonusQuantity: Int = 0,
        lineTotalPrinted: Long = 0L,
        priceIncludesPpn: Boolean = false
    ): Map<String, Any> = FirestoreWarehouseMappers.buildInvoiceLineMap(
        medicineId = medicineId,
        medicineName = medicineName,
        quantity = quantity,
        unit = unit,
        buyPrice = buyPrice,
        batchNumber = batchNumber,
        manufacturer = manufacturer,
        expiryDateMillis = expiryDateMillis,
        hnaPerUnit = hnaPerUnit,
        discountPercent = discountPercent,
        bonusQuantity = bonusQuantity,
        lineTotalPrinted = lineTotalPrinted,
        priceIncludesPpn = priceIncludesPpn
    )

    private fun generateInviteCode(uid: String): String =
        FirestoreWarehouseMappers.generateInviteCode(uid)

    companion object {
        @Volatile
        private var cacheConfigured = false

        fun createConfiguredFirestore(context: Context): FirebaseFirestore {
            val dbId = context.applicationContext.getString(R.string.firestore_database_id)
            val instance = FirebaseFirestore.getInstance(dbId)
            if (!cacheConfigured) {
                synchronized(this) {
                    if (!cacheConfigured) {
                        try {
                            instance.firestoreSettings = firestoreSettings {
                                setLocalCacheSettings(
                                    persistentCacheSettings {
                                        setSizeBytes(CACHE_SIZE_20MB)
                                    }
                                )
                            }
                        } catch (_: Exception) {
                            // Already initialized on hot restart
                        }
                        cacheConfigured = true
                    }
                }
            }
            return instance
        }
    }
}
