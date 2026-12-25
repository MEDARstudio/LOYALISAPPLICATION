package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.remote.PublicAccount
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianDarkest
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.RoseDanger
import com.example.ui.theme.SafetyOrange
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.VoucherViewModel
import com.example.util.NetworkStatus

@Composable
fun LoginScreen(
    viewModel: VoucherViewModel,
    modifier: Modifier = Modifier
) {
    val allCities by viewModel.allCities.collectAsState()
    val authLoading by viewModel.authLoading.collectAsState()
    val authError by viewModel.authError.collectAsState()
    val networkStatus by viewModel.networkStatus.collectAsState()
    val publicAccounts by viewModel.publicAccounts.collectAsState()
    val isLoadingAccounts by viewModel.isLoadingAccounts.collectAsState()
    val accountsError by viewModel.accountsError.collectAsState()
    val registrationMessage by viewModel.registrationMessage.collectAsState()
    val isRegisteringAccount by viewModel.isRegisteringAccount.collectAsState()

    // 0 = Comptes (sélecteur + PIN), 1 = + Créer un compte
    var loginTabIndex by remember { mutableIntStateOf(0) }
    var selectedAccount by remember { mutableStateOf<PublicAccount?>(null) }
    var pinInput by remember { mutableStateOf("") }
    var pinVisible by remember { mutableStateOf(false) }

    // Formulaire de création de compte
    var regName by remember { mutableStateOf("") }
    var regCity by remember { mutableStateOf("") }
    var regPin by remember { mutableStateOf("") }
    var regConfirmPin by remember { mutableStateOf("") }
    var regPinVisible by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (publicAccounts.isEmpty()) {
            viewModel.refreshPublicAccounts(silent = false)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianDarkest)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .testTag("login_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(10.dp))

            // Logo Loyalis Trans
            Box(
                modifier = Modifier
                    .size(92.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(ObsidianCard)
                    .border(2.dp, SafetyOrange, RoundedCornerShape(22.dp)),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_launcher_logo),
                    contentDescription = "Logo Loyalis Trans",
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(8.dp)
                        .clip(RoundedCornerShape(16.dp)),
                    contentScale = ContentScale.Fit
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "LOYALIS",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "TRANS",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp,
                    color = SafetyOrange
                )
            }

            Text(
                text = "Sélectionnez votre compte ou créez-en un",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = TextSecondary
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Network status pill
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = ObsidianCard,
                border = BorderStroke(
                    1.dp,
                    if (networkStatus == NetworkStatus.ONLINE) EmeraldSuccess.copy(alpha = 0.45f)
                    else RoseDanger.copy(alpha = 0.45f)
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (networkStatus == NetworkStatus.ONLINE) Icons.Default.CloudDone else Icons.Default.CloudOff,
                        contentDescription = null,
                        tint = if (networkStatus == NetworkStatus.ONLINE) EmeraldSuccess else RoseDanger,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = if (networkStatus == NetworkStatus.ONLINE) "Réseau disponible" else "Hors ligne — connexion requise",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (networkStatus == NetworkStatus.ONLINE) EmeraldSuccess else RoseDanger
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                shape = RoundedCornerShape(16.dp),
                border = CardDefaults.outlinedCardBorder().copy(
                    brush = SolidColor(ObsidianSurface)
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TabRow(
                        selectedTabIndex = loginTabIndex,
                        containerColor = ObsidianDarkest,
                        contentColor = SafetyOrange,
                        indicator = { tabPositions ->
                            TabRowDefaults.SecondaryIndicator(
                                modifier = Modifier.tabIndicatorOffset(tabPositions[loginTabIndex]),
                                color = SafetyOrange
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                    ) {
                        Tab(
                            selected = loginTabIndex == 0,
                            onClick = {
                                loginTabIndex = 0
                                viewModel.authError.value = null
                            },
                            modifier = Modifier.testTag("tab_login_accounts"),
                            text = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Text(
                                        text = "Comptes",
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        fontWeight = if (loginTabIndex == 0) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            }
                        )
                        Tab(
                            selected = loginTabIndex == 1,
                            onClick = {
                                loginTabIndex = 1
                                selectedAccount = null
                                pinInput = ""
                                viewModel.authError.value = null
                                viewModel.registrationMessage.value = null
                            },
                            modifier = Modifier.testTag("tab_login_register"),
                            text = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Text(
                                        text = "+ Créer un compte",
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        fontWeight = if (loginTabIndex == 1) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            }
                        )
                    }

                    if (registrationMessage != null && loginTabIndex == 0) {
                        AuthSuccessBanner(registrationMessage!!)
                    }

                    if (loginTabIndex == 0) {
                        val activeSelection = selectedAccount
                        if (activeSelection != null) {
                            // =========================================================
                            // ÉTAPE 2 : SAISIE DU CODE PIN POUR LE COMPTE SÉLECTIONNÉ
                            // =========================================================
                            Surface(
                                color = ObsidianDarkest,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, SafetyOrange.copy(alpha = 0.5f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    IconButton(
                                        onClick = {
                                            selectedAccount = null
                                            pinInput = ""
                                            viewModel.authError.value = null
                                        },
                                        modifier = Modifier.testTag("login_back_to_accounts_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                            contentDescription = "Changer de compte",
                                            tint = TextSecondary
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(SafetyOrange.copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.AccountCircle,
                                            contentDescription = null,
                                            tint = SafetyOrange,
                                            modifier = Modifier.size(26.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = activeSelection.fullName,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = activeSelection.agencyCity.ifBlank { "Agence non précisée" },
                                            fontSize = 12.sp,
                                            color = TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            if (activeSelection.isPending) {
                                Surface(
                                    color = AmberWarning.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.45f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.HourglassTop,
                                            contentDescription = null,
                                            tint = AmberWarning,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Text(
                                            text = "Ce compte est en attente de validation. Dès qu'il sera activé dans la feuille de suivi, vous pourrez vous connecter avec votre code PIN.",
                                            color = AmberWarning,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            } else {
                                OutlinedTextField(
                                    value = pinInput,
                                    onValueChange = { input ->
                                        pinInput = input.filter { it.isDigit() }.take(4)
                                        viewModel.authError.value = null
                                    },
                                    label = { Text("Code PIN (4 chiffres)") },
                                    placeholder = { Text("••••") },
                                    leadingIcon = {
                                        Icon(Icons.Default.Lock, contentDescription = null, tint = SafetyOrange)
                                    },
                                    trailingIcon = {
                                        IconButton(onClick = { pinVisible = !pinVisible }) {
                                            Icon(
                                                imageVector = if (pinVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                                contentDescription = if (pinVisible) "Masquer le code" else "Afficher le code",
                                                tint = TextSecondary
                                            )
                                        }
                                    },
                                    visualTransformation = if (pinVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                    singleLine = true,
                                    supportingText = {
                                        Text(
                                            text = "${pinInput.length}/4 chiffres",
                                            fontSize = 10.5.sp,
                                            color = TextSecondary
                                        )
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("login_pin_input"),
                                    colors = loginTextFieldColors()
                                )

                                if (authError != null) {
                                    AuthErrorBanner(authError!!)
                                }

                                Button(
                                    onClick = {
                                        viewModel.loginSelectedAccount(activeSelection.userId, pinInput)
                                    },
                                    enabled = !authLoading && pinInput.length == 4,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 50.dp)
                                        .testTag("login_submit_button"),
                                    colors = ButtonDefaults.buttonColors(containerColor = SafetyOrange),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    if (authLoading) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(20.dp),
                                            color = Color.White,
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Vérification...", fontWeight = FontWeight.Bold, color = Color.White)
                                    } else {
                                        Icon(Icons.Default.Lock, contentDescription = null, tint = Color.White)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Se connecter",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        } else {
                            // =========================================================
                            // ÉTAPE 1 : LISTE DES COMPTES CRÉÉS (SANS RÔLES EXPOSÉS)
                            // =========================================================
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Choisissez votre compte",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                                IconButton(
                                    onClick = { viewModel.refreshPublicAccounts(silent = false) },
                                    enabled = !isLoadingAccounts,
                                    modifier = Modifier.testTag("login_refresh_accounts_button")
                                ) {
                                    if (isLoadingAccounts) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            color = SafetyOrange,
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.Refresh,
                                            contentDescription = "Actualiser la liste des comptes",
                                            tint = SafetyOrange
                                        )
                                    }
                                }
                            }

                            if (!accountsError.isNullOrBlank()) {
                                AuthErrorBanner(accountsError!!)
                            }

                            if (isLoadingAccounts && publicAccounts.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 28.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        CircularProgressIndicator(color = SafetyOrange, modifier = Modifier.size(28.dp))
                                        Text(
                                            text = "Chargement des comptes...",
                                            fontSize = 12.sp,
                                            color = TextSecondary
                                        )
                                    }
                                }
                            } else if (publicAccounts.isEmpty()) {
                                Surface(
                                    color = ObsidianDarkest,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, ObsidianSurface),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(18.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.PersonAdd,
                                            contentDescription = null,
                                            tint = SafetyOrange,
                                            modifier = Modifier.size(32.dp)
                                        )
                                        Text(
                                            text = "Aucun compte créé pour le moment",
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = TextPrimary,
                                            textAlign = TextAlign.Center
                                        )
                                        Text(
                                            text = "Créez votre premier compte ci-dessous. Une fois validé sur Google Sheets, il apparaîtra prêt à l'emploi ici.",
                                            fontSize = 11.5.sp,
                                            color = TextSecondary,
                                            textAlign = TextAlign.Center
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Button(
                                            onClick = {
                                                loginTabIndex = 1
                                                viewModel.authError.value = null
                                                viewModel.registrationMessage.value = null
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = SafetyOrange),
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("empty_create_account_button")
                                        ) {
                                            Icon(Icons.Default.PersonAdd, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Créer un compte", color = Color.White, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            } else {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    publicAccounts.forEach { account ->
                                        AccountPickerCard(
                                            account = account,
                                            onClick = {
                                                selectedAccount = account
                                                pinInput = ""
                                                viewModel.authError.value = null
                                                viewModel.registrationMessage.value = null
                                            }
                                        )
                                    }
                                }

                                OutlinedButton(
                                    onClick = {
                                        loginTabIndex = 1
                                        viewModel.authError.value = null
                                        viewModel.registrationMessage.value = null
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("go_to_register_button"),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, SafetyOrange.copy(alpha = 0.6f))
                                ) {
                                    Icon(Icons.Default.PersonAdd, contentDescription = null, tint = SafetyOrange, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Créer un nouveau compte", color = SafetyOrange, fontWeight = FontWeight.SemiBold)
                                }
                            }

                            if (authError != null) {
                                AuthErrorBanner(authError!!)
                            }
                        }
                    } else {
                        // =========================================================
                        // ONGLET CRÉATION DE COMPTE (NOM + LIEU AGENCE + CODE PIN)
                        // =========================================================
                        Text(
                            text = "Votre compte sera enregistré dans la feuille de suivi et restera en attente de validation avant votre première connexion.",
                            fontSize = 11.5.sp,
                            color = TextSecondary
                        )

                        OutlinedTextField(
                            value = regName,
                            onValueChange = {
                                regName = it
                                viewModel.authError.value = null
                            },
                            label = { Text("Nom complet") },
                            placeholder = { Text("Ex: Karim Benali") },
                            leadingIcon = {
                                Icon(Icons.Default.Person, contentDescription = null, tint = SafetyOrange)
                            },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("register_name_input"),
                            colors = loginTextFieldColors()
                        )

                        OutlinedTextField(
                            value = regCity,
                            onValueChange = {
                                regCity = it
                                viewModel.authError.value = null
                            },
                            label = { Text("Lieu de l'agence") },
                            placeholder = { Text("Ex: Agadir, Casablanca, Marrakech...") },
                            leadingIcon = {
                                Icon(Icons.Default.LocationCity, contentDescription = null, tint = SafetyOrange)
                            },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("register_city_input"),
                            colors = loginTextFieldColors()
                        )

                        val quickCities = remember(allCities) {
                            val defaults = listOf("Agadir", "Casablanca", "Marrakech", "Rabat", "Tanger", "Fès")
                            if (allCities.isNotEmpty()) allCities.map { it.name }.take(8) else defaults
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            quickCities.forEach { city ->
                                val selected = regCity.equals(city, ignoreCase = true)
                                FilterChip(
                                    selected = selected,
                                    onClick = { regCity = city },
                                    label = { Text(city, fontSize = 11.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = SafetyOrange.copy(alpha = 0.22f),
                                        selectedLabelColor = SafetyOrange,
                                        containerColor = ObsidianDarkest,
                                        labelColor = TextSecondary
                                    )
                                )
                            }
                        }

                        OutlinedTextField(
                            value = regPin,
                            onValueChange = { input ->
                                regPin = input.filter { it.isDigit() }.take(4)
                                viewModel.authError.value = null
                            },
                            label = { Text("Code PIN (4 chiffres)") },
                            placeholder = { Text("••••") },
                            leadingIcon = {
                                Icon(Icons.Default.Lock, contentDescription = null, tint = SafetyOrange)
                            },
                            trailingIcon = {
                                IconButton(onClick = { regPinVisible = !regPinVisible }) {
                                    Icon(
                                        imageVector = if (regPinVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = if (regPinVisible) "Masquer le code" else "Afficher le code",
                                        tint = TextSecondary
                                    )
                                }
                            },
                            visualTransformation = if (regPinVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true,
                            supportingText = {
                                Text(
                                    text = "${regPin.length}/4 chiffres",
                                    fontSize = 10.5.sp,
                                    color = TextSecondary
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("register_pin_input"),
                            colors = loginTextFieldColors()
                        )

                        OutlinedTextField(
                            value = regConfirmPin,
                            onValueChange = { input ->
                                regConfirmPin = input.filter { it.isDigit() }.take(4)
                                viewModel.authError.value = null
                            },
                            label = { Text("Confirmer le code PIN") },
                            placeholder = { Text("••••") },
                            leadingIcon = {
                                Icon(Icons.Default.Lock, contentDescription = null, tint = SafetyOrange)
                            },
                            visualTransformation = if (regPinVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true,
                            isError = regConfirmPin.length == 4 && regPin.length == 4 && regConfirmPin != regPin,
                            supportingText = {
                                val text: String
                                val color: Color
                                when {
                                    regConfirmPin.length == 4 && regPin.length == 4 && regConfirmPin == regPin -> {
                                        text = "✓ Code PIN de 4 chiffres confirmé"
                                        color = EmeraldSuccess
                                    }
                                    regConfirmPin.length == 4 && regPin.length == 4 && regConfirmPin != regPin -> {
                                        text = "Les deux codes PIN ne correspondent pas"
                                        color = RoseDanger
                                    }
                                    else -> {
                                        text = "${regConfirmPin.length}/4 chiffres"
                                        color = TextSecondary
                                    }
                                }
                                Text(text = text, fontSize = 10.5.sp, color = color)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("register_confirm_pin_input"),
                            colors = loginTextFieldColors()
                        )

                        if (registrationMessage != null) {
                            AuthSuccessBanner(registrationMessage!!)
                        }

                        if (authError != null) {
                            AuthErrorBanner(authError!!)
                        }

                        Button(
                            onClick = {
                                viewModel.registerAccount(
                                    fullName = regName,
                                    agencyCity = regCity,
                                    pin = regPin,
                                    confirmPin = regConfirmPin,
                                    onSuccess = {
                                        regName = ""
                                        regCity = ""
                                        regPin = ""
                                        regConfirmPin = ""
                                        loginTabIndex = 0
                                    }
                                )
                            },
                            enabled = !isRegisteringAccount,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag("register_submit_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = SafetyOrange),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            if (isRegisteringAccount) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = Color.White,
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Enregistrement...", fontWeight = FontWeight.Bold, color = Color.White)
                            } else {
                                Icon(Icons.Default.PersonAdd, contentDescription = null, tint = Color.White)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Créer le compte",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Chaque compte doit être validé dans Google Sheets avant sa première connexion. Si votre code PIN est modifié, il vous sera redemandé.",
                fontSize = 10.5.sp,
                color = TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    }
}

@Composable
private fun AccountPickerCard(
    account: PublicAccount,
    onClick: () -> Unit
) {
    val borderColor = if (account.isPending) AmberWarning.copy(alpha = 0.45f) else ObsidianSurface
    Surface(
        color = ObsidianDarkest,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag("account_card_${account.userId}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        if (account.isPending) AmberWarning.copy(alpha = 0.14f)
                        else SafetyOrange.copy(alpha = 0.14f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (account.isPending) Icons.Default.HourglassTop else Icons.Default.AccountCircle,
                    contentDescription = null,
                    tint = if (account.isPending) AmberWarning else SafetyOrange,
                    modifier = Modifier.size(24.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = account.fullName,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = account.agencyCity.ifBlank { "Agence non précisée" },
                    fontSize = 11.5.sp,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (account.isPending) {
                Surface(
                    color = AmberWarning.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = "En attente",
                        color = AmberWarning,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            } else {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = "Entrer le code PIN",
                    tint = TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun loginTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = ObsidianDarkest,
    unfocusedContainerColor = ObsidianDarkest,
    focusedBorderColor = SafetyOrange,
    unfocusedBorderColor = ObsidianSurface,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary
)

@Composable
private fun AuthErrorBanner(message: String) {
    Surface(
        color = RoseDanger.copy(alpha = 0.14f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, RoseDanger.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Default.Warning, contentDescription = null, tint = RoseDanger, modifier = Modifier.size(18.dp))
            Text(
                text = message,
                color = RoseDanger,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun AuthSuccessBanner(message: String) {
    Surface(
        color = EmeraldSuccess.copy(alpha = 0.14f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = EmeraldSuccess, modifier = Modifier.size(18.dp))
            Text(
                text = message,
                color = EmeraldSuccess,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
