const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const BOB_UID = "bob_uid_456";
const CHARLIE_UID = "charlie_uid_789";
const WAREHOUSE_ID = "wh_alice_001";
const INVITE_CODE = "APT4829K";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(msOffset = 5000) {
  return new Date(Date.now() - msOffset);
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user: denied all reads and writes", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("warehouses").get());
  await assertFails(unauth.collection("warehouse_invites").doc(INVITE_CODE).get());
  await assertFails(
    unauth.collection("warehouses").doc(WAREHOUSE_ID).collection("medicines").get()
  );
});

test("User config: owner can create/update; cross-user denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Apoteker Alice",
      activeWarehouseId: WAREHOUSE_ID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      activeWarehouseId: "wh_other_999",
      updatedAt: pastDate(1000),
    })
  );

  // Ghost field & immutable createdAt rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );

  // Cross-user read/write rejected
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hijacked",
      updatedAt: pastDate(500),
    })
  );
});

test("Warehouse & invite flow: member joins via invite code and receives realtime access", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const ts = pastDate(10000);

  // Alice creates warehouse + invite
  await assertSucceeds(
    aliceDb.collection("warehouses").doc(WAREHOUSE_ID).set({
      name: "Gudang ApotekKu",
      ownerId: ALICE_UID,
      inviteCode: INVITE_CODE,
      memberUids: [ALICE_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.collection("warehouse_invites").doc(INVITE_CODE).set({
      warehouseId: WAREHOUSE_ID,
      warehouseName: "Gudang ApotekKu",
      ownerId: ALICE_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Invite list query is always denied (prevent enumeration)
  await assertFails(bobDb.collection("warehouse_invites").get());

  // Bob looks up exact invite code
  await assertSucceeds(bobDb.collection("warehouse_invites").doc(INVITE_CODE).get());

  // Bob cannot list warehouses he isn't a member of (unfiltered fails)
  await assertFails(bobDb.collection("warehouses").get());

  // Bob joins warehouse by appending himself to memberUids
  await assertSucceeds(
    bobDb.collection("warehouses").doc(WAREHOUSE_ID).update({
      memberUids: [ALICE_UID, BOB_UID],
      updatedAt: pastDate(2000),
    })
  );

  // Bob cannot hijack ownerId or add someone else simultaneously
  await assertFails(
    charlieDb.collection("warehouses").doc(WAREHOUSE_ID).update({
      memberUids: [ALICE_UID, BOB_UID], // Charlie didn't add himself or tried tampering
      updatedAt: pastDate(1000),
    })
  );

  // Alice creates a medicine inside the warehouse
  const medRef = aliceDb
    .collection("warehouses")
    .doc(WAREHOUSE_ID)
    .collection("medicines")
    .doc("med_pcm_500");

  await assertSucceeds(
    medRef.set({
      warehouseId: WAREHOUSE_ID,
      memberUids: [ALICE_UID, BOB_UID],
      barcode: "8992761001011",
      name: "Paracetamol 500mg",
      genericName: "Acetaminophen",
      category: "Analgesik",
      unit: "Box",
      rackLocation: "Rak A-01",
      buyPrice: 28000,
      stock: 48,
      minStock: 15,
      batchNumber: "PCM-2604A",
      supplierName: "PT Kimia Farma Trading",
      manufacturer: "PT Kimia Farma",
      expiryDateMillis: Date.now() + 86400000 * 300,
      updatedByUid: ALICE_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Matching Kotlin query: where("memberUids", "array-contains", uid) succeeds for Bob
  await assertSucceeds(
    bobDb
      .collection("warehouses")
      .doc(WAREHOUSE_ID)
      .collection("medicines")
      .where("memberUids", "array-contains", BOB_UID)
      .get()
  );

  // Unfiltered medicine list & direct get for outsider Charlie must fail
  await assertFails(
    charlieDb.collection("warehouses").doc(WAREHOUSE_ID).collection("medicines").get()
  );
  await assertFails(
    charlieDb
      .collection("warehouses")
      .doc(WAREHOUSE_ID)
      .collection("medicines")
      .doc("med_pcm_500")
      .get()
  );
  const charlieSnap = await assertSucceeds(
    charlieDb
      .collection("warehouses")
      .doc(WAREHOUSE_ID)
      .collection("medicines")
      .where("memberUids", "array-contains", CHARLIE_UID)
      .get()
  );
  if (!charlieSnap.empty) {
    throw new Error("Expected empty snapshot for non-member Charlie");
  }

  // Bob updates stock in realtime (including multi-batch FEFO array up to 8 batches)
  const eightBatches = Array.from({ length: 8 }, (_, idx) => ({
    batchNumber: `PCM-26${String(idx + 1).padStart(2, "0")}`,
    expiryDateMillis: Date.now() + 86400000 * (300 + idx * 30),
    stock: 6,
  }));
  await assertSucceeds(
    bobDb
      .collection("warehouses")
      .doc(WAREHOUSE_ID)
      .collection("medicines")
      .doc("med_pcm_500")
      .update({
        stock: 48,
        batches: eightBatches,
        supplierName: "PT Enseval Putera",
        manufacturer: "PT Kimia Farma",
        updatedByUid: BOB_UID,
        updatedAt: pastDate(500),
      })
  );

  // Per-PBF 5-key batch entries succeed as well
  await assertSucceeds(
    bobDb
      .collection("warehouses")
      .doc(WAREHOUSE_ID)
      .collection("medicines")
      .doc("med_pcm_500")
      .update({
        stock: 30,
        batches: [
          {
            batchNumber: "PCM-KF-01",
            expiryDateMillis: Date.now() + 86400000 * 150,
            stock: 10,
            supplierName: "PT Kimia Farma Trading",
            buyPrice: 27000,
          },
          {
            batchNumber: "PCM-ENS-02",
            expiryDateMillis: Date.now() + 86400000 * 300,
            stock: 20,
            supplierName: "PT Enseval Putera",
            buyPrice: 28500,
          },
        ],
        supplierName: "PT Enseval Putera",
        manufacturer: "PT Kimia Farma",
        updatedByUid: BOB_UID,
        updatedAt: pastDate(450),
      })
  );

  // Negative buyPrice in 5-key batch entry must fail
  await assertFails(
    bobDb
      .collection("warehouses")
      .doc(WAREHOUSE_ID)
      .collection("medicines")
      .doc("med_pcm_500")
      .update({
        stock: 10,
        batches: [
          {
            batchNumber: "PCM-NEG-PRICE",
            expiryDateMillis: Date.now() + 86400000 * 150,
            stock: 10,
            supplierName: "PT Enseval Putera",
            buyPrice: -100,
          },
        ],
        updatedByUid: BOB_UID,
        updatedAt: pastDate(425),
      })
  );

  // Malformed batch entry (negative batch stock or ghost key) must fail
  await assertFails(
    bobDb
      .collection("warehouses")
      .doc(WAREHOUSE_ID)
      .collection("medicines")
      .doc("med_pcm_500")
      .update({
        stock: 10,
        batches: [
          {
            batchNumber: "PCM-BAD",
            expiryDateMillis: Date.now() + 86400000,
            stock: -5,
          },
        ],
        updatedByUid: BOB_UID,
        updatedAt: pastDate(400),
      })
  );
  await assertFails(
    bobDb
      .collection("warehouses")
      .doc(WAREHOUSE_ID)
      .collection("medicines")
      .doc("med_pcm_500")
      .update({
        stock: 10,
        batches: [
          {
            batchNumber: "PCM-GHOST",
            expiryDateMillis: Date.now() + 86400000,
            stock: 10,
            extraField: "nope",
          },
        ],
        updatedByUid: BOB_UID,
        updatedAt: pastDate(350),
      })
  );

  await assertSucceeds(
    bobDb
      .collection("warehouses")
      .doc(WAREHOUSE_ID)
      .collection("stock_movements")
      .doc("mv_001")
      .set({
        warehouseId: WAREHOUSE_ID,
        memberUids: [ALICE_UID, BOB_UID],
        medicineId: "med_pcm_500",
        medicineName: "Paracetamol 500mg",
        delta: 12,
        reason: "Stok Masuk Supplier",
        batchNumber: "PCM-2604A",
        actorUid: BOB_UID,
        actorName: "Staff Bob",
        createdAt: ts,
        updatedAt: ts,
      })
  );

  // Matching Kotlin limited query: where("memberUids", "array-contains", uid).limit(150)
  await assertSucceeds(
    bobDb
      .collection("warehouses")
      .doc(WAREHOUSE_ID)
      .collection("stock_movements")
      .where("memberUids", "array-contains", BOB_UID)
      .limit(150)
      .get()
  );

  // Unfiltered stock_movements query fails
  await assertFails(
    charlieDb
      .collection("warehouses")
      .doc(WAREHOUSE_ID)
      .collection("stock_movements")
      .limit(150)
      .get()
  );

  // Outsider & unauthenticated cannot delete audit logs, while warehouse member can prune old logs
  await assertFails(
    charlieDb
      .collection("warehouses")
      .doc(WAREHOUSE_ID)
      .collection("stock_movements")
      .doc("mv_001")
      .delete()
  );
  await assertSucceeds(
    aliceDb
      .collection("warehouses")
      .doc(WAREHOUSE_ID)
      .collection("stock_movements")
      .doc("mv_001")
      .delete()
  );
});

test("Reject invalid payloads, @DocumentId id injection, and future timestamps", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = pastDate(5000);

  await assertSucceeds(
    aliceDb.collection("warehouses").doc(WAREHOUSE_ID).set({
      name: "Gudang ApotekKu",
      ownerId: ALICE_UID,
      inviteCode: INVITE_CODE,
      memberUids: [ALICE_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Extra `id` field rejected
  await assertFails(
    aliceDb
      .collection("warehouses")
      .doc(WAREHOUSE_ID)
      .collection("medicines")
      .doc("med_bad_id")
      .set({
        id: "med_bad_id",
        warehouseId: WAREHOUSE_ID,
        memberUids: [ALICE_UID],
        barcode: "8990001",
        name: "Obat Uji",
        genericName: "Uji",
        category: "Umum",
        unit: "Box",
        rackLocation: "Rak A",
        buyPrice: 1000,
        stock: 5,
        minStock: 1,
        batchNumber: "B1",
        supplierName: "PBF",
        expiryDateMillis: Date.now() + 86400000,
        updatedByUid: ALICE_UID,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  // Negative stock rejected
  await assertFails(
    aliceDb
      .collection("warehouses")
      .doc(WAREHOUSE_ID)
      .collection("medicines")
      .doc("med_neg")
      .set({
        warehouseId: WAREHOUSE_ID,
        memberUids: [ALICE_UID],
        barcode: "8990002",
        name: "Obat Negatif",
        genericName: "Uji",
        category: "Umum",
        unit: "Box",
        rackLocation: "Rak A",
        buyPrice: 1000,
        stock: -1,
        minStock: 1,
        batchNumber: "B1",
        supplierName: "PBF",
        expiryDateMillis: Date.now() + 86400000,
        updatedByUid: ALICE_UID,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  // Future timestamp rejected
  await assertFails(
    aliceDb
      .collection("warehouses")
      .doc(WAREHOUSE_ID)
      .collection("medicines")
      .doc("med_future")
      .set({
        warehouseId: WAREHOUSE_ID,
        memberUids: [ALICE_UID],
        barcode: "8990003",
        name: "Obat Future",
        genericName: "Uji",
        category: "Umum",
        unit: "Box",
        rackLocation: "Rak A",
        buyPrice: 1000,
        stock: 5,
        minStock: 1,
        batchNumber: "B1",
        supplierName: "PBF",
        expiryDateMillis: Date.now() + 86400000,
        updatedByUid: ALICE_UID,
        createdAt: new Date(Date.now() + 60000),
        updatedAt: ts,
      })
  );
});

test("First-login bootstrap: reading non-existent wh_<uid> succeeds cleanly before create while outsider subcollection probes fail", async () => {
  const newUid = "g8R4Nf2cqVV2Zpg047i5VjD9p3i2";
  const newWhId = `wh_${newUid}`;
  const newDb = testEnv.authenticatedContext(newUid).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(5000);

  // Exact first-login flow in FirestoreWarehouseRepository.ensurePersonalWarehouse:
  // 1. Check users/{uid} (does not exist yet)
  const userSnap = await assertSucceeds(newDb.collection("users").doc(newUid).get());
  if (userSnap.exists) {
    throw new Error("Expected new user doc not to exist yet");
  }

  // 2. Check warehouses/wh_{uid} (does not exist yet -> must return exists=false, NOT PERMISSION_DENIED)
  const whSnap = await assertSucceeds(newDb.collection("warehouses").doc(newWhId).get());
  if (whSnap.exists) {
    throw new Error("Expected new warehouse doc not to exist yet");
  }

  // 3. Create warehouse, invite, and user config
  await assertSucceeds(
    newDb.collection("warehouses").doc(newWhId).set({
      name: "Gudang Martuidoni",
      ownerId: newUid,
      inviteCode: "APT1234ABCD",
      memberUids: [newUid],
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    newDb.collection("warehouse_invites").doc("APT1234ABCD").set({
      warehouseId: newWhId,
      warehouseName: "Gudang Martuidoni",
      ownerId: newUid,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    newDb.collection("users").doc(newUid).set({
      userId: newUid,
      displayName: "Martuidoni",
      activeWarehouseId: newWhId,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 4. Member can read non-existent medicine/movement doc without crashing, outsider cannot
  const missingMed = await assertSucceeds(
    newDb.collection("warehouses").doc(newWhId).collection("medicines").doc("missing_med").get()
  );
  if (missingMed.exists) {
    throw new Error("Expected missing_med not to exist");
  }
  await assertFails(
    bobDb.collection("warehouses").doc(newWhId).collection("medicines").doc("missing_med").get()
  );
  await assertFails(
    bobDb.collection("warehouses").doc(newWhId).collection("stock_movements").doc("missing_mov").get()
  );
  await assertFails(
    bobDb.collection("warehouses").doc(newWhId).get()
  );
});

test("Invoice archive: warehouse member can create and query invoices; outsider and invalid payloads denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const ts = pastDate(5000);

  await assertSucceeds(
    aliceDb.collection("warehouses").doc(WAREHOUSE_ID).set({
      name: "Gudang Apotek Firdaus Farma",
      ownerId: ALICE_UID,
      inviteCode: INVITE_CODE,
      memberUids: [ALICE_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    aliceDb.collection("warehouse_invites").doc(INVITE_CODE).set({
      warehouseId: WAREHOUSE_ID,
      warehouseName: "Gudang Apotek Firdaus Farma",
      ownerId: ALICE_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    bobDb.collection("warehouses").doc(WAREHOUSE_ID).update({
      memberUids: [ALICE_UID, BOB_UID],
      updatedAt: pastDate(2000),
    })
  );

  const validInvoice = {
    warehouseId: WAREHOUSE_ID,
    memberUids: [ALICE_UID, BOB_UID],
    invoiceNumber: "INV-2026-001",
    supplierName: "PT Kimia Farma Trading",
    totalItems: 2,
    totalUnits: 15,
    totalAmount: 430000,
    items: [
      {
        medicineId: "med_pcm",
        medicineName: "Paracetamol 500mg",
        quantity: 10,
        unit: "Box",
        buyPrice: 28000,
        batchNumber: "PCM-2601",
        manufacturer: "PT Kimia Farma",
        expiryDateMillis: Date.now() + 86400000 * 365,
      },
      {
        medicineId: "med_amx",
        medicineName: "Amoxicillin 500mg",
        quantity: 5,
        unit: "Box",
        buyPrice: 30000,
        batchNumber: "AMX-2602",
        manufacturer: "PT Hexpharm Jaya",
        expiryDateMillis: Date.now() + 86400000 * 400,
      },
    ],
    actorUid: ALICE_UID,
    actorName: "Apoteker Alice",
    createdAt: ts,
    updatedAt: ts,
  };

  await assertSucceeds(
    aliceDb
      .collection("warehouses")
      .doc(WAREHOUSE_ID)
      .collection("invoices")
      .doc("inv_001")
      .set(validInvoice)
  );

  await assertSucceeds(
    bobDb
      .collection("warehouses")
      .doc(WAREHOUSE_ID)
      .collection("invoices")
      .where("memberUids", "array-contains", BOB_UID)
      .limit(100)
      .get()
  );

  await assertFails(
    charlieDb
      .collection("warehouses")
      .doc(WAREHOUSE_ID)
      .collection("invoices")
      .where("memberUids", "array-contains", CHARLIE_UID)
      .get()
      .then((snap) => {
        if (!snap.empty) throw new Error("Non-member must not read invoices");
        return charlieDb
          .collection("warehouses")
          .doc(WAREHOUSE_ID)
          .collection("invoices")
          .doc("inv_001")
          .get();
      })
  );

  // Outsider cannot create
  await assertFails(
    charlieDb
      .collection("warehouses")
      .doc(WAREHOUSE_ID)
      .collection("invoices")
      .doc("inv_002")
      .set({
        ...validInvoice,
        actorUid: CHARLIE_UID,
        memberUids: [CHARLIE_UID],
      })
  );

  // Empty items array rejected
  await assertFails(
    aliceDb
      .collection("warehouses")
      .doc(WAREHOUSE_ID)
      .collection("invoices")
      .doc("inv_bad")
      .set({
        ...validInvoice,
        items: [],
      })
  );
});

test("Medicine pricing, retail, and PBF discount sync: valid updates succeed; invalid bounds and outsiders fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const ts = pastDate(5000);

  await assertSucceeds(
    aliceDb.collection("warehouses").doc(WAREHOUSE_ID).set({
      name: "Gudang Apotek Firdaus Farma",
      ownerId: ALICE_UID,
      inviteCode: INVITE_CODE,
      memberUids: [ALICE_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    aliceDb.collection("warehouse_invites").doc(INVITE_CODE).set({
      warehouseId: WAREHOUSE_ID,
      warehouseName: "Gudang Apotek Firdaus Farma",
      ownerId: ALICE_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    bobDb.collection("warehouses").doc(WAREHOUSE_ID).update({
      memberUids: [ALICE_UID, BOB_UID],
      updatedAt: pastDate(2000),
    })
  );

  const medRefAlice = aliceDb
    .collection("warehouses")
    .doc(WAREHOUSE_ID)
    .collection("medicines")
    .doc("med_legacy");

  // Legacy doc without new fields still succeeds
  await assertSucceeds(
    medRefAlice.set({
      warehouseId: WAREHOUSE_ID,
      memberUids: [ALICE_UID, BOB_UID],
      barcode: "899111222333",
      name: "Amoxicillin 500mg",
      genericName: "Amoxicillin",
      category: "Antibiotik",
      unit: "Box",
      rackLocation: "Rak B-01",
      buyPrice: 45000,
      stock: 10,
      minStock: 2,
      batchNumber: "AMX-01",
      supplierName: "PT Enseval",
      expiryDateMillis: Date.now() + 86400000 * 365,
      updatedByUid: ALICE_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Create medicine with full pricing, retail, and PBF discount metadata
  await assertSucceeds(
    aliceDb
      .collection("warehouses")
      .doc(WAREHOUSE_ID)
      .collection("medicines")
      .doc("med_priced")
      .set({
        warehouseId: WAREHOUSE_ID,
        memberUids: [ALICE_UID, BOB_UID],
        barcode: "899111222444",
        name: "Paracetamol Forte",
        genericName: "Paracetamol",
        category: "Analgesik",
        unit: "Box",
        rackLocation: "Rak A-02",
        buyPrice: 30000,
        stock: 20,
        minStock: 5,
        batchNumber: "PCM-09",
        supplierName: "PT Kimia Farma",
        expiryDateMillis: Date.now() + 86400000 * 300,
        sellPrice: 37500,
        hasCustomSellPrice: true,
        buyDiscountPercent: 10.5,
        includeTax11: true,
        marginPercent: 15,
        unitsPerPack: 10,
        retailUnitName: "Strip",
        retailSellPrice: 4000,
        hasCustomRetailPrice: true,
        pbfDiscountStatus: "DISCOUNTED",
        pbfDiscountPercent: 10.5,
        pbfHnaPerUnit: 33520,
        pbfDiscountSupplier: "PT Kimia Farma",
        pbfDiscountUpdatedAtMillis: Date.now() - 1000,
        pricingUpdatedAtMillis: Date.now() - 1000,
        updatedByUid: ALICE_UID,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  // Bob (member of same warehouse) updates pricing & retail partially
  const medRefBob = bobDb
    .collection("warehouses")
    .doc(WAREHOUSE_ID)
    .collection("medicines")
    .doc("med_legacy");

  await assertSucceeds(
    medRefBob.update({
      sellPrice: 55000,
      hasCustomSellPrice: true,
      buyDiscountPercent: 5,
      includeTax11: true,
      marginPercent: 20.5,
      unitsPerPack: 10,
      retailUnitName: "Strip",
      retailSellPrice: 6000,
      hasCustomRetailPrice: false,
      pricingUpdatedAtMillis: Date.now() - 500,
      updatedByUid: BOB_UID,
      updatedAt: pastDate(500),
    })
  );

  // Bob updates only PBF discount metadata
  await assertSucceeds(
    medRefBob.update({
      pbfDiscountStatus: "NO_DISCOUNT",
      pbfDiscountPercent: 0,
      pbfHnaPerUnit: 45000,
      pbfDiscountSupplier: "PT Enseval",
      pbfDiscountUpdatedAtMillis: Date.now() - 400,
      updatedByUid: BOB_UID,
      updatedAt: pastDate(400),
    })
  );

  // Outsider Charlie cannot update pricing
  await assertFails(
    charlieDb
      .collection("warehouses")
      .doc(WAREHOUSE_ID)
      .collection("medicines")
      .doc("med_legacy")
      .update({
        sellPrice: 1000,
        updatedByUid: CHARLIE_UID,
        updatedAt: pastDate(300),
      })
  );

  // Invalid bounds rejected
  await assertFails(
    medRefBob.update({
      buyDiscountPercent: 120,
      updatedByUid: BOB_UID,
      updatedAt: pastDate(200),
    })
  );
  await assertFails(
    medRefBob.update({
      unitsPerPack: 0,
      updatedByUid: BOB_UID,
      updatedAt: pastDate(200),
    })
  );
  await assertFails(
    medRefBob.update({
      pbfDiscountStatus: "FAKE_STATUS",
      updatedByUid: BOB_UID,
      updatedAt: pastDate(200),
    })
  );
  await assertFails(
    medRefBob.update({
      sellPrice: -500,
      updatedByUid: BOB_UID,
      updatedAt: pastDate(200),
    })
  );
  await assertFails(
    medRefBob.update({
      marginPercent: 600,
      updatedByUid: BOB_UID,
      updatedAt: pastDate(200),
    })
  );
});

test("Invoice intake exact payload: updating existing medicine with 4 batches + retail + PBF discount succeeds cleanly", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(5000);

  await assertSucceeds(
    aliceDb.collection("warehouses").doc(WAREHOUSE_ID).set({
      name: "Gudang Doni Martui",
      ownerId: ALICE_UID,
      inviteCode: INVITE_CODE,
      memberUids: [ALICE_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    aliceDb.collection("warehouse_invites").doc(INVITE_CODE).set({
      warehouseId: WAREHOUSE_ID,
      warehouseName: "Gudang Doni Martui",
      ownerId: ALICE_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    bobDb.collection("warehouses").doc(WAREHOUSE_ID).update({
      memberUids: [ALICE_UID, BOB_UID],
      updatedAt: pastDate(2000),
    })
  );

  const medRef = aliceDb
    .collection("warehouses")
    .doc(WAREHOUSE_ID)
    .collection("medicines")
    .doc("med_acarbose");

  // Seed legacy medicine with existing batches (like user's 683-item catalog)
  await assertSucceeds(
    medRef.set({
      warehouseId: WAREHOUSE_ID,
      memberUids: [ALICE_UID, BOB_UID],
      barcode: "899100200300",
      name: "ACARBOSE TAB 100MG(Box/100)",
      genericName: "Acarbose",
      category: "Tablet/Kapsul",
      unit: "Box",
      rackLocation: "Rak Penerimaan",
      buyPrice: 173800,
      stock: 4,
      minStock: 1,
      batchNumber: "ACB-01",
      supplierName: "PT Anugrah Argon Medica",
      manufacturer: "PT Dexa Medica",
      expiryDateMillis: Date.now() + 86400000 * 300,
      batches: [
        {
          batchNumber: "ACB-01",
          expiryDateMillis: Date.now() + 86400000 * 300,
          stock: 1,
          supplierName: "PT Anugrah Argon Medica",
          buyPrice: 173800,
        },
        {
          batchNumber: "ACB-02",
          expiryDateMillis: Date.now() + 86400000 * 330,
          stock: 1,
          supplierName: "PT Enseval Putera",
          buyPrice: 172000,
        },
        {
          batchNumber: "ACB-03",
          expiryDateMillis: Date.now() + 86400000 * 360,
          stock: 1,
          supplierName: "PT Kimia Farma Trading",
          buyPrice: 170000,
        },
      ],
      updatedByUid: ALICE_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Exact payload written by FirestoreWarehouseRepository.applyInvoiceIntake
  await assertSucceeds(
    medRef.update({
      stock: 6,
      batchNumber: "ACB-01",
      expiryDateMillis: Date.now() + 86400000 * 300,
      batches: [
        {
          batchNumber: "ACB-01",
          expiryDateMillis: Date.now() + 86400000 * 300,
          stock: 1,
          supplierName: "PT Anugrah Argon Medica",
          buyPrice: 173800,
        },
        {
          batchNumber: "ACB-02",
          expiryDateMillis: Date.now() + 86400000 * 330,
          stock: 1,
          supplierName: "PT Enseval Putera",
          buyPrice: 172000,
        },
        {
          batchNumber: "ACB-03",
          expiryDateMillis: Date.now() + 86400000 * 360,
          stock: 1,
          supplierName: "PT Kimia Farma Trading",
          buyPrice: 170000,
        },
        {
          batchNumber: "ACB-04",
          expiryDateMillis: Date.now() + 86400000 * 400,
          stock: 3,
          supplierName: "PT Bina San Prima",
          buyPrice: 165000,
        },
      ],
      buyPrice: 165000,
      supplierName: "PT Bina San Prima",
      manufacturer: "PT Dexa Medica",
      memberUids: [ALICE_UID, BOB_UID],
      updatedByUid: ALICE_UID,
      updatedAt: pastDate(500),
      unitsPerPack: 10,
      retailUnitName: "Strip",
      hasCustomRetailPrice: false,
      retailSellPrice: 0,
      buyDiscountPercent: 0.0,
      pbfDiscountStatus: "DISCOUNTED",
      pbfDiscountPercent: 5.0,
      pbfHnaPerUnit: 173800,
      pbfDiscountSupplier: "PT Bina San Prima",
      pbfDiscountUpdatedAtMillis: Date.now() - 500,
    })
  );

  // Second update: Bob updates full pricing + retail + PBF discount
  await assertSucceeds(
    bobDb
      .collection("warehouses")
      .doc(WAREHOUSE_ID)
      .collection("medicines")
      .doc("med_acarbose")
      .update({
        sellPrice: 195000,
        hasCustomSellPrice: true,
        buyDiscountPercent: 5.0,
        includeTax11: true,
        marginPercent: 12.5,
        unitsPerPack: 10,
        retailUnitName: "Strip",
        retailSellPrice: 20000,
        hasCustomRetailPrice: true,
        pricingUpdatedAtMillis: Date.now() - 400,
        updatedByUid: BOB_UID,
        updatedAt: pastDate(400),
      })
  );

  // Third update: Alice saves another invoice into the full 34-field doc with max 10 batches
  await assertSucceeds(
    medRef.update({
      stock: 10,
      buyPrice: 160000,
      buyDiscountPercent: 0.0,
      batches: Array.from({ length: 10 }, (_, idx) => ({
        batchNumber: `ACB-B${idx + 1}`,
        expiryDateMillis: Date.now() + 86400000 * (300 + idx * 30),
        stock: 1,
        supplierName: "PT Bina San Prima",
        buyPrice: 160000,
      })),
      pbfDiscountStatus: "DISCOUNTED",
      pbfDiscountPercent: 7.5,
      pbfHnaPerUnit: 173000,
      pbfDiscountSupplier: "PT Bina San Prima",
      pbfDiscountUpdatedAtMillis: Date.now() - 300,
      updatedByUid: ALICE_UID,
      updatedAt: pastDate(300),
    })
  );

  // Brand-new medicine created by invoice intake with retail + PBF discount metadata
  await assertSucceeds(
    aliceDb
      .collection("warehouses")
      .doc(WAREHOUSE_ID)
      .collection("medicines")
      .doc("med_new_inv")
      .set({
        warehouseId: WAREHOUSE_ID,
        memberUids: [ALICE_UID, BOB_UID],
        barcode: "8991234567890",
        name: "Metformin 500mg",
        genericName: "Metformin 500mg",
        category: "Tablet/Kapsul",
        unit: "Box",
        rackLocation: "Rak Penerimaan",
        buyPrice: 25000,
        stock: 10,
        minStock: 0,
        batchNumber: "MTF-01",
        supplierName: "PT Bina San Prima",
        manufacturer: "PT Hexpharm Jaya",
        expiryDateMillis: Date.now() + 86400000 * 365,
        batches: [
          {
            batchNumber: "MTF-01",
            expiryDateMillis: Date.now() + 86400000 * 365,
            stock: 10,
            supplierName: "PT Bina San Prima",
            buyPrice: 25000,
          },
        ],
        unitsPerPack: 10,
        retailUnitName: "Lembar",
        pbfDiscountStatus: "DISCOUNTED",
        pbfDiscountPercent: 5.0,
        pbfHnaPerUnit: 26316,
        pbfDiscountSupplier: "PT Bina San Prima",
        pbfDiscountUpdatedAtMillis: Date.now() - 200,
        updatedByUid: ALICE_UID,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  // Stock movement + 8-item invoice archive written in same transaction
  await assertSucceeds(
    aliceDb
      .collection("warehouses")
      .doc(WAREHOUSE_ID)
      .collection("stock_movements")
      .doc("0_9999999999999_abc123")
      .set({
        warehouseId: WAREHOUSE_ID,
        memberUids: [ALICE_UID, BOB_UID],
        medicineId: "med_acarbose",
        medicineName: "ACARBOSE TAB 100MG(Box/100)",
        delta: 2,
        reason: "Faktur INV-88 • PT Bina San Prima",
        batchNumber: "ACB-04",
        actorUid: ALICE_UID,
        actorName: "Doni Martui",
        createdAt: ts,
        updatedAt: ts,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("warehouses")
      .doc(WAREHOUSE_ID)
      .collection("invoices")
      .doc("0_9999999999999_inv888")
      .set({
        warehouseId: WAREHOUSE_ID,
        memberUids: [ALICE_UID, BOB_UID],
        invoiceNumber: "INV-88",
        supplierName: "PT Bina San Prima",
        totalItems: 8,
        totalUnits: 16,
        totalAmount: 500000,
        items: Array.from({ length: 8 }, (_, idx) => ({
          medicineId: `med_${idx}`,
          medicineName: `Obat Uji ${idx + 1}`,
          quantity: 2,
          unit: "Box",
          buyPrice: 25000,
          batchNumber: `B-${idx}`,
          manufacturer: "PT Dexa Medica",
          expiryDateMillis: Date.now() + 86400000 * 365,
        })),
        actorUid: ALICE_UID,
        actorName: "Doni Martui",
        createdAt: ts,
        updatedAt: ts,
      })
  );
});

test("OTA app_config/latest_release: signed-in users can get; unauth, list, and all client writes denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const anonDb = testEnv.unauthenticatedContext().firestore();

  // Seed release config using admin bypass (just like Firebase Console)
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("app_config").doc("latest_release").set({
      versionCode: 3,
      versionName: "1.2",
      apkUrl: "https://github.com/example/apotekku/releases/download/v1.2/ApotekKu-v1.2.apk",
      releaseNotes: "Pilihan Sudah Ada PPN\nPerbaikan simpan Foto Faktur",
      fileSizeBytes: 19293798,
      isMandatory: false,
    });
  });

  // Signed-in get succeeds
  await assertSucceeds(
    aliceDb.collection("app_config").doc("latest_release").get()
  );

  // Unauthenticated get denied
  await assertFails(
    anonDb.collection("app_config").doc("latest_release").get()
  );

  // Collection listing denied
  await assertFails(aliceDb.collection("app_config").get());

  // All client writes denied
  await assertFails(
    aliceDb.collection("app_config").doc("latest_release").set({
      versionCode: 99,
      versionName: "9.9",
      apkUrl: "https://evil.example/app.apk",
    })
  );
  await assertFails(
    aliceDb.collection("app_config").doc("latest_release").update({
      apkUrl: "https://evil.example/app.apk",
    })
  );
  await assertFails(
    aliceDb.collection("app_config").doc("latest_release").delete()
  );
});

test("Invoice detail & batch provenance fields: valid enriched payloads succeed; invalid bounds fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = pastDate(5000);

  await assertSucceeds(
    aliceDb.collection("warehouses").doc(WAREHOUSE_ID).set({
      name: "Gudang ApotekKu",
      ownerId: ALICE_UID,
      inviteCode: INVITE_CODE,
      memberUids: [ALICE_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Enriched medicine batch with invoiceNumber, invoiceDateIso, dueDateIso succeeds
  await assertSucceeds(
    aliceDb
      .collection("warehouses")
      .doc(WAREHOUSE_ID)
      .collection("medicines")
      .doc("med_prov")
      .set({
        warehouseId: WAREHOUSE_ID,
        memberUids: [ALICE_UID],
        barcode: "8991234560001",
        name: "Sanmol Forte",
        genericName: "Paracetamol",
        category: "Tablet/Kapsul",
        unit: "Box",
        rackLocation: "Rak A-01",
        buyPrice: 28000,
        stock: 10,
        minStock: 2,
        batchNumber: "SNM-01",
        supplierName: "PT Bina San Prima",
        manufacturer: "PT Sanbe Farma",
        expiryDateMillis: Date.now() + 86400000 * 300,
        batches: [
          {
            batchNumber: "SNM-01",
            expiryDateMillis: Date.now() + 86400000 * 300,
            stock: 10,
            supplierName: "PT Bina San Prima",
            buyPrice: 28000,
            invoiceNumber: "INV-2026-088",
            invoiceDateIso: "2026-12-01",
            dueDateIso: "2026-12-31",
          },
        ],
        updatedByUid: ALICE_UID,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  // Enriched invoice archive header + line fields succeed
  const enrichedInvoice = {
    warehouseId: WAREHOUSE_ID,
    memberUids: [ALICE_UID],
    invoiceNumber: "INV-2026-088",
    supplierName: "PT Bina San Prima",
    totalItems: 1,
    totalUnits: 10,
    totalAmount: 280000,
    invoiceDateIso: "2026-12-01",
    dueDateIso: "2026-12-31",
    statedTaxAmount: 30800,
    statedGrandTotal: 310800,
    ppnIncludedInLinePrices: true,
    pageCount: 2,
    items: [
      {
        medicineId: "med_prov",
        medicineName: "Sanmol Forte",
        quantity: 10,
        unit: "Box",
        buyPrice: 28000,
        batchNumber: "SNM-01",
        manufacturer: "PT Sanbe Farma",
        expiryDateMillis: Date.now() + 86400000 * 300,
        hnaPerUnit: 30000,
        discountPercent: 6.5,
        bonusQuantity: 1,
        lineTotalPrinted: 280000,
        priceIncludesPpn: true,
      },
    ],
    actorUid: ALICE_UID,
    actorName: "Apoteker Alice",
    createdAt: ts,
    updatedAt: ts,
  };

  await assertSucceeds(
    aliceDb
      .collection("warehouses")
      .doc(WAREHOUSE_ID)
      .collection("invoices")
      .doc("inv_enriched")
      .set(enrichedInvoice)
  );

  // Invalid discount > 95 rejected
  await assertFails(
    aliceDb
      .collection("warehouses")
      .doc(WAREHOUSE_ID)
      .collection("invoices")
      .doc("inv_bad_disc")
      .set({
        ...enrichedInvoice,
        items: [{ ...enrichedInvoice.items[0], discountPercent: 99 }],
      })
  );

  // Invalid pageCount > 10 rejected
  await assertFails(
    aliceDb
      .collection("warehouses")
      .doc(WAREHOUSE_ID)
      .collection("invoices")
      .doc("inv_bad_page")
      .set({
        ...enrichedInvoice,
        pageCount: 15,
      })
  );
});


