const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_101";
const BOB_UID = "bob_uid_202";
const CHARLIE_UID = "charlie_uid_303";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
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

const pastDate = () => new Date(Date.now() - 2000);
const futureDate = () => new Date(Date.now() + 120000);

test("Unauthenticated user: denied across all ContraPay collections including groups & invites", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("wallets").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("entries").get());
  await assertFails(unauthDb.collection("groups").doc("grp_1").get());
  await assertFails(unauthDb.collection("groupInvites").doc("CP7K9M").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Unauth",
      language: "EN",
      persona: "FRIENDLY",
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );
});

test("UserProfile: owner create/update succeeds; cross-user & ghost field denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastDate();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Vasanth",
      phone: "+91 9876543210",
      upiId: "vasanth@okaxis",
      language: "EN",
      persona: "FRIENDLY",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      language: "TANGLISH",
      persona: "CASUAL_TAMIL",
      updatedAt: pastDate(),
    })
  );

  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hijacked",
      updatedAt: pastDate(),
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: pastDate(),
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Future",
      updatedAt: futureDate(),
    })
  );
});

test("Wallets & Contacts: Kotlin-aligned CRUD succeeds; cross-user denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastDate();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("wallets").doc("wallet_bank").set({
      userId: ALICE_UID,
      name: "HDFC Bank",
      walletType: "BANK",
      openingBalancePaise: 2500000,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("wallets").get());

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("contacts").doc("contact_arjun").set({
      userId: ALICE_UID,
      name: "Arjun",
      phone: "9876543210",
      upiId: "arjun@okicici",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("contacts").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("wallets").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("contacts").doc("contact_arjun").get());
});

