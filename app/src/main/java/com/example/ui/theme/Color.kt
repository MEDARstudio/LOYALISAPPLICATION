package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Obsidian & Slate Base (Mode sombre / Obsidian fidèle aux spécifications)
val ObsidianDarkest = Color(0xFF020617) // #020617 - fond principal
val ObsidianCard = Color(0xFF0F172A)    // #0f172a - cartes et surfaces
val ObsidianSurface = Color(0xFF1E293B) // #1e293b - bordures, en-têtes, badges
val ObsidianElevated = Color(0xFF334155)// #334155 - éléments interactifs

// Accents de Sécurité & Statuts
val SafetyOrange = Color(0xFFF97316)    // #f97316 - accent principal Loyalis
val SafetyOrangeDark = Color(0xFFEA580C)// #ea580c - bouton pressé / accent foncé
val EmeraldSuccess = Color(0xFF10B981)  // #10b981 - validation, payé, livré
val AmberWarning = Color(0xFFF59E0B)    // #f59e0b - avance, en cours
val RoseDanger = Color(0xFFF43F5E)      // #f43f5e - non payé, litige, suppression
val FranceBlue = Color(0xFF3B82F6)      // #3b82f6 - origine France
val NationalPurple = Color(0xFF8B5CF6)  // #8b5cf6 - étape 2 transfert externe national

// Textes
val TextPrimary = Color(0xFFF8FAFC)
val TextSecondary = Color(0xFF94A3B8)
val TextTertiary = Color(0xFF64748B)

// Rétrocompatibilité
val LoyalisNavyPrimary = ObsidianCard
val LoyalisGold = SafetyOrange
val LoyalisGreen = EmeraldSuccess
val LoyalisRed = RoseDanger
val LoyalisOrange = SafetyOrange
val LoyalisTeal = Color(0xFF06B6D4)
