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

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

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

test("Unauthenticated user cannot read or write expenses or budgets", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("expenses").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("budgets").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("expenses").doc("exp_1").set({
      userId: ALICE_UID,
      title: "Chai",
      amount: 20,
      category: "FOOD",
      paymentSource: "CASH",
      occurredAt: Date.now(),
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Owner can create, list, partial update, and delete manual Cash and UPI expenses", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const occurred = Date.now() - 5000;

  // 1. Create manual Cash expense (no optional fields, no @DocumentId `id`)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("expenses").doc("exp_cash_1").set({
      userId: ALICE_UID,
      title: "Local Vegetable Market",
      amount: 245.5,
      category: "GROCERIES",
      paymentSource: "CASH",
      occurredAt: occurred,
      createdAt: created,
      updatedAt: created,
    })
  );

  // 2. Create UPI expense (with upiId, upiTxnRef, note, recurringMonthly)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("expenses").doc("exp_upi_1").set({
      userId: ALICE_UID,
      title: "Blue Tokai Coffee",
      amount: 380,
      category: "FOOD",
      paymentSource: "NAVI",
      upiId: "bluetokai@okicici",
      upiTxnRef: "TXN987654321",
      note: "Morning espresso",
      occurredAt: occurred,
      recurringMonthly: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  // 3. List user-scoped subcollection
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("expenses").get()
  );

  // 4. Partial update (preserve createdAt and userId, toggle recurringMonthly)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("expenses").doc("exp_cash_1").update({
      title: "Fresh Market Groceries",
      amount: 260,
      note: "Paid cash",
      recurringMonthly: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject non-boolean recurringMonthly
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("expenses").doc("exp_bad_rec").set({
      userId: ALICE_UID,
      title: "Bad Recurring",
      amount: 100,
      category: "BILLS",
      paymentSource: "CASH",
      occurredAt: occurred,
      recurringMonthly: "yes",
      createdAt: created,
      updatedAt: created,
    })
  );

  // 5. Reject immutable createdAt modification
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("expenses").doc("exp_cash_1").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // 6. Reject ghost @DocumentId `id` field or extra unknown fields
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("expenses").doc("exp_bad_id").set({
      id: "exp_bad_id",
      userId: ALICE_UID,
      title: "Ghost ID",
      amount: 100,
      category: "OTHER",
      paymentSource: "GPAY",
      occurredAt: occurred,
      createdAt: created,
      updatedAt: created,
    })
  );

  // 7. Reject future timestamp or invalid negative amount
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("expenses").doc("exp_neg").set({
      userId: ALICE_UID,
      title: "Invalid",
      amount: -50,
      category: "FOOD",
      paymentSource: "CASH",
      occurredAt: occurred,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("expenses").doc("exp_future").set({
      userId: ALICE_UID,
      title: "Future",
      amount: 50,
      category: "FOOD",
      paymentSource: "CASH",
      occurredAt: occurred,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // 8. Delete own expense succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("expenses").doc("exp_cash_1").delete()
  );
});

test("Cross-user isolation blocks reading or writing another user's expenses or budgets", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    const past = new Date(Date.now() - 10000);
    await db.collection("users").doc(BOB_UID).collection("expenses").doc("bob_exp").set({
      userId: BOB_UID,
      title: "Bob Lunch",
      amount: 450,
      category: "FOOD",
      paymentSource: "GPAY",
      occurredAt: Date.now() - 5000,
      createdAt: past,
      updatedAt: past,
    });
    await db.collection("users").doc(BOB_UID).collection("budgets").doc("FOOD").set({
      userId: BOB_UID,
      category: "FOOD",
      monthlyLimit: 5000,
      alertThresholdPercent: 80,
      createdAt: past,
      updatedAt: past,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("expenses").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("expenses").doc("bob_exp").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("expenses").doc("bob_exp").update({ title: "Hijacked" }));
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("expenses").doc("bob_exp").delete());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("budgets").doc("FOOD").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("budgets").doc("FOOD").delete());
});

test("Owner can create, update, and delete category budgets with strict key parity", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("budgets").doc("FOOD").set({
      userId: ALICE_UID,
      category: "FOOD",
      monthlyLimit: 8000,
      alertThresholdPercent: 80,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("budgets").doc("OVERALL").set({
      userId: ALICE_UID,
      category: "OVERALL",
      monthlyLimit: 35000,
      alertThresholdPercent: 85,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Mismatched category vs doc ID fails
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("budgets").doc("TRANSPORT").set({
      userId: ALICE_UID,
      category: "FOOD",
      monthlyLimit: 3000,
      alertThresholdPercent: 80,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Update monthlyLimit and alertThresholdPercent succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("budgets").doc("FOOD").update({
      monthlyLimit: 9500,
      alertThresholdPercent: 75,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Mutating category or createdAt fails
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("budgets").doc("FOOD").update({
      category: "SHOPPING",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("budgets").doc("FOOD").delete()
  );
});