test("LedgerEntries: paise-exact entries, settlement transition, terminal SETTLED lock", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = pastDate();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("entries").doc("entry_1").set({
      userId: ALICE_UID,
      title: "Groceries split with Arjun",
      entryType: "DEBIT_SELAVU",
      amountPaise: 120000,
      category: "CONTRA_IOU",
      walletId: "wallet_bank",
      walletName: "HDFC Bank",
      contactId: "contact_arjun",
      contactName: "Arjun",
      contraDirection: "YOU_OWE_THEM",
      settlementStatus: "AWAITING_CONFIRMATION",
      note: "UPI link opened",
      entryDateMillis: Date.now(),
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("entries").get());

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("entries").doc("entry_1").update({
      settlementStatus: "SETTLED",
      updatedAt: pastDate(),
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("entries").doc("entry_1").update({
      settlementStatus: "AWAITING_CONFIRMATION",
      updatedAt: pastDate(),
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("entries").doc("entry_zero").set({
      userId: ALICE_UID,
      title: "Zero",
      entryType: "DEBIT_SELAVU",
      amountPaise: 0,
      category: "OTHER",
      walletId: "wallet_bank",
      walletName: "HDFC Bank",
      contraDirection: "NONE",
      settlementStatus: "NONE",
      entryDateMillis: Date.now(),
      createdAt: created,
      updatedAt: created,
    })
  );
});

test("Budgets & RecurringBills: valid payloads & partial updates succeed; invalid bounds fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = pastDate();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("budgets").doc("budget_groceries").set({
      userId: ALICE_UID,
      category: "GROCERIES",
      limitPaise: 800000,
      alertThresholdPct: 80,
      monthKey: "2026-12",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("bills").doc("bill_broadband").set({
      userId: ALICE_UID,
      title: "ACT Fibernet",
      category: "BROADBAND_MOBILE",
      amountPaise: 117900,
      dueDayOfMonth: 15,
      walletId: "wallet_upi",
      walletName: "UPI Wallet",
      payeeUpiId: "actfibernet@icici",
      frequency: "MONTHLY",
      active: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("bills").doc("bill_bad").set({
      userId: ALICE_UID,
      title: "Invalid Day",
      category: "UTILITIES",
      amountPaise: 50000,
      dueDayOfMonth: 32,
      walletId: "wallet_upi",
      walletName: "UPI Wallet",
      frequency: "MONTHLY",
      active: true,
      createdAt: created,
      updatedAt: created,
    })
  );
});

test("SharedGroups & GroupInvites: single-member archive preserves logs, joining/rejoining sees all logs, any member edits/deletes", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const created = pastDate();
  const VAULT_TOKEN = "vlt_9k2m7p4x8q3n5r1w6z";

  // 1. Atomic batch: Alice creates SharedGroup + GroupInvite
  const batch = aliceDb.batch();
  const groupRef = aliceDb.collection("groups").doc("grp_chennai");
  const inviteRef = aliceDb.collection("groupInvites").doc("CP7K9M");

  batch.set(groupRef, {
    name: "Chennai Flatmates",
    groupType: "ROOMMATES",
    description: "Monthly rent, EB, and groceries",
    inviteCode: "CP7K9M",
    accessToken: VAULT_TOKEN,
    createdBy: ALICE_UID,
    memberUids: [ALICE_UID],
    memberNames: { [ALICE_UID]: "Vasanth" },
    memberUpis: { [ALICE_UID]: "vasanth@okaxis" },
    archived: false,
    createdAt: created,
    updatedAt: created,
  });

  batch.set(inviteRef, {
    groupId: "grp_chennai",
    groupName: "Chennai Flatmates",
    groupType: "ROOMMATES",
    createdBy: ALICE_UID,
    creatorName: "Vasanth",
    active: true,
    createdAt: created,
    updatedAt: created,
  });

  await assertSucceeds(batch.commit());

  // 2. Alice logs an expense BEFORE Bob joins
  const aliceExpCol = aliceDb
    .collection("groups")
    .doc("grp_chennai")
    .collection("vaults")
    .doc(VAULT_TOKEN)
    .collection("expenses");

  await assertSucceeds(
    aliceExpCol.doc("exp_old_1").set({
      groupId: "grp_chennai",
      accessToken: VAULT_TOKEN,
      title: "Advance House Deposit",
      expenseKind: "EXPENSE",
      amountPaise: 500000,
      category: "UTILITIES",
      paidByUid: ALICE_UID,
      paidByName: "Vasanth",
      participantUids: [ALICE_UID],
      splitPaiseByUid: { [ALICE_UID]: 500000 },
      settlementStatus: "NONE",
      createdBy: ALICE_UID,
      expenseDateMillis: Date.now(),
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );

  // 3. Alice (sole member) soft-deletes / archives the group -> SUCCEEDS while preserving all data!
  await assertSucceeds(
    aliceDb.collection("groups").doc("grp_chennai").update({
      archived: true,
      updatedAt: pastDate(),
    })
  );

  // Hard delete of group is strictly forbidden (preserves historical logs)
  await assertFails(aliceDb.collection("groups").doc("grp_chennai").delete());

  // 4. Listing /groupInvites is forbidden; Bob looks up exact code & joins archived group (un-archives automatically!)
  await assertFails(bobDb.collection("groupInvites").get());
  await assertFails(bobDb.collection("groups").doc("grp_chennai").get());
  await assertSucceeds(bobDb.collection("groupInvites").doc("CP7K9M").get());

  await assertSucceeds(
    bobDb.collection("groups").doc("grp_chennai").update({
      memberUids: [ALICE_UID, BOB_UID],
      memberNames: { [ALICE_UID]: "Vasanth", [BOB_UID]: "Arjun" },
      memberUpis: { [ALICE_UID]: "vasanth@okaxis", [BOB_UID]: "arjun@okicici" },
      archived: false,
      updatedAt: pastDate(),
    })
  );

  // 5. Bob IMMEDIATELY reads ALL historical logs created BEFORE he joined!
  const bobExpCol = bobDb
    .collection("groups")
    .doc("grp_chennai")
    .collection("vaults")
    .doc(VAULT_TOKEN)
    .collection("expenses");
  await assertSucceeds(bobExpCol.where("accessToken", "==", VAULT_TOKEN).get());
  await assertSucceeds(bobExpCol.doc("exp_old_1").get());

  // 6. Now that group has 2 members, NEITHER Alice NOR Bob can archive/delete the group!
  await assertFails(
    aliceDb.collection("groups").doc("grp_chennai").update({
      archived: true,
      updatedAt: pastDate(),
    })
  );
  await assertFails(
    bobDb.collection("groups").doc("grp_chennai").update({
      archived: true,
      updatedAt: pastDate(),
    })
  );

  // 7. Any member (Bob) can edit, modify, AND delete Alice's expense!
  await assertSucceeds(
    bobExpCol.doc("exp_old_1").update({
      title: "Advance House Deposit (Split 2 Ways)",
      participantUids: [ALICE_UID, BOB_UID],
      splitPaiseByUid: { [ALICE_UID]: 250000, [BOB_UID]: 250000 },
      updatedAt: pastDate(),
    })
  );

  // Bob logs a Settlement Request (AWAITING_CONFIRMATION) and Alice confirms it SETTLED
  await assertSucceeds(
    bobExpCol.doc("settle_req_1").set({
      groupId: "grp_chennai",
      accessToken: VAULT_TOKEN,
      title: "Arjun paid Vasanth (Settlement Request)",
      expenseKind: "SETTLEMENT",
      amountPaise: 250000,
      category: "CONTRA_IOU",
      paidByUid: BOB_UID,
      paidByName: "Arjun",
      participantUids: [ALICE_UID],
      splitPaiseByUid: { [ALICE_UID]: 250000 },
      settlementStatus: "AWAITING_CONFIRMATION",
      note: "UPI transfer sent — please confirm",
      createdBy: BOB_UID,
      expenseDateMillis: Date.now(),
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );
  await assertSucceeds(
    aliceExpCol.doc("settle_req_1").update({
      settlementStatus: "SETTLED",
      note: "Confirmed received",
      updatedAt: pastDate(),
    })
  );

  // Bob deletes an expense
  await assertSucceeds(bobExpCol.doc("exp_old_1").delete());

  // 8. Outsider Charlie is strictly denied reading group or expenses
  await assertFails(charlieDb.collection("groups").doc("grp_chennai").get());
  await assertFails(
    charlieDb
      .collection("groups")
      .doc("grp_chennai")
      .collection("vaults")
      .doc(VAULT_TOKEN)
      .collection("expenses")
      .doc("settle_req_1")
      .get()
  );
  await assertFails(
    charlieDb
      .collection("groups")
      .doc("grp_chennai")
      .collection("vaults")
      .doc("wrong_token_12345678")
      .collection("expenses")
      .get()
  );
});

test("7. Weekly recurring bills (Milk, Fruits, Veggies) allow WEEKLY frequency and ISO week paid keys", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = pastDate();

  const billRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("bills")
    .doc("bill_weekly_milk");

  await assertSucceeds(
    billRef.set({
      userId: ALICE_UID,
      title: "Weekly Milk Delivery",
      category: "GROCERIES",
      amountPaise: 42000,
      dueDayOfMonth: 7,
      walletId: "w_upi",
      walletName: "UPI Wallet",
      frequency: "WEEKLY",
      active: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    billRef.update({
      lastPaidMonthKey: "2026-W50",
      lastActualPaidPaise: 46500,
      updatedAt: pastDate(),
    })
  );

  // Zero or negative actual paid amount must fail
  await assertFails(
    billRef.update({
      lastPaidMonthKey: "2026-W51",
      lastActualPaidPaise: 0,
      updatedAt: pastDate(),
    })
  );

  // Invalid frequency must still fail
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("bills")
      .doc("bill_invalid_freq")
      .set({
        userId: ALICE_UID,
        title: "Invalid",
        category: "GROCERIES",
        amountPaise: 10000,
        dueDayOfMonth: 1,
        walletId: "w_upi",
        walletName: "UPI Wallet",
        frequency: "HOURLY",
        active: true,
        createdAt: created,
        updatedAt: created,
      })
  );
});

test("8. Budgets support MONTHLY, WEEKLY, and OCCASION (Marriage/Trip/Festival) plus LedgerEntry occasion tagging", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = pastDate();

  // Weekly budget
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("budgets").doc("WEEKLY_2026-W50_GROCERIES").set({
      userId: ALICE_UID,
      category: "GROCERIES",
      limitPaise: 250000,
      alertThresholdPct: 80,
      monthKey: "2026-12",
      budgetPeriod: "WEEKLY",
      occasionType: "NONE",
      weekKey: "2026-W50",
      title: "Weekly Groceries",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Occasion budget (Marriage)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("budgets").doc("occasion_marriage_1").set({
      userId: ALICE_UID,
      category: "OTHER",
      limitPaise: 25000000,
      alertThresholdPct: 85,
      monthKey: "2026-12",
      budgetPeriod: "OCCASION",
      occasionType: "MARRIAGE",
      title: "Sister's Marriage",
      createdAt: created,
      updatedAt: created,
    })
  );

  // LedgerEntry tagged to Occasion budget
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("entries").doc("entry_wedding_1").set({
      userId: ALICE_UID,
      title: "Mandapam Advance",
      entryType: "DEBIT_SELAVU",
      amountPaise: 5000000,
      category: "OTHER",
      walletId: "w_bank",
      walletName: "HDFC Bank",
      contraDirection: "NONE",
      settlementStatus: "NONE",
      budgetId: "occasion_marriage_1",
      budgetTitle: "Sister's Marriage",
      entryDateMillis: Date.now(),
      createdAt: created,
      updatedAt: created,
    })
  );

  // Invalid budgetPeriod must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("budgets").doc("bad_period").set({
      userId: ALICE_UID,
      category: "GROCERIES",
      limitPaise: 100000,
      alertThresholdPct: 80,
      monthKey: "2026-12",
      budgetPeriod: "DECADE",
      createdAt: created,
      updatedAt: created,
    })
  );
});

test("9. Daily running expenses (e.g. Newspaper) allow DAILY frequency and running spend LedgerEntries", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = pastDate();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("bills").doc("bill_daily_newspaper").set({
      userId: ALICE_UID,
      title: "Daily Newspaper",
      category: "OTHER",
      amountPaise: 30000,
      dueDayOfMonth: 1,
      walletId: "w_cash",
      walletName: "Cash Wallet",
      frequency: "DAILY",
      active: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Daily spend logged as a running debit entry (never locks bill as paid)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("entries").doc("entry_newspaper_day1").set({
      userId: ALICE_UID,
      title: "Daily Newspaper",
      entryType: "DEBIT_SELAVU",
      amountPaise: 1000,
      category: "OTHER",
      walletId: "w_cash",
      walletName: "Cash Wallet",
      contraDirection: "NONE",
      settlementStatus: "SETTLED",
      budgetId: "daily_bill_daily_newspaper",
      budgetTitle: "Daily Newspaper",
      note: "Morning newspaper",
      entryDateMillis: Date.now(),
      createdAt: created,
      updatedAt: created,
    })
  );
});

test("10. Online Purchase category, per-person spentByName, and attached bill receiptPath validation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = pastDate();

  // Online Purchase budget succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("budgets").doc("budget_online_shop").set({
      userId: ALICE_UID,
      category: "ONLINE_SHOPPING",
      limitPaise: 500000,
      alertThresholdPct: 80,
      monthKey: "2026-12",
      budgetPeriod: "MONTHLY",
      occasionType: "NONE",
      title: "Online Purchases",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Entry with ONLINE_SHOPPING + spentByName + receiptPath succeeds
  const entryRef = aliceDb.collection("users").doc(ALICE_UID).collection("entries").doc("entry_amazon_1");
  await assertSucceeds(
    entryRef.set({
      userId: ALICE_UID,
      title: "Amazon Kitchen Mixer",
      entryType: "DEBIT_SELAVU",
      amountPaise: 249900,
      category: "ONLINE_SHOPPING",
      walletId: "w_upi",
      walletName: "UPI Wallet",
      contraDirection: "NONE",
      settlementStatus: "NONE",
      spentByName: "Priya",
      receiptPath: "/data/user/0/com.vasanth.contrapay/files/receipts/receipt_1700000.jpg",
      entryDateMillis: Date.now(),
      createdAt: created,
      updatedAt: created,
    })
  );

  // Updating spentByName and receiptPath on non-settled entry succeeds
  await assertSucceeds(
    entryRef.update({
      spentByName: "Vasanth",
      receiptPath: "/data/user/0/com.vasanth.contrapay/files/receipts/receipt_1700001.jpg",
      updatedAt: pastDate(),
    })
  );

  // Oversized spentByName (> 60 chars) must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("entries").doc("entry_bad_person").set({
      userId: ALICE_UID,
      title: "Flipkart Order",
      entryType: "DEBIT_SELAVU",
      amountPaise: 100000,
      category: "ONLINE_SHOPPING",
      walletId: "w_upi",
      walletName: "UPI Wallet",
      contraDirection: "NONE",
      settlementStatus: "NONE",
      spentByName: "A".repeat(65),
      entryDateMillis: Date.now(),
      createdAt: created,
      updatedAt: created,
    })
  );
});

