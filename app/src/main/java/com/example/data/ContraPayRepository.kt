package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class ContraPayRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        createConfiguredFirestore(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    companion object {
        fun createConfiguredFirestore(databaseId: String): FirebaseFirestore {
            val instance = FirebaseFirestore.getInstance(databaseId)
            try {
                val settings = FirebaseFirestoreSettings.Builder()
                    .setLocalCacheSettings(PersistentCacheSettings.newBuilder().build())
                    .build()
                instance.firestoreSettings = settings
            } catch (_: IllegalStateException) {
                // Settings already applied for this Firestore instance
            }
            return instance
        }
    }

    private fun requireUserId(expectedUid: String? = null): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        if (expectedUid != null) {
            check(uid == expectedUid) { "Signed-in user changed; refusing cross-user access." }
        }
        return uid
    }

    fun isSignedInAs(expectedUid: String): Boolean = auth.currentUser?.uid == expectedUid

    suspend fun refreshAuthToken() {
        try {
            auth.currentUser?.getIdToken(true)?.await()
        } catch (_: Exception) {
            // Best-effort ID token refresh after fresh sign-in
        }
    }

    private fun userDoc(uid: String) = db.collection("users").document(uid)

    fun observeProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid"
        emitAll(
            userDoc(uid).snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else {
                        null
                    }
                }
                .catch { error -> logFlowError(error, OperationType.GET, path, uid); throw error }
        )
    }

    fun observeWallets(userId: String): Flow<List<AccountWallet>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/wallets"
        emitAll(
            userDoc(uid).collection("wallets").snapshots()
                .map { snap ->
                    snap.toObjects(AccountWallet::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt?.seconds ?: Long.MAX_VALUE }
                }
                .catch { error -> logFlowError(error, OperationType.LIST, path, uid); throw error }
        )
    }

    fun observeContacts(userId: String): Flow<List<ContraContact>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/contacts"
        emitAll(
            userDoc(uid).collection("contacts").snapshots()
                .map { snap ->
                    snap.toObjects(ContraContact::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.name.lowercase() }
                }
                .catch { error -> logFlowError(error, OperationType.LIST, path, uid); throw error }
        )
    }

    fun observeEntries(userId: String): Flow<List<LedgerEntry>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/entries"
        emitAll(
            userDoc(uid).collection("entries").snapshots()
                .map { snap ->
                    snap.toObjects(LedgerEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.entryDateMillis }
                }
                .catch { error -> logFlowError(error, OperationType.LIST, path, uid); throw error }
        )
    }

    fun observeBudgets(userId: String): Flow<List<MonthlyBudget>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/budgets"
        emitAll(
            userDoc(uid).collection("budgets").snapshots()
                .map { snap ->
                    snap.toObjects(MonthlyBudget::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error -> logFlowError(error, OperationType.LIST, path, uid); throw error }
        )
    }

    fun observeBills(userId: String): Flow<List<RecurringBill>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/bills"
        emitAll(
            userDoc(uid).collection("bills").snapshots()
                .map { snap ->
                    snap.toObjects(RecurringBill::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.dueDayOfMonth }
                }
                .catch { error -> logFlowError(error, OperationType.LIST, path, uid); throw error }
        )
    }

    private fun logFlowError(error: Throwable, op: OperationType, path: String, uid: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, op, path)
        }
    }

    /**
     * Ensures user profile document and standard starter account wallets (at ₹0.00 opening balance)
     * exist once on first sign-in. Never injects fake transactions.
     */
    suspend fun ensureUserInitialized(
        userId: String,
        defaultDisplayName: String
    ): Result<Unit> = runFirestoreWrite(OperationType.WRITE, "users/$userId") {
        val uid = requireUserId(userId)
        val profileRef = userDoc(uid)
        val profileSnap = profileRef.get().await()
        if (!profileSnap.exists()) {
            val safeName = defaultDisplayName.trim().ifBlank { "ContraPay User" }.take(80)
            val profilePayload = mapOf(
                "userId" to uid,
                "displayName" to safeName,
                "language" to AppLanguage.EN.name,
                "persona" to CopyPersona.FRIENDLY.name,
                "accountStatus" to AccountStatus.ACTIVE.name,
                "createdAt" to serverTimestampValue(),
                "updatedAt" to serverTimestampValue()
            ).toFirestorePayload()
            profileRef.set(profilePayload).await()
        } else {
            val statusRaw = profileSnap.getString("accountStatus")
            if (AccountStatus.fromRaw(statusRaw) == AccountStatus.DEACTIVATED) {
                // Keep deactivated account untouched until the user chooses to reactivate or restore
                return@runFirestoreWrite
            }
        }

        val walletsSnap = userDoc(uid).collection("wallets").limit(1).get().await()
        if (walletsSnap.isEmpty) {
            seedStarterWallets(uid)
        }
    }

    private suspend fun seedStarterWallets(uid: String) {
        val defaults = listOf(
            Triple("wallet_bank", "Primary Bank", WalletType.BANK),
            Triple("wallet_cash", "Cash", WalletType.CASH),
            Triple("wallet_upi", "UPI Wallet", WalletType.UPI),
            Triple("wallet_card", "Credit Card", WalletType.CREDIT_CARD)
        )
        val seedBatch = db.batch()
        defaults.forEach { (docId, name, type) ->
            val ref = userDoc(uid).collection("wallets").document(docId)
            seedBatch.set(
                ref,
                mapOf(
                    "userId" to uid,
                    "name" to name,
                    "walletType" to type.name,
                    "openingBalancePaise" to 0L,
                    "createdAt" to serverTimestampValue(),
                    "updatedAt" to serverTimestampValue()
                ).toFirestorePayload()
            )
        }
        seedBatch.commit().await()
    }

    fun observeArchives(userId: String): Flow<List<DataArchiveSnapshot>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/archives"
        emitAll(
            userDoc(uid).collection("archives").snapshots()
                .map { snap ->
                    snap.toObjects(DataArchiveSnapshot::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: Long.MAX_VALUE }
                }
                .catch { error -> logFlowError(error, OperationType.LIST, path, uid); emit(emptyList()) }
        )
    }

    data class RestoreArchiveSummary(
        val walletsRestored: Int,
        val contactsRestored: Int,
        val entriesRestored: Int,
        val budgetsRestored: Int,
        val billsRestored: Int
    )

    /**
     * Captures a full point-in-time snapshot of all personal wallets, contacts, entries, budgets, and bills
     * into /users/{userId}/archives/{archiveId} while preserving the Member User ID (uid).
     */
    suspend fun createArchiveSnapshot(
        userId: String,
        reason: ArchiveReason,
        customLabel: String? = null
    ): Result<DataArchiveSnapshot> {
        val path = "users/$userId/archives"
        return try {
            val uid = requireUserId(userId)
            val wallets = userDoc(uid).collection("wallets").get().await()
                .toObjects(AccountWallet::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val contacts = userDoc(uid).collection("contacts").get().await()
                .toObjects(ContraContact::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val entries = userDoc(uid).collection("entries").get().await()
                .toObjects(LedgerEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val budgets = userDoc(uid).collection("budgets").get().await()
                .toObjects(MonthlyBudget::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val bills = userDoc(uid).collection("bills").get().await()
                .toObjects(RecurringBill::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)

            val totalBalancePaise = com.example.domain.ContraPaiseEngine
                .computeWalletBalances(wallets, entries)
                .sumOf { it.liveBalancePaise }
                .coerceIn(-100_000_000_000L, 100_000_000_000L)

            val payloadJson = DataArchiveSerializer.serialize(
                wallets = wallets,
                contacts = contacts,
                entries = entries,
                budgets = budgets,
                bills = bills
            )
            val dateTag = java.text.SimpleDateFormat("dd MMM yyyy, hh:mm a", java.util.Locale.US)
                .format(java.util.Date())
            val safeLabel = (customLabel?.trim()?.takeIf { it.isNotEmpty() }
                ?: "${reason.displayName} • $dateTag").take(100)

            val ref = userDoc(uid).collection("archives").document()
            ref.set(
                mapOf(
                    "userId" to uid,
                    "memberUid" to uid,
                    "reason" to reason.name,
                    "label" to safeLabel,
                    "entriesCount" to entries.size,
                    "budgetsCount" to budgets.size,
                    "billsCount" to bills.size,
                    "contactsCount" to contacts.size,
                    "walletsCount" to wallets.size,
                    "totalBalancePaise" to totalBalancePaise,
                    "payloadJson" to payloadJson,
                    "createdAt" to serverTimestampValue()
                ).toFirestorePayload()
            ).await()

            Result.success(
                DataArchiveSnapshot(
                    id = ref.id,
                    userId = uid,
                    memberUid = uid,
                    reason = reason.name,
                    label = safeLabel,
                    entriesCount = entries.size,
                    budgetsCount = budgets.size,
                    billsCount = bills.size,
                    contactsCount = contacts.size,
                    walletsCount = wallets.size,
                    totalBalancePaise = totalBalancePaise,
                    payloadJson = payloadJson
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    /**
     * Automatically saves a cloud Archive Snapshot FIRST, then deletes all active personal ledger records
     * (entries, budgets, recurring bills, contacts, wallets) and re-initializes clean ₹0.00 starter wallets.
     * If archiving fails, clearing is aborted so user data is NEVER lost!
     */
    suspend fun clearAllUserDataAndStartFresh(userId: String): Result<DataArchiveSnapshot?> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val archive = createArchiveSnapshot(uid, ArchiveReason.CLEAR_DATA).getOrThrow()

            val subcollections = listOf("entries", "budgets", "bills", "contacts", "wallets")
            for (sub in subcollections) {
                val snap = userDoc(uid).collection(sub).get().await()
                val docs = snap.documents
                docs.chunked(200).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { doc -> batch.delete(doc.reference) }
                    batch.commit().await()
                }
            }

            seedStarterWallets(uid)
            Result.success(archive)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    /**
     * Soft-deletes (deactivates) the user's account while strictly preserving their Member User ID (uid)
     * and archiving all personal data into /users/{uid}/archives/{archiveId}.
     * When the user signs back in later with Google, they retain their Member User ID and can view or restore archives!
     */
    suspend fun deactivateAccountWithArchive(userId: String): Result<DataArchiveSnapshot> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val archive = createArchiveSnapshot(uid, ArchiveReason.ACCOUNT_DELETED).getOrThrow()

            val subcollections = listOf("entries", "budgets", "bills", "contacts", "wallets")
            for (sub in subcollections) {
                val snap = userDoc(uid).collection(sub).get().await()
                snap.documents.chunked(200).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { doc -> batch.delete(doc.reference) }
                    batch.commit().await()
                }
            }

            val profileRef = userDoc(uid)
            val nowMillis = System.currentTimeMillis()
            if (profileRef.get().await().exists()) {
                profileRef.update(
                    mapOf(
                        "accountStatus" to AccountStatus.DEACTIVATED.name,
                        "deactivatedAtMillis" to nowMillis,
                        "updatedAt" to serverTimestampValue()
                    )
                ).await()
            } else {
                profileRef.set(
                    mapOf(
                        "userId" to uid,
                        "displayName" to "ContraPay Member",
                        "language" to AppLanguage.EN.name,
                        "persona" to CopyPersona.FRIENDLY.name,
                        "accountStatus" to AccountStatus.DEACTIVATED.name,
                        "deactivatedAtMillis" to nowMillis,
                        "createdAt" to serverTimestampValue(),
                        "updatedAt" to serverTimestampValue()
                    ).toFirestorePayload()
                ).await()
            }
            Result.success(archive)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Reactivates a previously deactivated account, keeping the same Member User ID (uid) and all archives.
     */
    suspend fun reactivateAccount(userId: String): Result<Unit> =
        runFirestoreWrite(OperationType.UPDATE, "users/$userId") {
            val uid = requireUserId(userId)
            val profileRef = userDoc(uid)
            if (profileRef.get().await().exists()) {
                profileRef.update(
                    mapOf(
                        "accountStatus" to AccountStatus.ACTIVE.name,
                        "deactivatedAtMillis" to null,
                        "updatedAt" to serverTimestampValue()
                    )
                ).await()
            }
            val walletsSnap = userDoc(uid).collection("wallets").limit(1).get().await()
            if (walletsSnap.isEmpty) {
                seedStarterWallets(uid)
            }
        }

    /**
     * Restores wallets, contacts, entries, budgets, and recurring bills from an Archive Snapshot back into
     * the user's active collections (creating new documents safely and recording restoredAtMillis).
     */
    suspend fun restoreArchiveSnapshot(
        userId: String,
        archive: DataArchiveSnapshot
    ): Result<RestoreArchiveSummary> {
        val path = "users/$userId/archives/${archive.id}"
        return try {
            val uid = requireUserId(userId)
            val parsed = DataArchiveSerializer.deserialize(archive.payloadJson, uid)

            // Collect all (DocumentReference, PayloadMap) pairs and commit safely in chunks of <= 180
            val pendingWrites = mutableListOf<Pair<com.google.firebase.firestore.DocumentReference, Map<String, Any>>>()

            val walletsCol = userDoc(uid).collection("wallets")
            val walletIdRemap = mutableMapOf<String, String>()
            parsed.wallets.forEach { w ->
                val docId = sanitizeDocId(w.id).ifBlank { walletsCol.document().id }
                walletIdRemap[w.id] = docId
                pendingWrites.add(
                    walletsCol.document(docId) to mapOf(
                        "userId" to uid,
                        "name" to w.name.trim().ifBlank { "Account" }.take(50),
                        "walletType" to w.walletTypeEnum.name,
                        "openingBalancePaise" to w.openingBalancePaise.coerceIn(-100_000_000_000L, 100_000_000_000L),
                        "createdAt" to serverTimestampValue(),
                        "updatedAt" to serverTimestampValue()
                    ).toFirestorePayload()
                )
            }

            val contactsCol = userDoc(uid).collection("contacts")
            parsed.contacts.forEach { c ->
                val docId = sanitizeDocId(c.id).ifBlank { contactsCol.document().id }
                pendingWrites.add(
                    contactsCol.document(docId) to mapOf(
                        "userId" to uid,
                        "name" to c.name.trim().ifBlank { "Contact" }.take(60),
                        "phone" to c.phone?.trim()?.take(20)?.takeIf { it.isNotEmpty() },
                        "upiId" to c.upiId?.trim()?.take(80)?.takeIf { it.isNotEmpty() },
                        "note" to c.note?.trim()?.take(160)?.takeIf { it.isNotEmpty() },
                        "createdAt" to serverTimestampValue(),
                        "updatedAt" to serverTimestampValue()
                    ).toFirestorePayload()
                )
            }

            val entriesCol = userDoc(uid).collection("entries")
            parsed.entries.forEach { e ->
                val docId = sanitizeDocId(e.id).ifBlank { entriesCol.document().id }
                val safeWalletId = sanitizeDocId(walletIdRemap[e.walletId] ?: e.walletId).ifBlank { "wallet_bank" }
                pendingWrites.add(
                    entriesCol.document(docId) to mapOf(
                        "userId" to uid,
                        "title" to e.title.trim().ifBlank { "Entry" }.take(100),
                        "entryType" to e.entryTypeEnum.name,
                        "amountPaise" to e.amountPaise.coerceIn(1L, 100_000_000_000L),
                        "category" to e.categoryEnum.name,
                        "walletId" to safeWalletId,
                        "walletName" to e.walletName.trim().ifBlank { "Account" }.take(50),
                        "contactId" to e.contactId?.trim()?.take(128)?.takeIf { it.isNotEmpty() },
                        "contactName" to e.contactName?.trim()?.take(60)?.takeIf { it.isNotEmpty() },
                        "contraDirection" to e.contraDirectionEnum.name,
                        "settlementStatus" to e.settlementStatusEnum.name,
                        "note" to e.note?.trim()?.take(240)?.takeIf { it.isNotEmpty() },
                        "budgetId" to e.budgetId?.trim()?.take(128)?.takeIf { it.isNotEmpty() },
                        "budgetTitle" to e.budgetTitle?.trim()?.take(80)?.takeIf { it.isNotEmpty() },
                        "spentByName" to e.spentByName?.trim()?.take(60)?.takeIf { it.isNotEmpty() },
                        "receiptPath" to e.receiptPath?.trim()?.take(240)?.takeIf { it.isNotEmpty() },
                        "entryDateMillis" to e.entryDateMillis.coerceAtLeast(1L),
                        "createdAt" to serverTimestampValue(),
                        "updatedAt" to serverTimestampValue()
                    ).toFirestorePayload()
                )
            }

            val budgetsCol = userDoc(uid).collection("budgets")
            parsed.budgets.forEach { b ->
                val safeCat = if (b.categoryEnum.budgetEligible) b.categoryEnum else LedgerCategory.OTHER
                val safeMonth = if (b.monthKey.matches(Regex("^[0-9]{4}-[0-9]{2}$"))) b.monthKey else "2026-12"
                val safeWeeklyDays = if (b.budgetPeriodEnum == BudgetPeriod.WEEKLY) {
                    b.effectiveWeeklyDays
                } else emptyList()
                val safeDueDay = if (b.budgetPeriodEnum == BudgetPeriod.WEEKLY) {
                    safeWeeklyDays.firstOrNull()
                } else {
                    b.dueDayOfMonth?.coerceIn(1, 31)
                }
                val docId = sanitizeDocId(b.id).ifBlank { "${safeMonth}_${safeCat.name}" }
                pendingWrites.add(
                    budgetsCol.document(docId) to mapOf(
                        "userId" to uid,
                        "category" to safeCat.name,
                        "limitPaise" to b.limitPaise.coerceIn(1L, 100_000_000_000L),
                        "alertThresholdPct" to b.alertThresholdPct.coerceIn(50, 100),
                        "monthKey" to safeMonth,
                        "title" to b.title?.trim()?.take(80)?.takeIf { it.isNotEmpty() },
                        "budgetPeriod" to b.budgetPeriodEnum.name,
                        "occasionType" to b.occasionTypeEnum.name,
                        "weekKey" to b.weekKey?.trim()?.take(10)?.takeIf { it.isNotEmpty() },
                        "dueDayOfMonth" to safeDueDay,
                        "weeklyDays" to safeWeeklyDays.takeIf { it.isNotEmpty() },
                        "reminderEnabled" to (b.reminderEnabled && (safeDueDay != null || safeWeeklyDays.isNotEmpty())),
                        "reminderDaysBefore" to b.reminderDaysBefore.coerceIn(0, 14),
                        "mandatory" to b.mandatory,
                        "createdAt" to serverTimestampValue(),
                        "updatedAt" to serverTimestampValue()
                    ).toFirestorePayload()
                )
            }

            val billsCol = userDoc(uid).collection("bills")
            parsed.bills.forEach { bill ->
                val safeCat = if (bill.categoryEnum.budgetEligible) bill.categoryEnum else LedgerCategory.OTHER
                val safeWalletId = sanitizeDocId(walletIdRemap[bill.walletId] ?: bill.walletId).ifBlank { "wallet_bank" }
                val safeWeeklyDays = if (bill.frequencyEnum == BillFrequency.WEEKLY) {
                    bill.effectiveWeeklyDays
                } else emptyList()
                val safeDueDay = if (bill.frequencyEnum == BillFrequency.WEEKLY) {
                    safeWeeklyDays.first()
                } else {
                    bill.dueDayOfMonth.coerceIn(1, 31)
                }
                val docId = sanitizeDocId(bill.id).ifBlank { billsCol.document().id }
                pendingWrites.add(
                    billsCol.document(docId) to mapOf(
                        "userId" to uid,
                        "title" to bill.title.trim().ifBlank { "Bill" }.take(80),
                        "category" to safeCat.name,
                        "amountPaise" to bill.amountPaise.coerceIn(1L, 100_000_000_000L),
                        "dueDayOfMonth" to safeDueDay,
                        "weeklyDays" to safeWeeklyDays.takeIf { it.isNotEmpty() },
                        "walletId" to safeWalletId,
                        "walletName" to bill.walletName.trim().ifBlank { "Account" }.take(50),
                        "payeeUpiId" to bill.payeeUpiId?.trim()?.take(80)?.takeIf { it.isNotEmpty() },
                        "frequency" to bill.frequencyEnum.name,
                        "monthKey" to bill.monthKey?.trim()?.takeIf { Regex("^\\d{4}-\\d{2}$").matches(it) },
                        "lastPaidMonthKey" to bill.lastPaidMonthKey?.trim()?.take(10)?.takeIf { it.isNotEmpty() },
                        "lastActualPaidPaise" to bill.lastActualPaidPaise?.takeIf { it in 1L..100_000_000_000L },
                        "active" to bill.active,
                        "reminderEnabled" to bill.reminderEnabled,
                        "reminderDaysBefore" to bill.reminderDaysBefore.coerceIn(0, 14),
                        "createdAt" to serverTimestampValue(),
                        "updatedAt" to serverTimestampValue()
                    ).toFirestorePayload()
                )
            }

            // Delete colliding docs first so `allow create` always succeeds cleanly (since restored docs get fresh createdAt)
            val existingIdsByCollection = listOf("wallets", "contacts", "entries", "budgets", "bills")
                .associateWith { colName ->
                    userDoc(uid).collection(colName).get().await().documents.map { it.id }.toSet()
                }

            val collidingRefs = pendingWrites.mapNotNull { (ref, _) ->
                val colName = ref.parent.id
                if (ref.id in existingIdsByCollection[colName].orEmpty()) ref else null
            }
            collidingRefs.chunked(180).forEach { chunk ->
                val delBatch = db.batch()
                chunk.forEach { delBatch.delete(it) }
                delBatch.commit().await()
            }

            pendingWrites.chunked(180).forEach { chunk ->
                val writeBatch = db.batch()
                chunk.forEach { (ref, payload) -> writeBatch.set(ref, payload) }
                writeBatch.commit().await()
            }

            // Ensure account is ACTIVE and starter wallets exist if archive had no wallets
            if (parsed.wallets.isEmpty() && userDoc(uid).collection("wallets").limit(1).get().await().isEmpty) {
                seedStarterWallets(uid)
            }
            if (userDoc(uid).get().await().exists()) {
                userDoc(uid).update(
                    mapOf(
                        "accountStatus" to AccountStatus.ACTIVE.name,
                        "deactivatedAtMillis" to null,
                        "updatedAt" to serverTimestampValue()
                    )
                ).await()
            }
            if (archive.id.isNotBlank()) {
                userDoc(uid).collection("archives").document(archive.id).update(
                    mapOf("restoredAtMillis" to System.currentTimeMillis())
                ).await()
            }

            Result.success(
                RestoreArchiveSummary(
                    walletsRestored = parsed.wallets.size,
                    contactsRestored = parsed.contacts.size,
                    entriesRestored = parsed.entries.size,
                    budgetsRestored = parsed.budgets.size,
                    billsRestored = parsed.bills.size
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteArchiveSnapshot(userId: String, archiveId: String): Result<Unit> =
        runFirestoreWrite(OperationType.DELETE, "users/$userId/archives/$archiveId") {
            val uid = requireUserId(userId)
            require(archiveId.isNotBlank()) { "Archive ID required" }
            userDoc(uid).collection("archives").document(archiveId).delete().await()
        }

    private fun sanitizeDocId(raw: String): String =
        raw.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(100)

    suspend fun saveProfile(
        userId: String,
        displayName: String,
        phone: String?,
        upiId: String?,
        language: AppLanguage,
        persona: CopyPersona
    ): Result<Unit> = runFirestoreWrite(OperationType.UPDATE, "users/$userId") {
        val uid = requireUserId(userId)
        val safeName = displayName.trim().take(80)
        require(safeName.isNotEmpty()) { "Display name is required" }
        val safePhone = phone?.trim()?.take(20)?.takeIf { it.isNotEmpty() }
        val safeUpi = upiId?.trim()?.take(80)?.takeIf { it.isNotEmpty() }

        val ref = userDoc(uid)
        val exists = ref.get().await().exists()
        if (exists) {
            ref.update(
                mapOf(
                    "displayName" to safeName,
                    "phone" to safePhone,
                    "upiId" to safeUpi,
                    "language" to language.name,
                    "persona" to persona.name,
                    "updatedAt" to serverTimestampValue()
                )
            ).await()
        } else {
            ref.set(
                mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "phone" to safePhone,
                    "upiId" to safeUpi,
                    "language" to language.name,
                    "persona" to persona.name,
                    "createdAt" to serverTimestampValue(),
                    "updatedAt" to serverTimestampValue()
                ).toFirestorePayload()
            ).await()
        }
    }

    suspend fun upsertWallet(
        userId: String,
        walletId: String?,
        name: String,
        walletType: WalletType,
        openingBalancePaise: Long
    ): Result<Unit> = runFirestoreWrite(OperationType.WRITE, "users/$userId/wallets") {
        val uid = requireUserId(userId)
        val safeName = name.trim().take(50)
        require(safeName.isNotEmpty()) { "Wallet name is required" }
        require(openingBalancePaise in -100_000_000_000L..100_000_000_000L) { "Opening balance out of bounds" }

        val col = userDoc(uid).collection("wallets")
        if (walletId.isNullOrBlank()) {
            val ref = col.document()
            ref.set(
                mapOf(
                    "userId" to uid,
                    "name" to safeName,
                    "walletType" to walletType.name,
                    "openingBalancePaise" to openingBalancePaise,
                    "createdAt" to serverTimestampValue(),
                    "updatedAt" to serverTimestampValue()
                ).toFirestorePayload()
            ).await()
        } else {
            col.document(walletId).update(
                mapOf(
                    "name" to safeName,
                    "walletType" to walletType.name,
                    "openingBalancePaise" to openingBalancePaise,
                    "updatedAt" to serverTimestampValue()
                )
            ).await()
        }
    }

    suspend fun upsertContact(
        userId: String,
        contactId: String?,
        name: String,
        phone: String?,
        upiId: String?,
        note: String?
    ): Result<String> {
        val path = "users/$userId/contacts"
        return try {
            val uid = requireUserId(userId)
            val safeName = name.trim().take(60)
            require(safeName.isNotEmpty()) { "Contact name is required" }
            val safePhone = phone?.trim()?.take(20)?.takeIf { it.isNotEmpty() }
            val safeUpi = upiId?.trim()?.take(80)?.takeIf { it.isNotEmpty() }
            val safeNote = note?.trim()?.take(160)?.takeIf { it.isNotEmpty() }
            val col = userDoc(uid).collection("contacts")
            val docId = if (contactId.isNullOrBlank()) {
                val ref = col.document()
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "name" to safeName,
                        "phone" to safePhone,
                        "upiId" to safeUpi,
                        "note" to safeNote,
                        "createdAt" to serverTimestampValue(),
                        "updatedAt" to serverTimestampValue()
                    ).toFirestorePayload()
                ).await()
                ref.id
            } else {
                col.document(contactId).update(
                    mapOf(
                        "name" to safeName,
                        "phone" to safePhone,
                        "upiId" to safeUpi,
                        "note" to safeNote,
                        "updatedAt" to serverTimestampValue()
                    )
                ).await()
                contactId
            }
            Result.success(docId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteContact(userId: String, contactId: String): Result<Unit> =
        runFirestoreWrite(OperationType.DELETE, "users/$userId/contacts/$contactId") {
            val uid = requireUserId(userId)
            require(contactId.isNotBlank()) { "Contact ID required" }
            userDoc(uid).collection("contacts").document(contactId).delete().await()
        }

    suspend fun addEntry(
        userId: String,
        title: String,
        entryType: EntryType,
        amountPaise: Long,
        category: LedgerCategory,
        walletId: String,
        walletName: String,
        contactId: String?,
        contactName: String?,
        contraDirection: ContraDirection,
        settlementStatus: SettlementStatus,
        note: String?,
        entryDateMillis: Long,
        budgetId: String? = null,
        budgetTitle: String? = null,
        spentByName: String? = null,
        receiptPath: String? = null
    ): Result<Unit> = runFirestoreWrite(OperationType.CREATE, "users/$userId/entries") {
        val uid = requireUserId(userId)
        val safeTitle = title.trim().take(100)
        require(safeTitle.isNotEmpty()) { "Entry title is required" }
        require(amountPaise > 0L && amountPaise <= 100_000_000_000L) { "Amount must be greater than ₹0.00" }
        require(walletId.isNotBlank()) { "Account wallet is required" }

        val ref = userDoc(uid).collection("entries").document()
        ref.set(
            mapOf(
                "userId" to uid,
                "title" to safeTitle,
                "entryType" to entryType.name,
                "amountPaise" to amountPaise,
                "category" to category.name,
                "walletId" to walletId,
                "walletName" to walletName.trim().take(50).ifEmpty { "Account" },
                "contactId" to contactId?.takeIf { it.isNotBlank() }?.take(128),
                "contactName" to contactName?.trim()?.takeIf { it.isNotEmpty() }?.take(60),
                "contraDirection" to contraDirection.name,
                "settlementStatus" to settlementStatus.name,
                "note" to note?.trim()?.takeIf { it.isNotEmpty() }?.take(240),
                "budgetId" to budgetId?.takeIf { it.isNotBlank() }?.take(128),
                "budgetTitle" to budgetTitle?.trim()?.takeIf { it.isNotEmpty() }?.take(80),
                "spentByName" to spentByName?.trim()?.takeIf { it.isNotEmpty() }?.take(60),
                "receiptPath" to receiptPath?.trim()?.takeIf { it.isNotEmpty() }?.take(240),
                "entryDateMillis" to entryDateMillis.coerceAtLeast(1L),
                "createdAt" to serverTimestampValue(),
                "updatedAt" to serverTimestampValue()
            ).toFirestorePayload()
        ).await()
    }

    suspend fun updateEntry(
        userId: String,
        entryId: String,
        title: String,
        entryType: EntryType,
        amountPaise: Long,
        category: LedgerCategory,
        walletId: String,
        walletName: String,
        contactId: String?,
        contactName: String?,
        contraDirection: ContraDirection,
        settlementStatus: SettlementStatus,
        note: String?,
        entryDateMillis: Long,
        budgetId: String? = null,
        budgetTitle: String? = null,
        spentByName: String? = null,
        receiptPath: String? = null
    ): Result<Unit> = runFirestoreWrite(OperationType.UPDATE, "users/$userId/entries/$entryId") {
        val uid = requireUserId(userId)
        require(entryId.isNotBlank()) { "Entry ID required" }
        val safeTitle = title.trim().take(100)
        require(safeTitle.isNotEmpty()) { "Entry title is required" }
        require(amountPaise > 0L && amountPaise <= 100_000_000_000L) { "Amount must be greater than ₹0.00" }

        userDoc(uid).collection("entries").document(entryId).update(
            mapOf(
                "title" to safeTitle,
                "entryType" to entryType.name,
                "amountPaise" to amountPaise,
                "category" to category.name,
                "walletId" to walletId,
                "walletName" to walletName.trim().take(50).ifEmpty { "Account" },
                "contactId" to contactId?.takeIf { it.isNotBlank() }?.take(128),
                "contactName" to contactName?.trim()?.takeIf { it.isNotEmpty() }?.take(60),
                "contraDirection" to contraDirection.name,
                "settlementStatus" to settlementStatus.name,
                "note" to note?.trim()?.takeIf { it.isNotEmpty() }?.take(240),
                "budgetId" to budgetId?.takeIf { it.isNotBlank() }?.take(128),
                "budgetTitle" to budgetTitle?.trim()?.takeIf { it.isNotEmpty() }?.take(80),
                "spentByName" to spentByName?.trim()?.takeIf { it.isNotEmpty() }?.take(60),
                "receiptPath" to receiptPath?.trim()?.takeIf { it.isNotEmpty() }?.take(240),
                "entryDateMillis" to entryDateMillis.coerceAtLeast(1L),
                "updatedAt" to serverTimestampValue()
            )
        ).await()
    }

    suspend fun deleteEntry(userId: String, entryId: String): Result<Unit> =
        runFirestoreWrite(OperationType.DELETE, "users/$userId/entries/$entryId") {
            val uid = requireUserId(userId)
            require(entryId.isNotBlank()) { "Entry ID required" }
            userDoc(uid).collection("entries").document(entryId).delete().await()
        }

    suspend fun importStatementTransactionsBatch(
        userId: String,
        items: List<com.example.domain.ParsedStatementTransaction>,
        wallet: AccountWallet
    ): Result<Int> {
        val path = "users/$userId/entries"
        return try {
            val uid = requireUserId(userId)
            require(wallet.id.isNotBlank()) { "Account wallet is required" }
            val validItems = items.filter {
                it.title.isNotBlank() && it.amountPaise in 1L..100_000_000_000L
            }
            require(validItems.isNotEmpty()) { "Select at least one valid statement transaction to import" }

            val col = userDoc(uid).collection("entries")
            val safeWalletName = wallet.name.trim().take(50).ifEmpty { "Account" }
            var importedCount = 0

            validItems.chunked(180).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { item ->
                    val ref = col.document()
                    val safeTitle = item.title.trim().take(100).ifEmpty { "Statement Expense" }
                    val sourceTag = when (item.source) {
                        com.example.domain.StatementSource.GPAY_HISTORY -> "Imported from GPay"
                        com.example.domain.StatementSource.BANK_PDF -> "Imported from Bank Statement"
                        com.example.domain.StatementSource.BANK_CSV_EXCEL -> "Imported from Bank Statement"
                        com.example.domain.StatementSource.SCREENSHOT_OCR -> "Imported from Screenshot"
                        com.example.domain.StatementSource.BANK_SMS_TEXT -> "Imported from Bank SMS"
                    }
                    val safeNote = StatementEntryMeta.formatTaggedNote(
                        importSourceLabel = sourceTag,
                        customCategoryName = item.customCategoryName,
                        bodyNote = item.rawDetails,
                        maxLen = 240
                    )
                    val safeDateMillis = item.dateMillis.coerceAtLeast(1L)

                    batch.set(
                        ref,
                        mapOf(
                            "userId" to uid,
                            "title" to safeTitle,
                            "entryType" to item.entryType.name,
                            "amountPaise" to item.amountPaise,
                            "category" to item.category.name,
                            "walletId" to wallet.id,
                            "walletName" to safeWalletName,
                            "contraDirection" to ContraDirection.NONE.name,
                            "settlementStatus" to SettlementStatus.NONE.name,
                            "note" to safeNote,
                            "entryDateMillis" to safeDateMillis,
                            "createdAt" to serverTimestampValue(),
                            "updatedAt" to serverTimestampValue()
                        ).toFirestorePayload()
                    )
                    importedCount++
                }
                batch.commit().await()
            }
            Result.success(importedCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteEntriesBatch(
        userId: String,
        entryIds: List<String>
    ): Result<Int> {
        val path = "users/$userId/entries"
        return try {
            val uid = requireUserId(userId)
            val validIds = entryIds.filter { it.isNotBlank() }.distinct()
            require(validIds.isNotEmpty()) { "No entries found to delete" }
            val col = userDoc(uid).collection("entries")
            var deletedCount = 0
            validIds.chunked(180).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { id ->
                    batch.delete(col.document(id))
                    deletedCount++
                }
                batch.commit().await()
            }
            Result.success(deletedCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun updateEntryCategoriesBatch(
        userId: String,
        updates: List<Triple<String, LedgerCategory, String?>>
    ): Result<Int> {
        val path = "users/$userId/entries"
        return try {
            val uid = requireUserId(userId)
            val valid = updates.filter { it.first.isNotBlank() }
            if (valid.isEmpty()) return Result.success(0)
            val col = userDoc(uid).collection("entries")
            var updatedCount = 0
            valid.chunked(180).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { (entryId, category, note) ->
                    batch.update(
                        col.document(entryId),
                        mapOf(
                            "category" to category.name,
                            "note" to note?.trim()?.takeIf { it.isNotEmpty() }?.take(240),
                            "updatedAt" to serverTimestampValue()
                        )
                    )
                    updatedCount++
                }
                batch.commit().await()
            }
            Result.success(updatedCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    /**
     * Marks open IOU entries for a contact as AWAITING_CONFIRMATION (after UPI/WhatsApp link is launched)
     * without prematurely marking them SETTLED.
     */
    suspend fun markEntriesAwaitingConfirmation(
        userId: String,
        entryIds: List<String>,
        note: String
    ): Result<Unit> = runFirestoreWrite(OperationType.UPDATE, "users/$userId/entries") {
        val uid = requireUserId(userId)
        if (entryIds.isEmpty()) return@runFirestoreWrite
        val batch = db.batch()
        val safeNote = note.trim().take(240)
        entryIds.forEach { id ->
            val ref = userDoc(uid).collection("entries").document(id)
            batch.update(
                ref,
                mapOf(
                    "settlementStatus" to SettlementStatus.AWAITING_CONFIRMATION.name,
                    "note" to safeNote,
                    "updatedAt" to serverTimestampValue()
                )
            )
        }
        batch.commit().await()
    }

    /**
     * Explicitly confirms settlement (PaymentConfirmed -> SETTLED) and optionally records the cashbook payment entry.
     */
    suspend fun confirmSettlementSettled(
        userId: String,
        contact: ContraContact,
        entryIdsToSettle: List<String>,
        netAmountPaise: Long,
        isReceivingMoney: Boolean,
        wallet: AccountWallet
    ): Result<Unit> = runFirestoreWrite(OperationType.WRITE, "users/$userId/entries") {
        val uid = requireUserId(userId)
        val batch = db.batch()

        entryIdsToSettle.forEach { entryId ->
            val ref = userDoc(uid).collection("entries").document(entryId)
            batch.update(
                ref,
                mapOf(
                    "settlementStatus" to SettlementStatus.SETTLED.name,
                    "updatedAt" to serverTimestampValue()
                )
            )
        }

        if (netAmountPaise > 0L) {
            val settleRef = userDoc(uid).collection("entries").document()
            val entryType = if (isReceivingMoney) EntryType.CREDIT_VARAVU else EntryType.DEBIT_SELAVU
            val title = if (isReceivingMoney) {
                "Received settlement from ${contact.name}"
            } else {
                "Paid settlement to ${contact.name}"
            }
            batch.set(
                settleRef,
                mapOf(
                    "userId" to uid,
                    "title" to title.take(100),
                    "entryType" to entryType.name,
                    "amountPaise" to netAmountPaise,
                    "category" to LedgerCategory.CONTRA_IOU.name,
                    "walletId" to wallet.id,
                    "walletName" to wallet.name.take(50),
                    "contactId" to contact.id,
                    "contactName" to contact.name.take(60),
                    "contraDirection" to ContraDirection.NONE.name,
                    "settlementStatus" to SettlementStatus.SETTLED.name,
                    "note" to "Confirmed payment settlement",
                    "entryDateMillis" to System.currentTimeMillis(),
                    "createdAt" to serverTimestampValue(),
                    "updatedAt" to serverTimestampValue()
                ).toFirestorePayload()
            )
        }

        batch.commit().await()
    }

    /**
     * Executes a verified Contra Net-Off: settles the mutually offsetting IOUs and logs a verified
     * CONTRA_OFFSET audit entry + any residual net IOU remainder so zero paise are ever lost.
     */
    suspend fun executeContraNetOff(
        userId: String,
        contact: ContraContact,
        entryIdsToOffset: List<String>,
        contraOffsetPaise: Long,
        residualNetPaise: Long, // positive = they still owe you; negative = you still owe them
        wallet: AccountWallet
    ): Result<Unit> = runFirestoreWrite(OperationType.WRITE, "users/$userId/entries") {
        val uid = requireUserId(userId)
        require(contraOffsetPaise > 0L) { "No mutual balance available to offset" }
        val batch = db.batch()

        // 1. Mark all mutual IOU entries as SETTLED via contra netting
        entryIdsToOffset.forEach { id ->
            val ref = userDoc(uid).collection("entries").document(id)
            batch.update(
                ref,
                mapOf(
                    "settlementStatus" to SettlementStatus.SETTLED.name,
                    "note" to "Netted via Contra Offset",
                    "updatedAt" to serverTimestampValue()
                )
            )
        }

        // 2. Record the verified CONTRA_OFFSET entry
        val offsetRef = userDoc(uid).collection("entries").document()
        batch.set(
            offsetRef,
            mapOf(
                "userId" to uid,
                "title" to "Contra Net-Off with ${contact.name}".take(100),
                "entryType" to EntryType.CONTRA_OFFSET.name,
                "amountPaise" to contraOffsetPaise,
                "category" to LedgerCategory.CONTRA_IOU.name,
                "walletId" to wallet.id,
                "walletName" to wallet.name.take(50),
                "contactId" to contact.id,
                "contactName" to contact.name.take(60),
                "contraDirection" to ContraDirection.MUTUAL_OFFSET.name,
                "settlementStatus" to SettlementStatus.SETTLED.name,
                "note" to "Mutual IOU offset verified",
                "entryDateMillis" to System.currentTimeMillis(),
                "createdAt" to serverTimestampValue(),
                "updatedAt" to serverTimestampValue()
            ).toFirestorePayload()
        )

        // 3. Carry forward exact net remainder if non-zero (never drop a single paisa)
        if (residualNetPaise != 0L) {
            val remainderRef = userDoc(uid).collection("entries").document()
            val theyOwe = residualNetPaise > 0L
            batch.set(
                remainderRef,
                mapOf(
                    "userId" to uid,
                    "title" to "Net balance after Contra Offset (${contact.name})".take(100),
                    "entryType" to EntryType.CONTRA_OFFSET.name,
                    "amountPaise" to kotlin.math.abs(residualNetPaise),
                    "category" to LedgerCategory.CONTRA_IOU.name,
                    "walletId" to wallet.id,
                    "walletName" to wallet.name.take(50),
                    "contactId" to contact.id,
                    "contactName" to contact.name.take(60),
                    "contraDirection" to if (theyOwe) ContraDirection.THEY_OWE_YOU.name else ContraDirection.YOU_OWE_THEM.name,
                    "settlementStatus" to SettlementStatus.PAYMENT_REQUESTED.name,
                    "note" to "Carry-forward net remainder after Contra Offset",
                    "entryDateMillis" to System.currentTimeMillis() + 1L,
                    "createdAt" to serverTimestampValue(),
                    "updatedAt" to serverTimestampValue()
                ).toFirestorePayload()
            )
        }

        batch.commit().await()
    }

    suspend fun upsertBudget(
        userId: String,
        budgetId: String?,
        category: LedgerCategory,
        limitPaise: Long,
        alertThresholdPct: Int,
        monthKey: String,
        budgetPeriod: BudgetPeriod = BudgetPeriod.MONTHLY,
        occasionType: OccasionType = OccasionType.NONE,
        title: String? = null,
        weekKey: String? = null,
        dueDayOfMonth: Int? = null,
        weeklyDays: List<Int> = emptyList(),
        reminderEnabled: Boolean = false,
        reminderDaysBefore: Int = 2,
        mandatory: Boolean = true
    ): Result<Unit> = runFirestoreWrite(OperationType.WRITE, "users/$userId/budgets") {
        val uid = requireUserId(userId)
        require(limitPaise > 0L && limitPaise <= 100_000_000_000L) { "Budget limit must be > ₹0.00" }
        val safeCategory = if (category.budgetEligible) category else LedgerCategory.OTHER
        val safePct = alertThresholdPct.coerceIn(50, 100)
        val safeTitle = title?.trim()?.take(80)?.takeIf { it.isNotEmpty() }
        val safeWeeklyDays = if (budgetPeriod == BudgetPeriod.WEEKLY) {
            BillFrequency.normalizeWeeklyDays(weeklyDays, dueDayOfMonth ?: BillFrequency.todayWeekdayOneToSeven())
        } else {
            emptyList()
        }
        val safeDueDay = if (budgetPeriod == BudgetPeriod.WEEKLY) {
            safeWeeklyDays.first()
        } else {
            dueDayOfMonth?.coerceIn(1, 31)
        }
        val safeReminderEnabled = reminderEnabled && (safeDueDay != null || safeWeeklyDays.isNotEmpty())
        val safeReminderDays = reminderDaysBefore.coerceIn(0, 14)
        val safeWeekKey = if (budgetPeriod == BudgetPeriod.WEEKLY) {
            (weekKey?.trim()?.take(10)?.takeIf { it.isNotEmpty() } ?: BillFrequency.currentWeekKey())
        } else {
            null
        }
        val safeOccasion = if (budgetPeriod == BudgetPeriod.OCCASION) {
            if (occasionType == OccasionType.NONE) OccasionType.CUSTOM else occasionType
        } else {
            OccasionType.NONE
        }
        val col = userDoc(uid).collection("budgets")
        val targetDocId = if (!budgetId.isNullOrBlank()) {
            budgetId
        } else {
            when (budgetPeriod) {
                BudgetPeriod.MONTHLY -> monthlyBudgetDocId(monthKey, safeCategory, safeTitle)
                BudgetPeriod.WEEKLY -> "WEEKLY_${safeWeekKey}_${safeCategory.name}"
                BudgetPeriod.OCCASION -> {
                    val slug = (safeTitle ?: safeOccasion.defaultTitle)
                        .lowercase()
                        .replace(Regex("[^a-z0-9]+"), "_")
                        .trim('_')
                        .take(36)
                        .ifBlank { "event" }
                    "OCC_${safeOccasion.name}_${slug}"
                }
            }
        }
        val docRef = col.document(targetDocId)
        val snap = docRef.get().await()
        if (snap.exists()) {
            docRef.update(
                mapOf(
                    "limitPaise" to limitPaise,
                    "alertThresholdPct" to safePct,
                    "title" to safeTitle,
                    "budgetPeriod" to budgetPeriod.name,
                    "occasionType" to safeOccasion.name,
                    "weekKey" to safeWeekKey,
                    "dueDayOfMonth" to safeDueDay,
                    "weeklyDays" to safeWeeklyDays.takeIf { it.isNotEmpty() },
                    "reminderEnabled" to safeReminderEnabled,
                    "reminderDaysBefore" to safeReminderDays,
                    "mandatory" to mandatory,
                    "updatedAt" to serverTimestampValue()
                )
            ).await()
        } else {
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "category" to safeCategory.name,
                    "limitPaise" to limitPaise,
                    "alertThresholdPct" to safePct,
                    "monthKey" to monthKey,
                    "title" to safeTitle,
                    "budgetPeriod" to budgetPeriod.name,
                    "occasionType" to safeOccasion.name,
                    "weekKey" to safeWeekKey,
                    "dueDayOfMonth" to safeDueDay,
                    "weeklyDays" to safeWeeklyDays.takeIf { it.isNotEmpty() },
                    "reminderEnabled" to safeReminderEnabled,
                    "reminderDaysBefore" to safeReminderDays,
                    "mandatory" to mandatory,
                    "createdAt" to serverTimestampValue(),
                    "updatedAt" to serverTimestampValue()
                ).toFirestorePayload()
            ).await()
        }
    }

    private fun monthlyBudgetItemKey(category: LedgerCategory, title: String?): String {
        val cleanTitle = title?.trim()?.lowercase(java.util.Locale.US)?.replace(Regex("\\s+"), " ")
        return if (cleanTitle.isNullOrBlank() || cleanTitle == category.displayName.lowercase(java.util.Locale.US)) {
            "${category.name}::"
        } else {
            "${category.name}::$cleanTitle"
        }
    }

    private fun monthlyBudgetDocId(monthKey: String, category: LedgerCategory, title: String?): String {
        val cleanTitle = title?.trim()
        if (cleanTitle.isNullOrBlank() || cleanTitle.equals(category.displayName, ignoreCase = true)) {
            return "${monthKey}_${category.name}"
        }
        val slug = cleanTitle
            .lowercase(java.util.Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(40)
        return if (slug.isBlank()) {
            "${monthKey}_${category.name}"
        } else {
            "${monthKey}_${category.name}_$slug"
        }
    }

    data class CopyBudgetsSummary(
        val createdCount: Int,
        val updatedCount: Int,
        val skippedCount: Int
    )

    /**
     * Copies / saves user-planned monthly budget line items into targetMonthKey cleanly as-is
     * (exact item names, categories, budgeted limits, mandatory flags, due days & reminders)
     * with ZERO paid status or spent history carried over.
     * Supports multiple distinct line items inside the same category (e.g. House Rent & EB Bill under Utilities).
     */
    suspend fun savePlannedMonthlyBudgets(
        userId: String,
        targetMonthKey: String,
        items: List<com.example.ui.screens.PlannedMonthlyBudgetItem>,
        overwriteExisting: Boolean = false
    ): Result<CopyBudgetsSummary> {
        val path = "users/$userId/budgets"
        return try {
            val uid = requireUserId(userId)
            val validItems = items.filter { it.category.budgetEligible && it.limitPaise in 1L..100_000_000_000L }
            if (validItems.isEmpty()) return Result.success(CopyBudgetsSummary(0, 0, 0))

            val col = userDoc(uid).collection("budgets")
            val snap = col.whereEqualTo("monthKey", targetMonthKey).get().await()
            val existingTargetDocs = snap
                .toObjects(MonthlyBudget::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .filter { it.budgetPeriodEnum == BudgetPeriod.MONTHLY && it.monthKey == targetMonthKey }
            val existingTargetByKey = existingTargetDocs.associateBy { monthlyBudgetItemKey(it.categoryEnum, it.title) }
            val existingTargetById = existingTargetDocs.associateBy { it.id }

            val seenDocIds = mutableSetOf<String>()
            var createdCount = 0
            var updatedCount = 0
            var skippedCount = 0

            val pendingOps = mutableListOf<Pair<com.google.firebase.firestore.DocumentReference, Pair<Boolean, Map<String, Any?>>>>()

            validItems.forEach { item ->
                val safeCategory = if (item.category.budgetEligible) item.category else LedgerCategory.OTHER
                val rawTitle = item.title?.trim()?.take(80)?.takeIf { it.isNotEmpty() }
                val safeTitle = rawTitle?.takeUnless { it.equals(safeCategory.displayName, ignoreCase = true) }
                val safeDueDay = item.dueDayOfMonth?.coerceIn(1, 31)
                val safeReminderEnabled = item.reminderEnabled && safeDueDay != null
                val safeReminderDays = item.reminderDaysBefore.coerceIn(0, 14)
                val safeThreshold = item.alertThresholdPct.coerceIn(50, 100)
                val safeLimit = item.limitPaise.coerceIn(1L, 100_000_000_000L)

                val itemKey = monthlyBudgetItemKey(safeCategory, safeTitle)
                val candidateDocId = monthlyBudgetDocId(targetMonthKey, safeCategory, safeTitle)
                val existing = existingTargetByKey[itemKey] ?: existingTargetById[candidateDocId]
                if (existing != null) {
                    if (overwriteExisting) {
                        val docId = existing.id.ifBlank { monthlyBudgetDocId(targetMonthKey, safeCategory, safeTitle) }
                        if (seenDocIds.add(docId)) {
                            pendingOps.add(
                                col.document(docId) to (true to mapOf(
                                    "limitPaise" to safeLimit,
                                    "alertThresholdPct" to safeThreshold,
                                    "title" to safeTitle,
                                    "budgetPeriod" to BudgetPeriod.MONTHLY.name,
                                    "occasionType" to OccasionType.NONE.name,
                                    "dueDayOfMonth" to safeDueDay,
                                    "reminderEnabled" to safeReminderEnabled,
                                    "reminderDaysBefore" to safeReminderDays,
                                    "mandatory" to item.mandatory,
                                    "updatedAt" to serverTimestampValue()
                                ))
                            )
                            updatedCount++
                        }
                    } else {
                        skippedCount++
                    }
                } else {
                    val docId = monthlyBudgetDocId(targetMonthKey, safeCategory, safeTitle)
                    if (seenDocIds.add(docId)) {
                        pendingOps.add(
                            col.document(docId) to (false to mapOf(
                                "userId" to uid,
                                "category" to safeCategory.name,
                                "limitPaise" to safeLimit,
                                "alertThresholdPct" to safeThreshold,
                                "monthKey" to targetMonthKey,
                                "title" to safeTitle,
                                "budgetPeriod" to BudgetPeriod.MONTHLY.name,
                                "occasionType" to OccasionType.NONE.name,
                                "dueDayOfMonth" to safeDueDay,
                                "reminderEnabled" to safeReminderEnabled,
                                "reminderDaysBefore" to safeReminderDays,
                                "mandatory" to item.mandatory,
                                "createdAt" to serverTimestampValue(),
                                "updatedAt" to serverTimestampValue()
                            ).toFirestorePayload())
                        )
                        createdCount++
                    }
                }
            }

            pendingOps.chunked(200).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { (ref, pair) ->
                    val (isUpdate, data) = pair
                    if (isUpdate) {
                        batch.update(ref, data)
                    } else {
                        batch.set(ref, data)
                    }
                }
                batch.commit().await()
            }
            Result.success(CopyBudgetsSummary(createdCount, updatedCount, skippedCount))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteBudget(userId: String, budgetId: String): Result<Unit> =
        runFirestoreWrite(OperationType.DELETE, "users/$userId/budgets/$budgetId") {
            val uid = requireUserId(userId)
            userDoc(uid).collection("budgets").document(budgetId).delete().await()
        }

    suspend fun upsertBill(
        userId: String,
        billId: String?,
        title: String,
        category: LedgerCategory,
        amountPaise: Long,
        dueDayOfMonth: Int,
        weeklyDays: List<Int> = emptyList(),
        walletId: String,
        walletName: String,
        payeeUpiId: String?,
        frequency: BillFrequency,
        active: Boolean,
        reminderEnabled: Boolean = false,
        reminderDaysBefore: Int = 2,
        monthKey: String? = null
    ): Result<Unit> = runFirestoreWrite(OperationType.WRITE, "users/$userId/bills") {
        val uid = requireUserId(userId)
        val safeTitle = title.trim().take(80)
        require(safeTitle.isNotEmpty()) { "Bill title is required" }
        require(amountPaise > 0L && amountPaise <= 100_000_000_000L) { "Bill amount must be > ₹0.00" }
        val safeWeeklyDays = if (frequency == BillFrequency.WEEKLY) {
            BillFrequency.normalizeWeeklyDays(weeklyDays, dueDayOfMonth)
        } else {
            emptyList()
        }
        val safeDay = if (frequency == BillFrequency.WEEKLY) {
            safeWeeklyDays.first()
        } else {
            dueDayOfMonth.coerceIn(1, 31)
        }
        val safeUpi = payeeUpiId?.trim()?.take(80)?.takeIf { it.isNotEmpty() }
        val safeReminderDays = reminderDaysBefore.coerceIn(0, 14)
        val safeMonthKey = monthKey?.trim()?.takeIf { Regex("^\\d{4}-\\d{2}$").matches(it) }

        val col = userDoc(uid).collection("bills")
        if (billId.isNullOrBlank()) {
            val ref = col.document()
            ref.set(
                mapOf(
                    "userId" to uid,
                    "title" to safeTitle,
                    "category" to category.name,
                    "amountPaise" to amountPaise,
                    "dueDayOfMonth" to safeDay,
                    "weeklyDays" to safeWeeklyDays.takeIf { it.isNotEmpty() },
                    "walletId" to walletId,
                    "walletName" to walletName.take(50),
                    "payeeUpiId" to safeUpi,
                    "frequency" to frequency.name,
                    "monthKey" to safeMonthKey,
                    "active" to active,
                    "reminderEnabled" to reminderEnabled,
                    "reminderDaysBefore" to safeReminderDays,
                    "createdAt" to serverTimestampValue(),
                    "updatedAt" to serverTimestampValue()
                ).toFirestorePayload()
            ).await()
        } else {
            col.document(billId).update(
                mapOf(
                    "title" to safeTitle,
                    "category" to category.name,
                    "amountPaise" to amountPaise,
                    "dueDayOfMonth" to safeDay,
                    "weeklyDays" to safeWeeklyDays.takeIf { it.isNotEmpty() },
                    "walletId" to walletId,
                    "walletName" to walletName.take(50),
                    "payeeUpiId" to safeUpi,
                    "frequency" to frequency.name,
                    "monthKey" to safeMonthKey,
                    "active" to active,
                    "reminderEnabled" to reminderEnabled,
                    "reminderDaysBefore" to safeReminderDays,
                    "updatedAt" to serverTimestampValue()
                )
            ).await()
        }
    }

    suspend fun markBillPaidForMonth(
        userId: String,
        bill: RecurringBill,
        monthKey: String,
        actualPaidPaise: Long = bill.amountPaise,
        entryDateMillis: Long = System.currentTimeMillis()
    ): Result<Unit> = runFirestoreWrite(OperationType.WRITE, "users/$userId/bills/${bill.id}") {
        val uid = requireUserId(userId)
        require(actualPaidPaise in 1L..100_000_000_000L) { "Actual paid amount must be greater than ₹0.00" }
        val batch = db.batch()
        val billRef = userDoc(uid).collection("bills").document(bill.id)
        batch.update(
            billRef,
            mapOf(
                "lastPaidMonthKey" to monthKey,
                "lastActualPaidPaise" to actualPaidPaise,
                "updatedAt" to serverTimestampValue()
            )
        )
        val variancePaise = bill.amountPaise - actualPaidPaise
        val noteText = when {
            variancePaise == 0L -> "Recurring bill paid (On Budget)"
            variancePaise > 0L -> "Recurring bill paid • Budget ${com.example.domain.ContraPaiseEngine.formatInr(bill.amountPaise)}, Saved ${com.example.domain.ContraPaiseEngine.formatInr(variancePaise)}"
            else -> "Recurring bill paid • Budget ${com.example.domain.ContraPaiseEngine.formatInr(bill.amountPaise)}, Over by ${com.example.domain.ContraPaiseEngine.formatInr(-variancePaise)}"
        }.take(240)

        val entryRef = userDoc(uid).collection("entries").document()
        batch.set(
            entryRef,
            mapOf(
                "userId" to uid,
                "title" to "${bill.title} ($monthKey)".take(100),
                "entryType" to EntryType.DEBIT_SELAVU.name,
                "amountPaise" to actualPaidPaise,
                "category" to bill.category,
                "walletId" to bill.walletId,
                "walletName" to bill.walletName.take(50),
                "contraDirection" to ContraDirection.NONE.name,
                "settlementStatus" to SettlementStatus.SETTLED.name,
                "note" to noteText,
                "entryDateMillis" to entryDateMillis,
                "createdAt" to serverTimestampValue(),
                "updatedAt" to serverTimestampValue()
            ).toFirestorePayload()
        )
        batch.commit().await()
    }

    /**
     * Records a daily running expense (e.g., Newspaper, Daily Milk, Tea) as a real LedgerEntry
     * linked via budgetId = "daily_${bill.id}". Intentionally does NOT set lastPaidMonthKey
     * so daily expenses can never be locked as "Paid" and always track Spent vs Remaining.
     */
    suspend fun recordDailyExpenseSpend(
        userId: String,
        bill: RecurringBill,
        spendPaise: Long,
        note: String? = null
    ): Result<Unit> = runFirestoreWrite(OperationType.WRITE, "users/$userId/entries") {
        val uid = requireUserId(userId)
        require(spendPaise in 1L..100_000_000_000L) { "Daily spend must be greater than ₹0.00" }
        val safeNote = note?.trim()?.takeIf { it.isNotEmpty() }?.take(240)
            ?: "Daily running expense (${bill.title})"
        val entryRef = userDoc(uid).collection("entries").document()
        entryRef.set(
            mapOf(
                "userId" to uid,
                "title" to bill.title.take(100),
                "entryType" to EntryType.DEBIT_SELAVU.name,
                "amountPaise" to spendPaise,
                "category" to bill.category,
                "walletId" to bill.walletId,
                "walletName" to bill.walletName.take(50),
                "contraDirection" to ContraDirection.NONE.name,
                "settlementStatus" to SettlementStatus.SETTLED.name,
                "budgetId" to "daily_${bill.id}".take(128),
                "budgetTitle" to bill.title.take(80),
                "note" to safeNote,
                "entryDateMillis" to System.currentTimeMillis(),
                "createdAt" to serverTimestampValue(),
                "updatedAt" to serverTimestampValue()
            ).toFirestorePayload()
        ).await()
    }

    data class ImportBillsSummary(
        val createdCount: Int,
        val updatedCount: Int,
        val skippedDuplicates: Int
    )

    /**
     * Duplicate-safe recurring bill importer:
     *  - Matches existing bills by normalized (title, frequency).
     *  - Skips exact duplicates (same budget, due day, category, UPI) instead of duplicating them.
     *  - Updates existing bills in-place when budget or schedule changed (preserving payment history).
     *  - Creates new documents only for genuinely new recurring items.
     */
    suspend fun importRecurringBillsBatch(
        userId: String,
        rows: List<com.example.domain.ParsedRecurringBillRow>,
        wallet: AccountWallet,
        targetMonthKey: String,
        currentMonthKey: String = targetMonthKey
    ): Result<ImportBillsSummary> {
        val path = "users/$userId/bills"
        return try {
            val uid = requireUserId(userId)
            val validRows = rows.filter { it.title.isNotBlank() && it.budgetPaise in 1L..100_000_000_000L }
            require(validRows.isNotEmpty()) { "No valid recurring expenses selected for import" }
            val safeMonthKey = targetMonthKey.trim().takeIf { Regex("^\\d{4}-\\d{2}$").matches(it) } ?: currentMonthKey

            fun normKey(title: String, freq: BillFrequency): String =
                "${title.trim().lowercase().replace(Regex("\\s+"), " ")}|${freq.name}"

            val col = userDoc(uid).collection("bills")
            val existingBills = col.get().await()
                .toObjects(RecurringBill::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .filter { it.belongsToMonth(safeMonthKey, currentMonthKey) }
            val existingByKey = existingBills.associateBy { normKey(it.title, it.frequencyEnum) }.toMutableMap()

            // Deduplicate within the uploaded file itself (keep last occurrence if repeated in same file)
            val dedupedIncoming = LinkedHashMap<String, com.example.domain.ParsedRecurringBillRow>()
            var skippedDuplicates = 0
            validRows.forEach { row ->
                val key = normKey(row.title, row.frequency)
                if (dedupedIncoming.containsKey(key)) {
                    skippedDuplicates++
                }
                dedupedIncoming[key] = row
            }

            data class WriteOp(val existingId: String?, val row: com.example.domain.ParsedRecurringBillRow)
            val ops = mutableListOf<WriteOp>()
            var createdCount = 0
            var updatedCount = 0

            dedupedIncoming.forEach { (key, row) ->
                val safeCategory = if (row.category.budgetEligible) row.category else LedgerCategory.OTHER
                val safeWeeklyDays = if (row.frequency == BillFrequency.WEEKLY) {
                    BillFrequency.normalizeWeeklyDays(row.weeklyDays, row.dueDay)
                } else emptyList()
                val safeDueDay = if (row.frequency == BillFrequency.WEEKLY) {
                    safeWeeklyDays.first()
                } else {
                    row.dueDay.coerceIn(1, 31)
                }
                val safeUpi = row.payeeUpiId?.trim()?.take(80)?.takeIf { it.isNotEmpty() }
                val existing = existingByKey[key]
                if (existing != null) {
                    val isExactDuplicate = existing.amountPaise == row.budgetPaise &&
                        existing.dueDayOfMonth == safeDueDay &&
                        existing.effectiveWeeklyDays == safeWeeklyDays &&
                        existing.category == safeCategory.name &&
                        existing.monthKey == safeMonthKey &&
                        (existing.payeeUpiId ?: "") == (safeUpi ?: "")
                    if (isExactDuplicate) {
                        skippedDuplicates++
                    } else {
                        ops.add(WriteOp(existing.id, row))
                        updatedCount++
                    }
                } else {
                    ops.add(WriteOp(null, row))
                    createdCount++
                }
            }

            ops.chunked(150).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { op ->
                    val row = op.row
                    val safeCategory = if (row.category.budgetEligible) row.category else LedgerCategory.OTHER
                    val safeWeeklyDays = if (row.frequency == BillFrequency.WEEKLY) {
                        BillFrequency.normalizeWeeklyDays(row.weeklyDays, row.dueDay)
                    } else emptyList()
                    val safeDueDay = if (row.frequency == BillFrequency.WEEKLY) {
                        safeWeeklyDays.first()
                    } else {
                        row.dueDay.coerceIn(1, 31)
                    }
                    val safeUpi = row.payeeUpiId?.trim()?.take(80)?.takeIf { it.isNotEmpty() }
                    if (op.existingId != null) {
                        val ref = col.document(op.existingId)
                        batch.update(
                            ref,
                            mapOf(
                                "title" to row.title.trim().take(80),
                                "category" to safeCategory.name,
                                "amountPaise" to row.budgetPaise,
                                "dueDayOfMonth" to safeDueDay,
                                "weeklyDays" to safeWeeklyDays.takeIf { it.isNotEmpty() },
                                "walletId" to wallet.id,
                                "walletName" to wallet.name.take(50),
                                "payeeUpiId" to safeUpi,
                                "frequency" to row.frequency.name,
                                "monthKey" to safeMonthKey,
                                "active" to true,
                                "updatedAt" to serverTimestampValue()
                            )
                        )
                    } else {
                        val ref = col.document()
                        batch.set(
                            ref,
                            mapOf(
                                "userId" to uid,
                                "title" to row.title.trim().take(80),
                                "category" to safeCategory.name,
                                "amountPaise" to row.budgetPaise,
                                "dueDayOfMonth" to safeDueDay,
                                "weeklyDays" to safeWeeklyDays.takeIf { it.isNotEmpty() },
                                "walletId" to wallet.id,
                                "walletName" to wallet.name.take(50),
                                "payeeUpiId" to safeUpi,
                                "frequency" to row.frequency.name,
                                "monthKey" to safeMonthKey,
                                "active" to true,
                                "createdAt" to serverTimestampValue(),
                                "updatedAt" to serverTimestampValue()
                            ).toFirestorePayload()
                        )
                    }
                }
                batch.commit().await()
            }

            Result.success(ImportBillsSummary(createdCount, updatedCount, skippedDuplicates))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteBill(userId: String, billId: String): Result<Unit> =
        runFirestoreWrite(OperationType.DELETE, "users/$userId/bills/$billId") {
            val uid = requireUserId(userId)
            userDoc(uid).collection("bills").document(billId).delete().await()
        }

    // ==================== SHARED GROUPS & INVITES ====================

    private fun groupExpensesCol(groupId: String, accessToken: String) =
        db.collection("groups")
            .document(groupId)
            .collection("vaults")
            .document(accessToken)
            .collection("expenses")

    fun observeGroups(userId: String): Flow<List<SharedGroup>> = flow {
        val uid = requireUserId(userId)
        val path = "groups"
        emitAll(
            db.collection("groups")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(SharedGroup::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt?.seconds ?: 0L }
                }
                .catch { error -> logFlowError(error, OperationType.LIST, path, uid); throw error }
        )
    }

    fun observeGroupExpenses(userId: String, group: SharedGroup): Flow<List<GroupExpense>> = flow {
        val uid = requireUserId(userId)
        val token = group.accessToken
        if (token.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "groups/${group.id}/vaults/$token/expenses"
        emitAll(
            groupExpensesCol(group.id, token)
                .whereEqualTo("accessToken", token)
                .snapshots()
                .map { snap ->
                    snap.toObjects(GroupExpense::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.expenseDateMillis }
                }
                .catch { error -> logFlowError(error, OperationType.LIST, path, uid); throw error }
        )
    }

    suspend fun createGroupWithInvite(
        userId: String,
        name: String,
        groupType: GroupType,
        description: String?,
        creatorName: String,
        creatorUpiId: String?
    ): Result<SharedGroup> {
        val path = "groups"
        return try {
            val uid = requireUserId(userId)
            val safeName = name.trim().take(60)
            require(safeName.isNotEmpty()) { "Group name is required" }
            val safeDesc = description?.trim()?.take(160)?.takeIf { it.isNotEmpty() }
            val safeCreator = creatorName.trim().ifBlank { "ContraPay User" }.take(80)
            val safeUpi = creatorUpiId?.trim()?.take(80)?.takeIf { it.isNotEmpty() }

            var inviteCode = com.example.domain.ContraPaiseEngine.generateInviteCode()
            repeat(3) {
                val existingInvite = db.collection("groupInvites").document(inviteCode).get().await()
                if (!existingInvite.exists()) return@repeat
                inviteCode = com.example.domain.ContraPaiseEngine.generateInviteCode()
            }
            val accessToken = com.example.domain.ContraPaiseEngine.generateVaultAccessToken()

            val groupRef = db.collection("groups").document()
            val inviteRef = db.collection("groupInvites").document(inviteCode)
            val memberNames = mapOf(uid to safeCreator)
            val memberUpis = if (safeUpi != null) mapOf(uid to safeUpi) else emptyMap()

            val batch = db.batch()
            batch.set(
                groupRef,
                mapOf(
                    "name" to safeName,
                    "groupType" to groupType.name,
                    "description" to safeDesc,
                    "inviteCode" to inviteCode,
                    "accessToken" to accessToken,
                    "createdBy" to uid,
                    "memberUids" to listOf(uid),
                    "memberNames" to memberNames,
                    "memberUpis" to memberUpis,
                    "archived" to false,
                    "createdAt" to serverTimestampValue(),
                    "updatedAt" to serverTimestampValue()
                ).toFirestorePayload()
            )
            batch.set(
                inviteRef,
                mapOf(
                    "groupId" to groupRef.id,
                    "groupName" to safeName,
                    "groupType" to groupType.name,
                    "createdBy" to uid,
                    "creatorName" to safeCreator,
                    "active" to true,
                    "createdAt" to serverTimestampValue(),
                    "updatedAt" to serverTimestampValue()
                ).toFirestorePayload()
            )
            batch.commit().await()

            Result.success(
                SharedGroup(
                    id = groupRef.id,
                    name = safeName,
                    groupType = groupType.name,
                    description = safeDesc,
                    inviteCode = inviteCode,
                    accessToken = accessToken,
                    createdBy = uid,
                    memberUids = listOf(uid),
                    memberNames = memberNames,
                    memberUpis = memberUpis,
                    archived = false
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    /**
     * Joins a new group OR re-joins an archived/previously left group via Invite Code.
     * Automatically sets archived = false so all historical expense & settlement logs appear immediately.
     */
    suspend fun joinGroupByInviteCode(
        userId: String,
        rawCode: String,
        joinerName: String,
        joinerUpiId: String?
    ): Result<String> {
        val code = rawCode.trim().uppercase().filter { it.isLetterOrDigit() }
        val path = "groupInvites/$code"
        return try {
            val uid = requireUserId(userId)
            require(code.length in 6..12) { "Enter a valid 6-character invite code" }
            val inviteSnap = db.collection("groupInvites").document(code).get().await()
            if (!inviteSnap.exists()) {
                return Result.failure(IllegalArgumentException("Invite code '$code' was not found"))
            }
            val invite = inviteSnap.toObject(GroupInvite::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.failure(IllegalStateException("Invalid invite record"))
            if (!invite.active) {
                return Result.failure(IllegalStateException("This invite code is no longer active"))
            }

            val groupRef = db.collection("groups").document(invite.groupId)
            val safeName = joinerName.trim().ifBlank { "Member" }.take(80)
            val safeUpi = joinerUpiId?.trim()?.take(80)?.takeIf { it.isNotEmpty() }

            val updateMap = mutableMapOf<String, Any>(
                "memberUids" to com.google.firebase.firestore.FieldValue.arrayUnion(uid),
                "memberNames.$uid" to safeName,
                "archived" to false,
                "updatedAt" to serverTimestampValue()
            )
            if (safeUpi != null) {
                updateMap["memberUpis.$uid"] = safeUpi
            }
            groupRef.update(updateMap).await()
            Result.success(invite.groupName)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun addGroupExpense(
        userId: String,
        group: SharedGroup,
        title: String,
        amountPaise: Long,
        category: LedgerCategory,
        paidByUid: String,
        participantUids: List<String>,
        note: String?,
        expenseDateMillis: Long
    ): Result<Unit> = runFirestoreWrite(OperationType.CREATE, "groups/${group.id}/vaults/${group.accessToken}/expenses") {
        val uid = requireUserId(userId)
        val safeTitle = title.trim().take(100)
        require(safeTitle.isNotEmpty()) { "Expense title is required" }
        require(amountPaise > 0L && amountPaise <= 100_000_000_000L) { "Amount must be greater than ₹0.00" }
        val participants = participantUids.distinct().ifEmpty { group.memberUids }
        require(participants.isNotEmpty()) { "Select at least one member to split with" }
        val splitMap = com.example.domain.ContraPaiseEngine.equalSplitPaise(amountPaise, participants)
        val paidByName = group.memberNames[paidByUid]?.takeIf { it.isNotBlank() } ?: "Member"

        val ref = groupExpensesCol(group.id, group.accessToken).document()
        ref.set(
            mapOf(
                "groupId" to group.id,
                "accessToken" to group.accessToken,
                "title" to safeTitle,
                "expenseKind" to GroupExpenseKind.EXPENSE.name,
                "amountPaise" to amountPaise,
                "category" to category.name,
                "paidByUid" to paidByUid,
                "paidByName" to paidByName.take(80),
                "participantUids" to participants,
                "splitPaiseByUid" to splitMap,
                "settlementStatus" to SettlementStatus.NONE.name,
                "note" to note?.trim()?.takeIf { it.isNotEmpty() }?.take(240),
                "createdBy" to uid,
                "expenseDateMillis" to expenseDateMillis.coerceAtLeast(1L),
                "createdAt" to serverTimestampValue(),
                "updatedAt" to serverTimestampValue()
            ).toFirestorePayload()
        ).await()
    }

    /**
     * Any active group member can edit & modify an existing group expense or settlement request.
     */
    suspend fun updateGroupExpense(
        userId: String,
        group: SharedGroup,
        expenseId: String,
        title: String,
        expenseKind: GroupExpenseKind,
        amountPaise: Long,
        category: LedgerCategory,
        paidByUid: String,
        participantUids: List<String>,
        settlementStatus: SettlementStatus,
        note: String?,
        expenseDateMillis: Long
    ): Result<Unit> = runFirestoreWrite(OperationType.UPDATE, "groups/${group.id}/vaults/${group.accessToken}/expenses/$expenseId") {
        requireUserId(userId)
        require(expenseId.isNotBlank()) { "Expense ID required" }
        val safeTitle = title.trim().take(100)
        require(safeTitle.isNotEmpty()) { "Title is required" }
        require(amountPaise > 0L && amountPaise <= 100_000_000_000L) { "Amount must be greater than ₹0.00" }
        val participants = participantUids.distinct().ifEmpty { group.memberUids }
        val splitMap = com.example.domain.ContraPaiseEngine.equalSplitPaise(amountPaise, participants)
        val paidByName = group.memberNames[paidByUid]?.takeIf { it.isNotBlank() } ?: "Member"

        groupExpensesCol(group.id, group.accessToken).document(expenseId).update(
            mapOf(
                "title" to safeTitle,
                "expenseKind" to expenseKind.name,
                "amountPaise" to amountPaise,
                "category" to category.name,
                "paidByUid" to paidByUid,
                "paidByName" to paidByName.take(80),
                "participantUids" to participants,
                "splitPaiseByUid" to splitMap,
                "settlementStatus" to settlementStatus.name,
                "note" to note?.trim()?.takeIf { it.isNotEmpty() }?.take(240),
                "expenseDateMillis" to expenseDateMillis.coerceAtLeast(1L),
                "updatedAt" to serverTimestampValue()
            )
        ).await()
    }

    suspend fun recordGroupSettlement(
        userId: String,
        group: SharedGroup,
        fromUid: String,
        fromName: String,
        toUid: String,
        toName: String,
        amountPaise: Long,
        status: SettlementStatus,
        note: String?
    ): Result<Unit> = runFirestoreWrite(OperationType.CREATE, "groups/${group.id}/vaults/${group.accessToken}/expenses") {
        val uid = requireUserId(userId)
        require(amountPaise > 0L && amountPaise <= 100_000_000_000L) { "Settlement amount must be > ₹0.00" }
        val ref = groupExpensesCol(group.id, group.accessToken).document()
        val label = if (status == SettlementStatus.SETTLED) "Group Settle" else "Settlement Request"
        ref.set(
            mapOf(
                "groupId" to group.id,
                "accessToken" to group.accessToken,
                "title" to "$fromName → $toName ($label)".take(100),
                "expenseKind" to GroupExpenseKind.SETTLEMENT.name,
                "amountPaise" to amountPaise,
                "category" to LedgerCategory.CONTRA_IOU.name,
                "paidByUid" to fromUid,
                "paidByName" to fromName.take(80),
                "participantUids" to listOf(toUid),
                "splitPaiseByUid" to mapOf(toUid to amountPaise),
                "settlementStatus" to status.name,
                "note" to (note?.trim()?.takeIf { it.isNotEmpty() } ?: "Group settlement"),
                "createdBy" to uid,
                "expenseDateMillis" to System.currentTimeMillis(),
                "createdAt" to serverTimestampValue(),
                "updatedAt" to serverTimestampValue()
            ).toFirestorePayload()
        ).await()
    }

    suspend fun confirmGroupSettlementExpense(
        userId: String,
        group: SharedGroup,
        expenseId: String
    ): Result<Unit> = runFirestoreWrite(OperationType.UPDATE, "groups/${group.id}/vaults/${group.accessToken}/expenses/$expenseId") {
        requireUserId(userId)
        groupExpensesCol(group.id, group.accessToken).document(expenseId).update(
            mapOf(
                "settlementStatus" to SettlementStatus.SETTLED.name,
                "note" to "Payment confirmed & settled",
                "updatedAt" to serverTimestampValue()
            )
        ).await()
    }

    /**
     * Any active group member can delete an expense or settlement request from the group.
     */
    suspend fun deleteGroupExpense(
        userId: String,
        group: SharedGroup,
        expenseId: String
    ): Result<Unit> = runFirestoreWrite(OperationType.DELETE, "groups/${group.id}/vaults/${group.accessToken}/expenses/$expenseId") {
        requireUserId(userId)
        groupExpensesCol(group.id, group.accessToken).document(expenseId).delete().await()
    }

    /**
     * Soft-deletes (archives) the group ONLY when it has exactly 1 member, preserving all historical
     * group and expense logs in Firestore so anyone who rejoins with the invite code sees all logs.
     */
    suspend fun archiveSoloGroup(
        userId: String,
        group: SharedGroup
    ): Result<Unit> = runFirestoreWrite(OperationType.UPDATE, "groups/${group.id}") {
        requireUserId(userId)
        require(group.memberUids.size == 1) {
            "Delete group is only allowed when the group has 1 member. Leave the group instead."
        }
        db.collection("groups").document(group.id).update(
            mapOf(
                "archived" to true,
                "updatedAt" to serverTimestampValue()
            )
        ).await()
    }

    /**
     * Removes current user from a multi-member group (>= 2 members) while preserving all logs
     * for remaining members and for future rejoin.
     */
    suspend fun leaveGroup(
        userId: String,
        group: SharedGroup
    ): Result<Unit> = runFirestoreWrite(OperationType.UPDATE, "groups/${group.id}") {
        val uid = requireUserId(userId)
        require(group.memberUids.size >= 2) {
            "You are the only member. Use Delete Group to archive while preserving logs."
        }
        val remainingUids = group.memberUids.filter { it != uid }
        val remainingNames = group.memberNames.filterKeys { it != uid }
        val remainingUpis = group.memberUpis.filterKeys { it != uid }
        db.collection("groups").document(group.id).update(
            mapOf(
                "memberUids" to remainingUids,
                "memberNames" to remainingNames,
                "memberUpis" to remainingUpis,
                "updatedAt" to serverTimestampValue()
            )
        ).await()
    }

    fun observeFeedback(userId: String): Flow<List<UserFeedback>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/feedback"
        emitAll(
            userDoc(uid).collection("feedback").snapshots()
                .map { snap ->
                    snap.toObjects(UserFeedback::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: Long.MAX_VALUE }
                }
                .catch { error -> logFlowError(error, OperationType.LIST, path, uid); emit(emptyList()) }
        )
    }

    suspend fun submitFeedback(
        userId: String,
        category: FeedbackCategory,
        rating: Int,
        subject: String,
        message: String,
        appVersion: String
    ): Result<Unit> = runFirestoreWrite(OperationType.CREATE, "users/$userId/feedback") {
        val uid = requireUserId(userId)
        val safeSubject = subject.trim().take(100)
        val safeMessage = message.trim().take(1000)
        require(safeSubject.isNotEmpty()) { "Please enter a short subject" }
        require(safeMessage.isNotEmpty()) { "Please enter your feedback message" }
        val safeRating = rating.coerceIn(1, 5)
        val safeVersion = appVersion.trim().ifBlank { "1.7.0" }.take(30)

        val ref = userDoc(uid).collection("feedback").document()
        ref.set(
            mapOf(
                "userId" to uid,
                "category" to category.name,
                "rating" to safeRating,
                "subject" to safeSubject,
                "message" to safeMessage,
                "appVersion" to safeVersion,
                "createdAt" to serverTimestampValue()
            ).toFirestorePayload()
        ).await()
    }

    suspend fun deleteFeedback(userId: String, feedbackId: String): Result<Unit> =
        runFirestoreWrite(OperationType.DELETE, "users/$userId/feedback/$feedbackId") {
            val uid = requireUserId(userId)
            require(feedbackId.isNotBlank()) { "Feedback ID required" }
            userDoc(uid).collection("feedback").document(feedbackId).delete().await()
        }

    suspend fun getAdminConfig(): Result<AdminConfig?> = try {
        val snap = db.collection("adminConfig").document("primary").get().await()
        if (snap.exists()) {
            Result.success(snap.toObject(AdminConfig::class.java))
        } else {
            Result.success(null)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.GET, "adminConfig/primary")
        Result.failure(e)
    }

    suspend fun saveAdminConfig(
        adminUid: String,
        adminEmail: String,
        passcodeSalt: String,
        passcodeHash: String
    ): Result<Unit> = runFirestoreWrite(OperationType.WRITE, "adminConfig/primary") {
        val uid = requireUserId(adminUid)
        val normalizedEmail = adminEmail.trim().lowercase()
        require(AdminAuthHelper.isAdminEmail(normalizedEmail)) { "Unauthorized admin account" }
        require(passcodeSalt.length in 16..64) { "Invalid passcode salt" }
        require(passcodeHash.length == 64) { "Invalid passcode hash" }

        db.collection("adminConfig").document("primary").set(
            mapOf(
                "adminUid" to uid,
                "adminEmail" to normalizedEmail,
                "passcodeSalt" to passcodeSalt,
                "passcodeHash" to passcodeHash,
                "updatedAt" to serverTimestampValue()
            ).toFirestorePayload()
        ).await()
    }

    private suspend fun runFirestoreWrite(
        op: OperationType,
        path: String,
        block: suspend () -> Unit
    ): Result<Unit> {
        return try {
            block()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, op, path)
            Result.failure(e)
        }
    }
}
