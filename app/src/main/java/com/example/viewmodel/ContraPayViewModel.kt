package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.AccountWallet
import com.example.data.AppLanguage
import com.example.data.BillFrequency
import com.example.data.BudgetPeriod
import com.example.data.ContraContact
import com.example.data.ContraDirection
import com.example.data.ContraPayRepository
import com.example.data.CopyPersona
import com.example.data.EntryType
import com.example.data.FeedbackCategory
import com.example.data.GroupExpense
import com.example.data.GroupExpenseKind
import com.example.data.GroupType
import com.example.data.LedgerCategory
import com.example.data.LedgerEntry
import com.example.data.MonthlyBudget
import com.example.data.OccasionType
import com.example.data.RecurringBill
import com.example.data.SettlementStatus
import com.example.data.SharedGroup
import com.example.data.ThemePreferencesStore
import com.example.data.UserFeedback
import com.example.data.UserProfile
import com.example.data.WalletType
import com.example.domain.ContactContraSummary
import com.example.domain.ContraPaiseEngine
import com.example.domain.NetPositionSummary
import com.example.domain.WalletBalanceSummary
import com.example.ui.theme.ActiveThemeConfig
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

data class CategoryBudgetProgress(
    val budget: MonthlyBudget,
    val spentPaise: Long
) {
    val remainingPaise: Long
        get() = budget.limitPaise - spentPaise

    val percentUsed: Int
        get() = if (budget.limitPaise <= 0L) 0
        else ((spentPaise * 100L) / budget.limitPaise).toInt().coerceAtLeast(0)
}

data class TemplateImportUiState(
    val isLoading: Boolean = false,
    val rows: List<com.example.domain.ParsedRecurringBillRow> = emptyList(),
    val sourceLabel: String? = null,
    val statusText: String? = null,
    val errorText: String? = null,
    val revision: Int = 0
)

data class StatementImportUiState(
    val isAnalyzing: Boolean = false,
    val isImporting: Boolean = false,
    val summary: com.example.domain.StatementAnalysisSummary? = null,
    val statusText: String? = null,
    val errorText: String? = null
)

data class ContraDashboardData(
    val profile: UserProfile?,
    val wallets: List<WalletBalanceSummary>,
    val contacts: List<ContraContact>,
    val contraSummaries: List<ContactContraSummary>,
    val entries: List<LedgerEntry>,
    val budgets: List<CategoryBudgetProgress>,
    val bills: List<RecurringBill>,
    val dailyBillSpentPaise: Map<String, Long>,
    val groups: List<SharedGroup>,
    val archivedGroups: List<SharedGroup>,
    val netPosition: NetPositionSummary,
    val currentMonthKey: String
)