test("11. UserFeedback: owner create/list/delete succeeds; invalid rating or cross-user read fails", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastDate();

  const fbRef = aliceDb.collection("users").doc(ALICE_UID).collection("feedback").doc("fb_1");
  await assertSucceeds(
    fbRef.set({
      userId: ALICE_UID,
      category: "FEATURE",
      rating: 5,
      subject: "Love the charts and daily expenses!",
      message: "Daily newspaper tracking with spent and remaining is super helpful.",
      appVersion: "1.7.0",
      createdAt: created,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("feedback").get());

  // Cross-user read denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("feedback").doc("fb_1").get());

  // Out-of-bounds rating denied
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("feedback").doc("fb_bad").set({
      userId: ALICE_UID,
      category: "BUG",
      rating: 6,
      subject: "Bad rating",
      message: "Should fail",
      appVersion: "1.7.0",
      createdAt: created,
    })
  );

  // Owner delete succeeds
  await assertSucceeds(fbRef.delete());
});

test("12. AdminConfig: verified admin email succeeds; non-admin, unverified email, and list/delete fail", async () => {
  const adminDb = testEnv
    .authenticatedContext("admin_uid_001", {
      email: "vasantharaidu@gmail.com",
      email_verified: true,
    })
    .firestore();
  const unverifiedAdminDb = testEnv
    .authenticatedContext("admin_uid_unverified", {
      email: "vasantharaidu@gmail.com",
      email_verified: false,
    })
    .firestore();
  const aliceDb = testEnv
    .authenticatedContext(ALICE_UID, {
      email: "alice@example.com",
      email_verified: true,
    })
    .firestore();

  const saltHex = "a1b2c3d4e5f60718293a4b5c6d7e8f90";
  const hashHex = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
  const created = pastDate();

  // Regular user and unverified email are denied creating or reading adminConfig
  await assertFails(
    aliceDb.collection("adminConfig").doc("primary").set({
      adminUid: ALICE_UID,
      adminEmail: "vasantharaidu@gmail.com",
      passcodeSalt: saltHex,
      passcodeHash: hashHex,
      updatedAt: created,
    })
  );
  await assertFails(
    unverifiedAdminDb.collection("adminConfig").doc("primary").set({
      adminUid: "admin_uid_unverified",
      adminEmail: "vasantharaidu@gmail.com",
      passcodeSalt: saltHex,
      passcodeHash: hashHex,
      updatedAt: created,
    })
  );

  // Verified admin creates, reads, and updates primary adminConfig
  await assertSucceeds(
    adminDb.collection("adminConfig").doc("primary").set({
      adminUid: "admin_uid_001",
      adminEmail: "vasantharaidu@gmail.com",
      passcodeSalt: saltHex,
      passcodeHash: hashHex,
      updatedAt: created,
    })
  );
  await assertSucceeds(adminDb.collection("adminConfig").doc("primary").get());

  const newHashHex = "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210";
  await assertSucceeds(
    adminDb.collection("adminConfig").doc("primary").update({
      passcodeHash: newHashHex,
      updatedAt: pastDate(),
    })
  );

  // Non-admin read denied, admin list and delete denied, invalid hash length denied
  await assertFails(aliceDb.collection("adminConfig").doc("primary").get());
  await assertFails(adminDb.collection("adminConfig").get());
  await assertFails(adminDb.collection("adminConfig").doc("primary").delete());
  await assertFails(
    adminDb.collection("adminConfig").doc("primary").update({
      passcodeHash: "short_not_sha256",
      updatedAt: pastDate(),
    })
  );
});

