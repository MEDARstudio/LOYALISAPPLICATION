package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.model.AgencyConfig
import com.example.data.model.AgentProfile
import com.example.data.model.AuditEntry
import com.example.data.model.DeliveryGroup
import com.example.data.model.DepartureGroup
import com.example.data.model.NationalTransfer
import com.example.data.model.SavedCarrier
import com.example.data.model.Voucher
import com.example.data.model.VoucherItem
import com.example.data.model.SavedCity
import com.example.data.remote.ApiResponse
import com.example.data.remote.AppUpdateManager
import com.example.data.remote.GoogleSheetsApiClient
import com.example.data.remote.PublicAccount
import com.example.data.remote.RemoteUpdateManifest
import com.example.data.remote.ServerHistoryEntry
import com.example.data.remote.SessionManager
import com.example.data.remote.UpdateCheckResult
import com.example.data.remote.UpdateDownloadState
import com.example.data.remote.UpdateNotificationHelper
import com.example.data.remote.UserSession
import com.example.data.repository.FullSyncSummary
import com.example.data.repository.SyncOutcome
import com.example.data.repository.VoucherRepository
import com.example.util.Formatters
import com.example.util.NetworkObserver
import com.example.util.NetworkStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class StatsPeriod(val label: String) {
    ALL("Toutes les dates"),
    TODAY("Aujourd'hui"),
    LAST_7_DAYS("7 derniers jours"),
    THIS_MONTH("Ce mois-ci"),
    LAST_MONTH("Mois dernier"),
    CUSTOM("Personnalisé")
}

class VoucherViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getDatabase(application)
    private val sessionManager = SessionManager(application)
    private val apiClient = GoogleSheetsApiClient()
    val repository = VoucherRepository(
        voucherDao = db.voucherDao(),
        agentProfileDao = db.agentProfileDao(),
        agencyConfigDao = db.agencyConfigDao(),
        savedCityDao = db.savedCityDao(),
        apiClient = apiClient,
        sessionManager = sessionManager,
        deliveryGroupDao = db.deliveryGroupDao(),
        savedCarrierDao = db.savedCarrierDao(),
        departureGroupDao = db.departureGroupDao(),
        nationalTransferDao = db.nationalTransferDao()
    )
    private val networkObserver = NetworkObserver(application)
    val updateManager = AppUpdateManager(application)

    val networkStatus: StateFlow<NetworkStatus> = networkObserver.networkStatus
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), NetworkStatus.OFFLINE)

    val agencyConfig: StateFlow<AgencyConfig> = repository.agencyConfig
        .combine(MutableStateFlow(Unit)) { config, _ -> config ?: AgencyConfig() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AgencyConfig())

    private val _currentSession = MutableStateFlow<UserSession?>(null)
    val currentSession: StateFlow<UserSession?> = _currentSession.asStateFlow()

    val isAuthenticated: StateFlow<Boolean> = _currentSession
        .combine(MutableStateFlow(Unit)) { session, _ -> session != null && !session.isExpired }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    // Option "Création de Groupe" activée par l'Admin sur la feuille UTILISATEURS (colonne N)
    val canCreateGroup: StateFlow<Boolean> = _currentSession
        .map { it?.canCreateGroup == true }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    // Tout compte avec la création de groupe activée (ou ADMIN/SUPER_USER) peut envoyer un groupe à n'importe quel compte actif
    val canSendGroup: StateFlow<Boolean> = _currentSession
        .map { it != null && (it.canCreateGroup || it.isAdmin || it.isSuperUser) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    @OptIn(ExperimentalCoroutinesApi::class)
    val deliveryGroups: StateFlow<List<DeliveryGroup>> = _currentSession
        .flatMapLatest { session ->
            if (session == null || session.userId.isBlank()) {
                flowOf(emptyList())
            } else {
                repository.observeDeliveryGroups(session.userId)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeDeliveryGroupId = MutableStateFlow<String?>(null)
    val groupEligibleAccounts = MutableStateFlow<List<PublicAccount>>(emptyList())
    val isLoadingEligibleAccounts = MutableStateFlow(false)
    val groupEligibleAccountsError = MutableStateFlow<String?>(null)

    // Transporteurs externes enregistrés (recherche + réutilisation)
    val savedCarriers: StateFlow<List<SavedCarrier>> = repository.observeSavedCarriers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Groupes de départs (MAROC / FRANCE) — épinglés OUVERT en haut, puis dates décroissantes
    // Un compte agence Maroc (ex: Sofiane à Casablanca) ne voit que les départs du Maroc
    val departureGroups: StateFlow<List<DepartureGroup>> = _currentSession
        .flatMapLatest { session ->
            if (session == null) flowOf(emptyList())
            else repository.observeDepartureGroups().map { list ->
                val scoped = if (session.isMarocOnlyAgency) list.filter { it.isMaroc } else list
                DepartureGroup.sortForApp(scoped)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Transferts externes nationaux (Étape 2 : siège vers villes éloignées)
    val nationalTransfers: StateFlow<List<NationalTransfer>> = _currentSession
        .flatMapLatest { session ->
            if (session == null) flowOf(emptyList())
            else repository.observeNationalTransfers().map { list ->
                NationalTransfer.sortForApp(list)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val authLoading = MutableStateFlow(false)
    val authError = MutableStateFlow<String?>(null)
    val serverPingMessage = MutableStateFlow<String?>(null)
    val isTestingServer = MutableStateFlow(false)
    val lastUsername = MutableStateFlow(sessionManager.getLastUsername())
    val lastUserName = MutableStateFlow(sessionManager.getLastUserName())
    val lastAgencyCity = MutableStateFlow(sessionManager.getLastAgencyCity())

    // Comptes créés (sélecteur à la connexion) & inscription manuelle
    val publicAccounts = MutableStateFlow<List<PublicAccount>>(emptyList())
    val isLoadingAccounts = MutableStateFlow(false)
    val accountsError = MutableStateFlow<String?>(null)
    val registrationMessage = MutableStateFlow<String?>(null)
    val isRegisteringAccount = MutableStateFlow(false)

    // Sync Google Sheets state
    val isSheetsSyncing = MutableStateFlow(false)
    private val isBackgroundSyncing = MutableStateFlow(false)
    val lastSheetsSyncMessage = MutableStateFlow<String?>(null)
    val unsyncedCount: StateFlow<Int> = repository.unsyncedCount
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)
    val pendingConflict = MutableStateFlow<SyncOutcome.VersionConflict?>(null)

    // Historique serveur Google Sheets (onglet HISTORIQUE)
    val serverHistory = MutableStateFlow<List<ServerHistoryEntry>>(emptyList())
    val isLoadingHistory = MutableStateFlow(false)
    val serverHistoryError = MutableStateFlow<String?>(null)

    // Système de mise à jour à distance (GitHub Releases + update.json)
    val availableUpdate = MutableStateFlow<RemoteUpdateManifest?>(null)
    val showUpdateDialog = MutableStateFlow(false)
    val pendingOpenUpdateFromNotification = MutableStateFlow(false)
    val pendingAutoStartUpdate = MutableStateFlow(false)
    val updateDownloadState = MutableStateFlow<UpdateDownloadState>(UpdateDownloadState.Idle)
    val isCheckingUpdate = MutableStateFlow(false)
    val updateStatusMessage = MutableStateFlow<String?>(null)
    val configuredUpdateUrl = MutableStateFlow(updateManager.getConfiguredUpdateUrl())

    // Données brutes : tous les bons actifs sont visibles par tous les utilisateurs connectés
    val rawVouchers: StateFlow<List<Voucher>> = combine(
        repository.allVouchers,
        _currentSession
    ) { vouchers, session ->
        when {
            session == null -> emptyList()
            else -> vouchers
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allProfiles: StateFlow<List<AgentProfile>> = repository.allProfiles
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allCities: StateFlow<List<SavedCity>> = repository.allCities
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Profil actif synchronisé avec la session serveur (aucun droit ADMIN par défaut tant que non connecté)
    val currentAgent = MutableStateFlow(
        AgentProfile(
            id = "",
            name = "",
            username = "",
            password = "",
            role = "USER",
            agencyCity = "Casablanca",
            canDelete = false,
            canValidate = false
        )
    )

    // Rentabilité / Stats Date Filters
    val statsPeriod = MutableStateFlow(StatsPeriod.ALL)
    val statsCustomStartDate = MutableStateFlow(SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date()))
    val statsCustomEndDate = MutableStateFlow(SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date()))

    val periodFilteredAllVouchers: StateFlow<List<Voucher>> = combine(
        rawVouchers,
        statsPeriod,
        statsCustomStartDate,
        statsCustomEndDate
    ) { vouchers, period, startDate, endDate ->
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        val todayStr = sdf.format(Date())

        fun isoOf(v: Voucher): String =
            com.example.data.model.DepartureGroup.normalizeIsoDate(v.date).ifBlank { v.date.trim() }

        when (period) {
            StatsPeriod.ALL -> vouchers
            StatsPeriod.TODAY -> vouchers.filter { isoOf(it) == todayStr }
            StatsPeriod.LAST_7_DAYS -> {
                val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -7) }
                val sevenDaysAgoStr = sdf.format(cal.time)
                vouchers.filter { val d = isoOf(it); d >= sevenDaysAgoStr && d <= todayStr }
            }
            StatsPeriod.THIS_MONTH -> {
                val currentMonthPrefix = todayStr.substring(0, minOf(7, todayStr.length))
                vouchers.filter { isoOf(it).startsWith(currentMonthPrefix) }
            }
            StatsPeriod.LAST_MONTH -> {
                val cal = Calendar.getInstance().apply { add(Calendar.MONTH, -1) }
                val lastMonthPrefix = SimpleDateFormat("yyyy-MM", Locale.getDefault()).format(cal.time)
                vouchers.filter { isoOf(it).startsWith(lastMonthPrefix) }
            }
            StatsPeriod.CUSTOM -> {
                val s = if (startDate.isNotBlank()) startDate else "1970-01-01"
                val e = if (endDate.isNotBlank()) endDate else "2099-12-31"
                vouchers.filter { isoOf(it) in s..e }
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Chiffres financiers : USER voit uniquement ses propres chiffres selon la colonne "Validé Par" (repli userId si vide) ;
    // ADMIN et SUPER_USER voient tous les chiffres sans limite.
    val statsFilteredVouchers: StateFlow<List<Voucher>> = combine(
        periodFilteredAllVouchers,
        _currentSession
    ) { vouchers, session ->
        if (session?.isRegularUser == true) {
            vouchers.filter { it.isAttributedTo(session) }
        } else {
            vouchers
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Search and Filters for Screen 1 (VouchersList)
    val searchQuery = MutableStateFlow("")
    val filterOriginCountry = MutableStateFlow(repository.getSavedOriginCountryFilter()) // TOUS, MAROC, FRANCE
    val filterDeliveryStatus = MutableStateFlow("TOUS") // TOUS, EN_ATTENTE, EN_TRANSIT, ARRIVE_AGENCE, LIVRE, ANNULE
    val filterPaymentStatus = MutableStateFlow("TOUS")  // TOUS, PAYE, NON_PAYE, AVANCE
    val filterDestination = MutableStateFlow("TOUTES")
    val filterStudentOnly = MutableStateFlow(false)

    // Multi-selection for Batch Actions
    val selectedVoucherIds = MutableStateFlow<Set<String>>(emptySet())
    val isMultiSelectMode = MutableStateFlow(false)

    fun setOriginCountryFilter(origin: String) {
        val normalized = Voucher.normalizeOriginFilter(origin)
        if (filterOriginCountry.value != normalized) {
            clearSelection()
            filterOriginCountry.value = normalized
            repository.saveOriginCountryFilter(normalized)
        }
    }

    // Filtered Vouchers
    val filteredVouchers: StateFlow<List<Voucher>> = combine(
        combine(rawVouchers, searchQuery, filterOriginCountry) { vouchers, query, origin ->
            Triple(vouchers, query, origin)
        },
        combine(filterDeliveryStatus, filterPaymentStatus, filterDestination, filterStudentOnly) { deliv, pay, dest, studentOnly ->
            listOf(deliv, pay, dest, studentOnly.toString())
        }
    ) { (vouchers, query, origin), otherFilters ->
        val delivStatus = otherFilters[0]
        val payStatus = otherFilters[1]
        val destination = otherFilters[2]
        val studentOnly = otherFilters[3].toBoolean()

        vouchers.filter { v ->
            val matchesOrigin = when (origin) {
                Voucher.ORIGIN_MAROC -> v.originCountry == Voucher.ORIGIN_MAROC
                Voucher.ORIGIN_FRANCE -> v.originCountry == Voucher.ORIGIN_FRANCE
                else -> true
            }

            val matchesQuery = query.isBlank() ||
                    v.trackingNumber.contains(query, ignoreCase = true) ||
                    v.senderName.contains(query, ignoreCase = true) ||
                    v.senderPhone.contains(query, ignoreCase = true) ||
                    v.senderCin.contains(query, ignoreCase = true) ||
                    v.recipientName.contains(query, ignoreCase = true) ||
                    v.recipientPhone.contains(query, ignoreCase = true) ||
                    v.departureCity.contains(query, ignoreCase = true) ||
                    v.destinationCity.contains(query, ignoreCase = true) ||
                    v.retrievalCode.contains(query, ignoreCase = true) ||
                    v.pickupCin.contains(query, ignoreCase = true)

            val matchesDelivery = when (delivStatus) {
                "TOUS" -> Voucher.normalizeStatus(v.status) != "LIVRE"
                else -> Voucher.normalizeStatus(v.status) == Voucher.normalizeStatus(delivStatus)
            }

            val matchesPayment = when (payStatus) {
                "TOUS" -> true
                else -> Voucher.normalizePaymentStatus(v.paymentStatus) == Voucher.normalizePaymentStatus(payStatus)
            }

            val matchesDest = when (destination) {
                "TOUTES" -> true
                else -> v.destinationCity.equals(destination, ignoreCase = true)
            }

            val matchesStudent = !studentOnly || v.isStudent

            matchesOrigin && matchesQuery && matchesDelivery && matchesPayment && matchesDest && matchesStudent
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Active detail & dialogs
    val activeVoucher = MutableStateFlow<Voucher?>(null)
    val showReceiptDialog = MutableStateFlow(false)
    val showDeliveryDialog = MutableStateFlow(false)

    // Tracking & QR scanner result
    val scannedVoucher = MutableStateFlow<Voucher?>(null)
    val scanErrorMessage = MutableStateFlow<String?>(null)
    val isBarcodeVerified = MutableStateFlow(false)
    val scanSuccessNotice = MutableStateFlow<String?>(null)

    // Sync state (PostgreSQL legacy + global)
    val isSyncing = MutableStateFlow(false)
    val toastMessage = MutableStateFlow<String?>(null)

    // Last departure city memory & editing state
    val lastDepartureCity = MutableStateFlow("Casablanca")
    val editingVoucher = MutableStateFlow<Voucher?>(null)

    init {
        viewModelScope.launch {
            repository.initializeDefaults()
            repository.seedCarriersFromVouchers(pushRemote = false)
            repository.seedConfiguredDeparturesIfEmpty(pushRemote = false)
            repository.cleanupExpiredParcelPhotos(getApplication())
            updateManager.cleanupOldUpdateFiles()
            lastDepartureCity.value = repository.getLastDepartureCity()

            // Restaurer session locale si valide, puis vérifier auprès du serveur et synchroniser
            val savedSession = repository.getActiveSession()
            if (savedSession != null && !savedSession.isExpired) {
                applySession(savedSession)
                if (networkObserver.isCurrentlyConnected()) {
                    verifyAndSyncOnStartup()
                    checkForAppUpdate(manual = false)
                }
            } else {
                if (savedSession != null && savedSession.isExpired) {
                    repository.logout()
                }
                if (networkObserver.isCurrentlyConnected()) {
                    refreshPublicAccounts(silent = true)
                    checkForAppUpdate(manual = false)
                }
            }
        }

        // Synchronisation automatique dès que Internet revient
        viewModelScope.launch {
            var previousStatus = networkStatus.value
            networkStatus.collect { status ->
                if (status == NetworkStatus.ONLINE && previousStatus == NetworkStatus.OFFLINE) {
                    if (_currentSession.value != null) {
                        syncGoogleSheetsNow(silent = true)
                        checkForAppUpdate(manual = false)
                    } else {
                        refreshPublicAccounts(silent = true)
                    }
                }
                previousStatus = status
            }
        }

        // Actualisation périodique automatique toutes les 2 minutes quand connecté (+ contrôle mise à jour auto espacé de 5 min)
        viewModelScope.launch {
            while (isActive) {
                delay(120_000L)
                if (_currentSession.value != null &&
                    networkStatus.value == NetworkStatus.ONLINE &&
                    !isSheetsSyncing.value &&
                    !isBackgroundSyncing.value &&
                    pendingConflict.value == null
                ) {
                    syncGoogleSheetsNow(silent = true)
                    checkForAppUpdate(manual = false)
                }
            }
        }

        // Maintenir la fiche détail ouverte (activeVoucher) synchronisée en direct avec les mises à jour Sheet
        viewModelScope.launch {
            repository.allVouchers.collect { latestList ->
                val current = activeVoucher.value ?: return@collect
                val updated = latestList.firstOrNull { it.id == current.id }
                    ?: latestList.firstOrNull { Voucher.trackingMatchKey(it.trackingNumber) == Voucher.trackingMatchKey(current.trackingNumber) }
                if (updated == null) {
                    if (current.syncStatus == Voucher.SYNC_STATUS_SYNCED) {
                        activeVoucher.value = null
                    }
                } else if (updated != current) {
                    activeVoucher.value = updated
                }
            }
        }
    }

    private suspend fun verifyAndSyncOnStartup() {
        when (val verify = repository.verifySessionWithServer()) {
            is ApiResponse.Success -> {
                applySession(verify.data)
                syncGoogleSheetsNow(silent = true)
            }
            is ApiResponse.Error -> {
                if (verify.isUnauthorized) {
                    clearSessionState(
                        verify.message.ifBlank { "Votre accès ou code PIN a été modifié. Veuillez vous reconnecter." }
                    )
                }
            }
        }
    }

    private fun applySession(session: UserSession) {
        _currentSession.value = session
        currentAgent.value = session.toAgentProfile()
        if (session.agencyCity.isNotBlank()) {
            lastDepartureCity.value = session.agencyCity
        }
        lastUsername.value = session.username
        lastUserName.value = session.name
        lastAgencyCity.value = session.agencyCity
    }

    private fun clearSessionState(message: String? = null) {
        repository.logout()
        _currentSession.value = null
        currentAgent.value = AgentProfile(
            id = "",
            name = "",
            username = "",
            password = "",
            role = "USER",
            agencyCity = "",
            canDelete = false,
            canValidate = false
        )
        activeVoucher.value = null
        showReceiptDialog.value = false
        showDeliveryDialog.value = false
        pendingConflict.value = null
        clearScannedVoucher()
        editingVoucher.value = null
        serverHistory.value = emptyList()
        activeDeliveryGroupId.value = null
        groupEligibleAccounts.value = emptyList()
        groupEligibleAccountsError.value = null
        clearSelection()
        if (!message.isNullOrBlank()) {
            showToast(message)
        }
        refreshPublicAccounts(silent = true)
    }

    fun canEditVoucher(voucher: Voucher): Boolean {
        val session = _currentSession.value ?: return false
        return session.isAdmin || session.isSuperUser || voucher.isOwnedBy(session) || voucher.isAttributedTo(session)
    }

    fun canUpdateStatusOrPickupCin(voucher: Voucher): Boolean {
        return _currentSession.value != null
    }

    fun canAssignNationalTransfer(voucher: Voucher): Boolean {
        val session = _currentSession.value ?: return false
        if (session.isAdmin) return true
        return voucher.nationalTransferId.isBlank()
    }

    fun canViewVoucherAmounts(voucher: Voucher): Boolean {
        return voucher.canUserViewAmounts(_currentSession.value)
    }

    fun canDeleteVoucher(voucher: Voucher): Boolean {
        return voucher.canUserDelete(_currentSession.value)
    }

    fun refreshPublicAccounts(silent: Boolean = false) {
        viewModelScope.launch {
            isLoadingAccounts.value = true
            if (!silent) accountsError.value = null
            var res = repository.fetchPublicAccounts()
            if (res is ApiResponse.Error && (res.isNetworkError || res.code == "EMPTY_RESPONSE") && publicAccounts.value.isEmpty()) {
                delay(1_500L)
                res = repository.fetchPublicAccounts()
            }
            when (res) {
                is ApiResponse.Success -> {
                    publicAccounts.value = res.data
                    accountsError.value = null
                }
                is ApiResponse.Error -> {
                    if (!silent || publicAccounts.value.isEmpty()) {
                        accountsError.value = res.message
                    }
                }
            }
            isLoadingAccounts.value = false
        }
    }

    fun registerAccount(fullName: String, agencyCity: String, pin: String, confirmPin: String, onSuccess: () -> Unit = {}) {
        val cleanName = fullName.trim()
        val cleanCity = agencyCity.trim()
        val cleanPin = pin.trim()
        val cleanConfirm = confirmPin.trim()

        if (cleanName.length < 2) {
            authError.value = "Veuillez saisir votre nom complet."
            return
        }
        if (cleanCity.length < 2) {
            authError.value = "Veuillez saisir le lieu de votre agence."
            return
        }
        if (!cleanPin.matches(Regex("^\\d{4}$"))) {
            authError.value = "Le code PIN doit contenir exactement 4 chiffres."
            return
        }
        if (cleanPin != cleanConfirm) {
            authError.value = "Les deux codes PIN ne correspondent pas."
            return
        }

        viewModelScope.launch {
            isRegisteringAccount.value = true
            authError.value = null
            registrationMessage.value = null
            when (val res = repository.registerAccountWithGoogleSheets(cleanName, cleanCity, cleanPin)) {
                is ApiResponse.Success -> {
                    registrationMessage.value = res.message.ifBlank {
                        "Compte créé ! En attente de validation et d'attribution de vos droits sur Google Sheets."
                    }
                    refreshPublicAccounts(silent = true)
                    onSuccess()
                }
                is ApiResponse.Error -> {
                    authError.value = formatAuthServerError(res.message)
                }
            }
            isRegisteringAccount.value = false
        }
    }

    fun loginSelectedAccount(userId: String, pin: String) {
        val cleanPin = pin.trim()
        if (userId.isBlank()) {
            authError.value = "Veuillez sélectionner votre compte."
            return
        }
        if (!cleanPin.matches(Regex("^\\d{4}$"))) {
            authError.value = "Le code PIN doit contenir exactement 4 chiffres."
            return
        }

        viewModelScope.launch {
            authLoading.value = true
            authError.value = null
            when (val res = repository.loginAccountWithPin(userId, cleanPin)) {
                is ApiResponse.Success -> {
                    applySession(res.data)
                    authLoading.value = false
                    val welcomeCity = res.data.agencyCity.takeIf { it.isNotBlank() }?.let { " • $it" } ?: ""
                    showToast("Bienvenue ${res.data.name}$welcomeCity")
                    syncGoogleSheetsNow(silent = false)
                    if (res.data.isAdmin) {
                        refreshServerHistory(silent = true)
                    } else {
                        serverHistory.value = emptyList()
                    }
                }
                is ApiResponse.Error -> {
                    authLoading.value = false
                    authError.value = formatAuthServerError(res.message)
                    if (res.isAccountPending || res.isAccountSuspended) {
                        refreshPublicAccounts(silent = true)
                    }
                }
            }
        }
    }

    private fun formatAuthServerError(rawMessage: String): String {
        val lower = rawMessage.lowercase(Locale.ROOT)
        return if (lower.contains("6 chiffre") || lower.contains("six chiffre") || lower.contains("6 digit")) {
            "Votre script Google Sheets en ligne utilise encore l'ancienne règle (PIN à 6 chiffres). " +
                "Remplacez le code dans Apps Script par le nouveau Code.gs (PIN 4 chiffres), " +
                "puis cliquez : Déployer → Gérer les déploiements → Modifier (crayon) → Nouvelle version → Déployer."
        } else {
            rawMessage
        }
    }

    fun loginSimpleUser(name: String, agencyCity: String, webAppUrl: String) {
        val cleanName = name.trim()
        val cleanCity = agencyCity.trim()
        val cleanUrl = webAppUrl.trim().ifBlank { AgencyConfig.DEFAULT_GOOGLE_SHEETS_URL }

        if (cleanName.isBlank()) {
            authError.value = "Veuillez saisir votre nom."
            return
        }
        if (cleanCity.isBlank()) {
            authError.value = "Veuillez saisir la ville de votre agence."
            return
        }

        lastUserName.value = cleanName
        lastAgencyCity.value = SavedCity.toTitleCase(cleanCity)

        viewModelScope.launch {
            authLoading.value = true
            authError.value = null
            when (val res = repository.loginSimpleUserWithGoogleSheets(cleanName, cleanCity, cleanUrl)) {
                is ApiResponse.Success -> {
                    applySession(res.data)
                    authLoading.value = false
                    showToast("Bienvenue ${res.data.name} • Agence ${res.data.agencyCity}")
                    syncGoogleSheetsNow(silent = false)
                }
                is ApiResponse.Error -> {
                    authLoading.value = false
                    authError.value = res.message
                }
            }
        }
    }

    fun loginWithPin(username: String, pin: String, webAppUrl: String) {
        val cleanUser = username.trim()
        val cleanPin = pin.trim()
        val cleanUrl = webAppUrl.trim().ifBlank { AgencyConfig.DEFAULT_GOOGLE_SHEETS_URL }

        if (cleanUrl.isBlank()) {
            authError.value = "Veuillez renseigner l'URL du Web App Google Apps Script (/exec)."
            return
        }
        if (cleanUser.isBlank()) {
            authError.value = "Veuillez saisir votre identifiant."
            return
        }
        if (!cleanPin.matches(Regex("^\\d{4}$"))) {
            authError.value = "Le code PIN doit contenir exactement 4 chiffres."
            return
        }

        viewModelScope.launch {
            authLoading.value = true
            authError.value = null
            when (val res = repository.loginWithGoogleSheets(cleanUser, cleanPin, cleanUrl)) {
                is ApiResponse.Success -> {
                    applySession(res.data)
                    authLoading.value = false
                    showToast("Bienvenue ${res.data.name}")
                    syncGoogleSheetsNow(silent = false)
                    if (res.data.isAdmin) {
                        refreshServerHistory(silent = true)
                    } else {
                        serverHistory.value = emptyList()
                    }
                }
                is ApiResponse.Error -> {
                    authLoading.value = false
                    authError.value = formatAuthServerError(res.message)
                }
            }
        }
    }

    fun switchToAdmin(username: String, pin: String, onSuccess: () -> Unit = {}) {
        val cleanUser = username.trim()
        val cleanPin = pin.trim()
        val cleanUrl = agencyConfig.value.googleSheetsUrl.trim().ifBlank { AgencyConfig.DEFAULT_GOOGLE_SHEETS_URL }

        if (cleanUser.isBlank()) {
            authError.value = "Veuillez saisir l'identifiant administrateur."
            return
        }
        if (!cleanPin.matches(Regex("^\\d{4}$"))) {
            authError.value = "Le code PIN doit contenir exactement 4 chiffres."
            return
        }

        viewModelScope.launch {
            authLoading.value = true
            authError.value = null
            when (val res = repository.loginWithGoogleSheets(cleanUser, cleanPin, cleanUrl)) {
                is ApiResponse.Success -> {
                    applySession(res.data)
                    authLoading.value = false
                    onSuccess()
                    showToast("Connecté : ${res.data.name}${if (res.data.agencyCity.isNotBlank()) " • ${res.data.agencyCity}" else ""}")
                    syncGoogleSheetsNow(silent = false)
                    if (res.data.isAdmin) {
                        refreshServerHistory(silent = true)
                    }
                }
                is ApiResponse.Error -> {
                    authLoading.value = false
                    authError.value = formatAuthServerError(res.message)
                }
            }
        }
    }

    fun switchBackToSavedUser() {
        viewModelScope.launch {
            authLoading.value = true
            authError.value = null
            when (val res = repository.switchBackToSavedUserAccount()) {
                is ApiResponse.Success -> {
                    applySession(res.data)
                    serverHistory.value = emptyList()
                    authLoading.value = false
                    showToast("Retour sur votre compte : ${res.data.name} (${res.data.agencyCity})")
                    syncGoogleSheetsNow(silent = true)
                }
                is ApiResponse.Error -> {
                    authLoading.value = false
                    showToast(res.message)
                }
            }
        }
    }

    fun testServerConnection(webAppUrl: String) {
        if (_currentSession.value?.isAdmin != true) {
            showToast("Paramètres serveur réservés à l'administrateur.")
            return
        }
        val cleanUrl = webAppUrl.trim()
        if (cleanUrl.isBlank()) {
            serverPingMessage.value = "Saisissez d'abord l'URL /exec."
            return
        }
        viewModelScope.launch {
            isTestingServer.value = true
            serverPingMessage.value = null
            repository.saveGoogleSheetsUrl(cleanUrl)
            when (val res = repository.pingGoogleSheetsServer(cleanUrl)) {
                is ApiResponse.Success -> {
                    serverPingMessage.value = "Serveur connecté : ${res.data}"
                }
                is ApiResponse.Error -> {
                    serverPingMessage.value = "Erreur serveur : ${res.message}"
                }
            }
            isTestingServer.value = false
        }
    }

    fun updateGoogleSheetsUrl(url: String) {
        if (_currentSession.value?.isAdmin != true) {
            showToast("Paramètres serveur réservés à l'administrateur.")
            return
        }
        viewModelScope.launch {
            repository.saveGoogleSheetsUrl(url)
            showToast("URL Google Apps Script enregistrée.")
        }
    }

    fun logout() {
        clearSessionState("Vous êtes déconnecté.")
    }

    fun syncGoogleSheetsNow(silent: Boolean = false) {
        if (_currentSession.value == null || isSheetsSyncing.value || isBackgroundSyncing.value) return
        viewModelScope.launch {
            if (silent) {
                isBackgroundSyncing.value = true
            } else {
                isSheetsSyncing.value = true
            }
            val summary: FullSyncSummary = try {
                repository.syncAllWithGoogleSheets(silent = silent)
            } catch (e: Exception) {
                FullSyncSummary(errorCount = 1, message = e.message ?: "Erreur de synchronisation.")
            } finally {
                if (silent) {
                    isBackgroundSyncing.value = false
                } else {
                    isSheetsSyncing.value = false
                }
            }

            if (summary.unauthorized) {
                clearSessionState(summary.message)
                return@launch
            }

            summary.updatedSession?.let { updated ->
                val previous = _currentSession.value
                val changed = previous == null ||
                    previous.name != updated.name ||
                    previous.agencyCity != updated.agencyCity ||
                    previous.role != updated.role ||
                    previous.canDelete != updated.canDelete ||
                    previous.canValidate != updated.canValidate ||
                    previous.canCreateGroup != updated.canCreateGroup
                applySession(updated)
                if (changed && silent) {
                    showToast("Profil mis à jour depuis Google Sheets.")
                }
            }

            if (summary.message.isNotBlank()) {
                lastSheetsSyncMessage.value = summary.message
            }

            if (!silent || summary.autoResolvedCount > 0) {
                val msg = summary.message.ifBlank { "Synchronisation Google Sheets terminée." }
                showToast(msg)
            }
        }
    }

    fun resolveAllConflictsUseServer() {
        if (_currentSession.value == null) return
        if (isSheetsSyncing.value) {
            showToast("Synchronisation déjà en cours, veuillez patienter...")
            return
        }
        viewModelScope.launch {
            isSheetsSyncing.value = true
            when (val res = repository.resolveAllConflictsKeepServer()) {
                is ApiResponse.Success -> {
                    isSheetsSyncing.value = false
                    val (aligned, queued) = res.data
                    val fallbackMsg = buildString {
                        if (aligned > 0) append("$aligned doublon(s)/conflit(s) aligné(s) avec Google Sheets")
                        if (aligned > 0 && queued > 0) append(" • ")
                        if (queued > 0) append("$queued remis en file d'envoi")
                        if (aligned == 0 && queued == 0) append("Aucun conflit à résoudre.")
                    }
                    showToast(res.message.ifBlank { fallbackMsg })
                    if (queued > 0) {
                        syncGoogleSheetsNow(silent = true)
                    }
                }
                is ApiResponse.Error -> {
                    isSheetsSyncing.value = false
                    if (res.isUnauthorized) {
                        clearSessionState(res.message)
                    } else {
                        showToast(res.message)
                    }
                }
            }
        }
    }

    fun resolveDuplicatesWithNewTrackingNumbers() {
        if (_currentSession.value == null) return
        if (isSheetsSyncing.value) {
            showToast("Synchronisation déjà en cours, veuillez patienter...")
            return
        }
        viewModelScope.launch {
            isSheetsSyncing.value = true
            when (val res = repository.resolveDuplicatesWithNewTrackingNumbers()) {
                is ApiResponse.Success -> {
                    isSheetsSyncing.value = false
                    val renamed = res.data
                    if (renamed > 0) {
                        showToast(res.message.ifBlank { "$renamed doublon(s) renommé(s) — envoi en cours..." })
                        syncGoogleSheetsNow(silent = false)
                    } else {
                        showToast("Aucun doublon à renommer.")
                    }
                }
                is ApiResponse.Error -> {
                    isSheetsSyncing.value = false
                    if (res.isUnauthorized) {
                        clearSessionState(res.message)
                    } else {
                        showToast(res.message)
                    }
                }
            }
        }
    }

    fun deleteLocalDuplicate(voucher: Voucher) {
        viewModelScope.launch {
            repository.deleteLocalDuplicate(voucher)
            if (activeVoucher.value?.id == voucher.id) {
                activeVoucher.value = null
            }
            showToast("Doublon local ${voucher.trackingNumber} supprimé (Google Sheets intact).")
        }
    }

    fun convertAllPricesDhToEuro(forceAll: Boolean) {
        if (isSheetsSyncing.value) {
            showToast("Synchronisation déjà en cours, veuillez patienter...")
            return
        }
        viewModelScope.launch {
            val count = repository.recalculateAllOldPricesDhToEuro(forceAll = forceAll)
            if (count > 0) {
                showToast("$count bon(s) converti(s) en Euro (€). Synchronisation en cours...")
                syncGoogleSheetsNow(silent = false)
            } else {
                showToast(
                    if (forceAll) "Aucun bon à convertir."
                    else "Tous les bons sont déjà en Euro (€)."
                )
            }
        }
    }

    fun refreshServerHistory(silent: Boolean = false) {
        val session = _currentSession.value ?: return
        if (!session.isAdmin) {
            serverHistory.value = emptyList()
            serverHistoryError.value = null
            if (!silent) showToast("Historique réservé à l'administrateur.")
            return
        }
        viewModelScope.launch {
            isLoadingHistory.value = true
            serverHistoryError.value = null
            when (val res = repository.fetchServerHistory(150)) {
                is ApiResponse.Success -> {
                    serverHistory.value = res.data
                }
                is ApiResponse.Error -> {
                    if (res.isUnauthorized) {
                        clearSessionState(res.message)
                    } else {
                        serverHistoryError.value = res.message
                        if (!silent) showToast(res.message)
                    }
                }
            }
            isLoadingHistory.value = false
        }
    }

    fun resolveConflictUseServer(conflict: SyncOutcome.VersionConflict) {
        viewModelScope.launch {
            val serverVoucher = conflict.serverVoucher
            if (serverVoucher != null) {
                val merged = repository.resolveConflictKeepServer(conflict.localVoucher, serverVoucher)
                if (activeVoucher.value?.id == merged.id) activeVoucher.value = merged
                pendingConflict.value = null
                showToast("Version serveur v${merged.version} rechargée.")
            } else {
                pendingConflict.value = null
                syncGoogleSheetsNow(silent = false)
            }
        }
    }

    fun resolveConflictForceLocal(conflict: SyncOutcome.VersionConflict) {
        viewModelScope.launch {
            val serverVersion = conflict.serverVoucher?.version ?: conflict.localVoucher.version
            val outcome = repository.resolveConflictForceLocal(conflict.localVoucher, serverVersion)
            pendingConflict.value = null
            handleSyncOutcome(outcome)
        }
    }

    fun dismissConflictDialog() {
        pendingConflict.value = null
    }

    private fun handleSyncOutcome(outcome: SyncOutcome) {
        when (outcome) {
            is SyncOutcome.Confirmed -> showToast(outcome.message)
            is SyncOutcome.QueuedOffline -> showToast(outcome.message)
            is SyncOutcome.VersionConflict -> {
                pendingConflict.value = outcome
                showToast(outcome.message)
            }
            is SyncOutcome.Rejected -> {
                if (outcome.code == "UNAUTHORIZED" || outcome.code == "SESSION_EXPIRED") {
                    clearSessionState(outcome.message)
                } else {
                    showToast("Refus serveur : ${outcome.message}")
                }
            }
        }
    }

    fun startEditingVoucher(voucher: Voucher) {
        if (!canEditVoucher(voucher)) {
            showToast("Accès refusé : vous ne pouvez modifier que vos propres bons.")
            return
        }
        editingVoucher.value = voucher
    }

    fun clearEditingVoucher() {
        editingVoucher.value = null
    }

    fun setLastDepartureCity(city: String) {
        viewModelScope.launch {
            repository.setLastDepartureCity(city)
            lastDepartureCity.value = repository.getLastDepartureCity()
        }
    }

    fun showToast(msg: String) {
        toastMessage.value = msg
    }

    fun dismissToast() {
        toastMessage.value = null
    }

    fun switchProfile(profile: AgentProfile) {
        // Conservé pour compatibilité interne, les rôles réels sont gérés par session serveur
        if (_currentSession.value?.isAdmin == true) {
            currentAgent.value = profile
            showToast("Profil actif : ${profile.name} (${profile.role})")
        } else {
            showToast("Changement de profil réservé à la connexion serveur.")
        }
    }

    // Toggle Multi-selection
    fun toggleSelectVoucher(id: String) {
        val current = selectedVoucherIds.value.toMutableSet()
        if (current.contains(id)) {
            current.remove(id)
        } else {
            current.add(id)
        }
        selectedVoucherIds.value = current
        if (current.isEmpty()) {
            isMultiSelectMode.value = false
        }
    }

    fun selectAllFiltered() {
        val allIds = filteredVouchers.value.map { it.id }.toSet()
        selectedVoucherIds.value = allIds
        isMultiSelectMode.value = true
    }

    fun clearSelection() {
        selectedVoucherIds.value = emptySet()
        isMultiSelectMode.value = false
    }

    // Batch Actions
    fun batchValidateSelected() {
        viewModelScope.launch {
            val ids = selectedVoucherIds.value.toList()
            val synced = repository.batchValidate(ids, currentAgent.value.name)
            clearSelection()
            showToast(
                if (synced == ids.size) "$synced/${ids.size} bon(s) validé(s) et confirmé(s) sur Google Sheets"
                else "${ids.size} bon(s) validé(s) localement ($synced synchronisé(s), reste en file d'attente)"
            )
        }
    }

    fun batchChangeStatus(newStatus: String) {
        viewModelScope.launch {
            val normalizedStatus = Voucher.normalizeStatus(newStatus)
            val ids = selectedVoucherIds.value.toList()
            val synced = repository.batchUpdateStatus(ids, normalizedStatus, currentAgent.value.name)
            clearSelection()
            showToast(
                when {
                    normalizedStatus == "LIVRE" && synced == ids.size ->
                        "$synced/${ids.size} bon(s) livré(s), archivé(s) et synchronisé(s)"
                    normalizedStatus == "LIVRE" ->
                        "${ids.size} bon(s) livré(s) et archivé(s) ($synced synchronisé(s), reste en attente)"
                    synced == ids.size ->
                        "Statut mis à jour et confirmé sur Google Sheets ($synced/${ids.size})"
                    else ->
                        "Statut mis à jour localement ($synced/${ids.size} synchronisé(s), reste en attente)"
                }
            )
        }
    }

    fun batchMarkPaid() {
        viewModelScope.launch {
            val ids = selectedVoucherIds.value.toList()
            val synced = repository.batchMarkPaid(ids, currentAgent.value.name)
            clearSelection()
            showToast(
                if (synced == ids.size) "$synced/${ids.size} bon(s) payé(s) et confirmé(s) sur Google Sheets"
                else "${ids.size} bon(s) payé(s) localement ($synced synchronisé(s), reste en attente)"
            )
        }
    }

    fun batchDeleteSelected() {
        viewModelScope.launch {
            val ids = selectedVoucherIds.value.toList()
            val selected = rawVouchers.value.filter { it.id in ids }
            val allowedIds = selected.filter { canDeleteVoucher(it) }.map { it.id }
            val skippedCount = selected.size - allowedIds.size
            if (allowedIds.isEmpty()) {
                clearSelection()
                showToast("Accès refusé : vous ne pouvez supprimer que vos propres bons.")
                return@launch
            }
            val outcome = repository.batchDeleteAndSync(allowedIds)
            clearSelection()
            if (skippedCount > 0) {
                showToast("$skippedCount bon(s) d'autres utilisateurs ignoré(s) (suppression réservée à leur créateur ou Admin).")
            } else {
                handleSyncOutcome(outcome)
            }
        }
    }

    // Single Voucher Actions
    fun validateVoucher(voucher: Voucher, notes: String = "") {
        if (!canEditVoucher(voucher)) {
            showToast("Accès refusé pour ce bon.")
            return
        }
        viewModelScope.launch {
            val outcome = repository.validateVoucher(voucher.id, currentAgent.value.name, notes)
            if (outcome is SyncOutcome.Confirmed && outcome.voucher != null) {
                activeVoucher.value = outcome.voucher
            } else if (outcome is SyncOutcome.QueuedOffline && outcome.voucher != null) {
                activeVoucher.value = outcome.voucher
            }
            handleSyncOutcome(outcome)
        }
    }

    fun updateVoucherStatus(voucher: Voucher, newStatus: String) {
        if (!canUpdateStatusOrPickupCin(voucher)) {
            showToast("Veuillez vous connecter pour modifier le statut.")
            return
        }
        viewModelScope.launch {
            val normalizedStatus = Voucher.normalizeStatus(newStatus)
            val cleanedItemsJson = Voucher.serializeItems(voucher.parseItems())
            val history = voucher.parseHistory().toMutableList()
            history.add(
                AuditEntry(
                    authorName = currentAgent.value.name,
                    actionType = "STATUT_UPDATE",
                    title = "Statut: $normalizedStatus",
                    motif = "Modification mobile",
                    changes = "status: ${voucher.status} -> $normalizedStatus"
                )
            )
            val updated = voucher.copy(
                status = normalizedStatus,
                itemsJson = cleanedItemsJson,
                historyJson = Voucher.serializeHistory(history),
                updatedAt = System.currentTimeMillis()
            )
            val outcome = repository.updateAndSyncVoucher(
                oldVoucher = voucher,
                updatedVoucher = updated,
                changedFields = "Statut (${voucher.status} -> $normalizedStatus)"
            )
            val resultVoucher = when (outcome) {
                is SyncOutcome.Confirmed -> outcome.voucher ?: updated
                is SyncOutcome.QueuedOffline -> outcome.voucher ?: updated
                else -> updated
            }
            activeVoucher.value = resultVoucher
            if (scannedVoucher.value?.id == voucher.id) {
                scannedVoucher.value = resultVoucher
            }
            if (normalizedStatus == "LIVRE") {
                val updatedSelection = selectedVoucherIds.value - voucher.id
                selectedVoucherIds.value = updatedSelection
                if (updatedSelection.isEmpty()) isMultiSelectMode.value = false
            }
            if (normalizedStatus == "LIVRE" && outcome is SyncOutcome.Confirmed) {
                showToast("Bon #${voucher.trackingNumber} livré et déplacé dans les Archives.")
            } else if (normalizedStatus == "LIVRE" && outcome is SyncOutcome.QueuedOffline) {
                showToast("Bon #${voucher.trackingNumber} livré et archivé localement (synchro en attente).")
            } else {
                handleSyncOutcome(outcome)
            }
        }
    }

    fun updateVoucherStatusAndPayment(
        voucher: Voucher,
        newStatus: String,
        newPaymentStatus: String,
        newAdvanceAmount: Double,
        updatePayment: Boolean = true
    ) {
        if (!canUpdateStatusOrPickupCin(voucher)) {
            showToast("Veuillez vous connecter pour modifier le statut.")
            return
        }
        val normalizedNewStatus = Voucher.normalizeStatus(newStatus)
        val statusChanged = Voucher.normalizeStatus(voucher.status) != normalizedNewStatus
        val isAlreadyPaid = voucher.isPaid
        val canUpdatePay = updatePayment && !isAlreadyPaid && canEditVoucher(voucher)
        val (safeAdvance, safeRemaining, effectivePaymentStatus) = Voucher.reconcileFinancials(
            totalPrice = voucher.totalPrice,
            advanceAmount = newAdvanceAmount,
            paymentStatus = newPaymentStatus
        )
        val paymentChanged = canUpdatePay && (
            Voucher.normalizePaymentStatus(voucher.paymentStatus) != effectivePaymentStatus ||
                kotlin.math.abs(voucher.advanceAmount - safeAdvance) > Voucher.MONEY_EPSILON
            )

        if (!statusChanged && !paymentChanged) return

        viewModelScope.launch {
            val updatedItems = voucher.parseItems()

            val changeParts = mutableListOf<String>()
            if (statusChanged) {
                changeParts.add("Statut (${voucher.status} -> $normalizedNewStatus)")
            }
            if (paymentChanged) {
                val advNote = if (effectivePaymentStatus == "AVANCE") " (${Voucher.roundCurrency(safeAdvance)})" else ""
                changeParts.add("Paiement (${voucher.paymentStatus} -> $effectivePaymentStatus$advNote)")
            }
            val changedLabel = changeParts.joinToString(", ")

            val history = voucher.parseHistory().toMutableList()
            history.add(
                AuditEntry(
                    authorName = currentAgent.value.name.ifBlank { "Agent" },
                    actionType = if (statusChanged && paymentChanged) "STATUT_PAIEMENT_UPDATE" else if (paymentChanged) "PAIEMENT_UPDATE" else "STATUT_UPDATE",
                    title = buildString {
                        if (statusChanged) append("Statut: $normalizedNewStatus")
                        if (statusChanged && paymentChanged) append(" • ")
                        if (paymentChanged) append("Paiement: $effectivePaymentStatus")
                    },
                    motif = "Modification rapide mobile",
                    changes = changedLabel
                )
            )

            val updated = voucher.copy(
                status = if (statusChanged) normalizedNewStatus else voucher.status,
                paymentStatus = if (paymentChanged) effectivePaymentStatus else voucher.paymentStatus,
                advanceAmount = if (paymentChanged) Voucher.roundCurrency(safeAdvance) else voucher.advanceAmount,
                remainingAmount = if (paymentChanged) safeRemaining else voucher.remainingAmount,
                itemsJson = Voucher.serializeItems(updatedItems),
                historyJson = Voucher.serializeHistory(history),
                updatedAt = System.currentTimeMillis()
            )
            val outcome = repository.updateAndSyncVoucher(
                oldVoucher = voucher,
                updatedVoucher = updated,
                changedFields = changedLabel
            )
            val resultVoucher = when (outcome) {
                is SyncOutcome.Confirmed -> outcome.voucher ?: updated
                is SyncOutcome.QueuedOffline -> outcome.voucher ?: updated
                else -> updated
            }
            activeVoucher.value = resultVoucher
            if (scannedVoucher.value?.id == voucher.id) {
                scannedVoucher.value = resultVoucher
            }
            if (normalizedNewStatus == "LIVRE" && statusChanged) {
                val updatedSelection = selectedVoucherIds.value - voucher.id
                selectedVoucherIds.value = updatedSelection
                if (updatedSelection.isEmpty()) isMultiSelectMode.value = false
            }
            if (normalizedNewStatus == "LIVRE" && statusChanged && outcome is SyncOutcome.Confirmed) {
                val paySuffix = if (paymentChanged) " • Paiement: $effectivePaymentStatus" else ""
                showToast("Bon #${voucher.trackingNumber} livré et archivé$paySuffix.")
            } else if (normalizedNewStatus == "LIVRE" && statusChanged && outcome is SyncOutcome.QueuedOffline) {
                val paySuffix = if (paymentChanged) " • Paiement: $effectivePaymentStatus" else ""
                showToast("Bon #${voucher.trackingNumber} livré et archivé localement$paySuffix.")
            } else {
                handleSyncOutcome(outcome)
            }
        }
    }

    fun confirmPickupWithCin(
        voucher: Voucher,
        pickupCin: String,
        markAsDelivered: Boolean = true
    ) {
        if (!canUpdateStatusOrPickupCin(voucher)) {
            showToast("Veuillez vous connecter pour enregistrer la CIN ou la livraison.")
            return
        }
        viewModelScope.launch {
            val cleanCin = pickupCin.trim().uppercase(Locale.US)
            val newStatus = if (markAsDelivered) "LIVRE" else voucher.status
            val updatedItems = voucher.parseItems()

            val history = voucher.parseHistory().toMutableList()
            history.add(
                AuditEntry(
                    authorName = currentAgent.value.name.ifBlank { "Agent" },
                    actionType = "RETRAIT_COLIS",
                    title = if (cleanCin.isNotBlank()) "Colis récupéré (CIN: $cleanCin)" else "Colis livré / récupéré",
                    motif = if (markAsDelivered) "Remise des colis au client" else "Enregistrement CIN retrait",
                    changes = buildString {
                        if (voucher.pickupCin != cleanCin) {
                            append("CIN Retrait: '${voucher.pickupCin}' -> '$cleanCin'")
                        }
                        if (markAsDelivered && Voucher.normalizeStatus(voucher.status) != "LIVRE") {
                            if (isNotEmpty()) append(", ")
                            append("Statut: ${voucher.status} -> LIVRE")
                        }
                    }.ifBlank { "Vérification retrait" }
                )
            )

            val updated = voucher.copy(
                status = newStatus,
                pickupCin = cleanCin,
                itemsJson = Voucher.serializeItems(updatedItems),
                historyJson = Voucher.serializeHistory(history),
                updatedAt = System.currentTimeMillis()
            )
            val changedFields = buildString {
                if (voucher.status != newStatus) append("Statut (${voucher.status} -> $newStatus)")
                if (voucher.pickupCin != cleanCin) {
                    if (isNotEmpty()) append(", ")
                    append("CIN Retrait (${cleanCin.ifBlank { "effacée" }})")
                }
            }.ifBlank { "CIN Retrait" }

            val outcome = repository.updateAndSyncVoucher(
                oldVoucher = voucher,
                updatedVoucher = updated,
                changedFields = changedFields
            )
            val resultVoucher = when (outcome) {
                is SyncOutcome.Confirmed -> outcome.voucher ?: updated
                is SyncOutcome.QueuedOffline -> outcome.voucher ?: updated
                else -> updated
            }
            activeVoucher.value = resultVoucher
            if (scannedVoucher.value?.id == voucher.id) {
                scannedVoucher.value = resultVoucher
            }
            if (markAsDelivered) {
                val updatedSelection = selectedVoucherIds.value - voucher.id
                selectedVoucherIds.value = updatedSelection
                if (updatedSelection.isEmpty()) isMultiSelectMode.value = false
            }
            val cinNote = if (cleanCin.isNotBlank()) "CIN: $cleanCin" else "sans CIN"
            if (markAsDelivered && outcome is SyncOutcome.Confirmed) {
                showToast("Bon #${voucher.trackingNumber} livré et archivé ($cinNote).")
            } else if (markAsDelivered && outcome is SyncOutcome.QueuedOffline) {
                showToast("Bon #${voucher.trackingNumber} livré et archivé localement ($cinNote).")
            } else {
                handleSyncOutcome(outcome)
            }
        }
    }

    fun deleteVoucher(voucher: Voucher) {
        if (!canDeleteVoucher(voucher)) {
            showToast("Action interdite : vous ne pouvez supprimer que vos propres bons.")
            return
        }
        viewModelScope.launch {
            val outcome = repository.deleteAndSyncVoucher(voucher)
            if (outcome is SyncOutcome.Confirmed || outcome is SyncOutcome.QueuedOffline) {
                if (activeVoucher.value?.id == voucher.id) {
                    activeVoucher.value = null
                    showReceiptDialog.value = false
                }
            }
            handleSyncOutcome(outcome)
        }
    }

    // Create / Save Voucher
    fun createVoucher(
        manualTrackingNumber: String?,
        departureCity: String,
        destinationCity: String,
        senderName: String,
        senderCin: String,
        senderPhone: String,
        senderAddress: String,
        recipientName: String,
        recipientPhone: String,
        recipientAddress: String,
        isStudent: Boolean,
        items: List<VoucherItem>,
        totalPrice: Double,
        paymentStatus: String,
        advanceAmount: Double,
        paymentMethod: String,
        bonReelPhotoUri: String?,
        casePhotosJson: String = "[]",
        isExternalTransport: Boolean,
        externalCarrierName: String,
        externalCarrierPhone: String,
        externalCarrierVoucherRef: String,
        externalCost: Double,
        remarks: String = "",
        totalColisOverride: Int? = null,
        totalWeightKgOverride: Double? = null,
        pickupCin: String = "",
        currency: String = Voucher.CURRENCY_EUR,
        voucherDate: String? = null,
        onSuccess: (Voucher) -> Unit
    ) {
        viewModelScope.launch {
            val (tracking, seqNum) = if (!manualTrackingNumber.isNullOrBlank()) {
                val manual = Voucher.normalizeTrackingNumber(manualTrackingNumber)
                val manualDigits = manual.filter { it.isDigit() }.toLongOrNull()
                val manualSeq = manualDigits ?: agencyConfig.value.lastSequenceNumber
                if (manualDigits != null && manualDigits >= agencyConfig.value.lastSequenceNumber) {
                    repository.updateTrackingConfig(agencyConfig.value.trackingPrefix, manualDigits + 1)
                }
                Pair(manual, manualSeq)
            } else {
                val gen = repository.generateNextTrackingNumber()
                Pair(gen.trackingNumber, gen.sequenceNumber)
            }

            val today = com.example.data.model.DepartureGroup.normalizeIsoDate(voucherDate)
                .ifBlank { SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date()) }
            val totalColis = totalColisOverride ?: items.sumOf { it.quantity }.coerceAtLeast(1)
            val totalWeight = totalWeightKgOverride ?: items.sumOf { it.weightKg * it.quantity }
            val createFin = Voucher.reconcileFinancials(totalPrice, advanceAmount, paymentStatus)
            val ownerId = _currentSession.value?.userId ?: currentAgent.value.id

            val normalizedCurrency = Voucher.normalizeCurrency(currency)
            val currencySymbol = Formatters.currencySymbol(normalizedCurrency)
            val audit = listOf(
                AuditEntry(
                    timestamp = System.currentTimeMillis(),
                    authorName = currentAgent.value.name,
                    actionType = "CREATION",
                    title = "Bon créé en agence",
                    motif = "Enregistrement initial",
                    changes = "tracking: $tracking, montant: $totalPrice $currencySymbol"
                )
            )

            val canonicalDeparture = repository.ensureCitySaved(departureCity)
            val canonicalDestination = repository.ensureCitySaved(destinationCity)

            val newVoucher = Voucher(
                id = UUID.randomUUID().toString(),
                trackingNumber = tracking,
                sequenceNumber = seqNum,
                date = today,
                createdAt = System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis(),
                senderName = senderName.trim(),
                senderCin = senderCin.trim(),
                senderPhone = senderPhone.trim(),
                senderAddress = senderAddress.trim(),
                recipientName = recipientName.trim(),
                recipientDestination = canonicalDestination,
                recipientPhone = recipientPhone.trim(),
                recipientAddress = recipientAddress.trim(),
                isStudent = false,
                departureCity = canonicalDeparture,
                destinationCity = canonicalDestination,
                itemsJson = Voucher.serializeItems(items),
                totalColis = totalColis,
                totalWeightKg = totalWeight,
                totalPrice = Voucher.roundCurrency(totalPrice.coerceAtLeast(0.0)),
                currency = normalizedCurrency,
                paymentStatus = createFin.third,
                advanceAmount = createFin.first,
                remainingAmount = createFin.second,
                paymentMethod = paymentMethod,
                status = "EN_ATTENTE",
                isValidated = true,
                validatedBy = currentAgent.value.name.ifBlank { agencyConfig.value.agentName.ifBlank { "Agent" } },
                validatedAt = System.currentTimeMillis(),
                bonReelPhotoUri = bonReelPhotoUri,
                casePhotosJson = casePhotosJson,
                isExternalTransport = isExternalTransport,
                externalCarrierName = if (isExternalTransport) externalCarrierName.trim() else "",
                externalCarrierPhone = if (isExternalTransport) externalCarrierPhone.trim() else "",
                externalCarrierVoucherRef = if (isExternalTransport) externalCarrierVoucherRef.trim() else "",
                externalCost = if (isExternalTransport) Voucher.roundCurrency(externalCost.coerceAtLeast(0.0)) else 0.0,
                retrievalCode = "",
                pickupCin = pickupCin.trim().uppercase(Locale.US),
                remarks = remarks.trim(),
                historyJson = Voucher.serializeHistory(audit),
                userId = ownerId,
                updatedByUserId = ownerId,
                version = 1L,
                syncStatus = Voucher.SYNC_STATUS_PENDING_CREATE,
                pendingRequestId = UUID.randomUUID().toString()
            )

            val outcome = repository.createAndSyncVoucher(newVoucher)
            when (outcome) {
                is SyncOutcome.Confirmed -> {
                    val saved = outcome.voucher ?: newVoucher
                    lastDepartureCity.value = canonicalDeparture
                    activeVoucher.value = saved
                    showReceiptDialog.value = true
                    showToast(outcome.message)
                    onSuccess(saved)
                }
                is SyncOutcome.QueuedOffline -> {
                    val saved = outcome.voucher ?: newVoucher
                    lastDepartureCity.value = canonicalDeparture
                    activeVoucher.value = saved
                    showReceiptDialog.value = true
                    showToast(outcome.message)
                    onSuccess(saved)
                }
                is SyncOutcome.Rejected -> {
                    handleSyncOutcome(outcome)
                }
                is SyncOutcome.VersionConflict -> {
                    handleSyncOutcome(outcome)
                }
            }
        }
    }

    fun updateVoucherFull(
        existingId: String,
        manualTrackingNumber: String?,
        departureCity: String,
        destinationCity: String,
        senderName: String,
        senderCin: String,
        senderPhone: String,
        senderAddress: String,
        recipientName: String,
        recipientPhone: String,
        recipientAddress: String,
        isStudent: Boolean,
        items: List<VoucherItem>,
        totalPrice: Double,
        paymentStatus: String,
        advanceAmount: Double,
        paymentMethod: String,
        bonReelPhotoUri: String?,
        casePhotosJson: String = "[]",
        isExternalTransport: Boolean,
        externalCarrierName: String,
        externalCarrierPhone: String,
        externalCarrierVoucherRef: String,
        externalCost: Double,
        remarks: String = "",
        totalColisOverride: Int? = null,
        totalWeightKgOverride: Double? = null,
        pickupCin: String? = null,
        currency: String? = null,
        voucherDate: String? = null,
        onSuccess: (Voucher) -> Unit
    ) {
        viewModelScope.launch {
            val oldVoucher = repository.getVoucherById(existingId) ?: return@launch
            if (!canEditVoucher(oldVoucher)) {
                showToast("Accès refusé : vous ne pouvez modifier que vos propres bons.")
                return@launch
            }
            val canonicalDeparture = repository.ensureCitySaved(departureCity)
            val canonicalDestination = repository.ensureCitySaved(destinationCity)
            val totalColis = totalColisOverride ?: items.sumOf { it.quantity }.coerceAtLeast(1)
            val totalWeight = totalWeightKgOverride ?: items.sumOf { it.weightKg * it.quantity }
            val updateFin = Voucher.reconcileFinancials(totalPrice, advanceAmount, paymentStatus)

            val normalizedCurrency = Voucher.normalizeCurrency(currency ?: oldVoucher.currency)
            val currencySymbol = Formatters.currencySymbol(normalizedCurrency)
            val history = oldVoucher.parseHistory().toMutableList()
            history.add(
                AuditEntry(
                    timestamp = System.currentTimeMillis(),
                    authorName = currentAgent.value.name,
                    actionType = "MODIFICATION",
                    title = "Bon complété / modifié",
                    motif = "Mise à jour des informations",
                    changes = "montant: $totalPrice $currencySymbol, colis: $totalColis"
                )
            )

            val newTracking = if (!manualTrackingNumber.isNullOrBlank()) {
                Voucher.normalizeTrackingNumber(manualTrackingNumber)
            } else {
                Voucher.normalizeTrackingNumber(oldVoucher.trackingNumber)
            }
            val newDigits = newTracking.filter { it.isDigit() }.toLongOrNull()
            val newSeq = if (newDigits != null && newDigits > 0) maxOf(oldVoucher.sequenceNumber, newDigits) else oldVoucher.sequenceNumber
            if (newDigits != null && newDigits >= agencyConfig.value.lastSequenceNumber) {
                repository.updateTrackingConfig(agencyConfig.value.trackingPrefix, newDigits + 1)
            }

            val resolvedDate = com.example.data.model.DepartureGroup.normalizeIsoDate(voucherDate)
                .ifBlank { oldVoucher.date }

            val updated = oldVoucher.copy(
                trackingNumber = newTracking,
                sequenceNumber = newSeq,
                date = resolvedDate,
                senderName = senderName.trim(),
                senderCin = senderCin.trim(),
                senderPhone = senderPhone.trim(),
                senderAddress = senderAddress.trim(),
                recipientName = recipientName.trim(),
                recipientPhone = recipientPhone.trim(),
                recipientAddress = recipientAddress.trim(),
                recipientDestination = canonicalDestination,
                isStudent = false,
                departureCity = canonicalDeparture,
                destinationCity = canonicalDestination,
                itemsJson = Voucher.serializeItems(items),
                totalColis = totalColis,
                totalWeightKg = totalWeight,
                totalPrice = Voucher.roundCurrency(totalPrice.coerceAtLeast(0.0)),
                currency = normalizedCurrency,
                advanceAmount = updateFin.first,
                remainingAmount = updateFin.second,
                paymentStatus = updateFin.third,
                paymentMethod = paymentMethod,
                bonReelPhotoUri = bonReelPhotoUri ?: oldVoucher.bonReelPhotoUri,
                casePhotosJson = casePhotosJson,
                isExternalTransport = isExternalTransport,
                externalCarrierName = if (isExternalTransport) externalCarrierName.trim() else "",
                externalCarrierPhone = if (isExternalTransport) externalCarrierPhone.trim() else "",
                externalCarrierVoucherRef = if (isExternalTransport) externalCarrierVoucherRef.trim() else "",
                externalCost = if (isExternalTransport) Voucher.roundCurrency(externalCost.coerceAtLeast(0.0)) else 0.0,
                pickupCin = pickupCin?.trim()?.uppercase(Locale.US) ?: oldVoucher.pickupCin,
                remarks = remarks.trim(),
                historyJson = Voucher.serializeHistory(history),
                updatedAt = System.currentTimeMillis()
            )

            val changedFields = Voucher.buildChangedFieldsSummary(oldVoucher, updated)
            val outcome = repository.updateAndSyncVoucher(
                oldVoucher = oldVoucher,
                updatedVoucher = updated,
                changedFields = changedFields
            )
            when (outcome) {
                is SyncOutcome.Confirmed -> {
                    val saved = outcome.voucher ?: updated
                    lastDepartureCity.value = canonicalDeparture
                    editingVoucher.value = null
                    activeVoucher.value = saved
                    showToast(outcome.message)
                    onSuccess(saved)
                }
                is SyncOutcome.QueuedOffline -> {
                    val saved = outcome.voucher ?: updated
                    lastDepartureCity.value = canonicalDeparture
                    editingVoucher.value = null
                    activeVoucher.value = saved
                    showToast(outcome.message)
                    onSuccess(saved)
                }
                is SyncOutcome.VersionConflict, is SyncOutcome.Rejected -> {
                    editingVoucher.value = null
                    handleSyncOutcome(outcome)
                }
            }
        }
    }

    // Tracking / Barcode Scanner with Proprietary Security Decoding & Role Check
    fun scanBarcodePayload(rawPayload: String) {
        viewModelScope.launch {
            val decodeResult = com.example.util.LoyalisBarcodeSecurity.decodeBarcodePayload(rawPayload)
            decodeResult.onSuccess { trackingNumber ->
                val found = repository.findByTrackingNumber(trackingNumber)
                val session = _currentSession.value
                if (found != null && session != null) {
                    scannedVoucher.value = found
                    scanErrorMessage.value = null
                    isBarcodeVerified.value = true
                    scanSuccessNotice.value = "Code-barres authentifié : Bon N° $trackingNumber chargé automatiquement !"
                } else {
                    scannedVoucher.value = null
                    isBarcodeVerified.value = false
                    scanErrorMessage.value = "Bon N° $trackingNumber authentifié mais introuvable."
                    scanSuccessNotice.value = null
                }
            }.onFailure { err ->
                scannedVoucher.value = null
                isBarcodeVerified.value = false
                scanErrorMessage.value = err.message ?: "Code-barres invalide ou non autorisé."
                scanSuccessNotice.value = null
            }
        }
    }

    fun searchTracking(trackingNumber: String) {
        viewModelScope.launch {
            val clean = Voucher.normalizeTrackingNumber(trackingNumber)
            val found = repository.findByTrackingNumber(clean)
            val session = _currentSession.value
            if (found != null && session != null) {
                scannedVoucher.value = found
                scanErrorMessage.value = null
                isBarcodeVerified.value = true
                scanSuccessNotice.value = "Bon N° ${found.trackingNumber} trouvé avec succès !"
            } else {
                scannedVoucher.value = null
                isBarcodeVerified.value = false
                scanErrorMessage.value = "Aucun bon trouvé avec le numéro $clean"
                scanSuccessNotice.value = null
            }
        }
    }

    fun updateVoucherPhotos(
        voucher: Voucher,
        bonReelPhotoUri: String?,
        casePhotosJson: String
    ) {
        viewModelScope.launch {
            val updated = voucher.copy(
                bonReelPhotoUri = bonReelPhotoUri,
                casePhotosJson = casePhotosJson,
                updatedAt = System.currentTimeMillis()
            )
            repository.updateVoucher(updated)
            if (activeVoucher.value?.id == voucher.id) {
                activeVoucher.value = updated
            }
            if (scannedVoucher.value?.id == voucher.id) {
                scannedVoucher.value = updated
            }
            showToast("Photos du bon #${voucher.trackingNumber} enregistrées. Envoi vers Google Drive...")
            val synced = repository.uploadPendingPhotosForVoucher(updated)
            if (synced != updated) {
                if (activeVoucher.value?.id == voucher.id) {
                    activeVoucher.value = synced
                }
                if (scannedVoucher.value?.id == voucher.id) {
                    scannedVoucher.value = synced
                }
                showToast("Photos partagées pour tous les utilisateurs !")
            }
        }
    }

    fun clearScannedVoucher() {
        scannedVoucher.value = null
        scanErrorMessage.value = null
        isBarcodeVerified.value = false
        scanSuccessNotice.value = null
    }

    fun clearDatabase(onDone: () -> Unit = {}) {
        if (_currentSession.value?.isAdmin != true) {
            showToast("Réinitialisation locale réservée à l'administrateur.")
            return
        }
        viewModelScope.launch {
            repository.clearDatabase()
            activeVoucher.value = null
            scannedVoucher.value = null
            clearSelection()
            showToast("Base de données vidée ! Téléphone prêt pour une nouvelle utilisation.")
            onDone()
        }
    }

    fun importCsvVouchers(
        vouchers: List<Voucher>,
        queueForSheetsSync: Boolean,
        onComplete: (Int) -> Unit = {}
    ) {
        if (_currentSession.value?.isAdmin != true) {
            showToast("Action réservée à l'Administrateur.")
            onComplete(0)
            return
        }
        viewModelScope.launch {
            val inserted = repository.importVouchersFromCsv(vouchers, queueForSheetsSync)
            if (inserted > 0) {
                showToast(
                    if (queueForSheetsSync) {
                        "$inserted bon(s) importé(s) et en attente de synchronisation."
                    } else {
                        "$inserted bon(s) ancien(s) importé(s) dans l'application."
                    }
                )
                if (queueForSheetsSync && networkObserver.isCurrentlyConnected()) {
                    syncGoogleSheetsNow(silent = false)
                }
            } else {
                showToast("Aucun nouveau bon à importer (doublons ignorés).")
            }
            onComplete(inserted)
        }
    }

    fun updateTrackingSettings(prefix: String, nextSequence: Long) {
        viewModelScope.launch {
            repository.updateTrackingConfig(prefix, nextSequence)
            val formatted = Voucher.formatTrackingNumber(prefix, nextSequence)
            showToast("Paramètres du N° de suivi enregistrés : $formatted")
        }
    }

    fun updateAgencyConfig(config: AgencyConfig) {
        viewModelScope.launch {
            repository.updateAgencyConfig(config)
            showToast("Configuration agence mise à jour avec succès !")
        }
    }

    suspend fun getNextTrackingNumber(): String {
        return repository.getNextTrackingNumber()
    }

    suspend fun getExcelCsv(): String {
        return Formatters.exportToExcelCsv(rawVouchers.value)
    }

    fun addCity(name: String) {
        if (_currentSession.value?.isAdmin != true) {
            showToast("Gestion des villes réservée à l'administrateur.")
            return
        }
        val clean = name.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            val saved = repository.addCustomCity(clean)
            showToast("Ville \"$saved\" ajoutée à vos destinations")
        }
    }

    fun deleteCity(id: String) {
        if (_currentSession.value?.isAdmin != true) {
            showToast("Gestion des villes réservée à l'administrateur.")
            return
        }
        viewModelScope.launch {
            repository.deleteCity(id)
            showToast("Ville retirée de la liste")
        }
    }

    fun saveUserProfile(name: String, agencyCity: String, cities: List<String>, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            val cleanName = name.trim().ifBlank { currentAgent.value.name.ifBlank { "Utilisateur" } }
            val cleanCity = SavedCity.toTitleCase(agencyCity.trim().ifBlank { currentAgent.value.agencyCity.ifBlank { "Casablanca" } })

            repository.saveProfileSetup(cleanName, cleanCity, cities)
            repository.updateSavedUserProfile(cleanName, cleanCity)
            lastUserName.value = cleanName
            lastAgencyCity.value = cleanCity
            lastDepartureCity.value = cleanCity

            currentAgent.value = currentAgent.value.copy(
                name = cleanName,
                agencyCity = cleanCity
            )
            _currentSession.value = _currentSession.value?.copy(
                name = cleanName,
                agencyCity = cleanCity
            )
            showToast("Profil de $cleanName ($cleanCity) enregistré !")
            onComplete()
        }
    }

    fun matchCity(input: String): String {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return ""
        val normalized = SavedCity.normalize(trimmed)
        val match = allCities.value.firstOrNull { it.normalizedName == normalized }
        return match?.name ?: SavedCity.toTitleCase(trimmed)
    }

    // =========================================================================
    // MISES À JOUR À DISTANCE (GitHub Releases + update.json)
    // =========================================================================

    fun checkForAppUpdate(manual: Boolean = false, openDialogOnHit: Boolean = false) {
        if (isCheckingUpdate.value) return
        if (!manual && !networkObserver.isCurrentlyConnected()) return
        if (!manual && !updateManager.shouldRunPeriodicCheck()) return

        viewModelScope.launch {
            isCheckingUpdate.value = true
            if (manual) {
                updateStatusMessage.value = "Vérification en cours..."
            }
            when (val result = updateManager.checkForUpdate(manual = manual)) {
                is UpdateCheckResult.UpdateAvailable -> {
                    val manifest = result.manifest
                    val wasAlreadyPresent = availableUpdate.value?.latestVersionCode == manifest.latestVersionCode
                    availableUpdate.value = manifest
                    updateStatusMessage.value = "Nouvelle version disponible : v${manifest.latestVersionName}."

                    // Déclenche la notification système Android (une seule fois par version publiée)
                    UpdateNotificationHelper.postUpdateAvailableNotification(
                        context = getApplication(),
                        manifest = manifest,
                        forceNotify = false
                    )

                    val openFromNotif = pendingOpenUpdateFromNotification.value
                    val autoStart = pendingAutoStartUpdate.value
                    pendingOpenUpdateFromNotification.value = false
                    pendingAutoStartUpdate.value = false
                    if (manual || openDialogOnHit || openFromNotif || autoStart || (!wasAlreadyPresent && updateManager.shouldDisplayPrompt(manifest))) {
                        showUpdateDialog.value = true
                    }
                    if (autoStart) {
                        startAppUpdateDownload(getApplication())
                    }
                }
                is UpdateCheckResult.UpToDate -> {
                    availableUpdate.value = null
                    showUpdateDialog.value = false
                    pendingOpenUpdateFromNotification.value = false
                    pendingAutoStartUpdate.value = false
                    updateDownloadState.value = UpdateDownloadState.Idle
                    UpdateNotificationHelper.cancelUpdateNotification(getApplication())
                    updateStatusMessage.value = "Votre application est à jour (v${result.currentVersionName})."
                    if (manual) showToast("Application à jour (v${result.currentVersionName}).")
                }
                is UpdateCheckResult.Disabled -> {
                    availableUpdate.value = null
                    showUpdateDialog.value = false
                    pendingOpenUpdateFromNotification.value = false
                    pendingAutoStartUpdate.value = false
                    updateDownloadState.value = UpdateDownloadState.Idle
                    UpdateNotificationHelper.cancelUpdateNotification(getApplication())
                    if (manual) {
                        updateStatusMessage.value = "Les mises à jour sont actuellement désactivées par l'administrateur."
                    }
                }
                is UpdateCheckResult.NotConfigured -> {
                    availableUpdate.value = null
                    showUpdateDialog.value = false
                    if (manual) {
                        updateStatusMessage.value = "URL de mise à jour GitHub non configurée."
                    }
                }
                is UpdateCheckResult.Error -> {
                    updateStatusMessage.value = result.message
                    if (manual) showToast(result.message)
                }
            }
            isCheckingUpdate.value = false
        }
    }

    fun openUpdateDialogOrCheck() {
        val manifest = availableUpdate.value
        if (manifest != null) {
            showUpdateDialog.value = true
        } else {
            checkForAppUpdate(manual = true, openDialogOnHit = true)
        }
    }

    fun handleNotificationOpenUpdate(autoStartDownload: Boolean = false) {
        val manifest = availableUpdate.value
        if (manifest != null) {
            showUpdateDialog.value = true
            if (autoStartDownload) {
                startAppUpdateDownload(getApplication())
            }
        } else {
            pendingOpenUpdateFromNotification.value = true
            pendingAutoStartUpdate.value = autoStartDownload
            checkForAppUpdate(manual = true, openDialogOnHit = true)
        }
    }

    fun dismissUpdatePrompt() {
        val currentDl = updateDownloadState.value
        if (currentDl is UpdateDownloadState.Downloading || currentDl is UpdateDownloadState.Verifying) {
            return
        }
        val manifest = availableUpdate.value
        if (manifest != null && !manifest.forceUpdate) {
            updateManager.dismissVersionPrompt(manifest.latestVersionCode)
            showUpdateDialog.value = false
        }
    }

    fun startAppUpdateDownload(context: android.content.Context) {
        val manifest = availableUpdate.value ?: return
        val currentDl = updateDownloadState.value
        if (currentDl is UpdateDownloadState.Downloading || currentDl is UpdateDownloadState.Verifying) {
            showUpdateDialog.value = true
            return
        }
        showUpdateDialog.value = true

        // Si le fichier APK vérifié est déjà prêt, lancer directement l'installateur
        if (currentDl is UpdateDownloadState.ReadyToInstall && currentDl.apkFile.exists()) {
            proceedToInstallApk(context, currentDl.apkFile, currentDl.versionCode)
            return
        }
        if (currentDl is UpdateDownloadState.AwaitingInstallPermission && currentDl.apkFile.exists()) {
            proceedToInstallApk(context, currentDl.apkFile, currentDl.versionCode)
            return
        }

        updateDownloadState.value = UpdateDownloadState.Downloading(0, 0L, -1L)
        viewModelScope.launch {
            val result = updateManager.downloadAndVerifyApk(manifest) { progressState ->
                updateDownloadState.value = progressState
            }
            result.fold(
                onSuccess = { apkFile ->
                    proceedToInstallApk(context, apkFile, manifest.latestVersionCode)
                },
                onFailure = { err ->
                    updateDownloadState.value = UpdateDownloadState.Error(
                        err.message ?: "Impossible de télécharger la mise à jour."
                    )
                }
            )
        }
    }

    private fun proceedToInstallApk(context: android.content.Context, apkFile: java.io.File, versionCode: Int) {
        if (!updateManager.canRequestPackageInstalls()) {
            updateDownloadState.value = UpdateDownloadState.AwaitingInstallPermission(apkFile, versionCode)
            updateManager.openInstallPermissionSettings(context)
            return
        }
        updateDownloadState.value = UpdateDownloadState.ReadyToInstall(apkFile, versionCode)
        val launched = updateManager.launchApkInstaller(context, apkFile)
        if (!launched) {
            updateDownloadState.value = UpdateDownloadState.Error(
                "Impossible de lancer l'installateur Android. Essayez le téléchargement via le navigateur."
            )
        }
    }

    /** Dès que l'utilisateur revient des réglages après avoir autorisé la source, lance l'installateur automatiquement. */
    fun onResumeCheckPendingInstallPermission(context: android.content.Context) {
        val state = updateDownloadState.value
        if (state is UpdateDownloadState.AwaitingInstallPermission && updateManager.canRequestPackageInstalls()) {
            if (state.apkFile.exists()) {
                proceedToInstallApk(context, state.apkFile, state.versionCode)
            } else {
                updateDownloadState.value = UpdateDownloadState.Idle
            }
        }
    }

    fun openInstallPermissionSettings(context: android.content.Context) {
        updateManager.openInstallPermissionSettings(context)
    }

    fun openUpdateInBrowserFallback(context: android.content.Context) {
        val manifest = availableUpdate.value ?: return
        val launched = updateManager.launchOfficialDownload(context, manifest)
        if (!launched) {
            showToast("Impossible d'ouvrir le lien officiel de mise à jour.")
        }
    }

    fun saveCustomUpdateUrl(rawUrl: String): Boolean {
        val isAdmin = _currentSession.value?.isAdmin == true
        if (!isAdmin) {
            showToast("Action réservée à l'administrateur.")
            return false
        }
        val ok = updateManager.saveCustomUpdateUrl(rawUrl)
        if (ok) {
            configuredUpdateUrl.value = updateManager.getConfiguredUpdateUrl()
            updateStatusMessage.value = if (rawUrl.isBlank()) {
                "URL personnalisée effacée."
            } else {
                "URL GitHub de mise à jour enregistrée."
            }
            showToast("Configuration de mise à jour enregistrée.")
        } else {
            showToast("URL refusée : utilisez une URL HTTPS GitHub (raw.githubusercontent.com).")
        }
        return ok
    }

    // ---------- Groupes de livraison ----------

    fun createDeliveryGroup(
        name: String,
        vouchers: List<Voucher>,
        onCreated: ((DeliveryGroup) -> Unit)? = null
    ) {
        val session = _currentSession.value
        if (session == null || !session.canCreateGroup) {
            showToast("L'option Création de Groupe n'est pas activée pour ce compte sur Google Sheets.")
            return
        }
        if (vouchers.isEmpty()) {
            showToast("Sélectionnez au moins un bon pour créer un groupe.")
            return
        }
        viewModelScope.launch {
            val group = repository.createDeliveryGroup(
                name = name,
                ownerUserId = session.userId,
                vouchers = vouchers
            )
            repository.pushDeliveryGroupToServer(group)
            clearSelection()
            showToast("Groupe « ${group.name} » créé (${vouchers.size} bon(s)).")
            onCreated?.invoke(group)
        }
    }

    fun createDeliveryGroupFromSelection(
        name: String,
        onCreated: ((DeliveryGroup) -> Unit)? = null
    ) {
        val ids = selectedVoucherIds.value
        val selected = rawVouchers.value.filter { ids.contains(it.id) }
        createDeliveryGroup(name = name, vouchers = selected, onCreated = onCreated)
    }

    fun addVouchersToGroup(groupId: String, vouchers: List<Voucher>) {
        if (vouchers.isEmpty()) return
        viewModelScope.launch {
            val updated = repository.addVouchersToGroup(groupId, vouchers)
            if (updated != null) {
                repository.pushDeliveryGroupToServer(updated)
                showToast("${vouchers.size} bon(s) ajouté(s) au groupe « ${updated.name} ».")
            }
        }
    }

    fun removeVoucherFromGroup(groupId: String, voucher: Voucher) {
        viewModelScope.launch {
            val updated = repository.removeVoucherFromGroup(groupId, voucher)
            if (updated != null) {
                repository.pushDeliveryGroupToServer(updated)
                showToast("Bon #${voucher.trackingNumber} retiré du groupe.")
            }
        }
    }

    fun renameDeliveryGroup(groupId: String, newName: String) {
        if (newName.isBlank()) return
        viewModelScope.launch {
            val updated = repository.renameDeliveryGroup(groupId, newName)
            if (updated != null) {
                repository.pushDeliveryGroupToServer(updated)
                showToast("Groupe renommé en « ${updated.name} ».")
            }
        }
    }

    fun deleteDeliveryGroup(groupId: String) {
        viewModelScope.launch {
            repository.deleteDeliveryGroup(groupId)
            if (activeDeliveryGroupId.value == groupId) {
                activeDeliveryGroupId.value = null
            }
            showToast("Groupe supprimé (les bons restent intacts).")
        }
    }

    fun openDeliveryGroup(groupId: String) {
        activeDeliveryGroupId.value = groupId
    }

    fun closeDeliveryGroup() {
        activeDeliveryGroupId.value = null
    }

    fun loadGroupEligibleAccounts() {
        val session = _currentSession.value
        if (session == null || !(session.canCreateGroup || session.isAdmin || session.isSuperUser)) {
            groupEligibleAccounts.value = emptyList()
            return
        }
        viewModelScope.launch {
            val hasCache = groupEligibleAccounts.value.isNotEmpty()
            if (!hasCache) {
                isLoadingEligibleAccounts.value = true
            }
            groupEligibleAccountsError.value = null
            when (val res = repository.fetchGroupEligibleAccounts()) {
                is ApiResponse.Success -> {
                    groupEligibleAccounts.value = res.data.filter { it.userId != session.userId }
                }
                is ApiResponse.Error -> {
                    if (res.isUnauthorized) {
                        clearSessionState(res.message)
                    } else if (!hasCache) {
                        groupEligibleAccountsError.value = res.message
                    }
                }
            }
            isLoadingEligibleAccounts.value = false
        }
    }

    fun sendDeliveryGroupToAccount(
        group: DeliveryGroup,
        targetAccount: PublicAccount,
        onComplete: (Boolean) -> Unit = {}
    ) {
        val session = _currentSession.value
        if (session == null || !(session.canCreateGroup || session.isAdmin || session.isSuperUser)) {
            showToast("Activez la création de groupe sur votre compte pour envoyer un groupe.")
            onComplete(false)
            return
        }
        viewModelScope.launch {
            val res = repository.sendDeliveryGroupToAccount(
                group = group,
                targetUserId = targetAccount.userId,
                targetNameFallback = targetAccount.fullName
            )
            when (res) {
                is ApiResponse.Success -> {
                    showToast("Groupe « ${group.name} » envoyé à ${res.data} !")
                    onComplete(true)
                }
                is ApiResponse.Error -> {
                    if (res.isUnauthorized) {
                        clearSessionState(res.message)
                    } else {
                        showToast(res.message)
                    }
                    onComplete(false)
                }
            }
        }
    }

    // ---------- Transporteurs externes ----------

    fun saveCarrier(name: String, phone: String = "") {
        val clean = name.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            repository.saveCarrierIfNeeded(clean, phone, pushRemote = true)
        }
    }

    // ---------- Groupes de Départs (MAROC / FRANCE) ----------

    fun createDepartureGroup(
        originCountry: String,
        startDate: String = DepartureGroup.todayIso(),
        onCreated: ((DepartureGroup) -> Unit)? = null
    ) {
        val session = _currentSession.value ?: return
        val allowedOrigin = if (session.isMarocOnlyAgency) DepartureGroup.ORIGIN_MAROC else originCountry
        viewModelScope.launch {
            val dep = repository.createDepartureGroup(
                originCountry = allowedOrigin,
                createdBy = session.name.ifBlank { session.username },
                startDate = startDate
            )
            showToast("Départ créé : ${dep.name}")
            onCreated?.invoke(dep)
        }
    }

    fun assignVouchersToDeparture(departureId: String, vouchers: List<Voucher>) {
        if (vouchers.isEmpty()) return
        viewModelScope.launch {
            val updated = repository.assignVouchersToDeparture(departureId, vouchers)
            if (updated != null) {
                showToast("${vouchers.size} bon(s) ajouté(s) à « ${updated.name} ».")
            } else {
                showToast("Ce départ est clôturé et verrouillé. Seul l'administrateur peut le modifier.")
            }
        }
    }

    fun removeVoucherFromDeparture(departureId: String, voucher: Voucher) {
        viewModelScope.launch {
            val updated = repository.removeVoucherFromDeparture(departureId, voucher)
            if (updated != null) {
                showToast("Bon #${voucher.trackingNumber} retiré du départ.")
            } else {
                showToast("Ce départ est clôturé et verrouillé. Seul l'administrateur peut le modifier.")
            }
        }
    }

    fun updateDepartureDates(
        departureId: String,
        startDate: String,
        endDate: String? = null
    ) {
        viewModelScope.launch {
            val updated = repository.updateDepartureDates(
                departureId = departureId,
                startDate = startDate,
                endDate = endDate
            )
            if (updated != null) {
                showToast("Dates mises à jour : ${updated.name}")
            } else {
                showToast("Ce départ est clôturé et verrouillé. Seul l'administrateur peut le modifier.")
            }
        }
    }

    fun updateDepartureStatus(
        departureId: String,
        newStatus: String
    ) {
        val session = _currentSession.value ?: return
        viewModelScope.launch {
            when (
                val res = repository.updateDepartureStatus(
                    departureId = departureId,
                    newStatus = newStatus,
                    authorName = session.name.ifBlank { session.username }
                )
            ) {
                is ApiResponse.Success -> {
                    val autoOpened = res.data.autoOpenedDeparture
                    val msg = if (autoOpened != null) {
                        "${res.message} • Nouveau départ ouvert : ${autoOpened.name}"
                    } else {
                        res.message
                    }
                    showToast(msg)
                }
                is ApiResponse.Error -> {
                    if (res.isUnauthorized) {
                        clearSessionState(res.message)
                    } else {
                        showToast(res.message)
                    }
                }
            }
        }
    }

    fun updateDepartureStatsOverride(
        departureId: String,
        overrideStats: com.example.data.model.DepartureStats?,
        carrierName: String,
        carrierTotalEur: Double,
        carrierPaidEur: Double
    ) {
        if (_currentSession.value?.isAdmin != true) {
            showToast("Modification des chiffres réservée à l'administrateur.")
            return
        }
        viewModelScope.launch {
            when (
                val res = repository.updateDepartureStatsOverride(
                    departureId = departureId,
                    overrideStats = overrideStats,
                    carrierName = carrierName,
                    carrierTotalEur = carrierTotalEur,
                    carrierPaidEur = carrierPaidEur
                )
            ) {
                is ApiResponse.Success -> {
                    val label = if (overrideStats == null) {
                        "Chiffres recalculés automatiquement et synchronisés."
                    } else {
                        res.message.ifBlank { "Chiffres modifiés et synchronisés sur Google Sheets." }
                    }
                    showToast(label)
                }
                is ApiResponse.Error -> {
                    if (res.isUnauthorized) {
                        clearSessionState(res.message)
                    } else {
                        showToast(res.message)
                    }
                }
            }
        }
    }

    fun finalizeDepartureGroup(
        departureId: String,
        startDate: String? = null,
        endDate: String = DepartureGroup.todayIso(),
        carrierName: String = "",
        carrierTotalEur: Double = 0.0,
        carrierPaidEur: Double = 0.0
    ) {
        val session = _currentSession.value ?: return
        viewModelScope.launch {
            val result = repository.finalizeDepartureGroup(
                departureId = departureId,
                authorName = session.name.ifBlank { session.username },
                endDate = endDate,
                startDate = startDate,
                carrierName = carrierName,
                carrierTotalEur = carrierTotalEur,
                carrierPaidEur = carrierPaidEur
            )
            val closed = result.closedDeparture
            if (closed != null) {
                val extra = if (result.updatedVouchersCount > 0) " • ${result.updatedVouchersCount} bon(s) mis à jour" else ""
                val carrierNote = if (closed.carrierName.isNotBlank()) " • ${closed.carrierName}" else ""
                val payNote = if (closed.hasCarrierPaymentInfo) {
                    if (closed.carrierRemainingEur <= 0.0 && closed.carrierTotalEur > 0.0) {
                        " • Soldé (${Formatters.formatEuro(closed.carrierPaidEur)})"
                    } else {
                        " • Payé ${Formatters.formatEuro(closed.carrierPaidEur)} / Reste ${Formatters.formatEuro(closed.carrierRemainingEur)}"
                    }
                } else ""
                val autoNote = result.autoOpenedDeparture?.let { " • Nouveau départ ouvert : ${it.name}" }.orEmpty()
                showToast("Clôturé : ${closed.name}$carrierNote$payNote$extra$autoNote")
            } else {
                showToast(result.errorMessage ?: "Ce départ est clôturé et verrouillé. Seul l'administrateur peut le modifier.")
            }
        }
    }

    fun reopenDepartureGroup(departureId: String) {
        if (_currentSession.value?.isAdmin != true) {
            showToast("Réouverture réservée à l'administrateur.")
            return
        }
        viewModelScope.launch {
            val reopened = repository.reopenDepartureGroup(departureId)
            if (reopened != null) {
                showToast("Départ réouvert : ${reopened.name}")
            } else {
                showToast("Ce départ est verrouillé. Seul l'administrateur peut le réouvrir.")
            }
        }
    }

    fun deleteDepartureGroup(departureId: String) {
        viewModelScope.launch {
            val deleted = repository.deleteDepartureGroup(departureId)
            if (deleted) {
                showToast("Groupe de départ supprimé (les bons restent intacts).")
            } else {
                showToast("Ce départ est clôturé et verrouillé. Seul l'administrateur peut le supprimer.")
            }
        }
    }

    // ---------- Transferts externes nationaux (Étape 2) ----------

    fun canModifyTransfer(transfer: NationalTransfer): Boolean {
        val session = _currentSession.value ?: return false
        return session.isAdmin || !transfer.isLockedForNonAdmin
    }

    fun saveOrValidateNationalTransfer(
        existingId: String? = null,
        carrierName: String,
        destinationCity: String,
        transferDate: String,
        totalCostEur: Double,
        selectedVouchers: List<Voucher>,
        notes: String = "",
        validate: Boolean = false,
        onDone: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.saveOrValidateNationalTransfer(
                existingId = existingId,
                carrierName = carrierName,
                destinationCity = destinationCity,
                transferDate = transferDate,
                totalCostEur = totalCostEur,
                selectedVouchers = selectedVouchers,
                notes = notes,
                validate = validate
            )
            showToast(res.message)
            onDone(!res.isError)
        }
    }

    fun archiveNationalTransfer(transferId: String) {
        viewModelScope.launch {
            val res = repository.archiveNationalTransfer(transferId)
            showToast(res.message)
        }
    }

    fun deleteNationalTransfer(transferId: String) {
        viewModelScope.launch {
            val (_, message) = repository.deleteNationalTransfer(transferId)
            showToast(message)
        }
    }

    fun assignNationalTransferToVoucher(
        voucher: Voucher,
        carrierName: String,
        destinationCity: String,
        transferCostEur: Double,
        transferDate: String = NationalTransfer.todayIso(),
        notes: String = "",
        onDone: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.assignNationalTransferToVoucher(
                voucher = voucher,
                carrierName = carrierName,
                destinationCity = destinationCity,
                transferCostEur = transferCostEur,
                transferDate = transferDate,
                notes = notes
            )
            if (!res.isError && activeVoucher.value?.id == voucher.id) {
                activeVoucher.value = repository.getVoucherById(voucher.id)
            }
            if (!res.isError && scannedVoucher.value?.id == voucher.id) {
                scannedVoucher.value = repository.getVoucherById(voucher.id)
            }
            showToast(res.message)
            onDone(!res.isError)
        }
    }
}
