package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.SavedCity
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianDarkest
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.RoseDanger
import com.example.ui.theme.SafetyOrange
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.VoucherViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingProfileScreen(
    viewModel: VoucherViewModel,
    onComplete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val config by viewModel.agencyConfig.collectAsState()
    val allDbCities by viewModel.allCities.collectAsState()

    var userName by remember { mutableStateOf(if (config.agentName.isNotBlank() && config.agentName != "Amine") config.agentName else "") }
    var newCityInput by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // Selected cities for expeditions
    val selectedCities = remember {
        mutableStateListOf(
            "Agadir", "Casablanca", "Marrakech", "Rabat", "Tanger", "Fès", "Meknès", "Oujda", "Laâyoune"
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianDarkest)
            .testTag("onboarding_profile_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(20.dp))

            // Logo Header
            Box(
                modifier = Modifier
                    .size(120.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(ObsidianCard)
                    .border(2.dp, SafetyOrange, RoundedCornerShape(24.dp)),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_launcher_logo),
                    contentDescription = "Logo Loyalis",
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(8.dp)
                        .clip(RoundedCornerShape(18.dp)),
                    contentScale = ContentScale.Fit
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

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
                text = "Configuration initiale de votre profil unique",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = TextSecondary
            )

            Spacer(modifier = Modifier.height(24.dp))

            // Card 1: User Identity
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                shape = RoundedCornerShape(16.dp),
                border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(ObsidianSurface))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "1. Votre Profil Opérateur",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = SafetyOrange
                    )

                    OutlinedTextField(
                        value = userName,
                        onValueChange = { userName = it },
                        label = { Text("Votre Nom complet / Identifiant") },
                        placeholder = { Text("Ex: Votre nom et prénom") },
                        leadingIcon = {
                            Icon(Icons.Default.Person, contentDescription = null, tint = SafetyOrange)
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("onboarding_user_name_input"),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = SafetyOrange,
                            unfocusedBorderColor = ObsidianSurface
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Card 2: Cities management
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                shape = RoundedCornerShape(16.dp),
                border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(ObsidianSurface))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "2. Vos Villes d'Expédition",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = SafetyOrange
                    )

                    Text(
                        text = "Ces villes apparaîtront directement en choix rapide lors de la saisie de vos bons. Si vous saisissez une ville plus tard, elle sera automatiquement mémorisée et corrigée.",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )

                    // Add a new city row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = newCityInput,
                            onValueChange = { newCityInput = it },
                            placeholder = { Text("Ajouter une ville (ex: Taroudant)") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("onboarding_new_city_input"),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = SafetyOrange,
                                unfocusedBorderColor = ObsidianSurface
                            )
                        )

                        Button(
                            onClick = {
                                val clean = newCityInput.trim()
                                if (clean.isNotBlank()) {
                                    val titleCased = SavedCity.toTitleCase(clean)
                                    if (!selectedCities.any { it.equals(titleCased, ignoreCase = true) }) {
                                        selectedCities.add(titleCased)
                                    }
                                    newCityInput = ""
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ObsidianElevated),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.testTag("onboarding_add_city_btn")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Ajouter", tint = SafetyOrange)
                        }
                    }

                    // Active cities chips
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        selectedCities.forEach { city ->
                            FilterChip(
                                selected = true,
                                onClick = {
                                    if (selectedCities.size > 1) {
                                        selectedCities.remove(city)
                                    }
                                },
                                label = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(city, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "Supprimer",
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SafetyOrange.copy(alpha = 0.2f),
                                    selectedLabelColor = Color.White
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = true,
                                    borderColor = SafetyOrange.copy(alpha = 0.6f)
                                )
                            )
                        }
                    }
                }
            }

            if (errorMessage != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = errorMessage ?: "",
                    color = RoseDanger,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Save and Enter App Button
            Button(
                onClick = {
                    if (userName.trim().isBlank()) {
                        errorMessage = "Veuillez entrer votre nom."
                    } else {
                        errorMessage = null
                        viewModel.saveUserProfile(
                            name = userName.trim(),
                            agencyCity = "Casablanca",
                            cities = selectedCities.toList(),
                            onComplete = onComplete
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("onboarding_submit_button"),
                colors = ButtonDefaults.buttonColors(containerColor = SafetyOrange),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.Check, contentDescription = null, tint = Color.White)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Valider et Commencer",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }

            Spacer(modifier = Modifier.height(30.dp))
        }
    }
}