test("13. Budget & Bill due-date reminders: valid dueDay/reminder settings succeed; invalid bounds fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = pastDate();

  const budgetRef = aliceDb.collection("users").doc(ALICE_UID).collection("budgets").doc("2026-12_EMIS");
  await assertSucceeds(
    budgetRef.set({
      userId: ALICE_UID,
      category: "EMIS",
      limitPaise: 1500000,
      alertThresholdPct: 80,
      monthKey: "2026-12",
      budgetPeriod: "MONTHLY",
      occasionType: "NONE",
      dueDayOfMonth: 10,
      reminderEnabled: true,
      reminderDaysBefore: 3,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    budgetRef.update({
      dueDayOfMonth: 12,
      reminderEnabled: true,
      reminderDaysBefore: 0,
      updatedAt: pastDate(),
    })
  );

  // Invalid reminderDaysBefore (> 14) must fail
  await assertFails(
    budgetRef.update({
      reminderDaysBefore: 30,
      updatedAt: pastDate(),
    })
  );

  // Invalid dueDayOfMonth (> 31) must fail
  await assertFails(
    budgetRef.update({
      dueDayOfMonth: 35,
      updatedAt: pastDate(),
    })
  );

  const billRef = aliceDb.collection("users").doc(ALICE_UID).collection("bills").doc("bill_eb_reminder");
  await assertSucceeds(
    billRef.set({
      userId: ALICE_UID,
      title: "Electricity EB Bill",
      category: "UTILITIES",
      amountPaise: 185000,
      dueDayOfMonth: 5,
      walletId: "w_upi",
      walletName: "UPI Wallet",
      frequency: "MONTHLY",
      active: true,
      reminderEnabled: true,
      reminderDaysBefore: 2,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertFails(
    billRef.update({
      reminderDaysBefore: -1,
      updatedAt: pastDate(),
    })
  );
});

test("14. MonthlyBudget mandatory priority flag and UserProfile soft-deactivation/reactivation succeed; invalid values fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = pastDate();

  const budgetRef = aliceDb.collection("users").doc(ALICE_UID).collection("budgets").doc("2026-12_DINING");
  await assertSucceeds(
    budgetRef.set({
      userId: ALICE_UID,
      category: "DINING",
      limitPaise: 300000,
      alertThresholdPct: 80,
      monthKey: "2026-12",
      budgetPeriod: "MONTHLY",
      occasionType: "NONE",
      mandatory: false,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    budgetRef.update({
      limitPaise: 250000,
      mandatory: true,
      updatedAt: pastDate(),
    })
  );
  await assertFails(
    budgetRef.update({
      mandatory: "yes",
      updatedAt: pastDate(),
    })
  );

  const userRef = aliceDb.collection("users").doc(ALICE_UID);
  await assertSucceeds(
    userRef.set({
      userId: ALICE_UID,
      displayName: "Vasanth",
      language: "EN",
      persona: "FRIENDLY",
      accountStatus: "ACTIVE",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    userRef.update({
      accountStatus: "DEACTIVATED",
      deactivatedAtMillis: Date.now(),
      updatedAt: pastDate(),
    })
  );
  await assertSucceeds(
    userRef.update({
      accountStatus: "ACTIVE",
      deactivatedAtMillis: null,
      updatedAt: pastDate(),
    })
  );
  await assertFails(
    userRef.update({
      accountStatus: "BANNED",
      updatedAt: pastDate(),
    })
  );
});

test("15. User Archives: owner create/list/restore-timestamp/delete succeed; payload tamper and cross-user access fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastDate();

  const archiveRef = aliceDb.collection("users").doc(ALICE_UID).collection("archives").doc("arch_1");
  const samplePayload = JSON.stringify({ v: 1, wallets: [], contacts: [], entries: [], budgets: [], bills: [] });

  await assertSucceeds(
    archiveRef.set({
      userId: ALICE_UID,
      memberUid: ALICE_UID,
      reason: "CLEAR_DATA",
      label: "Before Clear Data - 13 Dec 2026",
      entriesCount: 12,
      budgetsCount: 4,
      billsCount: 3,
      contactsCount: 2,
      walletsCount: 3,
      totalBalancePaise: 1500000,
      payloadJson: samplePayload,
      createdAt: created,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("archives").get());
  await assertSucceeds(archiveRef.get());

  await assertSucceeds(
    archiveRef.update({
      restoredAtMillis: Date.now(),
    })
  );

  await assertFails(
    archiveRef.update({
      payloadJson: "{}",
      restoredAtMillis: Date.now(),
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("archives").doc("arch_bad_reason").set({
      userId: ALICE_UID,
      memberUid: ALICE_UID,
      reason: "HACKED",
      label: "Bad Archive",
      entriesCount: 0,
      budgetsCount: 0,
      billsCount: 0,
      contactsCount: 0,
      walletsCount: 0,
      totalBalancePaise: 0,
      payloadJson: "{}",
      createdAt: created,
    })
  );

  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("archives").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("archives").doc("arch_1").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("archives").doc("arch_1").delete());

  await assertSucceeds(archiveRef.delete());
});





