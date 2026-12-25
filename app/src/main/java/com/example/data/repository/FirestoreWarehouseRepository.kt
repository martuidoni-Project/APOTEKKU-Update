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
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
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
import kotlin.math.abs

private const val TAG = "WarehouseRepo"
private const val CACHE_SIZE_20MB = 20L * 1024L * 1024L
private const val MOVEMENT_QUERY_LIMIT = 150L
private const val INVOICE_QUERY_LIMIT = 100L
private const val REVERSE_TS_ANCHOR = 9_999_999_999_999L
private val SAFE_ID_REGEX = Regex("[^a-zA-Z0-9_\\-]")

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

    private fun sanitizeMemberUids(memberUids: List<String>, uid: String): List<String> {
        return (memberUids + uid)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(20)
    }

    private fun sanitizeId(raw: String, maxLen: Int = 64): String {
        val cleaned = raw.trim().replace(SAFE_ID_REGEX, "")
        return cleaned.take(maxLen).ifBlank { "id_${System.currentTimeMillis()}" }
    }

    private fun safeName(raw: String?, fallback: String = "Petugas Gudang"): String {
        return raw?.trim().orEmpty().ifBlank { fallback }.take(80)
    }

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

    fun observeStockMovements(warehouseId: String, uid: String): Flow<List<StockMovement>> = flow {
        val activeUid = requireUserId()
        check(activeUid == uid) { "Sesi akun berubah." }
        val colRef = db.collection("warehouses").document(warehouseId).collection("stock_movements")
        emitAll(
            colRef.whereArrayContains("memberUids", uid)
                .limit(MOVEMENT_QUERY_LIMIT)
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

    fun observeInvoices(warehouseId: String, uid: String): Flow<List<InvoiceArchiveRecord>> = flow {
        val activeUid = requireUserId()
        check(activeUid == uid) { "Sesi akun berubah." }
        val colRef = db.collection("warehouses").document(warehouseId).collection("invoices")
        emitAll(
            colRef.whereArrayContains("memberUids", uid)
                .limit(INVOICE_QUERY_LIMIT)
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
        val now = System.currentTimeMillis()
        fun daysFromNow(days: Long): Long = now + TimeUnit.DAYS.toMillis(days)
        val safeMembers = sanitizeMemberUids(memberUids, uid)

        val starterMedicines = listOf(
            Medicine(
                barcode = "8992761001011",
                name = "Paracetamol 500mg",
                genericName = "Acetaminophen",
                category = "Tablet/Kapsul",
                unit = "Box",
                rackLocation = "Rak A-01",
                buyPrice = 28_000L,
                stock = 48,
                minStock = 15,
                batchNumber = "PCM-2604A",
                supplierName = "PT Kimia Farma Trading",
                manufacturer = "PT Kimia Farma",
                expiryDateMillis = daysFromNow(140),
                batches = listOf(
                    MedicineBatch("PCM-2604A", daysFromNow(140), 18),
                    MedicineBatch("PCM-2610B", daysFromNow(420), 30)
                )
            ),
            Medicine(
                barcode = "8993053002028",
                name = "Amoxicillin 500mg",
                genericName = "Amoxicillin Trihydrate",
                category = "Tablet/Kapsul",
                unit = "Box",
                rackLocation = "Rak B-03",
                buyPrice = 52_000L,
                stock = 6,
                minStock = 15,
                batchNumber = "AMX-2601B",
                supplierName = "PT Enseval Putera",
                manufacturer = "PT Hexpharm Jaya",
                expiryDateMillis = daysFromNow(240)
            ),
            Medicine(
                barcode = "8991102003035",
                name = "Enervon-C Tablet",
                genericName = "Vitamin C + B Complex",
                category = "Tablet/Kapsul",
                unit = "Box",
                rackLocation = "Rak C-02",
                buyPrice = 42_000L,
                stock = 35,
                minStock = 10,
                batchNumber = "EVC-2608C",
                supplierName = "PT Anugerah Argon",
                manufacturer = "PT Darya-Varia",
                expiryDateMillis = daysFromNow(410)
            ),
            Medicine(
                barcode = "8994096004042",
                name = "OBH Combi Batuk 100ml",
                genericName = "Succus Liquiritiae",
                category = "Sirup",
                unit = "Botol",
                rackLocation = "Rak D-04",
                buyPrice = 14_000L,
                stock = 14,
                minStock = 8,
                batchNumber = "OBH-2511D",
                supplierName = "PT Combiphar Dist",
                manufacturer = "PT Combiphar",
                expiryDateMillis = daysFromNow(18)
            ),
            Medicine(
                barcode = "8992858005059",
                name = "Promag Tablet",
                genericName = "Hydrotalcite + Mg(OH)2",
                category = "Tablet/Kapsul",
                unit = "Box",
                rackLocation = "Rak C-01",
                buyPrice = 24_000L,
                stock = 40,
                minStock = 12,
                batchNumber = "PMG-2607A",
                supplierName = "PT Enseval Putera",
                manufacturer = "PT Kalbe Farma",
                expiryDateMillis = daysFromNow(320)
            ),
            Medicine(
                barcode = "8999999006066",
                name = "Amoxicillin Dry Syrup 60ml",
                genericName = "Amoxicillin 125mg/5ml",
                category = "Sirup",
                unit = "Botol",
                rackLocation = "Rak E-02",
                buyPrice = 12_500L,
                stock = 19,
                minStock = 8,
                batchNumber = "AMS-2602F",
                supplierName = "PT Anugerah Argon",
                manufacturer = "PT Kimia Farma",
                expiryDateMillis = daysFromNow(62)
            ),
            Medicine(
                barcode = "8993176007073",
                name = "Omeprazole 20mg",
                genericName = "Omeprazole",
                category = "Tablet/Kapsul",
                unit = "Box",
                rackLocation = "Rak A-05",
                buyPrice = 34_000L,
                stock = 4,
                minStock = 10,
                batchNumber = "OMP-2603K",
                supplierName = "PT Anugerah Argon",
                manufacturer = "PT Dexa Medica",
                expiryDateMillis = daysFromNow(280)
            ),
            Medicine(
                barcode = "8995022008080",
                name = "Cetirizine 10mg",
                genericName = "Cetirizine HCl",
                category = "Tablet/Kapsul",
                unit = "Box",
                rackLocation = "Rak A-06",
                buyPrice = 19_000L,
                stock = 28,
                minStock = 10,
                batchNumber = "CTZ-2605H",
                supplierName = "PT Kimia Farma Trading",
                manufacturer = "PT Phapros Tbk",
                expiryDateMillis = daysFromNow(390)
            ),
            Medicine(
                barcode = "8992745009097",
                name = "Sangobion Kapsul",
                genericName = "Ferrous Gluconate + Vit",
                category = "Tablet/Kapsul",
                unit = "Box",
                rackLocation = "Rak C-04",
                buyPrice = 45_000L,
                stock = 22,
                minStock = 8,
                batchNumber = "SGB-2606M",
                supplierName = "PT Enseval Putera",
                manufacturer = "PT Merck Tbk",
                expiryDateMillis = daysFromNow(450)
            ),
            Medicine(
                barcode = "8991906010109",
                name = "Antasida Doen Syrup 60ml",
                genericName = "Al(OH)3 + Mg(OH)2",
                category = "Sirup",
                unit = "Botol",
                rackLocation = "Rak F-01",
                buyPrice = 5_500L,
                stock = 8,
                minStock = 5,
                batchNumber = "ANT-2412Z",
                supplierName = "PT Kimia Farma Trading",
                manufacturer = "PT Indofarma",
                expiryDateMillis = daysFromNow(-10)
            ),
            Medicine(
                barcode = "8998866011111",
                name = "Sanmol Forte 650mg",
                genericName = "Paracetamol 650mg",
                category = "Tablet/Kapsul",
                unit = "Box",
                rackLocation = "Rak C-03",
                buyPrice = 31_000L,
                stock = 32,
                minStock = 10,
                batchNumber = "SNM-2609P",
                supplierName = "PT Bina San Prima",
                manufacturer = "PT Sanbe Farma",
                expiryDateMillis = daysFromNow(310)
            ),
            Medicine(
                barcode = "8997014012123",
                name = "Cefadroxil 500mg",
                genericName = "Cefadroxil Monohydrate",
                category = "Tablet/Kapsul",
                unit = "Box",
                rackLocation = "Rak B-07",
                buyPrice = 64_000L,
                stock = 9,
                minStock = 10,
                batchNumber = "CFD-2604W",
                supplierName = "PT Anugerah Argon",
                manufacturer = "PT Hexpharm Jaya",
                expiryDateMillis = daysFromNow(270)
            )
        )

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
        actorName: String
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

            val currentCatalog = fetchCatalogMedicines(warehouseId, activeUid)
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
                } ?: findMedicineByBarcode(warehouseId, activeUid, cleanBarcode)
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
        newSupplierName: String? = null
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
                fetchCatalogMedicines(warehouseId, activeUid)
                    .flatMap { listOf(it.supplierName) + it.batches.map { b -> b.supplierName } }
                    .filter { it.isNotBlank() }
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
        actorName: String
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

            val resolvedItems = validItems.map { item ->
                val resolvedId = when {
                    item.forceCreateNew -> null
                    item.matchedMedicineId != null -> item.matchedMedicineId.takeIf { id ->
                        currentCatalog.any { it.id == id }
                    }
                    else -> MedicineMatcher.findBestMatch(item.name, item.manufacturer, currentCatalog)?.id
                }
                item.copy(matchedMedicineId = resolvedId)
            }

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
                            incomingBuyPrice = newBuyPrice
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
                                expiryDateMillis = item.expiryDateMillis ?: batchAdded.primaryExpiryMillis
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
                                incomingBuyPrice = newBuyPrice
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
                                    expiryDateMillis = item.expiryDateMillis ?: batchAdded.primaryExpiryMillis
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
                                        buyPrice = newBuyPrice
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
                                    expiryDateMillis = fallbackExpiry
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
                        mapOf(
                            "warehouseId" to warehouseId,
                            "memberUids" to safeMembers,
                            "invoiceNumber" to cleanInv,
                            "supplierName" to cleanSupplier,
                            "totalItems" to archivedLines.size,
                            "totalUnits" to totalArchiveUnits.coerceIn(1, 10_000_000),
                            "totalAmount" to totalArchiveAmount.coerceIn(0L, 1_000_000_000_000L),
                            "items" to archivedLines,
                            "actorUid" to activeUid,
                            "actorName" to safeName(actorName),
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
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
    ): Result<Int> {
        val colPath = "warehouses/$warehouseId/medicines"
        return try {
            val activeUid = requireUserId()
            check(activeUid == actorUid) { "Sesi akun berubah." }
            val safeMembers = sanitizeMemberUids(memberUids, activeUid)
            val distinctEntries = entries.associateBy { it.medicineId }.values.toList().take(150)
            if (distinctEntries.isEmpty()) return Result.success(0)

            val medCol = db.collection("warehouses").document(warehouseId).collection("medicines")
            val movCol = db.collection("warehouses").document(warehouseId).collection("stock_movements")
            val cleanNote = note.trim().ifBlank { "Stock Opname Rak" }

            val adjustedCount = db.runTransaction { tx ->
                // Read ALL target medicines BEFORE any writes
                val liveMedicines = LinkedHashMap<String, Medicine>(distinctEntries.size)
                for (entry in distinctEntries) {
                    val snap = tx.get(medCol.document(entry.medicineId))
                    val med = snap.takeIf { it.exists() }
                        ?.toObject(Medicine::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    if (med != null) {
                        liveMedicines[entry.medicineId] = med
                    }
                }

                var updatedCount = 0
                val baseTs = System.currentTimeMillis()
                distinctEntries.forEachIndexed { idx, entry ->
                    val med = liveMedicines[entry.medicineId] ?: return@forEachIndexed
                    val normalizedBatches = BatchFefoHelper.normalizeBatches(med)
                    val currentStock = normalizedBatches.sumOf { it.stock }
                    val targetStock = entry.physicalStock.coerceIn(0, 10_000_000)
                    val diff = targetStock - currentStock
                    if (diff == 0) return@forEachIndexed

                    val medForOp = med.copy(batches = normalizedBatches, stock = currentStock)
                    val updatedBatches: List<MedicineBatch>
                    val finalStock: Int
                    val finalBatch: String
                    val finalExpiry: Long
                    val batchLabel: String

                    if (diff > 0) {
                        val added = BatchFefoHelper.addStockToBatches(
                            medicine = medForOp,
                            addQty = diff,
                            incomingBatchNumber = medForOp.batchNumber,
                            incomingExpiryMillis = medForOp.expiryDateMillis,
                            incomingSupplierName = medForOp.supplierName,
                            incomingBuyPrice = medForOp.buyPrice
                        )
                        updatedBatches = added.batches
                        finalStock = added.totalStock
                        finalBatch = added.primaryBatchNumber
                        finalExpiry = added.primaryExpiryMillis
                        batchLabel = added.affectedBatchNumber
                    } else {
                        val deducted = BatchFefoHelper.deductFefo(
                            medicine = medForOp,
                            deductQty = -diff
                        )
                        updatedBatches = deducted.batches
                        finalStock = deducted.totalStock
                        finalBatch = deducted.primaryBatchNumber
                        finalExpiry = deducted.primaryExpiryMillis
                        batchLabel = deducted.movementBatchLabel
                    }

                    val actualDelta = finalStock - currentStock
                    if (actualDelta != 0) {
                        tx.update(
                            medCol.document(med.id),
                            mapOf(
                                "stock" to finalStock,
                                "batchNumber" to finalBatch,
                                "expiryDateMillis" to finalExpiry,
                                "batches" to BatchFefoHelper.toFirestoreBatchList(updatedBatches),
                                "memberUids" to safeMembers,
                                "updatedByUid" to activeUid,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                        val movRef = movCol.document(generateOrderedMovementId(baseTs + idx))
                        tx.set(
                            movRef,
                            buildMovementCreateMap(
                                warehouseId = warehouseId,
                                memberUids = safeMembers,
                                medicineId = med.id,
                                medicineName = med.name,
                                delta = actualDelta,
                                reason = "Opname ${med.rackLocation}: $cleanNote".take(160),
                                batchNumber = batchLabel,
                                actorUid = activeUid,
                                actorName = actorName
                            )
                        )
                        updatedCount++
                    }
                }
                updatedCount
            }.await()

            Result.success(adjustedCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, colPath)
            Result.failure(e)
        }
    }

    suspend fun applyMultiItemDeduction(
        warehouseId: String,
        memberUids: List<String>,
        items: List<MultiScanOutItem>,
        reason: String,
        actorUid: String,
        actorName: String
    ): Result<List<Medicine>> {
        val colPath = "warehouses/$warehouseId/medicines"
        return try {
            val activeUid = requireUserId()
            check(activeUid == actorUid) { "Sesi akun berubah." }
            val safeMembers = sanitizeMemberUids(memberUids, activeUid)
            val groupedQty = LinkedHashMap<String, Int>()
            for (item in items) {
                if (item.medicineId.isNotBlank() && item.quantity > 0) {
                    groupedQty[item.medicineId] = (groupedQty[item.medicineId] ?: 0) + item.quantity
                }
            }
            val validEntries = groupedQty.entries.take(80)
            if (validEntries.isEmpty()) return Result.success(emptyList())

            val medCol = db.collection("warehouses").document(warehouseId).collection("medicines")
            val movCol = db.collection("warehouses").document(warehouseId).collection("stock_movements")
            val cleanReason = reason.trim().ifBlank { "Scan Keluar Multi-Item" }.take(160)

            val updatedMedicines = db.runTransaction { tx ->
                // Read ALL target medicines BEFORE any writes
                val liveMedicines = LinkedHashMap<String, Medicine>(validEntries.size)
                for (entry in validEntries) {
                    val snap = tx.get(medCol.document(entry.key))
                    val med = snap.takeIf { it.exists() }
                        ?.toObject(Medicine::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    if (med != null) {
                        liveMedicines[entry.key] = med
                    }
                }

                val resultList = ArrayList<Medicine>(validEntries.size)
                val baseTs = System.currentTimeMillis()
                validEntries.forEachIndexed { idx, entry ->
                    val med = liveMedicines[entry.key] ?: return@forEachIndexed
                    val normalized = BatchFefoHelper.normalizeBatches(med)
                    val medForOp = med.copy(batches = normalized, stock = normalized.sumOf { it.stock })
                    val deducted = BatchFefoHelper.deductFefo(
                        medicine = medForOp,
                        deductQty = entry.value
                    )
                    if (deducted.actualDelta != 0) {
                        tx.update(
                            medCol.document(med.id),
                            mapOf(
                                "stock" to deducted.totalStock,
                                "batchNumber" to deducted.primaryBatchNumber,
                                "expiryDateMillis" to deducted.primaryExpiryMillis,
                                "batches" to BatchFefoHelper.toFirestoreBatchList(deducted.batches),
                                "memberUids" to safeMembers,
                                "updatedByUid" to activeUid,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                        val movRef = movCol.document(generateOrderedMovementId(baseTs + idx))
                        tx.set(
                            movRef,
                            buildMovementCreateMap(
                                warehouseId = warehouseId,
                                memberUids = safeMembers,
                                medicineId = med.id,
                                medicineName = med.name,
                                delta = deducted.actualDelta,
                                reason = cleanReason,
                                batchNumber = deducted.movementBatchLabel,
                                actorUid = activeUid,
                                actorName = actorName
                            )
                        )
                        resultList.add(
                            med.copy(
                                stock = deducted.totalStock,
                                batchNumber = deducted.primaryBatchNumber,
                                expiryDateMillis = deducted.primaryExpiryMillis,
                                batches = deducted.batches,
                                memberUids = safeMembers,
                                updatedByUid = activeUid
                            )
                        )
                    }
                }
                resultList
            }.await()

            Result.success(updatedMedicines)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, colPath)
            Result.failure(e)
        }
    }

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
    ): Result<Unit> {
        val docPath = "warehouses/$warehouseId/medicines/$medicineId"
        return try {
            val activeUid = requireUserId()
            require(warehouseId.isNotBlank() && medicineId.isNotBlank()) { "Data obat tidak valid." }
            val now = System.currentTimeMillis()
            val payload = mapOf<String, Any>(
                "buyDiscountPercent" to buyDiscountPercent.coerceIn(0.0, 95.0),
                "includeTax11" to includeTax11,
                "marginPercent" to marginPercent.coerceIn(0.0, 500.0),
                "sellPrice" to sellPrice.coerceIn(0L, 1_000_000_000L),
                "hasCustomSellPrice" to hasCustomSellPrice,
                "unitsPerPack" to unitsPerPack.coerceIn(1, 5000),
                "retailUnitName" to retailUnitName.trim().ifBlank { "Strip" }.take(24),
                "retailSellPrice" to retailSellPrice.coerceIn(0L, 1_000_000_000L),
                "hasCustomRetailPrice" to hasCustomRetailPrice,
                "pricingUpdatedAtMillis" to now,
                "updatedByUid" to activeUid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("warehouses").document(warehouseId)
                .collection("medicines").document(medicineId)
                .update(payload)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateMedicinePbfDiscountStatus(
        warehouseId: String,
        medicineId: String,
        status: String,
        discountPercent: Double,
        hnaPerUnit: Long? = null,
        supplierName: String? = null,
        resetManualBuyDiscount: Boolean = false
    ): Result<Unit> {
        val docPath = "warehouses/$warehouseId/medicines/$medicineId"
        return try {
            val activeUid = requireUserId()
            require(warehouseId.isNotBlank() && medicineId.isNotBlank()) { "Data obat tidak valid." }
            val normalizedStatus = when (status.uppercase()) {
                "DISCOUNTED" -> "DISCOUNTED"
                "NO_DISCOUNT" -> "NO_DISCOUNT"
                else -> "UNRECORDED"
            }
            val safeDisc = if (normalizedStatus == "DISCOUNTED") discountPercent.coerceIn(0.0, 95.0) else 0.0
            val payload = mutableMapOf<String, Any>(
                "pbfDiscountStatus" to normalizedStatus,
                "pbfDiscountPercent" to safeDisc,
                "pbfDiscountUpdatedAtMillis" to System.currentTimeMillis(),
                "updatedByUid" to activeUid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (hnaPerUnit != null) {
                payload["pbfHnaPerUnit"] = hnaPerUnit.coerceIn(0L, 1_000_000_000L)
            }
            if (supplierName != null) {
                payload["pbfDiscountSupplier"] = supplierName.trim().take(100)
            }
            if (resetManualBuyDiscount) {
                payload["buyDiscountPercent"] = 0.0
            }
            db.collection("warehouses").document(warehouseId)
                .collection("medicines").document(medicineId)
                .update(payload)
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
    ): Result<Int> {
        val colPath = "warehouses/$warehouseId/stock_movements"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid) { "Sesi akun berubah." }
            val colRef = db.collection("warehouses").document(warehouseId).collection("stock_movements")
            val docs = colRef.whereArrayContains("memberUids", activeUid)
                .get()
                .await()
                .documents

            val refsToDelete = when (mode) {
                MovementCleanupMode.KEEP_LATEST_50 -> {
                    docs.sortedByDescending { doc ->
                        val created = doc.getTimestamp("createdAt")?.toDate()?.time
                        val updated = doc.getTimestamp("updatedAt")?.toDate()?.time
                        created ?: updated ?: 0L
                    }.drop(50).map { it.reference }
                }
                MovementCleanupMode.OLDER_THAN_30_DAYS -> {
                    val cutoffMs = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(30)
                    docs.filter { doc ->
                        val ts = doc.getTimestamp("createdAt")?.toDate()?.time
                            ?: doc.getTimestamp("updatedAt")?.toDate()?.time
                        ts != null && ts < cutoffMs
                    }.map { it.reference }
                }
            }

            if (refsToDelete.isEmpty()) {
                return Result.success(0)
            }

            refsToDelete.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { ref -> batch.delete(ref) }
                batch.commit().await()
            }
            Result.success(refsToDelete.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, colPath)
            Result.failure(e)
        }
    }

    private fun generateOrderedMovementId(timestampMs: Long = System.currentTimeMillis()): String {
        val reverseTs = (REVERSE_TS_ANCHOR - timestampMs).coerceAtLeast(0L)
        val suffix = java.util.UUID.randomUUID().toString().replace("-", "").take(6)
        return "0_${reverseTs.toString().padStart(13, '0')}_$suffix"
    }

    private fun buildMedicineCreateMap(
        warehouseId: String,
        memberUids: List<String>,
        med: Medicine,
        actorUid: String
    ): Map<String, Any> {
        val normalizedBatches = BatchFefoHelper.normalizeBatches(med)
        val primary = normalizedBatches.first()
        val totalStock = normalizedBatches.sumOf { it.stock }.coerceIn(0, 10_000_000)
        val map = mutableMapOf<String, Any>(
            "warehouseId" to warehouseId,
            "memberUids" to memberUids,
            "barcode" to med.barcode.trim().ifBlank { "000000" }.take(64),
            "name" to med.name.trim().ifBlank { "Obat Gudang" }.take(120),
            "genericName" to med.genericName.trim().take(120),
            "category" to med.category.trim().ifBlank { BatchFefoHelper.CATEGORY_TABLET_KAPSUL }.take(60),
            "unit" to med.unit.trim().ifBlank { "Box" }.take(30),
            "rackLocation" to med.rackLocation.trim().ifBlank { "Rak A-01" }.take(60),
            "buyPrice" to med.buyPrice.coerceIn(0L, 1_000_000_000L),
            "stock" to totalStock,
            "minStock" to med.minStock.coerceIn(0, 1_000_000),
            "batchNumber" to primary.batchNumber,
            "supplierName" to med.supplierName.trim().take(100),
            "manufacturer" to med.manufacturer.trim().take(100),
            "expiryDateMillis" to primary.expiryDateMillis,
            "batches" to BatchFefoHelper.toFirestoreBatchList(normalizedBatches),
            "updatedByUid" to actorUid,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (med.unitsPerPack > 1) {
            map["unitsPerPack"] = med.unitsPerPack.coerceIn(1, 5000)
            map["retailUnitName"] = med.retailUnitName.trim().ifBlank { "Strip" }.take(24)
        }
        if (med.pricingUpdatedAtMillis > 0L) {
            map["sellPrice"] = med.sellPrice.coerceIn(0L, 1_000_000_000L)
            map["hasCustomSellPrice"] = med.hasCustomSellPrice
            map["buyDiscountPercent"] = med.buyDiscountPercent.coerceIn(0.0, 95.0)
            map["includeTax11"] = med.includeTax11
            map["marginPercent"] = med.marginPercent.coerceIn(0.0, 500.0)
            map["unitsPerPack"] = med.unitsPerPack.coerceIn(1, 5000)
            map["retailUnitName"] = med.retailUnitName.trim().ifBlank { "Strip" }.take(24)
            map["retailSellPrice"] = med.retailSellPrice.coerceIn(0L, 1_000_000_000L)
            map["hasCustomRetailPrice"] = med.hasCustomRetailPrice
            map["pricingUpdatedAtMillis"] = med.pricingUpdatedAtMillis.coerceAtLeast(0L)
        }
        if (med.pbfDiscountUpdatedAtMillis > 0L) {
            val safeStatus = when (med.pbfDiscountStatus.uppercase()) {
                "DISCOUNTED" -> "DISCOUNTED"
                "NO_DISCOUNT" -> "NO_DISCOUNT"
                else -> "UNRECORDED"
            }
            map["pbfDiscountStatus"] = safeStatus
            map["pbfDiscountPercent"] = if (safeStatus == "DISCOUNTED") med.pbfDiscountPercent.coerceIn(0.0, 95.0) else 0.0
            map["pbfHnaPerUnit"] = med.pbfHnaPerUnit.coerceIn(0L, 1_000_000_000L)
            map["pbfDiscountSupplier"] = med.pbfDiscountSupplier.trim().take(100)
            map["pbfDiscountUpdatedAtMillis"] = med.pbfDiscountUpdatedAtMillis.coerceAtLeast(0L)
        }
        return map
    }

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
    ): Map<String, Any> {
        val nonZeroDelta = if (delta == 0) 1 else delta.coerceIn(-10_000_000, 10_000_000)
        return mapOf(
            "warehouseId" to warehouseId,
            "memberUids" to memberUids,
            "medicineId" to medicineId,
            "medicineName" to medicineName.trim().ifBlank { "Obat" }.take(120),
            "delta" to nonZeroDelta,
            "reason" to reason.trim().ifBlank { "Penyesuaian Stok" }.take(160),
            "batchNumber" to batchNumber.trim().take(60),
            "actorUid" to actorUid,
            "actorName" to safeName(actorName),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
    }

    private fun buildInvoiceLineMap(
        medicineId: String,
        medicineName: String,
        quantity: Int,
        unit: String,
        buyPrice: Long,
        batchNumber: String,
        manufacturer: String,
        expiryDateMillis: Long
    ): Map<String, Any> {
        return mapOf(
            "medicineId" to medicineId.take(128),
            "medicineName" to medicineName.trim().ifBlank { "Obat" }.take(120),
            "quantity" to quantity.coerceIn(1, 10_000_000),
            "unit" to unit.trim().ifBlank { "Box" }.take(30),
            "buyPrice" to buyPrice.coerceIn(0L, 1_000_000_000L),
            "batchNumber" to batchNumber.trim().take(60),
            "manufacturer" to manufacturer.trim().take(100),
            "expiryDateMillis" to expiryDateMillis.coerceAtLeast(0L)
        )
    }

    private fun generateInviteCode(uid: String): String {
        val hashPart = abs(uid.hashCode()).toString(36).uppercase().padStart(4, '0').take(4)
        val timePart = (System.currentTimeMillis() % 1679616L).toString(36).uppercase().padStart(4, '0').take(4)
        return "APT$hashPart$timePart"
    }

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