class ContraPayViewModel(
    private val repository: ContraPayRepository,
    private val themeStore: ThemePreferencesStore,
    val currentUserId: String,
    private val defaultDisplayName: String
) : ViewModel() {

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _selectedGroupId = MutableStateFlow<String?>(null)
    val selectedGroupId: StateFlow<String?> = _selectedGroupId.asStateFlow()

    private val _templateImportState = MutableStateFlow(TemplateImportUiState())
    val templateImportState: StateFlow<TemplateImportUiState> = _templateImportState.asStateFlow()

    private val _statementImportState = MutableStateFlow(StatementImportUiState())
    val statementImportState: StateFlow<StatementImportUiState> = _statementImportState.asStateFlow()

    private val syncRestartTrigger = MutableStateFlow(0)
    private val _listenersActive = MutableStateFlow(true)

    val themeConfig: StateFlow<ActiveThemeConfig> = themeStore.themeConfigFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = ActiveThemeConfig()
        )

    private val currentMonthStartMillis: Long
    val currentMonthKey: String

    init {
        val cal = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        currentMonthStartMillis = cal.timeInMillis
        currentMonthKey = SimpleDateFormat("yyyy-MM", Locale.US).format(Date())

        initializeAccountAsync()
    }

    private fun initializeAccountAsync() {
        viewModelScope.launch {
            if (!repository.isSignedInAs(currentUserId)) return@launch
            val firstAttempt = repository.ensureUserInitialized(currentUserId, defaultDisplayName)
            if (firstAttempt.isFailure && repository.isSignedInAs(currentUserId)) {
                repository.refreshAuthToken()
                delay(350L)
                repository.ensureUserInitialized(currentUserId, defaultDisplayName)
                    .onFailure { e ->
                        Log.w(TAG, "Starter setup warning: ${e.message}")
                    }
            }
        }
    }

    fun stopListenersForSignOut() {
        _listenersActive.value = false
    }

    fun retrySync() {
        viewModelScope.launch {
            _listenersActive.value = true
            if (repository.isSignedInAs(currentUserId)) {
                repository.refreshAuthToken()
            }
            syncRestartTrigger.value = syncRestartTrigger.value + 1
            initializeAccountAsync()
        }
    }

    private data class CoreCollections(
        val profile: UserProfile?,
        val wallets: List<AccountWallet>,
        val contacts: List<ContraContact>,
        val entries: List<LedgerEntry>
    )

    private val coreFlow = combine(
        repository.observeProfile(currentUserId),
        repository.observeWallets(currentUserId),
        repository.observeContacts(currentUserId),
        repository.observeEntries(currentUserId)
    ) { profile, wallets, contacts, entries ->
        CoreCollections(profile, wallets, contacts, entries)
    }

    private val allGroupsFlow = repository.observeGroups(currentUserId)
        .onStart { emit(emptyList()) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Groups sync warning: ${error.message}")
            emit(emptyList())
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    val dashboardState: StateFlow<UiState<ContraDashboardData>> = combine(
        syncRestartTrigger,
        _listenersActive
    ) { _, active -> active }
        .flatMapLatest { active ->
            if (!active) {
                kotlinx.coroutines.flow.emptyFlow()
            } else combine(
                coreFlow,
                repository.observeBudgets(currentUserId),
                repository.observeBills(currentUserId),
                allGroupsFlow
            ) { core, budgets, bills, allGroups ->
                val walletSummaries = ContraPaiseEngine.computeWalletBalances(core.wallets, core.entries)
                val contraSummaries = ContraPaiseEngine.computeContraSummaries(core.contacts, core.entries)
                val netPosition = ContraPaiseEngine.computeNetPosition(
                    walletSummaries = walletSummaries,
                    contraSummaries = contraSummaries,
                    entries = core.entries,
                    currentMonthStartMillis = currentMonthStartMillis
                )

                val monthFmt = SimpleDateFormat("yyyy-MM", Locale.US)
                val currentWeek = BillFrequency.currentWeekKey()
                val debitEntries = core.entries.filter { it.entryTypeEnum == EntryType.DEBIT_SELAVU }

                // Group monthly budgets by (monthKey, category) so multiple itemized lines (e.g. Rent & EB Bill)
                // NEVER double-count unlinked debit entries in the same category!
                val monthlyByMonthAndCat = budgets
                    .filter { it.budgetPeriodEnum == BudgetPeriod.MONTHLY }
                    .groupBy { it.monthKey to it.category }

                val budgetProgress = budgets
                    .map { b ->
                        val spent = when (b.budgetPeriodEnum) {
                            BudgetPeriod.MONTHLY -> {
                                val siblings = monthlyByMonthAndCat[b.monthKey to b.category].orEmpty()
                                val hasMultipleInCat = siblings.size > 1
                                val ownTitleLower = b.title?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotEmpty() }
                                val titledSiblings = siblings.mapNotNull { sib ->
                                    sib.title?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotEmpty() }?.let { sib.id to it }
                                }
                                debitEntries
                                    .filter { entry ->
                                        if (monthFmt.format(Date(entry.entryDateMillis)) != b.monthKey) return@filter false
                                        // 1. Explicitly linked to this exact budget line item
                                        if (entry.budgetId == b.id) return@filter true
                                        // 2. Linked to a different budget item -> never count here
                                        val isUnlinked = entry.budgetId.isNullOrBlank() || entry.budgetId.startsWith("daily_")
                                        if (!isUnlinked || entry.category != b.category) return@filter false
                                        // 3. Single budget for this (month, category) -> count all unlinked spend in this category
                                        if (!hasMultipleInCat) return@filter true
                                        // 4. Multiple itemized budgets in same (month, category): match by title or untitled fallback
                                        val entryTitleLower = entry.title.trim().lowercase(Locale.US)
                                        if (ownTitleLower != null) {
                                            entryTitleLower.contains(ownTitleLower) || ownTitleLower.contains(entryTitleLower)
                                        } else {
                                            // Catch-all untitled category budget only absorbs entries that don't match any titled sibling
                                            titledSiblings.none { (_, sibTitle) ->
                                                entryTitleLower.contains(sibTitle) || sibTitle.contains(entryTitleLower)
                                            }
                                        }
                                    }
                                    .sumOf { it.amountPaise }
                            }
                            BudgetPeriod.WEEKLY -> {
                                val targetWeek = b.weekKey?.takeIf { it.isNotBlank() } ?: currentWeek
                                debitEntries
                                    .filter { entry ->
                                        entry.budgetId == b.id ||
                                            ((entry.budgetId.isNullOrBlank() || entry.budgetId.startsWith("daily_")) &&
                                                BillFrequency.weekKeyForMillis(entry.entryDateMillis) == targetWeek &&
                                                entry.category == b.category)
                                    }
                                    .sumOf { it.amountPaise }
                            }
                            BudgetPeriod.OCCASION -> debitEntries
                                .filter { entry -> entry.budgetId == b.id }
                                .sumOf { it.amountPaise }
                        }
                        CategoryBudgetProgress(
                            budget = b,
                            spentPaise = spent
                        )
                    }
                    .sortedWith(
                        compareByDescending<CategoryBudgetProgress> { it.budget.mandatory }
                            .thenByDescending { it.percentUsed }
                            .thenBy { it.budget.displayTitle.lowercase(Locale.US) }
                    )

                val dailyBillSpentMap: Map<String, Long> = bills
                    .filter { it.frequencyEnum == BillFrequency.DAILY }
                    .associate { bill ->
                        val tag = "daily_${bill.id}"
                        val billMonth = bill.effectiveMonthKey(currentMonthKey)
                        val spentInMonth = debitEntries
                            .filter { entry ->
                                entry.budgetId == tag &&
                                    monthFmt.format(Date(entry.entryDateMillis)) == billMonth
                            }
                            .sumOf { it.amountPaise }
                        bill.id to spentInMonth
                    }

                val activeGroups = allGroups.filter { !it.archived }
                val archivedGroups = allGroups.filter { it.archived }

                UiState.Success(
                    ContraDashboardData(
                        profile = core.profile,
                        wallets = walletSummaries,
                        contacts = core.contacts,
                        contraSummaries = contraSummaries,
                        entries = core.entries,
                        budgets = budgetProgress,
                        bills = bills,
                        dailyBillSpentPaise = dailyBillSpentMap,
                        groups = activeGroups,
                        archivedGroups = archivedGroups,
                        netPosition = netPosition,
                        currentMonthKey = currentMonthKey
                    )
                ) as UiState<ContraDashboardData>
            }
                .retryWhen { cause, attempt ->
                    val firestoreError = generateSequence(cause) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    val isPermissionTransient = firestoreError?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
                        firestoreError?.code == FirebaseFirestoreException.Code.UNAUTHENTICATED
                    if (isPermissionTransient && attempt < 3 && repository.isSignedInAs(currentUserId)) {
                        Log.w(TAG, "Refreshing auth token and retrying ledger sync (attempt ${attempt + 1})")
                        repository.refreshAuthToken()
                        delay(350L * (attempt + 1))
                        true
                    } else {
                        false
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    if (!repository.isSignedInAs(currentUserId) || !_listenersActive.value) {
                        // User signed out mid-stream: never latch stale PERMISSION_DENIED into ViewModel state
                    } else {
                        val rootError = firestoreError ?: error
                        Log.w(TAG, "Error observing ContraPay ledger", rootError)
                        emit(UiState.Error(rootError.message ?: "Failed to sync ContraPay ledger"))
                    }
                }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 15_000L, replayExpirationMillis = Long.MAX_VALUE),
            initialValue = UiState.Loading
        )

    @OptIn(ExperimentalCoroutinesApi::class)
    val selectedGroupExpenses: StateFlow<List<GroupExpense>> = combine(
        _selectedGroupId,
        _listenersActive,
        dashboardState.map { state ->
            val data = (state as? UiState.Success)?.data
            (data?.groups.orEmpty() + data?.archivedGroups.orEmpty())
        }
    ) { groupId, active, groups ->
        if (!active) null else groups.firstOrNull { it.id == groupId }
    }
        .distinctUntilChanged { old, new -> old?.id == new?.id && old?.accessToken == new?.accessToken }
        .flatMapLatest { group ->
            if (group == null || group.accessToken.isBlank()) {
                flowOf(emptyList())
            } else {
                repository.observeGroupExpenses(currentUserId, group)
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        Log.w(TAG, "Group expenses sync warning: ${error.message}")
                        emit(emptyList())
                    }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 15_000L, replayExpirationMillis = Long.MAX_VALUE),
            initialValue = emptyList()
        )

    fun clearToast() {
        _toastMessage.value = null
    }

    fun showMessage(message: String) {
        _toastMessage.value = message
    }

    fun applyThemeConfig(config: ActiveThemeConfig) {
        viewModelScope.launch {
            themeStore.saveThemeConfig(config)
            val currentProfile = (dashboardState.value as? UiState.Success)?.data?.profile
            if (currentProfile != null && (currentProfile.languageEnum != config.language || currentProfile.personaEnum != config.copyPersona)) {
                repository.saveProfile(
                    userId = currentUserId,
                    displayName = currentProfile.displayName.ifBlank { defaultDisplayName },
                    phone = currentProfile.phone,
                    upiId = currentProfile.upiId,
                    language = config.language,
                    persona = config.copyPersona
                )
            }
            _toastMessage.value = "Applied ${config.themePack.displayName} theme"
        }
    }

    fun resetThemeConfig() {
        viewModelScope.launch {
            themeStore.resetToDefaults()
            _toastMessage.value = "Reset to Liquid Glass defaults"
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val archives: StateFlow<List<com.example.data.DataArchiveSnapshot>> = combine(
        syncRestartTrigger,
        _listenersActive
    ) { _, active -> active }
        .flatMapLatest { active ->
            if (!active) kotlinx.coroutines.flow.emptyFlow()
            else repository.observeArchives(currentUserId)
                .catch { emit(emptyList()) }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 15_000L, replayExpirationMillis = Long.MAX_VALUE),
            initialValue = emptyList()
        )

    fun clearAllDataAndStartFresh() {
        viewModelScope.launch {
            repository.clearAllUserDataAndStartFresh(currentUserId)
                .onSuccess {
                    _toastMessage.value = "Backup archive saved & ledger reset to ₹0.00 — restore anytime in Archives"
                }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Failed to archive and clear data" }
        }
    }

    fun createManualArchiveBackup() {
        viewModelScope.launch {
            repository.createArchiveSnapshot(currentUserId, com.example.data.ArchiveReason.MANUAL_BACKUP)
                .onSuccess {
                    _toastMessage.value = "Backup snapshot saved to cloud archives"
                }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Could not save backup archive" }
        }
    }

    fun restoreArchive(archive: com.example.data.DataArchiveSnapshot) {
        viewModelScope.launch {
            repository.restoreArchiveSnapshot(currentUserId, archive)
                .onSuccess { summary ->
                    _toastMessage.value = "Restored ${summary.entriesRestored} entries, ${summary.budgetsRestored} budgets & ${summary.billsRestored} bills"
                }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Could not restore archive" }
        }
    }

    fun deleteArchive(archiveId: String) {
        viewModelScope.launch {
            repository.deleteArchiveSnapshot(currentUserId, archiveId)
                .onSuccess { _toastMessage.value = "Archive snapshot deleted" }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Could not delete archive" }
        }
    }

    fun deactivateAccountWithArchive(onArchivedAndDeactivated: () -> Unit) {
        viewModelScope.launch {
            repository.deactivateAccountWithArchive(currentUserId)
                .onSuccess {
                    _toastMessage.value = "Account deactivated & data archived under your Member ID"
                    onArchivedAndDeactivated()
                }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Could not deactivate account" }
        }
    }

    fun reactivateAccount(archiveToRestore: com.example.data.DataArchiveSnapshot? = null) {
        viewModelScope.launch {
            if (archiveToRestore != null) {
                repository.restoreArchiveSnapshot(currentUserId, archiveToRestore)
                    .onSuccess { summary ->
                        _toastMessage.value = "Welcome back! Restored ${summary.entriesRestored} entries & ${summary.budgetsRestored} budgets"
                    }
                    .onFailure { _toastMessage.value = it.localizedMessage ?: "Could not restore archive" }
            } else {
                repository.reactivateAccount(currentUserId)
                    .onSuccess {
                        _toastMessage.value = "Account reactivated — your archives stay available in Settings"
                    }
                    .onFailure { _toastMessage.value = it.localizedMessage ?: "Could not reactivate account" }
            }
        }
    }

    fun saveProfile(
        displayName: String,
        phone: String?,
        upiId: String?,
        language: AppLanguage,
        persona: CopyPersona
    ) {
        viewModelScope.launch {
            repository.saveProfile(currentUserId, displayName, phone, upiId, language, persona)
                .onSuccess {
                    themeStore.saveThemeConfig(themeConfig.value.copy(language = language, copyPersona = persona))
                    _toastMessage.value = "Profile saved"
                }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Failed to save profile" }
        }
    }

    fun upsertWallet(walletId: String?, name: String, walletType: WalletType, openingBalancePaise: Long) {
        viewModelScope.launch {
            repository.upsertWallet(currentUserId, walletId, name, walletType, openingBalancePaise)
                .onSuccess { _toastMessage.value = "Wallet saved" }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Failed to save wallet" }
        }
    }

    fun upsertContact(contactId: String?, name: String, phone: String?, upiId: String?, note: String?) {
        viewModelScope.launch {
            repository.upsertContact(currentUserId, contactId, name, phone, upiId, note)
                .onSuccess { _toastMessage.value = "Contact saved" }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Failed to save contact" }
        }
    }

    fun deleteContact(contactId: String) {
        viewModelScope.launch {
            repository.deleteContact(currentUserId, contactId)
                .onSuccess { _toastMessage.value = "Contact removed" }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Failed to delete contact" }
        }
    }

    fun saveEntry(
        existingEntryId: String?,
        title: String,
        entryType: EntryType,
        amountPaise: Long,
        category: LedgerCategory,
        wallet: AccountWallet,
        contact: ContraContact?,
        contraDirection: ContraDirection,
        settlementStatus: SettlementStatus,
        note: String?,
        entryDateMillis: Long,
        budgetId: String? = null,
        budgetTitle: String? = null,
        spentByName: String? = null,
        receiptPath: String? = null
    ) {
        viewModelScope.launch {
            val allEntries = (dashboardState.value as? UiState.Success)?.data?.entries.orEmpty()
            val previousEntry = existingEntryId?.let { id -> allEntries.firstOrNull { it.id == id } }
            val customCat = com.example.data.StatementEntryMeta.extractCustomCategory(note)
            val newEffectiveCategory = customCat ?: category.displayName

            val result = if (existingEntryId.isNullOrBlank()) {
                repository.addEntry(
                    userId = currentUserId,
                    title = title,
                    entryType = entryType,
                    amountPaise = amountPaise,
                    category = category,
                    walletId = wallet.id,
                    walletName = wallet.name,
                    contactId = contact?.id,
                    contactName = contact?.name,
                    contraDirection = contraDirection,
                    settlementStatus = settlementStatus,
                    note = note,
                    entryDateMillis = entryDateMillis,
                    budgetId = budgetId,
                    budgetTitle = budgetTitle,
                    spentByName = spentByName,
                    receiptPath = receiptPath
                )
            } else {
                repository.updateEntry(
                    userId = currentUserId,
                    entryId = existingEntryId,
                    title = title,
                    entryType = entryType,
                    amountPaise = amountPaise,
                    category = category,
                    walletId = wallet.id,
                    walletName = wallet.name,
                    contactId = contact?.id,
                    contactName = contact?.name,
                    contraDirection = contraDirection,
                    settlementStatus = settlementStatus,
                    note = note,
                    entryDateMillis = entryDateMillis,
                    budgetId = budgetId,
                    budgetTitle = budgetTitle,
                    spentByName = spentByName,
                    receiptPath = receiptPath
                )
            }

            if (result.isSuccess) {
                var syncedCount = 0
                if (entryType != EntryType.CONTRA_OFFSET) {
                    val store = categoryStoreRef
                    if (store != null) {
                        store.saveMerchantMapping(currentUserId, title, category, customCat)
                        val upiId = Regex("""[a-zA-Z0-9._-]+@[a-zA-Z]{2,}""")
                            .find(note.orEmpty())
                            ?.value
                        if (!upiId.isNullOrBlank()) {
                            store.saveMerchantMapping(currentUserId, upiId, category, customCat)
                        }
                    }

                    // If editing after upload/import and category changed, smart-update matching entries for the same merchant
                    val categoryChanged = previousEntry != null && (
                        previousEntry.categoryEnum != category ||
                            !previousEntry.customCategoryName.equals(customCat, ignoreCase = true)
                        )
                    if (categoryChanged && previousEntry != null) {
                        val normTitle = com.example.data.StatementCategoryStore.normalizeMerchantKey(title)
                        val prevLabel = previousEntry.effectiveCategoryLabel
                        if (normTitle.length >= 3) {
                            val matchingUpdates = allEntries.mapNotNull { candidate ->
                                val isSettledContra = candidate.settlementStatusEnum == SettlementStatus.SETTLED &&
                                    !candidate.isImported &&
                                    candidate.contactId != null
                                val sameMerchant = com.example.data.StatementCategoryStore.normalizeMerchantKey(candidate.title) == normTitle
                                val eligibleCategory = candidate.isImported ||
                                    candidate.categoryEnum == LedgerCategory.OTHER ||
                                    candidate.effectiveCategoryLabel.equals(prevLabel, ignoreCase = true)
                                val alreadyTarget = candidate.categoryEnum == category &&
                                    candidate.customCategoryName.equals(customCat, ignoreCase = true)

                                if (candidate.id != existingEntryId &&
                                    !isSettledContra &&
                                    candidate.entryTypeEnum == entryType &&
                                    sameMerchant &&
                                    eligibleCategory &&
                                    !alreadyTarget
                                ) {
                                    val updatedNote = com.example.data.StatementEntryMeta.formatTaggedNote(
                                        importSourceLabel = candidate.importSourceLabel,
                                        customCategoryName = customCat,
                                        bodyNote = candidate.cleanUserNote
                                    )
                                    Triple(candidate.id, category, updatedNote)
                                } else {
                                    null
                                }
                            }
                            if (matchingUpdates.isNotEmpty()) {
                                syncedCount = repository.updateEntryCategoriesBatch(currentUserId, matchingUpdates)
                                    .getOrDefault(0)
                            }
                        }
                    }
                }

                _toastMessage.value = when {
                    syncedCount > 0 ->
                        "Updated & smart-applied '$newEffectiveCategory' to $syncedCount matching entries"
                    existingEntryId == null -> "Entry recorded"
                    else -> "Entry updated"
                }
            } else {
                _toastMessage.value = result.exceptionOrNull()?.localizedMessage ?: "Failed to save entry"
            }
        }
    }

    fun deleteEntry(entryId: String) {
        viewModelScope.launch {
            repository.deleteEntry(currentUserId, entryId)
                .onSuccess { _toastMessage.value = "Entry deleted" }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Failed to delete entry" }
        }
    }

    fun markAwaitingConfirmation(entryIds: List<String>, note: String) {
        viewModelScope.launch {
            repository.markEntriesAwaitingConfirmation(currentUserId, entryIds, note)
                .onSuccess { _toastMessage.value = "Marked Awaiting confirmation — confirm once payment succeeds" }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Could not update status" }
        }
    }

    fun confirmSettlement(
        summary: ContactContraSummary,
        wallet: AccountWallet
    ) {
        viewModelScope.launch {
            repository.confirmSettlementSettled(
                userId = currentUserId,
                contact = summary.contact,
                entryIdsToSettle = summary.pendingEntryIds,
                netAmountPaise = kotlin.math.abs(summary.netBalancePaise),
                isReceivingMoney = summary.netBalancePaise > 0L,
                wallet = wallet
            )
                .onSuccess { _toastMessage.value = "Settlement confirmed for ${summary.contact.name}" }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Settlement confirmation failed" }
        }
    }

    fun executeContraNetOff(summary: ContactContraSummary, wallet: AccountWallet) {
        viewModelScope.launch {
            repository.executeContraNetOff(
                userId = currentUserId,
                contact = summary.contact,
                entryIdsToOffset = summary.pendingEntryIds,
                contraOffsetPaise = summary.contraOffsetPaise,
                residualNetPaise = summary.netBalancePaise,
                wallet = wallet
            )
                .onSuccess {
                    _toastMessage.value = "Contra Net-Off verified: ${ContraPaiseEngine.formatInr(summary.contraOffsetPaise)} offset"
                }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Contra Net-Off failed" }
        }
    }

    fun upsertBudget(
        budgetId: String?,
        category: LedgerCategory,
        limitPaise: Long,
        alertThresholdPct: Int,
        monthKey: String = currentMonthKey,
        budgetPeriod: BudgetPeriod = BudgetPeriod.MONTHLY,
        occasionType: OccasionType = OccasionType.NONE,
        title: String? = null,
        weekKey: String? = null,
        dueDayOfMonth: Int? = null,
        weeklyDays: List<Int> = emptyList(),
        reminderEnabled: Boolean = false,
        reminderDaysBefore: Int = 2,
        mandatory: Boolean = true
    ) {
        viewModelScope.launch {
            repository.upsertBudget(
                userId = currentUserId,
                budgetId = budgetId,
                category = category,
                limitPaise = limitPaise,
                alertThresholdPct = alertThresholdPct,
                monthKey = monthKey,
                budgetPeriod = budgetPeriod,
                occasionType = occasionType,
                title = title,
                weekKey = weekKey,
                dueDayOfMonth = dueDayOfMonth,
                weeklyDays = weeklyDays,
                reminderEnabled = reminderEnabled,
                reminderDaysBefore = reminderDaysBefore,
                mandatory = mandatory
            )
                .onSuccess {
                    val label = title?.takeIf { it.isNotBlank() } ?: category.displayName
                    val remSuffix = when {
                        reminderEnabled && budgetPeriod == BudgetPeriod.WEEKLY -> {
                            " • ${BillFrequency.formatWeeklyDaysLabel(weeklyDays, dueDayOfMonth ?: 1)}"
                        }
                        reminderEnabled && dueDayOfMonth != null -> " • Reminder Day $dueDayOfMonth"
                        else -> ""
                    }
                    _toastMessage.value = "${budgetPeriod.displayName} budget saved for $label$remSuffix"
                }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Failed to save budget" }
        }
    }

    fun savePlannedMonthlyBudgets(
        targetMonthKey: String,
        items: List<com.example.ui.screens.PlannedMonthlyBudgetItem>,
        overwriteExisting: Boolean = false
    ) {
        viewModelScope.launch {
            repository.savePlannedMonthlyBudgets(
                userId = currentUserId,
                targetMonthKey = targetMonthKey,
                items = items,
                overwriteExisting = overwriteExisting
            )
                .onSuccess { summary ->
                    val parts = buildList {
                        if (summary.createdCount > 0) add("${summary.createdCount} added")
                        if (summary.updatedCount > 0) add("${summary.updatedCount} updated")
                        if (summary.skippedCount > 0) add("${summary.skippedCount} skipped")
                    }
                    _toastMessage.value = if (summary.createdCount == 0 && summary.updatedCount == 0) {
                        "All selected items already exist in $targetMonthKey (enable Replace to update)"
                    } else {
                        "Copied to $targetMonthKey (Unpaid • ₹0 spent): ${parts.joinToString(" • ")}"
                    }
                }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Failed to copy monthly budgets" }
        }
    }

    /**
     * Records an accounting debit payment strictly in the budget's own month (budget.monthKey),
     * linking it directly to that budget item so its status becomes Paid without affecting any other month.
     */
    fun markMonthlyBudgetPaid(
        budget: MonthlyBudget,
        actualPaidPaise: Long,
        wallet: AccountWallet
    ) {
        viewModelScope.launch {
            val safeAmount = actualPaidPaise.coerceAtLeast(1L)
            val entryMillis = defaultMillisForBudgetMonth(budget.monthKey, budget.dueDayOfMonth)
            repository.addEntry(
                userId = currentUserId,
                title = budget.displayTitle,
                entryType = EntryType.DEBIT_SELAVU,
                amountPaise = safeAmount,
                category = budget.categoryEnum,
                walletId = wallet.id,
                walletName = wallet.name,
                contactId = null,
                contactName = null,
                contraDirection = ContraDirection.NONE,
                settlementStatus = SettlementStatus.SETTLED,
                note = "Budget payment for ${budget.monthKey}",
                entryDateMillis = entryMillis,
                budgetId = budget.id,
                budgetTitle = budget.displayTitle,
                spentByName = null,
                receiptPath = null
            )
                .onSuccess {
                    val paidText = ContraPaiseEngine.formatInr(safeAmount)
                    _toastMessage.value = "${budget.displayTitle} marked Paid ($paidText • ${budget.monthKey})"
                }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Failed to record budget payment" }
        }
    }

    private fun defaultMillisForBudgetMonth(monthKey: String, dueDayOfMonth: Int?): Long {
        if (monthKey == currentMonthKey) return System.currentTimeMillis()
        val fmt = SimpleDateFormat("yyyy-MM", Locale.US)
        val parsed = runCatching { fmt.parse(monthKey) }.getOrNull() ?: return System.currentTimeMillis()
        val cal = Calendar.getInstance().apply {
            time = parsed
            val maxDay = getActualMaximum(Calendar.DAY_OF_MONTH)
            val targetDay = (dueDayOfMonth ?: 1).coerceIn(1, maxDay)
            set(Calendar.DAY_OF_MONTH, targetDay)
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    fun deleteBudget(budgetId: String) {
        viewModelScope.launch {
            repository.deleteBudget(currentUserId, budgetId)
                .onSuccess { _toastMessage.value = "Budget item removed" }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Failed to remove budget" }
        }
    }

    fun upsertBill(
        billId: String?,
        title: String,
        category: LedgerCategory,
        amountPaise: Long,
        dueDayOfMonth: Int,
        weeklyDays: List<Int> = emptyList(),
        wallet: AccountWallet,
        payeeUpiId: String?,
        frequency: BillFrequency,
        active: Boolean,
        reminderEnabled: Boolean = false,
        reminderDaysBefore: Int = 2,
        monthKey: String = currentMonthKey
    ) {
        viewModelScope.launch {
            repository.upsertBill(
                userId = currentUserId,
                billId = billId,
                title = title,
                category = category,
                amountPaise = amountPaise,
                dueDayOfMonth = dueDayOfMonth,
                weeklyDays = weeklyDays,
                walletId = wallet.id,
                walletName = wallet.name,
                payeeUpiId = payeeUpiId,
                frequency = frequency,
                active = active,
                reminderEnabled = reminderEnabled,
                reminderDaysBefore = reminderDaysBefore,
                monthKey = monthKey
            )
                .onSuccess {
                    val schedSuffix = if (frequency == BillFrequency.WEEKLY) {
                        " (${BillFrequency.formatWeeklyDaysLabel(weeklyDays, dueDayOfMonth)})"
                    } else ""
                    val remSuffix = if (reminderEnabled) " • Reminder active" else ""
                    _toastMessage.value = "Recurring bill saved ($monthKey)$schedSuffix$remSuffix"
                }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Failed to save bill" }
        }
    }

    fun markBillPaid(bill: RecurringBill, actualPaidPaise: Long = bill.amountPaise) {
        if (bill.frequencyEnum == BillFrequency.DAILY) {
            logDailyBillSpend(bill, actualPaidPaise, null)
            return
        }
        viewModelScope.launch {
            val billMonthKey = bill.effectiveMonthKey(currentMonthKey)
            val cycleKey = if (bill.frequencyEnum == BillFrequency.WEEKLY) {
                val weekKey = BillFrequency.currentWeekKey()
                BillFrequency.evaluateWeeklySchedule(
                    weeklyDays = bill.effectiveWeeklyDays,
                    todayWeekday = BillFrequency.todayWeekdayOneToSeven(),
                    currentWeekKey = weekKey,
                    lastPaidMonthKey = bill.lastPaidMonthKey,
                    fallbackDay = bill.dueDayOfMonth
                ).activeCycleKey
            } else {
                billMonthKey
            }
            val entryMillis = if (bill.frequencyEnum == BillFrequency.WEEKLY) {
                System.currentTimeMillis()
            } else {
                defaultMillisForBudgetMonth(billMonthKey, bill.dueDayOfMonth)
            }
            repository.markBillPaidForMonth(currentUserId, bill, cycleKey, actualPaidPaise, entryMillis)
                .onSuccess {
                    val paidText = ContraPaiseEngine.formatInr(actualPaidPaise)
                    _toastMessage.value = "${bill.title} paid $paidText ($cycleKey)"
                }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Failed to mark bill paid" }
        }
    }

    fun logDailyBillSpend(bill: RecurringBill, spendPaise: Long, note: String?) {
        viewModelScope.launch {
            repository.recordDailyExpenseSpend(currentUserId, bill, spendPaise, note)
                .onSuccess {
                    val spentText = ContraPaiseEngine.formatInr(spendPaise)
                    _toastMessage.value = "Logged $spentText toward ${bill.title} (daily running)"
                }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Failed to log daily spend" }
        }
    }

    fun loadRecurringTemplateFromUri(context: android.content.Context, uri: android.net.Uri) {
        val appContext = context.applicationContext
        _templateImportState.value = _templateImportState.value.copy(
            isLoading = true,
            errorText = null,
            statusText = "Reading selected file..."
        )
        viewModelScope.launch {
            try {
                val (fileName, result) = kotlinx.coroutines.withTimeout(15_000L) {
                    val name = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching {
                            appContext.contentResolver.query(
                                uri,
                                arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                                null,
                                null,
                                null
                            )?.use { cursor ->
                                if (cursor.moveToFirst()) cursor.getString(0) else null
                            }
                        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Template File"
                    }
                    val parsed = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        com.example.domain.RecurringBillImporter.parseFromUri(appContext, uri)
                    }
                    name to parsed
                }
                result
                    .onSuccess { rows ->
                        _templateImportState.value = TemplateImportUiState(
                            isLoading = false,
                            rows = rows,
                            sourceLabel = "Loaded $fileName",
                            statusText = null,
                            errorText = null,
                            revision = _templateImportState.value.revision + 1
                        )
                    }
                    .onFailure { err ->
                        _templateImportState.value = _templateImportState.value.copy(
                            isLoading = false,
                            statusText = null,
                            errorText = "Could not load $fileName: ${err.localizedMessage ?: "Unsupported format"}"
                        )
                    }
            } catch (t: Throwable) {
                if (t is CancellationException && t !is kotlinx.coroutines.TimeoutCancellationException) throw t
                val msg = if (t is kotlinx.coroutines.TimeoutCancellationException) {
                    "Timed out reading selected file. Save a local copy to Downloads or use Notepad Paste."
                } else {
                    "Could not read selected file: ${t.localizedMessage ?: "Unexpected error"}"
                }
                _templateImportState.value = _templateImportState.value.copy(
                    isLoading = false,
                    statusText = null,
                    errorText = msg
                )
            }
        }
    }

    fun loadRecurringTemplateFromText(rawText: String, sourceLabel: String) {
        val rows = com.example.domain.RecurringBillImporter.parsePlainTextOrCsv(rawText)
        if (rows.isEmpty()) {
            _templateImportState.value = _templateImportState.value.copy(
                isLoading = false,
                statusText = null,
                errorText = "No valid rows found. Example: Milk, 420, Weekly, Sun, Groceries"
            )
        } else {
            _templateImportState.value = TemplateImportUiState(
                isLoading = false,
                rows = rows,
                sourceLabel = sourceLabel,
                statusText = null,
                errorText = null,
                revision = _templateImportState.value.revision + 1
            )
        }
    }

    fun saveExcelTemplateToUri(context: android.content.Context, uri: android.net.Uri) {
        val appContext = context.applicationContext
        _templateImportState.value = _templateImportState.value.copy(
            isLoading = true,
            errorText = null,
            statusText = "Saving Excel template..."
        )
        viewModelScope.launch {
            try {
                val result = kotlinx.coroutines.withTimeout(15_000L) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        com.example.data.StatementExporter.writeRecurringTemplateToUri(appContext, uri)
                    }
                }
                result
                    .onSuccess {
                        _templateImportState.value = _templateImportState.value.copy(
                            isLoading = false,
                            errorText = null,
                            statusText = "Excel template saved! Edit in Excel/Sheets, then tap Upload Template File."
                        )
                        _toastMessage.value = "Excel template saved to device"
                    }
                    .onFailure { err ->
                        _templateImportState.value = _templateImportState.value.copy(
                            isLoading = false,
                            statusText = null,
                            errorText = err.localizedMessage ?: "Could not save Excel template"
                        )
                    }
            } catch (t: Throwable) {
                if (t is CancellationException && t !is kotlinx.coroutines.TimeoutCancellationException) throw t
                _templateImportState.value = _templateImportState.value.copy(
                    isLoading = false,
                    statusText = null,
                    errorText = if (t is kotlinx.coroutines.TimeoutCancellationException) {
                        "Timed out saving Excel template. Please try again."
                    } else {
                        t.localizedMessage ?: "Could not save Excel template"
                    }
                )
            }
        }
    }

    fun saveCsvTemplateToUri(context: android.content.Context, uri: android.net.Uri) {
        val appContext = context.applicationContext
        _templateImportState.value = _templateImportState.value.copy(
            isLoading = true,
            errorText = null,
            statusText = "Saving CSV template..."
        )
        viewModelScope.launch {
            try {
                val result = kotlinx.coroutines.withTimeout(15_000L) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        com.example.data.StatementExporter.writeRecurringTemplateCsvToUri(appContext, uri)
                    }
                }
                result
                    .onSuccess {
                        _templateImportState.value = _templateImportState.value.copy(
                            isLoading = false,
                            errorText = null,
                            statusText = "CSV template saved! Edit in any text/sheet app, then tap Upload Template File."
                        )
                        _toastMessage.value = "CSV template saved to device"
                    }
                    .onFailure { err ->
                        _templateImportState.value = _templateImportState.value.copy(
                            isLoading = false,
                            statusText = null,
                            errorText = err.localizedMessage ?: "Could not save CSV template"
                        )
                    }
            } catch (t: Throwable) {
                if (t is CancellationException && t !is kotlinx.coroutines.TimeoutCancellationException) throw t
                _templateImportState.value = _templateImportState.value.copy(
                    isLoading = false,
                    statusText = null,
                    errorText = if (t is kotlinx.coroutines.TimeoutCancellationException) {
                        "Timed out saving CSV template. Please try again."
                    } else {
                        t.localizedMessage ?: "Could not save CSV template"
                    }
                )
            }
        }
    }

    fun setTemplateImportError(message: String) {
        _templateImportState.value = _templateImportState.value.copy(
            isLoading = false,
            statusText = null,
            errorText = message
        )
    }

    fun clearTemplateImportState() {
        _templateImportState.value = TemplateImportUiState()
    }

    fun importRecurringBills(
        rows: List<com.example.domain.ParsedRecurringBillRow>,
        wallet: AccountWallet,
        targetMonthKey: String = currentMonthKey
    ) {
        viewModelScope.launch {
            repository.importRecurringBillsBatch(
                userId = currentUserId,
                rows = rows,
                wallet = wallet,
                targetMonthKey = targetMonthKey,
                currentMonthKey = currentMonthKey
            )
                .onSuccess { summary ->
                    clearTemplateImportState()
                    val parts = buildList {
                        if (summary.createdCount > 0) add("${summary.createdCount} added")
                        if (summary.updatedCount > 0) add("${summary.updatedCount} updated")
                        if (summary.skippedDuplicates > 0) add("${summary.skippedDuplicates} duplicates skipped")
                    }
                    _toastMessage.value = if (parts.isEmpty()) {
                        "No changes for $targetMonthKey — all items already exist with the same values"
                    } else {
                        "Recurring import ($targetMonthKey): ${parts.joinToString(" • ")}"
                    }
                }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Failed to import recurring expenses" }
        }
    }

    fun deleteBill(billId: String) {
        viewModelScope.launch {
            repository.deleteBill(currentUserId, billId)
                .onSuccess { _toastMessage.value = "Bill deleted" }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Failed to delete bill" }
        }
    }

    // ==================== GROUPS & INVITES ACTIONS ====================

    fun selectGroup(groupId: String?) {
        _selectedGroupId.value = groupId
    }

    fun createGroup(name: String, groupType: GroupType, description: String?) {
        viewModelScope.launch {
            val profile = (dashboardState.value as? UiState.Success)?.data?.profile
            val creatorName = profile?.displayName?.ifBlank { defaultDisplayName } ?: defaultDisplayName
            repository.createGroupWithInvite(
                userId = currentUserId,
                name = name,
                groupType = groupType,
                description = description,
                creatorName = creatorName,
                creatorUpiId = profile?.upiId
            )
                .onSuccess { created ->
                    _selectedGroupId.value = created.id
                    _toastMessage.value = "Group '${created.name}' created • Invite Code: ${created.inviteCode}"
                }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Failed to create group" }
        }
    }

    fun joinGroupByCode(inviteCode: String) {
        viewModelScope.launch {
            val profile = (dashboardState.value as? UiState.Success)?.data?.profile
            val joinerName = profile?.displayName?.ifBlank { defaultDisplayName } ?: defaultDisplayName
            repository.joinGroupByInviteCode(
                userId = currentUserId,
                rawCode = inviteCode,
                joinerName = joinerName,
                joinerUpiId = profile?.upiId
            )
                .onSuccess { groupName ->
                    _toastMessage.value = "Joined '$groupName' — all group logs synced"
                }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Could not join group" }
        }
    }

    fun saveGroupExpense(
        group: SharedGroup,
        existingExpense: GroupExpense?,
        title: String,
        amountPaise: Long,
        category: LedgerCategory,
        paidByUid: String,
        participantUids: List<String>,
        note: String?
    ) {
        viewModelScope.launch {
            val result = if (existingExpense == null) {
                repository.addGroupExpense(
                    userId = currentUserId,
                    group = group,
                    title = title,
                    amountPaise = amountPaise,
                    category = category,
                    paidByUid = paidByUid,
                    participantUids = participantUids,
                    note = note,
                    expenseDateMillis = System.currentTimeMillis()
                )
            } else {
                repository.updateGroupExpense(
                    userId = currentUserId,
                    group = group,
                    expenseId = existingExpense.id,
                    title = title,
                    expenseKind = existingExpense.expenseKindEnum,
                    amountPaise = amountPaise,
                    category = category,
                    paidByUid = paidByUid,
                    participantUids = participantUids,
                    settlementStatus = existingExpense.settlementStatusEnum,
                    note = note,
                    expenseDateMillis = existingExpense.expenseDateMillis
                )
            }
            result
                .onSuccess {
                    _toastMessage.value = if (existingExpense == null) "Group expense added" else "Group expense updated"
                }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Failed to save group expense" }
        }
    }

    fun requestGroupSettlement(
        group: SharedGroup,
        fromUid: String,
        toUid: String,
        amountPaise: Long,
        note: String?
    ) {
        viewModelScope.launch {
            val fromName = group.memberNames[fromUid] ?: "Member"
            val toName = group.memberNames[toUid] ?: "Member"
            repository.recordGroupSettlement(
                userId = currentUserId,
                group = group,
                fromUid = fromUid,
                fromName = fromName,
                toUid = toUid,
                toName = toName,
                amountPaise = amountPaise,
                status = SettlementStatus.AWAITING_CONFIRMATION,
                note = note ?: "Settlement requested — awaiting confirmation"
            )
                .onSuccess { _toastMessage.value = "Settlement request logged (Awaiting confirmation)" }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Failed to create settlement request" }
        }
    }

    fun recordConfirmedGroupSettlement(
        group: SharedGroup,
        fromUid: String,
        toUid: String,
        amountPaise: Long,
        note: String?
    ) {
        viewModelScope.launch {
            val fromName = group.memberNames[fromUid] ?: "Member"
            val toName = group.memberNames[toUid] ?: "Member"
            repository.recordGroupSettlement(
                userId = currentUserId,
                group = group,
                fromUid = fromUid,
                fromName = fromName,
                toUid = toUid,
                toName = toName,
                amountPaise = amountPaise,
                status = SettlementStatus.SETTLED,
                note = note ?: "Confirmed group settlement"
            )
                .onSuccess { _toastMessage.value = "Group settlement confirmed & recorded" }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Failed to record settlement" }
        }
    }

    fun confirmGroupSettlement(group: SharedGroup, expenseId: String) {
        viewModelScope.launch {
            repository.confirmGroupSettlementExpense(currentUserId, group, expenseId)
                .onSuccess { _toastMessage.value = "Settlement confirmed & marked Settled" }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Failed to confirm settlement" }
        }
    }

    fun deleteGroupExpense(group: SharedGroup, expenseId: String) {
        viewModelScope.launch {
            repository.deleteGroupExpense(currentUserId, group, expenseId)
                .onSuccess { _toastMessage.value = "Group expense deleted" }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Failed to delete group expense" }
        }
    }

    fun archiveSoloGroup(group: SharedGroup) {
        viewModelScope.launch {
            repository.archiveSoloGroup(currentUserId, group)
                .onSuccess {
                    _selectedGroupId.value = null
                    _toastMessage.value = "Group deleted (logs preserved — rejoin anytime with code ${group.inviteCode})"
                }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Cannot delete group with multiple members" }
        }
    }

    fun leaveGroup(group: SharedGroup) {
        viewModelScope.launch {
            repository.leaveGroup(currentUserId, group)
                .onSuccess {
                    _selectedGroupId.value = null
                    _toastMessage.value = "Left '${group.name}' (rejoin anytime with code ${group.inviteCode} to see all logs)"
                }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Failed to leave group" }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val feedbackHistory: StateFlow<List<UserFeedback>> = combine(
        syncRestartTrigger,
        _listenersActive
    ) { _, active -> active }
        .flatMapLatest { active ->
            if (!active) kotlinx.coroutines.flow.emptyFlow()
            else repository.observeFeedback(currentUserId)
                .catch { emit(emptyList()) }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 15_000L, replayExpirationMillis = Long.MAX_VALUE),
            initialValue = emptyList()
        )

    fun submitFeedback(
        category: FeedbackCategory,
        rating: Int,
        subject: String,
        message: String
    ) {
        viewModelScope.launch {
            repository.submitFeedback(
                userId = currentUserId,
                category = category,
                rating = rating,
                subject = subject,
                message = message,
                appVersion = BuildConfig.VERSION_NAME
            )
                .onSuccess { _toastMessage.value = "Thank you! Your feedback has been saved." }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Could not save feedback" }
        }
    }

    fun deleteFeedback(feedbackId: String) {
        viewModelScope.launch {
            repository.deleteFeedback(currentUserId, feedbackId)
                .onSuccess { _toastMessage.value = "Feedback removed" }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Could not delete feedback" }
        }
    }

    // ==================== GPAY & BANK STATEMENT ANALYZER ====================

    private val _customCategoryPrefs = MutableStateFlow(com.example.data.StatementCategoryPrefs())
    val customCategoryPrefs: StateFlow<com.example.data.StatementCategoryPrefs> = _customCategoryPrefs.asStateFlow()
    private var categoryStoreRef: com.example.data.StatementCategoryStore? = null

    fun attachCategoryStore(context: android.content.Context) {
        if (categoryStoreRef != null) return
        val store = com.example.data.StatementCategoryStore(context.applicationContext)
        categoryStoreRef = store
        viewModelScope.launch {
            store.prefsFlow(currentUserId).collect { prefs ->
                _customCategoryPrefs.value = prefs
            }
        }
    }

    fun addCustomCategory(name: String, onAdded: (String) -> Unit = {}) {
        val clean = name.trim().replace(Regex("""\s+"""), " ").replace("[", "").replace("]", "").take(32)
        if (clean.length < 2) {
            _toastMessage.value = "Enter a category name (at least 2 characters)"
            return
        }
        val store = categoryStoreRef ?: return
        viewModelScope.launch {
            val added = store.addCustomCategory(currentUserId, clean)
            if (added) {
                _toastMessage.value = "Added category: $clean"
                onAdded(clean)
            } else {
                _toastMessage.value = "Category '$clean' already exists"
                onAdded(clean)
            }
        }
    }

    fun removeCustomCategory(name: String) {
        val store = categoryStoreRef ?: return
        viewModelScope.launch {
            store.removeCustomCategory(currentUserId, name)
            _toastMessage.value = "Removed category: $name"
        }
    }

    fun deleteImportedEntriesForMonth(monthKey: String, monthLabel: String) {
        val entries = (dashboardState.value as? UiState.Success)?.data?.entries.orEmpty()
        val toDelete = entries.filter { it.isImported && it.entryMonthKey == monthKey }
        if (toDelete.isEmpty()) {
            _toastMessage.value = "No imported entries found for $monthLabel"
            return
        }
        viewModelScope.launch {
            repository.deleteEntriesBatch(currentUserId, toDelete.map { it.id })
                .onSuccess { count ->
                    _toastMessage.value = "Deleted $count imported entries from $monthLabel. Ready to re-upload!"
                }
                .onFailure { err ->
                    _toastMessage.value = err.localizedMessage ?: "Failed to delete imported entries"
                }
        }
    }

    fun analyzeStatementUri(context: android.content.Context, uri: android.net.Uri) {
        attachCategoryStore(context)
        val appContext = context.applicationContext
        val existingEntries = (dashboardState.value as? UiState.Success)?.data?.entries.orEmpty()
        val learnedMappings = _customCategoryPrefs.value.learnedMerchantMappings
        _statementImportState.value = _statementImportState.value.copy(
            isAnalyzing = true,
            errorText = null,
            statusText = "Reading statement & applying smart categories..."
        )
        viewModelScope.launch {
            try {
                val result = kotlinx.coroutines.withTimeout(45_000L) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        com.example.domain.StatementExpenseParser.parseFromUri(
                            appContext,
                            uri,
                            existingEntries,
                            learnedMappings
                        )
                    }
                }
                result
                    .onSuccess { summary ->
                        _statementImportState.value = StatementImportUiState(
                            isAnalyzing = false,
                            summary = summary,
                            statusText = "Found ${summary.transactions.size} transactions across ${summary.categoryBreakdown.size} categories."
                        )
                    }
                    .onFailure { err ->
                        _statementImportState.value = _statementImportState.value.copy(
                            isAnalyzing = false,
                            statusText = null,
                            errorText = err.localizedMessage ?: "Could not read statement file"
                        )
                    }
            } catch (t: Throwable) {
                if (t is CancellationException && t !is kotlinx.coroutines.TimeoutCancellationException) throw t
                _statementImportState.value = _statementImportState.value.copy(
                    isAnalyzing = false,
                    statusText = null,
                    errorText = if (t is kotlinx.coroutines.TimeoutCancellationException) {
                        "Timed out reading large PDF/statement. Try CSV, Excel (.xlsx), or fewer pages."
                    } else {
                        t.localizedMessage ?: "Could not analyze statement"
                    }
                )
            }
        }
    }

    fun analyzeStatementScreenshotUri(context: android.content.Context, uri: android.net.Uri) {
        attachCategoryStore(context)
        val appContext = context.applicationContext
        val existingEntries = (dashboardState.value as? UiState.Success)?.data?.entries.orEmpty()
        val learnedMappings = _customCategoryPrefs.value.learnedMerchantMappings
        _statementImportState.value = _statementImportState.value.copy(
            isAnalyzing = true,
            errorText = null,
            statusText = "Scanning GPay / Bank screenshot with OCR..."
        )
        viewModelScope.launch {
            try {
                val result = kotlinx.coroutines.withTimeout(25_000L) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        com.example.domain.StatementExpenseParser.parseScreenshotImageUri(
                            appContext,
                            uri,
                            existingEntries,
                            learnedMappings
                        )
                    }
                }
                result
                    .onSuccess { summary ->
                        _statementImportState.value = StatementImportUiState(
                            isAnalyzing = false,
                            summary = summary,
                            statusText = "Detected ${summary.transactions.size} transactions from screenshot."
                        )
                    }
                    .onFailure { err ->
                        _statementImportState.value = _statementImportState.value.copy(
                            isAnalyzing = false,
                            statusText = null,
                            errorText = err.localizedMessage ?: "Could not scan screenshot"
                        )
                    }
            } catch (t: Throwable) {
                if (t is CancellationException && t !is kotlinx.coroutines.TimeoutCancellationException) throw t
                _statementImportState.value = _statementImportState.value.copy(
                    isAnalyzing = false,
                    statusText = null,
                    errorText = t.localizedMessage ?: "Could not scan screenshot"
                )
            }
        }
    }

    fun analyzeStatementText(rawText: String, sourceLabel: String = "Pasted GPay / Bank Statement") {
        val existingEntries = (dashboardState.value as? UiState.Success)?.data?.entries.orEmpty()
        val learnedMappings = _customCategoryPrefs.value.learnedMerchantMappings
        _statementImportState.value = _statementImportState.value.copy(
            isAnalyzing = true,
            errorText = null,
            statusText = "Parsing & smart-categorizing transactions..."
        )
        viewModelScope.launch {
            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                runCatching {
                    val parsed = com.example.domain.StatementExpenseParser.parseTextContent(rawText, sourceLabel)
                    val smart = com.example.domain.StatementExpenseParser.applySmartCategoriesFromHistory(
                        parsed,
                        existingEntries,
                        learnedMappings
                    )
                    com.example.domain.StatementExpenseParser.markDuplicatesAgainstLedger(smart, existingEntries)
                }
            }
            result
                .onSuccess { summary ->
                    _statementImportState.value = StatementImportUiState(
                        isAnalyzing = false,
                        summary = summary,
                        statusText = "Categorized ${summary.transactions.size} transactions."
                    )
                }
                .onFailure { err ->
                    _statementImportState.value = _statementImportState.value.copy(
                        isAnalyzing = false,
                        statusText = null,
                        errorText = err.localizedMessage ?: "Could not parse statement text"
                    )
                }
        }
    }

    fun toggleStatementItemSelected(txId: String) {
        val current = _statementImportState.value.summary ?: return
        val updated = current.transactions.map { if (it.id == txId) it.copy(selected = !it.selected) else it }
        _statementImportState.value = _statementImportState.value.copy(
            summary = current.copy(transactions = updated)
        )
    }

    fun setAllStatementItemsSelected(
        selected: Boolean,
        filterCategory: LedgerCategory? = null,
        filterCategoryLabel: String? = null
    ) {
        val current = _statementImportState.value.summary ?: return
        val updated = current.transactions.map { tx ->
            val matches = when {
                !filterCategoryLabel.isNullOrBlank() ->
                    tx.effectiveCategoryLabel.equals(filterCategoryLabel, ignoreCase = true)
                filterCategory != null ->
                    tx.category == filterCategory
                else -> true
            }
            if (matches) tx.copy(selected = selected) else tx
        }
        _statementImportState.value = _statementImportState.value.copy(
            summary = current.copy(transactions = updated)
        )
    }

    fun updateStatementItemCategory(
        txId: String,
        category: LedgerCategory,
        customCategoryName: String? = null,
        applyToSimilar: Boolean = true
    ) {
        val current = _statementImportState.value.summary ?: return
        val target = current.transactions.firstOrNull { it.id == txId } ?: return
        val normKey = com.example.data.StatementCategoryStore.normalizeMerchantKey(target.title)
        val displayLabel = customCategoryName?.trim()?.takeIf { it.isNotEmpty() } ?: category.displayName

        var updatedCount = 0
        val updated = current.transactions.map { tx ->
            val sameTx = tx.id == txId
            val sameMerchant = applyToSimilar &&
                tx.entryType == target.entryType &&
                normKey.length >= 3 &&
                com.example.data.StatementCategoryStore.normalizeMerchantKey(tx.title) == normKey
            if (sameTx || sameMerchant) {
                updatedCount++
                tx.copy(
                    category = category,
                    customCategoryName = customCategoryName?.trim()?.takeIf { it.isNotEmpty() }?.take(32),
                    categoryReason = if (sameTx) "Set by you: $displayLabel" else "Smart-updated (same merchant)",
                    learnedFromPast = !sameTx
                )
            } else {
                tx
            }
        }
        _statementImportState.value = _statementImportState.value.copy(
            summary = current.copy(transactions = updated)
        )

        // Remember merchant -> category mapping for future monthly imports!
        val store = categoryStoreRef
        if (store != null) {
            viewModelScope.launch {
                store.saveMerchantMapping(currentUserId, target.title, category, customCategoryName)
                target.payeeUpiId?.takeIf { it.isNotBlank() }?.let { upi ->
                    store.saveMerchantMapping(currentUserId, upi, category, customCategoryName)
                }
            }
        }
        if (updatedCount > 1) {
            _toastMessage.value = "Updated $updatedCount matching '${target.title}' entries to $displayLabel (remembered for future imports)"
        }
    }

    fun updateStatementItemDateTime(txId: String, newDateMillis: Long) {
        val current = _statementImportState.value.summary ?: return
        val safeMillis = newDateMillis.coerceAtLeast(1L)
        val newLabel = com.example.domain.StatementExpenseParser.formatStatementDateLabel(
            millis = safeMillis,
            hasExplicitTime = true
        )
        val updated = current.transactions.map { tx ->
            if (tx.id == txId) {
                tx.copy(
                    dateMillis = safeMillis,
                    dateLabel = newLabel,
                    hasExplicitTime = true
                )
            } else {
                tx
            }
        }
        _statementImportState.value = _statementImportState.value.copy(
            summary = current.copy(transactions = updated)
        )
    }

    fun setStatementImportError(message: String) {
        _statementImportState.value = _statementImportState.value.copy(
            isAnalyzing = false,
            isImporting = false,
            statusText = null,
            errorText = message
        )
    }

    fun clearAnalyzedStatement() {
        _statementImportState.value = StatementImportUiState()
    }

    fun importAnalyzedTransactions(wallet: AccountWallet, onSuccessDone: () -> Unit = {}) {
        val currentSummary = _statementImportState.value.summary ?: return
        val selected = currentSummary.transactions.filter { it.selected }
        if (selected.isEmpty()) {
            _toastMessage.value = "Select at least one expense to import"
            return
        }
        _statementImportState.value = _statementImportState.value.copy(
            isImporting = true,
            errorText = null
        )
        viewModelScope.launch {
            repository.importStatementTransactionsBatch(currentUserId, selected, wallet)
                .onSuccess { count ->
                    _statementImportState.value = StatementImportUiState(
                        statusText = "Imported $count transactions into ${wallet.name}."
                    )
                    _toastMessage.value = "Imported $count categorized transactions to ${wallet.name}"
                    onSuccessDone()
                }
                .onFailure { err ->
                    _statementImportState.value = _statementImportState.value.copy(
                        isImporting = false,
                        errorText = err.localizedMessage ?: "Failed to import statement entries"
                    )
                }
        }
    }

    private companion object {
        const val TAG = "ContraPayVM"
    }
}
