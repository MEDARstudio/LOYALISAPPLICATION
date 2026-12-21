package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.AgencyConfig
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
    val config by viewModel.agencyConfig.collectAsState()
    val allCities by viewModel.allCities.collectAsState()
    val authLoading by viewModel.authLoading.collectAsState()
    val authError by viewModel.authError.collectAsState()
    val networkStatus by viewModel.networkStatus.collectAsState()
    val savedLastUsername by viewModel.lastUsername.collectAsState()
    val savedUserName by viewModel.lastUserName.collectAsState()
    val savedAgencyCity by viewModel.lastAgencyCity.collectAsState()

    // 0 = Profil Utilisateur Simple (Nom + Ville), 1 = Administrateur (Identifiant + Code)
    var loginTabIndex by remember { mutableIntStateOf(0) }

    // Champs Utilisateur Simple (mémorisés automatiquement)
    var userNameInput by remember(savedUserName) { mutableStateOf(savedUserName) }
    var agencyCityInput by remember(savedAgencyCity) {
        mutableStateOf(savedAgencyCity.ifBlank { config.agencyCity })
    }

    // Champs Administrateur
    var adminUsername by remember(savedLastUsername) {
        mutableStateOf(savedLastUsername.ifBlank { "admin" })
    }
    var adminPin by remember { mutableStateOf("") }
    var pinVisible by remember { mutableStateOf(false) }

    val activeServerUrl = config.googleSheetsUrl.ifBlank { AgencyConfig.DEFAULT_GOOGLE_SHEETS_URL }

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
                    .size(96.dp)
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
                text = "Connexion Google Sheets",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = TextSecondary
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Network status pill
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = ObsidianCard,
                border = androidx.compose.foundation.BorderStroke(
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

            // Carte principale avec 2 modes : Profil Utilisateur Simple / Administrateur
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                shape = RoundedCornerShape(16.dp),
                border = CardDefaults.outlinedCardBorder().copy(
                    brush = androidx.compose.ui.graphics.SolidColor(ObsidianSurface)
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
                            modifier = Modifier.testTag("tab_login_user"),
                            text = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Text(
                                        text = "Utilisateur",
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
                                viewModel.authError.value = null
                            },
                            modifier = Modifier.testTag("tab_login_admin"),
                            text = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Default.AdminPanelSettings, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Text(
                                        text = "Administrateur",
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        fontWeight = if (loginTabIndex == 1) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            }
                        )
                    }

                    if (loginTabIndex == 0) {
                        // =========================================================
                        // MODE 1 : PROFIL UTILISATEUR SIMPLE (NOM + VILLE AGENCE)
                        // =========================================================
                        if (savedUserName.isNotBlank()) {
                            Surface(
                                color = EmeraldSuccess.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(8.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = EmeraldSuccess, modifier = Modifier.size(15.dp))
                                    Text(
                                        text = "Compte enregistré : $savedUserName${if (savedAgencyCity.isNotBlank()) " • $savedAgencyCity" else ""}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = EmeraldSuccess
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = userNameInput,
                            onValueChange = {
                                userNameInput = it
                                viewModel.authError.value = null
                            },
                            label = { Text("Votre Nom") },
                            placeholder = { Text("Ex: Omar, Hassan...") },
                            leadingIcon = {
                                Icon(Icons.Default.Person, contentDescription = null, tint = SafetyOrange)
                            },
                            singleLine = true,
                            supportingText = {
                                Text(
                                    text = "Votre nom est conservé à chaque ouverture de l'application.",
                                    fontSize = 10.5.sp,
                                    color = TextSecondary
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("login_user_name_input"),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = ObsidianDarkest,
                                unfocusedContainerColor = ObsidianDarkest,
                                focusedBorderColor = SafetyOrange,
                                unfocusedBorderColor = ObsidianSurface,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            )
                        )

                        OutlinedTextField(
                            value = agencyCityInput,
                            onValueChange = {
                                agencyCityInput = it
                                viewModel.authError.value = null
                            },
                            label = { Text("Ville de votre agence") },
                            placeholder = { Text("Ex: Casablanca, Agadir, Marrakech...") },
                            leadingIcon = {
                                Icon(Icons.Default.LocationCity, contentDescription = null, tint = SafetyOrange)
                            },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("login_user_city_input"),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = ObsidianDarkest,
                                unfocusedContainerColor = ObsidianDarkest,
                                focusedBorderColor = SafetyOrange,
                                unfocusedBorderColor = ObsidianSurface,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            )
                        )

                        // Raccourcis villes rapides
                        val quickCities = remember(allCities) {
                            val defaults = listOf("Casablanca", "Agadir", "Marrakech", "Rabat", "Tanger", "Fès")
                            if (allCities.isNotEmpty()) allCities.map { it.name }.take(8) else defaults
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            quickCities.forEach { city ->
                                val selected = agencyCityInput.equals(city, ignoreCase = true)
                                FilterChip(
                                    selected = selected,
                                    onClick = { agencyCityInput = city },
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

                        if (authError != null) {
                            AuthErrorBanner(authError!!)
                        }

                        Button(
                            onClick = {
                                viewModel.loginSimpleUser(userNameInput, agencyCityInput, activeServerUrl)
                            },
                            enabled = !authLoading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag("login_user_submit_button"),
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
                                Text("Connexion...", fontWeight = FontWeight.Bold, color = Color.White)
                            } else {
                                Icon(Icons.Default.Person, contentDescription = null, tint = Color.White)
                                Spacer(modifier = Modifier.width(8.dp))
                                val buttonLabel = if (savedUserName.isNotBlank() && userNameInput.trim().equals(savedUserName.trim(), ignoreCase = true)) {
                                    "Revenir à mon compte ($savedUserName)"
                                } else {
                                    "Accéder à mon Profil"
                                }
                                Text(
                                    text = buttonLabel,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    } else {
                        // =========================================================
                        // MODE 2 : ADMINISTRATEUR (IDENTIFIANT + CODE 6 CHIFFRES)
                        // =========================================================
                        if (savedUserName.isNotBlank()) {
                            Surface(
                                color = EmeraldSuccess.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(8.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Votre compte utilisateur ($savedUserName) reste enregistré sur cet appareil.",
                                    fontSize = 11.sp,
                                    color = EmeraldSuccess,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                )
                            }
                        }

                        OutlinedTextField(
                            value = adminUsername,
                            onValueChange = {
                                adminUsername = it
                                viewModel.authError.value = null
                            },
                            label = { Text("Identifiant Administrateur") },
                            placeholder = { Text("admin") },
                            leadingIcon = {
                                Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = SafetyOrange)
                            },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("login_username_input"),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = ObsidianDarkest,
                                unfocusedContainerColor = ObsidianDarkest,
                                focusedBorderColor = SafetyOrange,
                                unfocusedBorderColor = ObsidianSurface,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            )
                        )

                        OutlinedTextField(
                            value = adminPin,
                            onValueChange = { input ->
                                adminPin = input.filter { it.isDigit() }.take(6)
                                viewModel.authError.value = null
                            },
                            label = { Text("Code Administrateur (6 chiffres)") },
                            placeholder = { Text("••••••") },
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
                                    text = "${adminPin.length}/6 chiffres • Vérifié côté serveur",
                                    fontSize = 10.5.sp,
                                    color = TextSecondary
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("login_pin_input"),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = ObsidianDarkest,
                                unfocusedContainerColor = ObsidianDarkest,
                                focusedBorderColor = SafetyOrange,
                                unfocusedBorderColor = ObsidianSurface,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            )
                        )

                        if (authError != null) {
                            AuthErrorBanner(authError!!)
                        }

                        Button(
                            onClick = {
                                viewModel.loginWithPin(adminUsername, adminPin, activeServerUrl)
                            },
                            enabled = !authLoading,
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
                                Text("Vérification serveur...", fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            } else {
                                Icon(Icons.Default.Lock, contentDescription = null, tint = Color.White)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Connexion Administrateur", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Profil Utilisateur : saisissez simplement votre nom et la ville de votre agence. L'administrateur (Agadir) accède à tous les bons et aux paramètres via son code.",
                fontSize = 10.5.sp,
                color = TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    }
}

@Composable
private fun AuthErrorBanner(message: String) {
    Surface(
        color = RoseDanger.copy(alpha = 0.14f),
        shape = RoundedCornerShape(10.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, RoseDanger.copy(alpha = 0.45f)),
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
