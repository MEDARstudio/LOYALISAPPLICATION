/**
 * ============================================================================
 * LOYALIS TRANS — API Google Apps Script pour Google Sheets
 * ============================================================================
 * Onglets attendus (noms et ordre des colonnes strictement respectés) :
 *   1. BONS         (35 colonnes : 30 métier + 5 techniques)
 *   2. UTILISATEURS (11 colonnes)
 *   3. HISTORIQUE   (11 colonnes)
 *
 * Sécurité :
 *   - Aucune clé secrète ni ID privé dans l'application mobile.
 *   - Les secrets (SPREADSHEET_ID, PIN_PEPPER, TOKEN_SECRET) vivent uniquement
 *     dans PropertiesService.getScriptProperties().
 *   - Rôles ADMIN et USER/AGENT vérifiés côté serveur à chaque requête.
 * ============================================================================
 */

var SHEET_BONS = 'BONS';
var SHEET_USERS = 'UTILISATEURS';
var SHEET_HISTORY = 'HISTORIQUE';

var TOKEN_TTL_MS = 30 * 24 * 60 * 60 * 1000; // 30 jours (garde le profil utilisateur connecté)

var BONS_HEADERS = [
  'N° Suivi',
  'Date',
  'Heure Création',
  'Ville Départ',
  'Ville Arrivée',
  'Expéditeur Nom',
  'Expéditeur CIN',
  'Expéditeur Téléphone',
  'Expéditeur Adresse',
  'Destinataire Nom',
  'Destinataire Téléphone',
  'Destinataire Adresse',
  'Nombre Colis',
  'Poids Total (kg)',
  'Prix Total (€)',
  'Avance Versée (€)',
  'Reste à Payer (€)',
  'Devise',
  'Statut Paiement',
  'Mode Règlement',
  'Statut Acheminement',
  'Validé Direction',
  'Validé Par',
  'Remarque / Consigne',
  'Code Retrait',
  'CIN Retrait',
  'Transport Externe',
  'Transporteur Externe',
  'Réf Bon Externe',
  'Coût Sous-Traitance (€)',
  'Détail Articles',
  'User ID',
  'Créé Le',
  'Modifié Le',
  'Modifié Par (User ID)',
  'Version'
];

var USERS_HEADERS = [
  'User ID',
  'Identifiant',
  'Nom',
  'PIN Hash',
  'Rôle',
  'Ville Agence',
  'Peut Supprimer',
  'Peut Valider',
  'Statut',
  'Créé Le',
  'Dernière Connexion'
];

var HISTORY_HEADERS = [
  'Date Heure',
  'Action',
  'N° Suivi',
  'User ID',
  'Nom Utilisateur',
  'Rôle',
  'Ancienne Version',
  'Nouvelle Version',
  'Champs Modifiés',
  'Détails',
  'Request ID'
];

/**
 * À exécuter UNE SEULE FOIS depuis l'éditeur Apps Script après avoir collé le script.
 * Initialise les Script Properties et vérifie/crée les 3 onglets sans écraser les données existantes.
 * @param {string=} customSpreadsheetId ID du classeur Google Sheets (optionnel si script lié au classeur).
 */
function setupProjectConfiguration(customSpreadsheetId) {
  var props = PropertiesService.getScriptProperties();
  var spreadsheetId = customSpreadsheetId || props.getProperty('SPREADSHEET_ID');
  if (!spreadsheetId) {
    try {
      var activeSs = SpreadsheetApp.getActiveSpreadsheet();
      if (activeSs) {
        spreadsheetId = activeSs.getId();
      }
    } catch (e) {}
  }
  if (!spreadsheetId) {
    throw new Error('Veuillez définir la propriété de script SPREADSHEET_ID dans Paramètres du projet > Propriétés du script.');
  }

  props.setProperty('SPREADSHEET_ID', String(spreadsheetId).trim());

  if (!props.getProperty('PIN_PEPPER')) {
    props.setProperty('PIN_PEPPER', Utilities.getUuid() + '-' + Utilities.getUuid());
  }
  if (!props.getProperty('TOKEN_SECRET')) {
    props.setProperty('TOKEN_SECRET', Utilities.getUuid() + '-' + Utilities.getUuid());
  }

  initializeSheets();
  Logger.log('Configuration Loyalis Trans prête pour le classeur : ' + spreadsheetId);
}

/**
 * Vérifie la présence des 3 onglets et ajoute les en-têtes uniquement si l'onglet est vide.
 * Ne supprime ni ne renomme aucune colonne existante.
 */
function initializeSheets() {
  var ss = getSpreadsheet_();
  ensureSheetWithHeaders_(ss, SHEET_BONS, BONS_HEADERS);
  migrateBonsSheetSchema_(ss);
  ensureSheetWithHeaders_(ss, SHEET_USERS, USERS_HEADERS);
  ensureSheetWithHeaders_(ss, SHEET_HISTORY, HISTORY_HEADERS);
  applySheetColorFormatting_(ss);
}

/**
 * À exécuter dans l'éditeur Apps Script (ou automatiquement via setupProjectConfiguration) :
 * 1) Supprime définitivement la colonne "Tarif Étudiant" de l'onglet BONS (si présente).
 * 2) Ajoute la colonne "CIN Retrait" juste après "Code Retrait" (si absente).
 * Toutes les données existantes, formules et lignes rouges supprimées sont préservées.
 */
function migrateBonsSheetSchema() {
  var ss = getSpreadsheet_();
  var result = migrateBonsSheetSchema_(ss);
  Logger.log(JSON.stringify(result));
  return result;
}

function migrateBonsSheetSchema_(ss) {
  var sheet = ensureSheetWithHeaders_(ss, SHEET_BONS, BONS_HEADERS);
  var changed = [];
  var lastCol = sheet.getLastColumn();
  if (lastCol <= 0) {
    sheet.getRange(1, 1, 1, BONS_HEADERS.length).setValues([BONS_HEADERS]);
    sheet.setFrozenRows(1);
    return { migrated: true, actions: ['headers_created'] };
  }

  // 1. Supprimer la colonne Tarif Étudiant si elle existe encore
  var headers = sheet.getRange(1, 1, 1, lastCol).getValues()[0];
  for (var i = headers.length - 1; i >= 0; i--) {
    var norm = normalizeForMatch_(headers[i]);
    if (norm.indexOf('etudiant') !== -1) {
      sheet.deleteColumn(i + 1);
      changed.push('removed_tarif_etudiant_col_' + (i + 1));
    }
  }

  // 2. Relire les en-têtes et ajouter CIN Retrait juste après Code Retrait si absent
  lastCol = sheet.getLastColumn();
  headers = sheet.getRange(1, 1, 1, lastCol).getValues()[0];
  var hasPickupCin = false;
  var codeRetraitIdx = -1;
  var transportExtIdx = -1;
  for (var j = 0; j < headers.length; j++) {
    var hNorm = normalizeForMatch_(headers[j]);
    if (hNorm === 'cin retrait' || hNorm === 'retrait cin' || hNorm.indexOf('cin retrait') !== -1) {
      hasPickupCin = true;
    }
    if (hNorm === 'code retrait' || hNorm.indexOf('code retrait') !== -1) {
      codeRetraitIdx = j + 1; // 1-based
    }
    if (hNorm === 'transport externe' || hNorm.indexOf('transport externe') !== -1) {
      transportExtIdx = j + 1; // 1-based
    }
  }

  if (!hasPickupCin) {
    var newColPos = codeRetraitIdx > 0
      ? codeRetraitIdx + 1
      : (transportExtIdx > 0 ? transportExtIdx : lastCol + 1);
    if (codeRetraitIdx > 0) {
      sheet.insertColumnAfter(codeRetraitIdx);
    } else if (transportExtIdx > 0) {
      sheet.insertColumnBefore(transportExtIdx);
    } else {
      sheet.insertColumnAfter(lastCol);
    }
    var newHeaderCell = sheet.getRange(1, newColPos);
    newHeaderCell.setValue('CIN Retrait');
    // Copier le style d'en-tête depuis la colonne précédente si disponible
    var refCol = newColPos > 1 ? newColPos - 1 : newColPos + 1;
    try {
      sheet.getRange(1, refCol).copyFormatToRange(sheet, newColPos, newColPos, 1, 1);
    } catch (ignored) {}
    // Formater la colonne CIN Retrait en texte brut pour préserver tous les caractères
    if (sheet.getMaxRows() > 1) {
      sheet.getRange(2, newColPos, sheet.getMaxRows() - 1, 1).setNumberFormat('@');
    }
    changed.push('added_cin_retrait_col_' + newColPos);
  }

  // 3. Ajouter la colonne Devise (EUR/DH) juste après Reste à Payer si absente
  lastCol = sheet.getLastColumn();
  headers = sheet.getRange(1, 1, 1, lastCol).getValues()[0];
  var hasDevise = false;
  var resteIdx = -1;
  for (var k = 0; k < headers.length; k++) {
    var dNorm = normalizeForMatch_(headers[k]);
    if (dNorm === 'devise' || dNorm === 'currency') {
      hasDevise = true;
    }
    if (dNorm.indexOf('reste') !== -1) {
      resteIdx = k + 1; // 1-based
    }
  }
  if (!hasDevise) {
    var devColPos = resteIdx > 0 ? resteIdx + 1 : lastCol + 1;
    if (resteIdx > 0) {
      sheet.insertColumnAfter(resteIdx);
    } else {
      sheet.insertColumnAfter(lastCol);
    }
    sheet.getRange(1, devColPos).setValue('Devise');
    var devRefCol = devColPos > 1 ? devColPos - 1 : devColPos + 1;
    try {
      sheet.getRange(1, devRefCol).copyFormatToRange(sheet, devColPos, devColPos, 1, 1);
    } catch (ignoredDevFmt) {}
    if (sheet.getLastRow() >= 2) {
      var fillRange = sheet.getRange(2, devColPos, sheet.getLastRow() - 1, 1);
      var existingDevises = fillRange.getValues();
      for (var dr = 0; dr < existingDevises.length; dr++) {
        if (!String(existingDevises[dr][0] || '').trim()) {
          // Les anciennes lignes créées avant la colonne Devise étaient en DH (10 DH = 1 €)
          existingDevises[dr][0] = 'DH';
        }
      }
      fillRange.setValues(existingDevises);
    }
    changed.push('added_devise_col_' + devColPos);
  }

  // 4. Mettre à jour TOUS les anciens titres de colonnes "(DH)" / sans unité vers "(€)"
  lastCol = sheet.getLastColumn();
  headers = sheet.getRange(1, 1, 1, lastCol).getValues()[0];
  var headersUpdated = false;
  for (var h = 0; h < headers.length; h++) {
    var rawH = String(headers[h] || '').trim();
    var normH = normalizeForMatch_(rawH);
    var newH = rawH;
    if (normH === 'prix total' || normH === 'prix total (dh)' || normH === 'prix total dh' || normH === 'prix total (dhs)' || normH === 'prix total dhs' || normH === 'prix total (mad)' || normH === 'prix total mad') {
      newH = 'Prix Total (€)';
    } else if (normH === 'avance versee' || normH === 'avance versee (dh)' || normH === 'avance versee dh' || normH === 'avance versee (dhs)' || normH === 'avance versee dhs' || normH === 'avance versee (mad)' || normH === 'avance (dh)') {
      newH = 'Avance Versée (€)';
    } else if (normH === 'reste a payer' || normH === 'reste a payer (dh)' || normH === 'reste a payer dh' || normH === 'reste a payer (dhs)' || normH === 'reste a payer dhs' || normH === 'reste a payer (mad)' || normH === 'reste (dh)') {
      newH = 'Reste à Payer (€)';
    } else if (normH === 'cout sous-traitance' || normH === 'cout sous traitance' || normH === 'cout sous-traitance (dh)' || normH === 'cout sous traitance dh' || normH === 'cout sous-traitance (dhs)' || normH === 'cout sous-traitance (mad)') {
      newH = 'Coût Sous-Traitance (€)';
    } else if (/\(\s*(?:DH|DHS|MAD)\s*\)/i.test(rawH)) {
      newH = rawH.replace(/\(\s*(?:DH|DHS|MAD)\s*\)/gi, '(€)');
    }
    if (newH !== rawH) {
      headers[h] = newH;
      headersUpdated = true;
      changed.push('renamed_header_col_' + (h + 1) + '_to_' + newH);
    }
  }
  if (headersUpdated) {
    sheet.getRange(1, 1, 1, lastCol).setValues([headers]);
  }

  // Nettoyer les éventuels titres "(DH)" sur UTILISATEURS et HISTORIQUE aussi
  var otherSheets = [SHEET_USERS, SHEET_HISTORY];
  for (var si = 0; si < otherSheets.length; si++) {
    var other = ss.getSheetByName(otherSheets[si]);
    if (other && other.getLastColumn() >= 1 && other.getLastRow() >= 1) {
      var oLastCol = other.getLastColumn();
      var oHeaders = other.getRange(1, 1, 1, oLastCol).getValues()[0];
      var oChanged = false;
      for (var oh = 0; oh < oHeaders.length; oh++) {
        var oRaw = String(oHeaders[oh] || '');
        if (/\(\s*(?:DH|DHS|MAD)\s*\)/i.test(oRaw)) {
          oHeaders[oh] = oRaw.replace(/\(\s*(?:DH|DHS|MAD)\s*\)/gi, '(€)');
          oChanged = true;
        }
      }
      if (oChanged) {
        other.getRange(1, 1, 1, oLastCol).setValues([oHeaders]);
        changed.push('updated_headers_' + otherSheets[si]);
      }
    }
  }

  // 5. Effacer tout ancien format de cellule "DH" sur les colonnes de prix
  var layoutAfter = getBonsLayout_(sheet);
  var numDataRows = Math.max(sheet.getLastRow() - 1, 0);
  if (numDataRows > 0) {
    var moneyColsToClean = [layoutAfter.totalPrice, layoutAfter.advanceAmount, layoutAfter.remainingAmount, layoutAfter.externalCost];
    for (var mc = 0; mc < moneyColsToClean.length; mc++) {
      if (moneyColsToClean[mc] >= 0) {
        try {
          sheet.getRange(2, moneyColsToClean[mc] + 1, numDataRows, 1).setNumberFormat('#,##0.00');
        } catch (ignoredFmt) {}
      }
    }
    changed.push('cleaned_money_number_formats');
  }

  try {
    applySheetColorFormatting_(ss);
    changed.push('applied_color_formatting');
  } catch (styleErr) {
    Logger.log('Avertissement mise en forme : ' + styleErr);
  }

  SpreadsheetApp.flush();
  return { migrated: changed.length > 0, actions: changed };
}

/**
 * FONCTION PRINCIPALE À EXÉCUTER UNE FOIS :
 * Met à jour tout le fichier Google Sheets en Euro :
 * 1) Renomme tous les anciens titres "(DH)" en "(€)" (Prix Total (€), Avance Versée (€), Reste à Payer (€), Coût Sous-Traitance (€))
 * 2) Convertit les anciens prix DH -> € (10 DH = 1 € / 1 € = 10 DH), protégé contre une double division
 * 3) Nettoie les formats de cases "DH" et applique les couleurs sur BONS, UTILISATEURS et HISTORIQUE
 */
function updateEntireSheetToEuro() {
  var ss = getSpreadsheet_();
  var migRes = migrateBonsSheetSchema_(ss);
  var convRes = convertOldDhPricesToEuro();
  var styleRes = applySheetColorFormatting_(ss);
  SpreadsheetApp.flush();
  var summary = { migration: migRes, conversion: convRes, formatting: styleRes };
  Logger.log(JSON.stringify(summary));
  return summary;
}

/**
 * À exécuter à tout moment depuis l'éditeur Apps Script pour colorer proprement
 * les en-têtes et tous les éléments essentiels des onglets BONS, UTILISATEURS et HISTORIQUE.
 * Les lignes supprimées (rouges / [SUPPRIMÉ) restent intactes et prioritaires.
 */
function applySheetColorFormatting() {
  var ss = getSpreadsheet_();
  var result = applySheetColorFormatting_(ss);
  Logger.log(JSON.stringify(result));
  return result;
}

function applySheetColorFormatting_(ss) {
  var bonsSheet = ensureSheetWithHeaders_(ss, SHEET_BONS, BONS_HEADERS);
  var layout = getBonsLayout_(bonsSheet);
  var lastCol = Math.max(bonsSheet.getLastColumn(), layout.width);
  var lastRow = bonsSheet.getLastRow();

  // 1. En-têtes colorés par famille logique sur BONS
  var headerRange = bonsSheet.getRange(1, 1, 1, lastCol);
  var headerBgs = [];
  var headerFgs = [];
  for (var c = 0; c < lastCol; c++) {
    headerBgs.push(getBonsHeaderColor_(c, layout));
    headerFgs.push('#FFFFFF');
  }
  headerRange
    .setBackgrounds([headerBgs])
    .setFontColors([headerFgs])
    .setFontWeight('bold')
    .setFontSize(10)
    .setHorizontalAlignment('center')
    .setVerticalAlignment('middle')
    .setWrap(true);
  bonsSheet.setRowHeight(1, 38);
  bonsSheet.setFrozenRows(1);
  try {
    if (!bonsSheet.getFilter()) {
      bonsSheet.getRange(1, 1, Math.max(lastRow, 1), lastCol).createFilter();
    }
  } catch (ignoredFilter) {}

  // 2. Largeurs de colonnes lisibles pour les éléments essentiels
  setColWidthSafe_(bonsSheet, layout.tracking, 118);
  setColWidthSafe_(bonsSheet, layout.date, 98);
  setColWidthSafe_(bonsSheet, layout.departureCity, 112);
  setColWidthSafe_(bonsSheet, layout.destinationCity, 118);
  setColWidthSafe_(bonsSheet, layout.senderName, 145);
  setColWidthSafe_(bonsSheet, layout.senderPhone, 128);
  setColWidthSafe_(bonsSheet, layout.recipientName, 145);
  setColWidthSafe_(bonsSheet, layout.recipientPhone, 128);
  setColWidthSafe_(bonsSheet, layout.totalColis, 82);
  setColWidthSafe_(bonsSheet, layout.totalWeightKg, 92);
  setColWidthSafe_(bonsSheet, layout.totalPrice, 108);
  setColWidthSafe_(bonsSheet, layout.advanceAmount, 108);
  setColWidthSafe_(bonsSheet, layout.remainingAmount, 112);
  setColWidthSafe_(bonsSheet, layout.currency, 74);
  setColWidthSafe_(bonsSheet, layout.paymentStatus, 118);
  setColWidthSafe_(bonsSheet, layout.status, 140);
  setColWidthSafe_(bonsSheet, layout.isValidated, 92);
  setColWidthSafe_(bonsSheet, layout.remarks, 210);
  setColWidthSafe_(bonsSheet, layout.retrievalCode, 100);
  setColWidthSafe_(bonsSheet, layout.pickupCin, 122);
  setColWidthSafe_(bonsSheet, layout.detailArticles, 260);

  // 3. Coloration en lot de toutes les lignes existantes (préserve les lignes rouges supprimées)
  var styledRows = 0;
  if (lastRow >= 2) {
    var numDataRows = lastRow - 1;
    var dataRange = bonsSheet.getRange(2, 1, numDataRows, lastCol);
    var values = dataRange.getValues();
    var bgs = [];
    var fgs = [];
    var fws = [];
    var fls = [];

    for (var r = 0; r < numDataRows; r++) {
      var style = computeVoucherRowStyle_(values[r], r + 2, lastCol, layout);
      bgs.push(style.bgs);
      fgs.push(style.fgs);
      fws.push(style.fws);
      fls.push(style.fls);
      styledRows++;
    }

    dataRange
      .setBackgrounds(bgs)
      .setFontColors(fgs)
      .setFontWeights(fws)
      .setFontLines(fls)
      .setVerticalAlignment('middle');

    // Format numérique propre sur les montants et poids
    var moneyCols = [layout.totalPrice, layout.advanceAmount, layout.remainingAmount, layout.externalCost];
    for (var m = 0; m < moneyCols.length; m++) {
      if (moneyCols[m] >= 0) {
        bonsSheet.getRange(2, moneyCols[m] + 1, numDataRows, 1).setNumberFormat('#,##0.00');
      }
    }
    if (layout.totalWeightKg >= 0) {
      bonsSheet.getRange(2, layout.totalWeightKg + 1, numDataRows, 1).setNumberFormat('0.0');
    }
    if (layout.totalColis >= 0) {
      bonsSheet.getRange(2, layout.totalColis + 1, numDataRows, 1).setNumberFormat('0');
    }
  }

  // 4. Règles de mise en forme conditionnelle (mises à jour automatiquement lors d'éditions manuelles)
  applyBonsConditionalFormatting_(bonsSheet, lastCol, layout);

  // 5. En-têtes soignés + menu déroulant ACTIF/SUSPENDU sur UTILISATEURS et en-tête HISTORIQUE
  consolidateAndStyleUsersSheet_(ss);
  styleSimpleHeaderSheet_(ss, SHEET_HISTORY, HISTORY_HEADERS, '#334155');

  SpreadsheetApp.flush();
  return { formatted: true, styledRows: styledRows, columns: lastCol };
}

/**
 * À exécuter une seule fois pour centraliser tous les comptes dans UTILISATEURS :
 * - Récupère les comptes manquants d'un éventuel ancien onglet USER / USERS (sans rien supprimer).
 * - Ajoute les menus déroulants (Rôle: ADMIN/USER, Droits: OUI/NON, Statut: ACTIF/SUSPENDU).
 * - Colore automatiquement les comptes ACTIF en vert et SUSPENDU en rouge (ligne complète).
 */
function consolidateAndStyleUsersSheet() {
  var ss = getSpreadsheet_();
  var result = consolidateAndStyleUsersSheet_(ss);
  Logger.log(JSON.stringify(result));
  return result;
}

function consolidateAndStyleUsersSheet_(ss) {
  var usersSheet = ensureSheetWithHeaders_(ss, SHEET_USERS, USERS_HEADERS);
  var mergedFrom = [];
  var duplicateTabsFound = [];

  // 1. S'assurer que la colonne 9 s'appelle clairement "Statut"
  usersSheet.getRange(1, 1, 1, USERS_HEADERS.length).setValues([USERS_HEADERS]);

  // Indexer les comptes déjà présents dans UTILISATEURS
  var existingData = usersSheet.getDataRange().getValues();
  var existingIds = {};
  var existingUsernames = {};
  for (var e = 1; e < existingData.length; e++) {
    var eId = String(existingData[e][0] || '').trim().toLowerCase();
    var eUn = String(existingData[e][1] || '').trim().toLowerCase();
    if (eId) existingIds[eId] = true;
    if (eUn) existingUsernames[eUn] = true;
  }

  // 2. Fusionner les éventuels comptes manquants depuis USER / USERS / UTILISATEUR puis supprimer le doublon
  var legacyNames = ['USER', 'USERS', 'UTILISATEUR'];
  var allSheets = ss.getSheets();
  var mergedCount = 0;
  var sheetsToDelete = [];
  for (var s = 0; s < allSheets.length; s++) {
    var candidate = allSheets[s];
    var cName = String(candidate.getName() || '').trim();
    if (cName.toUpperCase() === SHEET_USERS.toUpperCase()) continue;
    if (legacyNames.indexOf(cName.toUpperCase()) === -1) continue;
    duplicateTabsFound.push(cName);
    sheetsToDelete.push(candidate);

    if (candidate.getLastRow() <= 1) continue;
    var legValues = candidate.getDataRange().getValues();
    var legHeaders = legValues[0].map(function (h) { return normalizeForMatch_(h); });
    function findLegIdx(names, fallback) {
      for (var n = 0; n < names.length; n++) {
        var target = normalizeForMatch_(names[n]);
        for (var c = 0; c < legHeaders.length; c++) {
          if (legHeaders[c] === target || legHeaders[c].indexOf(target) !== -1) return c;
        }
      }
      return fallback;
    }
    var iId = findLegIdx(['User ID', 'ID'], 0);
    var iUser = findLegIdx(['Identifiant', 'Username', 'Email', 'Login'], 1);
    var iName = findLegIdx(['Nom', 'Name'], 2);
    var iPin = findLegIdx(['PIN Hash', 'Password', 'PIN'], 3);
    var iRole = findLegIdx(['Rôle', 'Role'], 4);
    var iCity = findLegIdx(['Ville Agence', 'Ville', 'City'], 5);
    var iDel = findLegIdx(['Peut Supprimer', 'Can Delete', 'Supprimer'], 6);
    var iVal = findLegIdx(['Peut Valider', 'Can Validate', 'Valider'], 7);
    var iStat = findLegIdx(['Statut', 'Actif', 'Active', 'Status'], 8);
    var iCreated = findLegIdx(['Créé Le', 'Created'], 9);
    var iLast = findLegIdx(['Dernière Connexion', 'Last Login'], 10);

    for (var lr = 1; lr < legValues.length; lr++) {
      var lRow = legValues[lr];
      var lId = iId < lRow.length ? String(lRow[iId] || '').trim() : '';
      var lUser = iUser < lRow.length ? String(lRow[iUser] || '').trim() : '';
      var lName = iName < lRow.length ? String(lRow[iName] || '').trim() : '';
      if (!lId && !lUser && !lName) continue;

      if ((lId && existingIds[lId.toLowerCase()]) || (lUser && existingUsernames[lUser.toLowerCase()])) {
        continue;
      }

      var rawRole = (iRole < lRow.length ? String(lRow[iRole] || 'USER') : 'USER').trim().toUpperCase();
      var cleanRole = rawRole === 'ADMIN' ? 'ADMIN' : 'USER';
      var isAct = parseUserActive_(iStat < lRow.length ? lRow[iStat] : 'ACTIF');
      var canDel = cleanRole === 'ADMIN' ? true : toBool_(iDel < lRow.length ? lRow[iDel] : false);
      var rawCanVal = iVal < lRow.length ? lRow[iVal] : '';
      var canVal = cleanRole === 'ADMIN' ? true : (rawCanVal === '' || rawCanVal === undefined ? true : toBool_(rawCanVal));
      var lCity = (iCity < lRow.length ? String(lRow[iCity] || '') : '').trim() || (cleanRole === 'ADMIN' ? 'Agadir' : 'Casablanca');

      usersSheet.appendRow([
        lId || ('USR-' + sha256Hex_(lUser || lName).substring(0, 10).toUpperCase()),
        lUser || ('user.' + slugify_(lName) + '.' + slugify_(lCity)),
        lName || lUser || 'Utilisateur',
        iPin < lRow.length ? String(lRow[iPin] || 'USER_PROFILE_NO_PIN') : 'USER_PROFILE_NO_PIN',
        cleanRole,
        lCity,
        canDel ? 'OUI' : 'NON',
        canVal ? 'OUI' : 'NON',
        isAct ? 'ACTIF' : 'SUSPENDU',
        (iCreated < lRow.length && lRow[iCreated]) ? lRow[iCreated] : formatIsoNow_(),
        (iLast < lRow.length && lRow[iLast]) ? lRow[iLast] : ''
      ]);
      if (lId) existingIds[lId.toLowerCase()] = true;
      if (lUser) existingUsernames[lUser.toLowerCase()] = true;
      mergedCount++;
      if (mergedFrom.indexOf(cName) === -1) mergedFrom.push(cName);
    }
  }

  // Supprimer automatiquement les onglets en double (USER / USERS / UTILISATEUR)
  var deletedTabs = [];
  for (var d = 0; d < sheetsToDelete.length; d++) {
    if (ss.getSheets().length > 1) {
      var delName = sheetsToDelete[d].getName();
      ss.deleteSheet(sheetsToDelete[d]);
      deletedTabs.push(delName);
    }
  }

  // 3. Normaliser proprement les colonnes Rôle, Peut Supprimer, Peut Valider, Statut
  var lastRow = usersSheet.getLastRow();
  if (lastRow >= 2) {
    var numRows = lastRow - 1;
    var range = usersSheet.getRange(2, 1, numRows, USERS_HEADERS.length);
    var rows = range.getValues();
    for (var i = 0; i < numRows; i++) {
      var r = rows[i];
      if (!String(r[0] || '').trim() && !String(r[1] || '').trim() && !String(r[2] || '').trim()) continue;
      var roleVal = String(r[4] || 'USER').trim().toUpperCase();
      r[4] = roleVal === 'ADMIN' ? 'ADMIN' : 'USER';
      r[6] = r[4] === 'ADMIN' ? 'OUI' : (toBool_(r[6]) ? 'OUI' : 'NON');
      r[7] = r[4] === 'ADMIN' ? 'OUI' : ((r[7] === '' || r[7] === undefined || toBool_(r[7])) ? 'OUI' : 'NON');
      r[8] = parseUserActive_(r[8]) ? 'ACTIF' : 'SUSPENDU';
    }
    range.setValues(rows).setVerticalAlignment('middle');
  }

  // 4. En-tête stylisé et largeurs propres
  styleSimpleHeaderSheet_(ss, SHEET_USERS, USERS_HEADERS, '#1E3A8A');
  var widths = [130, 175, 150, 140, 88, 128, 118, 112, 112, 148, 148];
  for (var w = 0; w < widths.length; w++) {
    try {
      usersSheet.setColumnWidth(w + 1, widths[w]);
    } catch (ignoredW) {}
  }

  // 5. Menus déroulants clairs pour tout gérer en un clic dans UTILISATEURS
  var maxRows = Math.max(usersSheet.getMaxRows() - 1, 100);
  var roleRule = SpreadsheetApp.newDataValidation().requireValueInList(['ADMIN', 'USER'], true).setAllowInvalid(false).build();
  var yesNoRule = SpreadsheetApp.newDataValidation().requireValueInList(['OUI', 'NON'], true).setAllowInvalid(false).build();
  var statusRule = SpreadsheetApp.newDataValidation().requireValueInList(['ACTIF', 'SUSPENDU'], true).setAllowInvalid(false).build();
  usersSheet.getRange(2, 5, maxRows, 1).setDataValidation(roleRule);
  usersSheet.getRange(2, 7, maxRows, 2).setDataValidation(yesNoRule);
  usersSheet.getRange(2, 9, maxRows, 1).setDataValidation(statusRule);

  // 6. Coloration conditionnelle : SUSPENDU = ligne rouge, ACTIF = vert, ADMIN = violet
  var uRules = [
    SpreadsheetApp.newConditionalFormatRule()
      .whenFormulaSatisfied('=OR(UPPER(TRIM($I2))="SUSPENDU",UPPER(TRIM($I2))="BLOQUE",UPPER(TRIM($I2))="BLOQUÉ",UPPER(TRIM($I2))="INACTIF",UPPER(TRIM($I2))="FALSE",UPPER(TRIM($I2))="NON")')
      .setBackground('#FEE2E2')
      .setFontColor('#991B1B')
      .setBold(true)
      .setRanges([usersSheet.getRange(2, 1, maxRows, USERS_HEADERS.length)])
      .build(),
    SpreadsheetApp.newConditionalFormatRule()
      .whenTextEqualTo('ACTIF')
      .setBackground('#DCFCE7')
      .setFontColor('#166534')
      .setBold(true)
      .setRanges([usersSheet.getRange(2, 9, maxRows, 1)])
      .build(),
    SpreadsheetApp.newConditionalFormatRule()
      .whenTextEqualTo('ADMIN')
      .setBackground('#EDE9FE')
      .setFontColor('#5B21B6')
      .setBold(true)
      .setRanges([usersSheet.getRange(2, 5, maxRows, 1)])
      .build(),
    SpreadsheetApp.newConditionalFormatRule()
      .whenTextEqualTo('USER')
      .setBackground('#E0F2FE')
      .setFontColor('#0369A1')
      .setBold(true)
      .setRanges([usersSheet.getRange(2, 5, maxRows, 1)])
      .build(),
    SpreadsheetApp.newConditionalFormatRule()
      .whenTextEqualTo('OUI')
      .setBackground('#DCFCE7')
      .setFontColor('#166534')
      .setBold(true)
      .setRanges([usersSheet.getRange(2, 7, maxRows, 2)])
      .build(),
    SpreadsheetApp.newConditionalFormatRule()
      .whenTextEqualTo('NON')
      .setBackground('#F1F5F9')
      .setFontColor('#475569')
      .setRanges([usersSheet.getRange(2, 7, maxRows, 2)])
      .build()
  ];
  usersSheet.setConditionalFormatRules(uRules);

  return {
    usersSheet: SHEET_USERS,
    mergedCount: mergedCount,
    mergedFrom: mergedFrom,
    deletedDuplicateTabs: deletedTabs
  };
}

function getBonsHeaderColor_(colIdx, layout) {
  if (colIdx === layout.tracking) return '#EA580C'; // Safety Orange
  if (colIdx === layout.date || colIdx === layout.heureCreation || colIdx === layout.departureCity || colIdx === layout.destinationCity) {
    return '#1E293B'; // Slate Navy
  }
  if (colIdx === layout.senderName || colIdx === layout.senderCin || colIdx === layout.senderPhone || colIdx === layout.senderAddress) {
    return '#1E3A8A'; // Royal Indigo
  }
  if (colIdx === layout.recipientName || colIdx === layout.recipientPhone || colIdx === layout.recipientAddress) {
    return '#0F766E'; // Deep Teal
  }
  if (colIdx === layout.remainingAmount) return '#991B1B'; // Alerte Reste à payer
  if (colIdx === layout.paymentStatus) return '#15803D'; // Statut Paiement
  if (colIdx === layout.totalColis || colIdx === layout.totalWeightKg || colIdx === layout.totalPrice || colIdx === layout.advanceAmount || colIdx === layout.currency || colIdx === layout.paymentMethod) {
    return '#B45309'; // Finances / Colis
  }
  if (colIdx === layout.status || colIdx === layout.isValidated || colIdx === layout.validatedBy) {
    return '#4338CA'; // Statut & Validation
  }
  if (colIdx === layout.remarks) return '#C2410C'; // Consignes importantes
  if (colIdx === layout.retrievalCode || colIdx === layout.pickupCin) return '#047857'; // Retrait & CIN
  if (colIdx === layout.isExternalTransport || colIdx === layout.externalCarrierName || colIdx === layout.externalCarrierVoucherRef || colIdx === layout.externalCost || colIdx === layout.detailArticles) {
    return '#334155'; // Sous-traitance & Articles
  }
  return '#475569'; // Colonnes techniques
}

function computeVoucherRowStyle_(rowValues, rowNumber, width, layout) {
  var isDeleted = isVoucherRowDeleted_(rowValues, layout);
  var baseBg = (rowNumber % 2 === 0) ? '#FFFFFF' : '#F8FAFC';
  var bgs = [];
  var fgs = [];
  var fws = [];
  var fls = [];

  for (var c = 0; c < width; c++) {
    if (isDeleted) {
      bgs.push('#D32F2F');
      fgs.push('#FFFFFF');
      fws.push('bold');
      fls.push('line-through');
    } else {
      bgs.push(baseBg);
      fgs.push('#1E293B');
      fws.push('normal');
      fls.push('none');
    }
  }
  if (isDeleted) {
    return { bgs: bgs, fgs: fgs, fws: fws, fls: fls };
  }

  var rowTracking = (layout.tracking >= 0 && layout.tracking < width)
    ? String(rowValues[layout.tracking] || '').trim()
    : '';
  if (!rowTracking) {
    return { bgs: bgs, fgs: fgs, fws: fws, fls: fls };
  }

  function paint(idx, bg, fg, weight) {
    if (idx >= 0 && idx < width) {
      bgs[idx] = bg;
      fgs[idx] = fg;
      if (weight) fws[idx] = weight;
    }
  }

  // N° Suivi
  paint(layout.tracking, '#FFF7ED', '#9A3412', 'bold');

  // Villes départ / arrivée
  if (layout.departureCity >= 0 && layout.departureCity < width) fws[layout.departureCity] = 'bold';
  if (layout.destinationCity >= 0 && layout.destinationCity < width) fws[layout.destinationCity] = 'bold';

  // Prix Total
  if (layout.totalPrice >= 0 && layout.totalPrice < width) {
    fws[layout.totalPrice] = 'bold';
    fgs[layout.totalPrice] = '#0F172A';
  }

  // Avance Versée
  if (layout.advanceAmount >= 0 && layout.advanceAmount < width) {
    var advVal = Number(rowValues[layout.advanceAmount] || 0);
    if (advVal > 0) paint(layout.advanceAmount, '#F0FDF4', '#166534', 'bold');
  }

  // Reste à Payer
  if (layout.remainingAmount >= 0 && layout.remainingAmount < width) {
    var rawRem = rowValues[layout.remainingAmount];
    if (rawRem !== '' && rawRem !== null && rawRem !== undefined) {
      var remVal = Number(rawRem);
      if (!isNaN(remVal) && remVal > 0) {
        paint(layout.remainingAmount, '#FEE2E2', '#991B1B', 'bold');
      } else if (!isNaN(remVal) && remVal <= 0) {
        paint(layout.remainingAmount, '#DCFCE7', '#166534', 'normal');
      }
    }
  }

  // Devise (EUR vs DH)
  if (layout.currency >= 0 && layout.currency < width) {
    var devNorm = String(rowValues[layout.currency] || '').trim().toUpperCase();
    if (devNorm === 'DH' || devNorm === 'DHS' || devNorm === 'MAD') {
      paint(layout.currency, '#FEF3C7', '#92400E', 'bold');
    } else if (devNorm === 'EUR' || devNorm === '€' || devNorm === 'EURO') {
      paint(layout.currency, '#DCFCE7', '#166534', 'bold');
    }
  }

  // Statut Paiement
  if (layout.paymentStatus >= 0 && layout.paymentStatus < width) {
    var pay = normalizeForMatch_(rowValues[layout.paymentStatus]);
    if (pay === 'paye') {
      paint(layout.paymentStatus, '#DCFCE7', '#166534', 'bold');
    } else if (pay === 'avance') {
      paint(layout.paymentStatus, '#FEF3C7', '#92400E', 'bold');
    } else if (pay === 'non paye') {
      paint(layout.paymentStatus, '#FEE2E2', '#991B1B', 'bold');
    }
  }

  // Statut Acheminement
  if (layout.status >= 0 && layout.status < width) {
    var st = normalizeForMatch_(rowValues[layout.status]);
    if (st === 'livre') {
      paint(layout.status, '#D1FAE5', '#065F46', 'bold');
    } else if (st === 'arrive agence') {
      paint(layout.status, '#E0F2FE', '#0369A1', 'bold');
    } else if (st === 'en transit') {
      paint(layout.status, '#FFEDD5', '#C2410C', 'bold');
    } else if (st === 'en attente') {
      paint(layout.status, '#FEF3C7', '#92400E', 'bold');
    } else if (st === 'annule') {
      paint(layout.status, '#FEE2E2', '#991B1B', 'bold');
    }
  }

  // Validé Direction
  if (layout.isValidated >= 0 && layout.isValidated < width) {
    if (toBool_(rowValues[layout.isValidated])) {
      paint(layout.isValidated, '#DCFCE7', '#166534', 'bold');
    } else {
      paint(layout.isValidated, '#F1F5F9', '#475569', 'normal');
    }
  }

  // Remarque / Consigne
  if (layout.remarks >= 0 && layout.remarks < width) {
    var remText = String(rowValues[layout.remarks] || '').trim();
    if (remText) {
      paint(layout.remarks, '#FFFBEB', '#92400E', 'bold');
    }
  }

  // Code Retrait
  if (layout.retrievalCode >= 0 && layout.retrievalCode < width) {
    var codeText = String(rowValues[layout.retrievalCode] || '').trim();
    if (codeText) {
      paint(layout.retrievalCode, '#EEF2FF', '#3730A3', 'bold');
    }
  }

  // CIN Retrait (essentiel pour récupération)
  if (layout.pickupCin >= 0 && layout.pickupCin < width) {
    var cinText = String(rowValues[layout.pickupCin] || '').trim();
    if (cinText) {
      paint(layout.pickupCin, '#ECFDF5', '#047857', 'bold');
    }
  }

  // Transport Externe
  if (layout.isExternalTransport >= 0 && layout.isExternalTransport < width) {
    if (toBool_(rowValues[layout.isExternalTransport])) {
      paint(layout.isExternalTransport, '#F3E8FF', '#6B21A8', 'bold');
    }
  }

  return { bgs: bgs, fgs: fgs, fws: fws, fls: fls };
}

function styleVoucherRow_(sheet, rowIndex, rowArray, layout) {
  try {
    var activeLayout = layout || getBonsLayout_(sheet);
    var width = Math.max(sheet.getLastColumn(), activeLayout.width, rowArray.length);
    var padded = rowArray.slice();
    while (padded.length < width) padded.push('');
    var style = computeVoucherRowStyle_(padded, rowIndex, width, activeLayout);
    var rowRange = sheet.getRange(rowIndex, 1, 1, width);
    rowRange
      .setBackgrounds([style.bgs])
      .setFontColors([style.fgs])
      .setFontWeights([style.fws])
      .setFontLines([style.fls])
      .setVerticalAlignment('middle');

    var moneyCols = [activeLayout.totalPrice, activeLayout.advanceAmount, activeLayout.remainingAmount, activeLayout.externalCost];
    for (var m = 0; m < moneyCols.length; m++) {
      if (moneyCols[m] >= 0) {
        sheet.getRange(rowIndex, moneyCols[m] + 1).setNumberFormat('#,##0.00');
      }
    }
    if (activeLayout.totalWeightKg >= 0) {
      sheet.getRange(rowIndex, activeLayout.totalWeightKg + 1).setNumberFormat('0.0');
    }
    if (activeLayout.totalColis >= 0) {
      sheet.getRange(rowIndex, activeLayout.totalColis + 1).setNumberFormat('0');
    }
  } catch (styleErr) {
    Logger.log('styleVoucherRow_ warning: ' + styleErr);
  }
}

function applyBonsConditionalFormatting_(sheet, lastCol, layout) {
  var maxRows = Math.max(sheet.getMaxRows() - 1, 100);
  var rules = [];

  function colRange(idx) {
    return sheet.getRange(2, idx + 1, maxRows, 1);
  }

  // Priorité 1 : lignes supprimées en rouge (toujours au-dessus des autres règles)
  if (layout.remarks >= 0) {
    var remLetter = colIndexToLetter_(layout.remarks);
    var deletedFormula = '=OR(LEFT(UPPER(TRIM($' + remLetter + '2)),9)="[SUPPRIMÉ",LEFT(UPPER(TRIM($' + remLetter + '2)),9)="[SUPPRIME")';
    rules.push(
      SpreadsheetApp.newConditionalFormatRule()
        .whenFormulaSatisfied(deletedFormula)
        .setBackground('#D32F2F')
        .setFontColor('#FFFFFF')
        .setBold(true)
        .setStrikethrough(true)
        .setRanges([sheet.getRange(2, 1, maxRows, lastCol)])
        .build()
    );
  }

  // Statut Paiement
  if (layout.paymentStatus >= 0) {
    var pRange = [colRange(layout.paymentStatus)];
    rules.push(
      SpreadsheetApp.newConditionalFormatRule().whenTextEqualTo('PAYE').setBackground('#DCFCE7').setFontColor('#166534').setBold(true).setRanges(pRange).build(),
      SpreadsheetApp.newConditionalFormatRule().whenTextEqualTo('AVANCE').setBackground('#FEF3C7').setFontColor('#92400E').setBold(true).setRanges(pRange).build(),
      SpreadsheetApp.newConditionalFormatRule().whenTextEqualTo('NON_PAYE').setBackground('#FEE2E2').setFontColor('#991B1B').setBold(true).setRanges(pRange).build()
    );
  }

  // Statut Acheminement
  if (layout.status >= 0) {
    var sRange = [colRange(layout.status)];
    rules.push(
      SpreadsheetApp.newConditionalFormatRule().whenTextEqualTo('LIVRE').setBackground('#D1FAE5').setFontColor('#065F46').setBold(true).setRanges(sRange).build(),
      SpreadsheetApp.newConditionalFormatRule().whenTextEqualTo('ARRIVE_AGENCE').setBackground('#E0F2FE').setFontColor('#0369A1').setBold(true).setRanges(sRange).build(),
      SpreadsheetApp.newConditionalFormatRule().whenTextEqualTo('EN_TRANSIT').setBackground('#FFEDD5').setFontColor('#C2410C').setBold(true).setRanges(sRange).build(),
      SpreadsheetApp.newConditionalFormatRule().whenTextEqualTo('EN_ATTENTE').setBackground('#FEF3C7').setFontColor('#92400E').setBold(true).setRanges(sRange).build(),
      SpreadsheetApp.newConditionalFormatRule().whenTextEqualTo('ANNULE').setBackground('#FEE2E2').setFontColor('#991B1B').setBold(true).setRanges(sRange).build()
    );
  }

  // Reste à Payer > 0
  if (layout.remainingAmount >= 0) {
    var remRange = [colRange(layout.remainingAmount)];
    rules.push(
      SpreadsheetApp.newConditionalFormatRule().whenNumberGreaterThan(0).setBackground('#FEE2E2').setFontColor('#991B1B').setBold(true).setRanges(remRange).build(),
      SpreadsheetApp.newConditionalFormatRule().whenNumberEqualTo(0).setBackground('#DCFCE7').setFontColor('#166534').setRanges(remRange).build()
    );
  }

  // Devise (EUR en vert / DH en ambre)
  if (layout.currency >= 0) {
    var devRange = [colRange(layout.currency)];
    rules.push(
      SpreadsheetApp.newConditionalFormatRule().whenTextEqualTo('EUR').setBackground('#DCFCE7').setFontColor('#166534').setBold(true).setRanges(devRange).build(),
      SpreadsheetApp.newConditionalFormatRule().whenTextEqualTo('DH').setBackground('#FEF3C7').setFontColor('#92400E').setBold(true).setRanges(devRange).build()
    );
  }

  // Validé Direction
  if (layout.isValidated >= 0) {
    rules.push(
      SpreadsheetApp.newConditionalFormatRule().whenTextEqualTo('OUI').setBackground('#DCFCE7').setFontColor('#166534').setBold(true).setRanges([colRange(layout.isValidated)]).build()
    );
  }

  // CIN Retrait rempli
  if (layout.pickupCin >= 0) {
    rules.push(
      SpreadsheetApp.newConditionalFormatRule().whenCellNotEmpty().setBackground('#ECFDF5').setFontColor('#047857').setBold(true).setRanges([colRange(layout.pickupCin)]).build()
    );
  }

  // Remarque / Consigne présente
  if (layout.remarks >= 0) {
    rules.push(
      SpreadsheetApp.newConditionalFormatRule().whenCellNotEmpty().setBackground('#FFFBEB').setFontColor('#92400E').setBold(true).setRanges([colRange(layout.remarks)]).build()
    );
  }

  // Transport Externe = OUI
  if (layout.isExternalTransport >= 0) {
    rules.push(
      SpreadsheetApp.newConditionalFormatRule().whenTextEqualTo('OUI').setBackground('#F3E8FF').setFontColor('#6B21A8').setBold(true).setRanges([colRange(layout.isExternalTransport)]).build()
    );
  }

  sheet.setConditionalFormatRules(rules);
}

function styleSimpleHeaderSheet_(ss, name, headers, bgColor) {
  var sheet = ensureSheetWithHeaders_(ss, name, headers);
  var width = Math.max(sheet.getLastColumn(), headers.length);
  sheet.getRange(1, 1, 1, width)
    .setBackground(bgColor)
    .setFontColor('#FFFFFF')
    .setFontWeight('bold')
    .setFontSize(10)
    .setHorizontalAlignment('center')
    .setVerticalAlignment('middle')
    .setWrap(true);
  sheet.setRowHeight(1, 34);
  sheet.setFrozenRows(1);
}

function setColWidthSafe_(sheet, idx, widthPx) {
  if (idx >= 0) {
    try {
      sheet.setColumnWidth(idx + 1, widthPx);
    } catch (ignored) {}
  }
}

function colIndexToLetter_(indexZeroBased) {
  var n = indexZeroBased + 1;
  var letter = '';
  while (n > 0) {
    var rem = (n - 1) % 26;
    letter = String.fromCharCode(65 + rem) + letter;
    n = Math.floor((n - 1) / 26);
  }
  return letter;
}

/**
 * Crée ou met à jour un compte utilisateur avec PIN à 6 chiffres haché (SHA-256 salé).
 * Exécutez-la depuis une fonction temporaire ou la console Apps Script en passant votre propre PIN :
 *   createOrUpdateUser('USR-ADMIN-01', 'admin', 'Administrateur', '<VOTRE_PIN_6_CHIFFRES>', 'ADMIN', 'Agadir', true, true);
 *   createOrUpdateUser('USR-AGENT-01', 'omar.casa', 'Omar', '<VOTRE_PIN_6_CHIFFRES>', 'USER', 'Casablanca', false, true);
 */
function createOrUpdateUser(userId, username, name, pin6Digits, role, agencyCity, canDelete, canValidate) {
  var cleanPin = String(pin6Digits || '').trim();
  if (!/^\d{6}$/.test(cleanPin)) {
    throw new Error('Le code PIN doit contenir exactement 6 chiffres.');
  }
  var cleanRole = String(role || 'USER').trim().toUpperCase();
  if (cleanRole !== 'ADMIN' && cleanRole !== 'USER' && cleanRole !== 'AGENT') {
    throw new Error('Rôle invalide (attendu ADMIN ou USER).');
  }

  var ss = getSpreadsheet_();
  var sheet = ensureSheetWithHeaders_(ss, SHEET_USERS, USERS_HEADERS);
  var pinHash = hashPin_(cleanPin);
  var nowIso = formatIsoNow_();

  var data = sheet.getDataRange().getValues();
  var targetRow = -1;
  for (var i = 1; i < data.length; i++) {
    if (String(data[i][0]).trim() === String(userId).trim() ||
        String(data[i][1]).trim().toLowerCase() === String(username).trim().toLowerCase()) {
      targetRow = i + 1;
      break;
    }
  }

  var rowValues = [
    String(userId).trim(),
    String(username).trim(),
    String(name).trim(),
    pinHash,
    cleanRole === 'AGENT' ? 'USER' : cleanRole,
    String(agencyCity || 'Casablanca').trim(),
    Boolean(canDelete) ? 'OUI' : 'NON',
    Boolean(canValidate) ? 'OUI' : 'NON',
    'ACTIF',
    targetRow > 0 ? (data[targetRow - 1][9] || nowIso) : nowIso,
    targetRow > 0 ? (data[targetRow - 1][10] || '') : ''
  ];

  if (targetRow > 0) {
    sheet.getRange(targetRow, 1, 1, USERS_HEADERS.length).setValues([rowValues]);
  } else {
    sheet.appendRow(rowValues);
  }
}

function doGet(e) {
  return jsonResponse_({
    success: true,
    service: 'Loyalis Trans Google Sheets API',
    version: '1.8',
    timestamp: formatIsoNow_()
  });
}

function doPost(e) {
  try {
    if (!e || !e.postData || !e.postData.contents) {
      return jsonResponse_({ success: false, code: 'BAD_REQUEST', message: 'Corps JSON manquant.' });
    }

    var body = JSON.parse(e.postData.contents);
    var action = String(body.action || '').trim();

    if (action === 'ping') {
      getSpreadsheet_(); // Vérifie que le classeur est accessible
      return jsonResponse_({
        success: true,
        service: 'Loyalis Trans Google Sheets API',
        message: 'Connexion Google Sheets active'
      });
    }

    if (action === 'login') {
      if (String(body.loginType || '').toUpperCase() === 'USER') {
        return handleLoginUser_(body);
      }
      return handleLogin_(body);
    }

    if (action === 'loginUser') {
      return withScriptLock_(function () {
        return handleLoginUser_(body);
      });
    }

    // Toutes les autres actions exigent un jeton HMAC valide et un compte actif
    var session = authenticateToken_(body.token);
    if (!session.ok) {
      return jsonResponse_({ success: false, code: session.code, message: session.message });
    }

    switch (action) {
      case 'whoami':
        return jsonResponse_({
          success: true,
          expiresAt: session.expiresAt,
          user: session.user
        });
      case 'listVouchers':
        return handleListVouchers_(session.user);
      case 'createVoucher':
        return withScriptLock_(function () {
          return handleCreateVoucher_(session.user, body);
        });
      case 'updateVoucher':
        return withScriptLock_(function () {
          return handleUpdateVoucher_(session.user, body);
        });
      case 'deleteVoucher':
        return withScriptLock_(function () {
          return handleDeleteVoucher_(session.user, body);
        });
      case 'getHistory':
        return handleGetHistory_(session.user, body);
      case 'migrateSchema':
        if (session.user.role !== 'ADMIN') {
          return jsonResponse_({ success: false, code: 'FORBIDDEN', message: 'Migration réservée à l\'administrateur.' });
        }
        return withScriptLock_(function () {
          var res = migrateBonsSheetSchema_(getSpreadsheet_());
          return jsonResponse_({ success: true, result: res, message: 'Schéma BONS mis à jour.' });
        });
      case 'applyFormatting':
        if (session.user.role !== 'ADMIN') {
          return jsonResponse_({ success: false, code: 'FORBIDDEN', message: 'Mise en forme réservée à l\'administrateur.' });
        }
        return withScriptLock_(function () {
          var fmtRes = applySheetColorFormatting_(getSpreadsheet_());
          return jsonResponse_({ success: true, result: fmtRes, message: 'Couleurs et mise en forme appliquées.' });
        });
      default:
        return jsonResponse_({ success: false, code: 'UNKNOWN_ACTION', message: 'Action inconnue : ' + action });
    }
  } catch (err) {
    return jsonResponse_({
      success: false,
      code: 'SERVER_ERROR',
      message: err && err.message ? err.message : String(err)
    });
  }
}

function handleLogin_(body) {
  var username = String(body.username || '').trim();
  var pin = String(body.pin || '').trim();
  if (!username || !/^\d{6}$/.test(pin)) {
    return jsonResponse_({
      success: false,
      code: 'INVALID_CREDENTIALS',
      message: 'Identifiant ou code PIN (6 chiffres) invalide.'
    });
  }

  var ss = getSpreadsheet_();
  var sheet = ensureSheetWithHeaders_(ss, SHEET_USERS, USERS_HEADERS);
  var values = sheet.getDataRange().getValues();

  var matchedRowIndex = -1;
  var matchedUser = null;
  for (var i = 1; i < values.length; i++) {
    var row = values[i];
    if (String(row[1]).trim().toLowerCase() === username.toLowerCase()) {
      matchedRowIndex = i + 1;
      matchedUser = rowToUser_(row);
      break;
    }
  }

  if (!matchedUser) {
    return jsonResponse_({
      success: false,
      code: 'INVALID_CREDENTIALS',
      message: 'Compte introuvable.'
    });
  }

  if (!matchedUser.active) {
    return jsonResponse_({
      success: false,
      code: 'ACCOUNT_SUSPENDED',
      message: 'Votre compte a été suspendu par l\'administrateur.'
    });
  }

  if (!verifyPinHash_(pin, String(values[matchedRowIndex - 1][3] || ''))) {
    return jsonResponse_({
      success: false,
      code: 'INVALID_CREDENTIALS',
      message: 'Identifiant ou code PIN incorrect.'
    });
  }

  var nowIso = formatIsoNow_();
  sheet.getRange(matchedRowIndex, 11).setValue(nowIso);

  var expiresAt = Date.now() + TOKEN_TTL_MS;
  var token = signToken_(matchedUser, expiresAt);

  return jsonResponse_({
    success: true,
    token: token,
    expiresAt: expiresAt,
    user: {
      userId: matchedUser.userId,
      username: matchedUser.username,
      name: matchedUser.name,
      role: matchedUser.role,
      agencyCity: matchedUser.agencyCity,
      canDelete: matchedUser.canDelete,
      canValidate: matchedUser.canValidate
    }
  });
}

function handleLoginUser_(body) {
  var name = String(body.name || '').trim();
  var agencyCity = String(body.agencyCity || '').trim();
  if (!name || !agencyCity) {
    return jsonResponse_({
      success: false,
      code: 'VALIDATION_ERROR',
      message: 'Veuillez saisir votre nom et la ville de votre agence.'
    });
  }

  var slugName = slugify_(name);
  var slugCity = slugify_(agencyCity);
  var normalizedUsername = 'user.' + slugName + '.' + slugCity;

  var ss = getSpreadsheet_();
  var sheet = ensureSheetWithHeaders_(ss, SHEET_USERS, USERS_HEADERS);
  var values = sheet.getDataRange().getValues();
  var nowIso = formatIsoNow_();

  var matchedRowIndex = -1;
  var matchedUser = null;
  for (var i = 1; i < values.length; i++) {
    var row = values[i];
    var rowUsername = String(row[1] || '').trim().toLowerCase();
    var rowName = String(row[2] || '').trim().toLowerCase();
    var rowRole = String(row[4] || '').trim().toUpperCase();
    var rowCity = String(row[5] || '').trim().toLowerCase();

    if (rowUsername === normalizedUsername ||
        (rowRole !== 'ADMIN' && rowName === name.toLowerCase() && rowCity === agencyCity.toLowerCase())) {
      matchedRowIndex = i + 1;
      matchedUser = rowToUser_(row);
      break;
    }
  }

  if (matchedUser && !matchedUser.active) {
    return jsonResponse_({
      success: false,
      code: 'ACCOUNT_SUSPENDED',
      message: 'Votre compte a été suspendu par l\'administrateur.'
    });
  }

  if (matchedUser) {
    // Met à jour la dernière connexion tout en respectant le nom et la ville définis par l'admin dans UTILISATEURS
    sheet.getRange(matchedRowIndex, 11).setValue(nowIso);
  } else {
    var userId = 'USR-' + sha256Hex_(normalizedUsername).substring(0, 10).toUpperCase();
    matchedUser = {
      userId: userId,
      username: normalizedUsername,
      name: name,
      role: 'USER',
      agencyCity: agencyCity,
      canDelete: false,
      canValidate: true,
      active: true
    };
    sheet.appendRow([
      userId,
      normalizedUsername,
      name,
      'USER_PROFILE_NO_PIN',
      'USER',
      agencyCity,
      'NON',
      'OUI',
      'ACTIF',
      nowIso,
      nowIso
    ]);
  }

  var expiresAt = Date.now() + TOKEN_TTL_MS;
  var token = signToken_(matchedUser, expiresAt);

  return jsonResponse_({
    success: true,
    token: token,
    expiresAt: expiresAt,
    user: {
      userId: matchedUser.userId,
      username: matchedUser.username,
      name: matchedUser.name,
      role: 'USER',
      agencyCity: matchedUser.agencyCity,
      canDelete: matchedUser.canDelete,
      canValidate: matchedUser.canValidate
    }
  });
}

function slugify_(val) {
  return String(val || '')
    .toLowerCase()
    .replace(/[àáâãäå]/g, 'a')
    .replace(/[èéêë]/g, 'e')
    .replace(/[ìíîï]/g, 'i')
    .replace(/[òóôõö]/g, 'o')
    .replace(/[ùúûü]/g, 'u')
    .replace(/[ç]/g, 'c')
    .replace(/[^a-z0-9]+/g, '_')
    .replace(/^_+|_+$/g, '') || 'agent';
}

function handleListVouchers_(user) {
  var ss = getSpreadsheet_();
  var sheet = ensureSheetWithHeaders_(ss, SHEET_BONS, BONS_HEADERS);
  var layout = getBonsLayout_(sheet);
  var userNameMap = buildUserNameMap_(ss);
  var values = sheet.getDataRange().getValues();
  var result = [];

  for (var i = 1; i < values.length; i++) {
    var row = values[i];
    var tracking = String(row[layout.tracking] || '').trim();
    if (!tracking) continue;
    if (isVoucherRowDeleted_(row, layout)) continue;

    var voucher = rowToVoucher_(row, layout);
    voucher.createdByName = userNameMap[voucher.userId] || voucher.validatedBy || voucher.userId || '';
    result.push(voucher);
  }

  return jsonResponse_({
    success: true,
    vouchers: result,
    user: user ? {
      userId: user.userId,
      username: user.username,
      name: user.name,
      role: user.role,
      agencyCity: user.agencyCity,
      canDelete: user.canDelete,
      canValidate: user.canValidate
    } : null
  });
}

function handleCreateVoucher_(user, body) {
  var requestId = String(body.requestId || '').trim();
  var input = body.voucher || {};
  var tracking = String(input.trackingNumber || '').trim();
  if (!tracking) {
    return jsonResponse_({ success: false, code: 'VALIDATION_ERROR', message: 'N° Suivi obligatoire.' });
  }

  var ss = getSpreadsheet_();
  var bonsSheet = ensureSheetWithHeaders_(ss, SHEET_BONS, BONS_HEADERS);
  var layout = getBonsLayout_(bonsSheet);

  // Idempotence via CacheService + HISTORIQUE
  if (requestId && wasRequestProcessed_(ss, requestId)) {
    var existingByReq = findVoucherRowByTracking_(bonsSheet, tracking, layout);
    if (existingByReq) {
      return jsonResponse_({
        success: true,
        duplicatePrevented: true,
        message: 'Bon déjà créé pour cette requête.',
        voucher: existingByReq.voucher
      });
    }
  }

  // Vérification doublon sur N° Suivi
  var existing = findVoucherRowByTracking_(bonsSheet, tracking, layout);
  if (existing) {
    var existingObj = existing.voucher || {};
    var sameDate = String(existingObj.date || '').trim() === String(input.date || '').trim();
    var sameSender = String(existingObj.senderName || '').trim().toLowerCase() === String(input.senderName || '').trim().toLowerCase();
    var sameRecipient = String(existingObj.recipientName || '').trim().toLowerCase() === String(input.recipientName || '').trim().toLowerCase();
    var existingPrice = Number(existingObj.totalPrice || 0);
    var inputPrice = Number(input.totalPrice || 0);
    var samePrice = Math.abs(existingPrice - inputPrice) < 0.01;
    if (sameDate && sameSender && sameRecipient && samePrice) {
      return jsonResponse_({
        success: true,
        duplicatePrevented: true,
        message: 'Bon ' + tracking + ' déjà présent dans Google Sheets (synchronisé sans doublon).',
        voucher: existing.voucher
      });
    }
    return jsonResponse_({
      success: false,
      code: 'DUPLICATE_TRACKING',
      message: 'Un bon avec le N° Suivi ' + tracking + ' existe déjà dans Google Sheets.',
      serverVoucher: existing.voucher
    });
  }

  var nowIso = formatIsoNow_();
  var voucherObj = normalizeVoucherInput_(input);
  voucherObj.userId = user.userId; // Toujours imposé côté serveur
  voucherObj.createdAt = nowIso;
  voucherObj.updatedAt = nowIso;
  voucherObj.updatedByUserId = user.userId;
  voucherObj.version = 1;

  var rowArray = voucherToRow_(voucherObj, layout);
  var newRowIdx = bonsSheet.getLastRow() + 1;
  writeVoucherRowSafe_(bonsSheet, newRowIdx, rowArray, layout);
  styleVoucherRow_(bonsSheet, newRowIdx, rowArray, layout);
  if (layout.departureCity >= 0) voucherObj.departureCity = String(rowArray[layout.departureCity] || voucherObj.departureCity);
  if (layout.destinationCity >= 0) voucherObj.destinationCity = String(rowArray[layout.destinationCity] || voucherObj.destinationCity);

  appendHistory_(ss, {
    action: 'CREATION',
    trackingNumber: voucherObj.trackingNumber,
    user: user,
    oldVersion: 0,
    newVersion: 1,
    changedFields: 'Création du bon (' + voucherObj.departureCity + ' -> ' + voucherObj.destinationCity + ')',
    details: 'Prix: ' + voucherObj.totalPrice + ' ' + voucherObj.currency + ' | Colis: ' + voucherObj.totalColis + (voucherObj.pickupCin ? ' | CIN Retrait: ' + voucherObj.pickupCin : ''),
    requestId: requestId
  });
  markRequestProcessed_(requestId);

  voucherObj.createdByName = formatUserDisplayName_(user);
  return jsonResponse_({
    success: true,
    message: 'Bon enregistré dans Google Sheets.',
    voucher: voucherObj
  });
}

function handleUpdateVoucher_(user, body) {
  var requestId = String(body.requestId || '').trim();
  var input = body.voucher || {};
  var originalTracking = String(body.originalTrackingNumber || input.trackingNumber || '').trim();
  var newTracking = String(input.trackingNumber || originalTracking).trim();
  var expectedVersion = Number(body.expectedVersion || input.version || 1);
  var forceOverwrite = Boolean(body.forceOverwrite);
  var changedFields = String(body.changedFields || 'Mise à jour du bon');

  if (!originalTracking || !newTracking) {
    return jsonResponse_({ success: false, code: 'VALIDATION_ERROR', message: 'N° Suivi requis.' });
  }

  var ss = getSpreadsheet_();
  var bonsSheet = ensureSheetWithHeaders_(ss, SHEET_BONS, BONS_HEADERS);
  var layout = getBonsLayout_(bonsSheet);

  if (requestId && wasRequestProcessed_(ss, requestId)) {
    var cachedMatch = findVoucherRowByTracking_(bonsSheet, newTracking, layout) || findVoucherRowByTracking_(bonsSheet, originalTracking, layout);
    if (cachedMatch) {
      return jsonResponse_({
        success: true,
        duplicatePrevented: true,
        message: 'Modification déjà appliquée.',
        voucher: cachedMatch.voucher
      });
    }
  }

  var found = findVoucherRowByTracking_(bonsSheet, originalTracking, layout);
  if (!found) {
    return jsonResponse_({
      success: false,
      code: 'NOT_FOUND',
      message: 'Bon #' + originalTracking + ' introuvable sur Google Sheets.'
    });
  }

  var existing = found.voucher;

  // Tous les utilisateurs connectés peuvent modifier les bons actifs (userId créateur reste inchangé)
  // Si le N° Suivi est renommé, vérifier qu'il n'entre pas en collision
  if (newTracking.toLowerCase() !== originalTracking.toLowerCase()) {
    var collision = findVoucherRowByTracking_(bonsSheet, newTracking, layout);
    if (collision) {
      return jsonResponse_({
        success: false,
        code: 'DUPLICATE_TRACKING',
        message: 'Le nouveau N° Suivi ' + newTracking + ' est déjà utilisé.',
        serverVoucher: collision.voucher
      });
    }
  }

  // Verrouillage optimiste par Version
  if (!forceOverwrite && Number(existing.version) !== expectedVersion) {
    return jsonResponse_({
      success: false,
      code: 'VERSION_CONFLICT',
      message: 'Conflit de version : le bon #' + originalTracking + ' a déjà été modifié (serveur v' + existing.version + ', local v' + expectedVersion + ').',
      serverVoucher: existing
    });
  }

  var nowIso = formatIsoNow_();
  var updated = normalizeVoucherInput_(input);
  updated.trackingNumber = newTracking;
  updated.userId = existing.userId; // Conserver le créateur d'origine
  updated.createdAt = existing.createdAt || nowIso;
  updated.updatedAt = nowIso;
  updated.updatedByUserId = user.userId;
  updated.version = Number(existing.version || 1) + 1;

  // Seul ADMIN ou agent ayant canValidate peut marquer Validé Direction
  if (!user.canValidate && user.role !== 'ADMIN') {
    updated.isValidated = existing.isValidated;
    updated.validatedBy = existing.validatedBy;
  }

  var updatedRowArray = voucherToRow_(updated, layout);
  writeVoucherRowSafe_(bonsSheet, found.rowIndex, updatedRowArray, layout);
  styleVoucherRow_(bonsSheet, found.rowIndex, updatedRowArray, layout);
  if (layout.departureCity >= 0) updated.departureCity = String(updatedRowArray[layout.departureCity] || updated.departureCity);
  if (layout.destinationCity >= 0) updated.destinationCity = String(updatedRowArray[layout.destinationCity] || updated.destinationCity);

  appendHistory_(ss, {
    action: forceOverwrite ? 'MODIFICATION_FORCEE' : 'MODIFICATION',
    trackingNumber: updated.trackingNumber,
    user: user,
    oldVersion: Number(existing.version || 1),
    newVersion: updated.version,
    changedFields: changedFields,
    details: 'Statut: ' + updated.status + ' | Paiement: ' + updated.paymentStatus + ' | Prix: ' + updated.totalPrice + ' ' + updated.currency + (updated.pickupCin ? ' | CIN Retrait: ' + updated.pickupCin : ''),
    requestId: requestId
  });
  markRequestProcessed_(requestId);

  var userNameMap = buildUserNameMap_(ss);
  updated.createdByName = userNameMap[updated.userId] || existing.validatedBy || updated.userId || '';
  return jsonResponse_({
    success: true,
    message: 'Bon mis à jour (v' + updated.version + ').',
    voucher: updated
  });
}

function handleDeleteVoucher_(user, body) {
  var requestId = String(body.requestId || '').trim();
  var tracking = String(body.trackingNumber || '').trim();

  if (!tracking) {
    return jsonResponse_({ success: false, code: 'VALIDATION_ERROR', message: 'N° Suivi requis.' });
  }

  var ss = getSpreadsheet_();
  var bonsSheet = ensureSheetWithHeaders_(ss, SHEET_BONS, BONS_HEADERS);
  var layout = getBonsLayout_(bonsSheet);

  if (requestId && wasRequestProcessed_(ss, requestId)) {
    return jsonResponse_({
      success: true,
      duplicatePrevented: true,
      message: 'Suppression déjà effectuée.'
    });
  }

  var found = findVoucherRowByTracking_(bonsSheet, tracking, layout);
  if (!found) {
    return jsonResponse_({
      success: true,
      message: 'Bon déjà absent de l\'application.'
    });
  }

  var oldVersion = Number(found.voucher.version || 1);
  var nowIso = formatIsoNow_();

  if (user.role === 'ADMIN') {
    bonsSheet.deleteRow(found.rowIndex);

    appendHistory_(ss, {
      action: 'SUPPRESSION',
      trackingNumber: tracking,
      user: user,
      oldVersion: oldVersion,
      newVersion: 0,
      changedFields: 'Suppression définitive du bon (Admin)',
      details: 'Créé Le: ' + found.voucher.createdAt + ' | Supprimé par ' + user.name + ' (' + user.userId + ')',
      requestId: requestId
    });
    markRequestProcessed_(requestId);

    return jsonResponse_({
      success: true,
      softDeleted: false,
      message: 'Bon #' + tracking + ' supprimé de Google Sheets.'
    });
  }

  // Utilisateur standard : ne peut supprimer que ses propres bons
  if (found.voucher.userId !== user.userId) {
    return jsonResponse_({
      success: false,
      code: 'FORBIDDEN',
      message: 'Accès refusé : vous ne pouvez supprimer que vos propres bons.'
    });
  }

  // Conservation intégrale de la ligne dans BONS pour contrôle Admin
  // Seule la remarque est préfixée par [SUPPRIMÉ ...] ; Créé Le reste intact.
  var remarksIdx = layout.remarks >= 0 ? layout.remarks : 22;
  var existingRemark = String(found.rawRow[remarksIdx] || '').trim();
  var deletedTag = '[SUPPRIMÉ par ' + user.name + ' le ' + nowIso + ']';
  var newRemark = existingRemark ? (deletedTag + ' ' + existingRemark) : deletedTag;

  if (layout.remarks >= 0) bonsSheet.getRange(found.rowIndex, layout.remarks + 1).setValue(newRemark);
  if (layout.updatedAt >= 0) bonsSheet.getRange(found.rowIndex, layout.updatedAt + 1).setValue(nowIso);
  if (layout.updatedByUserId >= 0) bonsSheet.getRange(found.rowIndex, layout.updatedByUserId + 1).setValue(user.userId);
  if (layout.version >= 0) bonsSheet.getRange(found.rowIndex, layout.version + 1).setValue(oldVersion + 1);
  // Colorer toute la ligne en ROUGE pour repérage visuel immédiat par l'Admin
  bonsSheet.getRange(found.rowIndex, 1, 1, layout.width)
    .setBackground('#D32F2F')
    .setFontColor('#FFFFFF')
    .setFontWeight('bold')
    .setFontLine('line-through');
  SpreadsheetApp.flush();

  appendHistory_(ss, {
    action: 'SUPPRESSION_UTILISATEUR',
    trackingNumber: tracking,
    user: user,
    oldVersion: oldVersion,
    newVersion: 0,
    changedFields: 'Retiré de l\'application (conservé dans BONS pour vérification Admin)',
    details: 'Créé Le: ' + found.voucher.createdAt + ' | Supprimé par ' + user.name + ' (' + user.userId + ')',
    requestId: requestId
  });
  markRequestProcessed_(requestId);

  return jsonResponse_({
    success: true,
    softDeleted: true,
    message: 'Bon #' + tracking + ' supprimé de l\'application (conservé dans Google Sheets pour vérification Admin).'
  });
}

function handleGetHistory_(user, body) {
  if (user.role !== 'ADMIN') {
    return jsonResponse_({
      success: false,
      code: 'FORBIDDEN',
      message: 'Historique réservé à l\'administrateur.'
    });
  }
  var limit = Math.min(Math.max(Number(body.limit || 100), 1), 300);
  var ss = getSpreadsheet_();
  var sheet = ensureSheetWithHeaders_(ss, SHEET_HISTORY, HISTORY_HEADERS);
  var values = sheet.getDataRange().getValues();
  var items = [];

  for (var i = values.length - 1; i >= 1 && items.length < limit; i--) {
    var row = values[i];
    if (!row[0] && !row[1]) continue;
    var rowUserId = String(row[3] || '').trim();
    items.push({
      timestamp: formatCellString_(row[0]),
      action: String(row[1] || ''),
      trackingNumber: String(row[2] || ''),
      userId: rowUserId,
      userName: String(row[4] || ''),
      role: String(row[5] || ''),
      oldVersion: Number(row[6] || 0),
      newVersion: Number(row[7] || 0),
      changedFields: String(row[8] || ''),
      details: String(row[9] || ''),
      requestId: String(row[10] || '')
    });
  }

  return jsonResponse_({
    success: true,
    history: items
  });
}

// ============================================================================
// UTILITAIRES PRIVÉS (Mappage 35 colonnes, Sécurité, Verrou, Historique)
// ============================================================================

function getSpreadsheet_() {
  var id = PropertiesService.getScriptProperties().getProperty('SPREADSHEET_ID');
  if (!id) {
    throw new Error('SPREADSHEET_ID non configuré. Exécutez setupProjectConfiguration() dans Apps Script.');
  }
  return SpreadsheetApp.openById(id);
}

function ensureSheetWithHeaders_(ss, name, headers) {
  var sheet = ss.getSheetByName(name);
  if (!sheet) {
    sheet = ss.insertSheet(name);
    sheet.getRange(1, 1, 1, headers.length).setValues([headers]);
    sheet.setFrozenRows(1);
  } else if (sheet.getLastRow() === 0) {
    sheet.getRange(1, 1, 1, headers.length).setValues([headers]);
    sheet.setFrozenRows(1);
  }
  return sheet;
}

function getBonsLayout_(sheet) {
  var lastCol = Math.max(sheet.getLastColumn(), BONS_HEADERS.length);
  var rawHeaders = sheet.getLastRow() >= 1
    ? sheet.getRange(1, 1, 1, lastCol).getValues()[0]
    : BONS_HEADERS;

  var normalized = [];
  for (var i = 0; i < rawHeaders.length; i++) {
    normalized.push(normalizeForMatch_(rawHeaders[i]));
  }

  function findIdx(names, fallback) {
    for (var n = 0; n < names.length; n++) {
      var target = normalizeForMatch_(names[n]);
      for (var c = 0; c < normalized.length; c++) {
        if (normalized[c] === target) return c;
      }
    }
    for (var n2 = 0; n2 < names.length; n2++) {
      var t2 = normalizeForMatch_(names[n2]);
      for (var c2 = 0; c2 < normalized.length; c2++) {
        if (normalized[c2].indexOf(t2) !== -1) return c2;
      }
    }
    return fallback;
  }

  function findIdxExcluding(targetName, excludedName, fallback) {
    var t = normalizeForMatch_(targetName);
    var ex = normalizeForMatch_(excludedName);
    for (var c = 0; c < normalized.length; c++) {
      if (normalized[c].indexOf(t) !== -1 && normalized[c].indexOf(ex) === -1) return c;
    }
    return fallback;
  }

  return {
    width: rawHeaders.length,
    tracking: findIdx(['N° Suivi', 'Suivi'], 0),
    date: findIdx(['Date'], 1),
    heureCreation: findIdx(['Heure Création', 'Heure'], 2),
    departureCity: findIdx(['Ville Départ', 'Départ'], 3),
    destinationCity: findIdx(['Ville Arrivée', 'Arrivée', 'Destination'], 4),
    senderName: findIdx(['Expéditeur Nom'], 5),
    senderCin: findIdxExcluding('CIN', 'Retrait', 6),
    senderPhone: findIdx(['Expéditeur Téléphone'], 7),
    senderAddress: findIdx(['Expéditeur Adresse'], 8),
    recipientName: findIdx(['Destinataire Nom'], 9),
    recipientPhone: findIdx(['Destinataire Téléphone'], 10),
    recipientAddress: findIdx(['Destinataire Adresse'], 11),
    isStudent: findIdx(['Tarif Étudiant', 'Étudiant'], -1),
    totalColis: findIdx(['Nombre Colis', 'Nb Colis'], 12),
    totalWeightKg: findIdx(['Poids Total (kg)', 'Poids'], 13),
    totalPrice: findIdx(['Prix Total (€)', 'Prix Total (DH)', 'Prix Total'], 14),
    advanceAmount: findIdx(['Avance Versée (€)', 'Avance Versée (DH)', 'Avance'], 15),
    remainingAmount: findIdx(['Reste à Payer (€)', 'Reste à Payer (DH)', 'Reste'], 16),
    currency: findIdx(['Devise', 'Currency'], -1),
    paymentStatus: findIdx(['Statut Paiement'], 17),
    paymentMethod: findIdx(['Mode Règlement', 'Mode Paiement'], 18),
    status: findIdx(['Statut Acheminement', 'Statut'], 19),
    isValidated: findIdx(['Validé Direction'], 20),
    validatedBy: findIdx(['Validé Par'], 21),
    remarks: findIdx(['Remarque / Consigne', 'Remarque'], 22),
    retrievalCode: findIdx(['Code Retrait'], 23),
    pickupCin: findIdx(['CIN Retrait', 'Retrait CIN'], -1),
    isExternalTransport: findIdx(['Transport Externe'], 25),
    externalCarrierName: findIdx(['Transporteur Externe'], 26),
    externalCarrierVoucherRef: findIdx(['Réf Bon Externe'], 27),
    externalCost: findIdx(['Coût Sous-Traitance (€)', 'Coût Sous-Traitance (DH)', 'Coût'], 28),
    detailArticles: findIdx(['Détail Articles', 'Articles'], 29),
    userId: findIdx(['User ID'], 30),
    createdAt: findIdx(['Créé Le'], 31),
    updatedAt: findIdx(['Modifié Le'], 32),
    updatedByUserId: findIdx(['Modifié Par (User ID)', 'Modifié Par'], 33),
    version: findIdx(['Version'], 34)
  };
}

function formatTextColumns_(sheet, rowIndex, layout) {
  // Préserve les zéros initiaux et lettres sur N° Suivi, Date, Heure, Téléphones, CIN Retrait, Code Retrait
  var indices = [
    layout.tracking, layout.date, layout.heureCreation, layout.senderCin,
    layout.senderPhone, layout.recipientPhone, layout.retrievalCode, layout.pickupCin,
    layout.externalCarrierVoucherRef, layout.userId, layout.createdAt, layout.updatedAt,
    layout.updatedByUserId
  ];
  for (var i = 0; i < indices.length; i++) {
    if (indices[i] >= 0) {
      sheet.getRange(rowIndex, indices[i] + 1).setNumberFormat('@');
    }
  }
}

/**
 * Écrit une ligne dans BONS en gérant automatiquement les validations de données
 * (ex: liste déroulante liée à un onglet PARAMETRES).
 */
function writeVoucherRowSafe_(sheet, rowIndex, rowArray, layout) {
  var width = layout ? layout.width : rowArray.length;
  var range = sheet.getRange(rowIndex, 1, 1, width);
  formatTextColumns_(sheet, rowIndex, layout || getBonsLayout_(sheet));

  var validations = null;
  try {
    validations = range.getDataValidations()[0];
  } catch (e) {
    validations = null;
  }

  if (validations) {
    for (var i = 0; i < rowArray.length; i++) {
      var rule = validations[i];
      if (!rule) continue;
      var allowed = getAllowedValuesFromRule_(rule);
      if (allowed.length > 0 && rowArray[i] !== '' && rowArray[i] !== null && rowArray[i] !== undefined) {
        var matched = findCanonicalMatch_(rowArray[i], allowed);
        if (matched !== null) {
          rowArray[i] = matched;
        } else if (!rule.getAllowInvalid()) {
          try {
            sheet.getRange(rowIndex, i + 1).setDataValidation(rule.copy().setAllowInvalid(true).build());
          } catch (ignored) {}
        }
      }
    }
  }

  try {
    range.setValues([rowArray]);
    SpreadsheetApp.flush();
  } catch (writeErr) {
    // Secours pour les règles CUSTOM_FORMULA ou autres validations bloquantes
    if (validations) {
      for (var j = 0; j < validations.length; j++) {
        var strictRule = validations[j];
        if (!strictRule) continue;
        try {
          if (!strictRule.getAllowInvalid()) {
            sheet.getRange(rowIndex, j + 1).setDataValidation(strictRule.copy().setAllowInvalid(true).build());
          }
        } catch (ignored2) {}
      }
      SpreadsheetApp.flush();
      range.setValues([rowArray]);
    } else {
      throw writeErr;
    }
  }
}

function getAllowedValuesFromRule_(rule) {
  try {
    var criteria = rule.getCriteriaType();
    var args = rule.getCriteriaValues();
    var values = [];
    if (criteria === SpreadsheetApp.DataValidationCriteria.VALUE_IN_RANGE && args && args[0]) {
      var grid = args[0].getValues();
      for (var r = 0; r < grid.length; r++) {
        for (var c = 0; c < grid[r].length; c++) {
          var v = String(grid[r][c] === null || grid[r][c] === undefined ? '' : grid[r][c]).trim();
          if (v) values.push(v);
        }
      }
    } else if (criteria === SpreadsheetApp.DataValidationCriteria.VALUE_IN_LIST && args && args[0]) {
      for (var k = 0; k < args[0].length; k++) {
        var item = String(args[0][k] === null || args[0][k] === undefined ? '' : args[0][k]).trim();
        if (item) values.push(item);
      }
    }
    return values;
  } catch (e) {
    return [];
  }
}

function findCanonicalMatch_(input, allowedList) {
  var target = normalizeForMatch_(input);
  if (!target) return null;
  for (var i = 0; i < allowedList.length; i++) {
    if (normalizeForMatch_(allowedList[i]) === target) {
      return allowedList[i];
    }
  }
  return null;
}

function normalizeForMatch_(val) {
  return String(val === null || val === undefined ? '' : val)
    .trim()
    .toLowerCase()
    .replace(/[àáâãäå]/g, 'a')
    .replace(/[èéêë]/g, 'e')
    .replace(/[ìíîï]/g, 'i')
    .replace(/[òóôõö]/g, 'o')
    .replace(/[ùúûü]/g, 'u')
    .replace(/[ç]/g, 'c')
    .replace(/[-_\s]+/g, ' ');
}

function withScriptLock_(fn) {
  var lock = LockService.getScriptLock();
  lock.waitLock(15000);
  try {
    return fn();
  } finally {
    lock.releaseLock();
  }
}

function isVoucherRowDeleted_(row, layout) {
  var remarksIdx = (layout && layout.remarks >= 0) ? layout.remarks : 22;
  var rem = String(row && row.length > remarksIdx ? row[remarksIdx] : '').trim().toUpperCase();
  return rem.indexOf('[SUPPRIMÉ') === 0 || rem.indexOf('[SUPPRIME') === 0;
}

function findVoucherRowByTracking_(sheet, tracking, layout) {
  var activeLayout = layout || getBonsLayout_(sheet);
  var target = String(tracking || '').trim().toLowerCase();
  var values = sheet.getDataRange().getValues();
  for (var i = values.length - 1; i >= 1; i--) {
    var rowTracking = String(values[i][activeLayout.tracking] || '').trim().toLowerCase();
    if (rowTracking && rowTracking === target && !isVoucherRowDeleted_(values[i], activeLayout)) {
      return { rowIndex: i + 1, voucher: rowToVoucher_(values[i], activeLayout), rawRow: values[i] };
    }
  }
  return null;
}

function normalizeVoucherInput_(v) {
  var totalPrice = Number(v.totalPrice || 0);
  var advanceAmount = Number(v.advanceAmount || 0);
  var remaining = typeof v.remainingAmount === 'number'
    ? v.remainingAmount
    : Math.max(0, totalPrice - advanceAmount);
  var isExt = toBool_(v.isExternalTransport);

  return {
    trackingNumber: String(v.trackingNumber || '').trim(),
    date: String(v.date || '').trim(),
    heureCreation: String(v.heureCreation || '').trim(),
    departureCity: String(v.departureCity || '').trim(),
    destinationCity: String(v.destinationCity || '').trim(),
    senderName: String(v.senderName || '').trim(),
    senderCin: String(v.senderCin || '').trim(),
    senderPhone: String(v.senderPhone || '').trim(),
    senderAddress: String(v.senderAddress || '').trim(),
    recipientName: String(v.recipientName || '').trim(),
    recipientPhone: String(v.recipientPhone || '').trim(),
    recipientAddress: String(v.recipientAddress || '').trim(),
    totalColis: Math.max(1, Number(v.totalColis || 1)),
    totalWeightKg: Number(v.totalWeightKg || 0),
    totalPrice: totalPrice,
    currency: normalizeCurrency_(v.currency),
    advanceAmount: advanceAmount,
    remainingAmount: remaining,
    paymentStatus: String(v.paymentStatus || 'NON_PAYE').trim(),
    paymentMethod: String(v.paymentMethod || 'ESPECES').trim(),
    status: String(v.status || 'EN_ATTENTE').trim(),
    isValidated: toBool_(v.isValidated),
    validatedBy: String(v.validatedBy || '').trim(),
    remarks: String(v.remarks || '').trim(),
    retrievalCode: String(v.retrievalCode || '').trim(),
    pickupCin: String(v.pickupCin || '').trim().toUpperCase(),
    isExternalTransport: isExt,
    externalCarrierName: isExt ? String(v.externalCarrierName || '').trim() : '',
    externalCarrierVoucherRef: isExt ? String(v.externalCarrierVoucherRef || '').trim() : '',
    externalCost: isExt ? Number(v.externalCost || 0) : 0,
    detailArticles: String(v.detailArticles || '').trim(),
    userId: String(v.userId || '').trim(),
    createdAt: String(v.createdAt || '').trim(),
    updatedAt: String(v.updatedAt || '').trim(),
    updatedByUserId: String(v.updatedByUserId || '').trim(),
    version: Math.max(1, Number(v.version || 1))
  };
}

function voucherToRow_(v, layout) {
  var width = layout ? layout.width : BONS_HEADERS.length;
  var row = [];
  for (var i = 0; i < width; i++) row.push('');

  function put(idx, val) {
    if (idx >= 0 && idx < row.length) row[idx] = val;
  }

  put(layout.tracking, v.trackingNumber);
  put(layout.date, v.date);
  put(layout.heureCreation, v.heureCreation);
  put(layout.departureCity, v.departureCity);
  put(layout.destinationCity, v.destinationCity);
  put(layout.senderName, v.senderName);
  put(layout.senderCin, v.senderCin);
  put(layout.senderPhone, v.senderPhone);
  put(layout.senderAddress, v.senderAddress);
  put(layout.recipientName, v.recipientName);
  put(layout.recipientPhone, v.recipientPhone);
  put(layout.recipientAddress, v.recipientAddress);
  if (layout.isStudent >= 0) put(layout.isStudent, 'NON');
  put(layout.totalColis, v.totalColis);
  put(layout.totalWeightKg, v.totalWeightKg);
  put(layout.totalPrice, v.totalPrice);
  put(layout.advanceAmount, v.advanceAmount);
  put(layout.remainingAmount, v.remainingAmount);
  if (layout.currency >= 0) put(layout.currency, v.currency || 'EUR');
  put(layout.paymentStatus, v.paymentStatus);
  put(layout.paymentMethod, v.paymentMethod);
  put(layout.status, v.status);
  put(layout.isValidated, v.isValidated ? 'OUI' : 'NON');
  put(layout.validatedBy, v.validatedBy);
  put(layout.remarks, v.remarks);
  put(layout.retrievalCode, v.retrievalCode);
  if (layout.pickupCin >= 0) put(layout.pickupCin, v.pickupCin || '');
  put(layout.isExternalTransport, v.isExternalTransport ? 'OUI' : 'NON');
  put(layout.externalCarrierName, v.externalCarrierName);
  put(layout.externalCarrierVoucherRef, v.externalCarrierVoucherRef);
  put(layout.externalCost, v.externalCost);
  put(layout.detailArticles, v.detailArticles);
  put(layout.userId, v.userId);
  put(layout.createdAt, v.createdAt);
  put(layout.updatedAt, v.updatedAt);
  put(layout.updatedByUserId, v.updatedByUserId);
  put(layout.version, v.version);

  return row;
}

function rowToVoucher_(r, layout) {
  function get(idx) {
    return (idx >= 0 && r && idx < r.length) ? r[idx] : '';
  }

  return {
    trackingNumber: formatCellString_(get(layout.tracking)),
    date: formatCellString_(get(layout.date)),
    heureCreation: formatCellString_(get(layout.heureCreation)),
    departureCity: String(get(layout.departureCity) || ''),
    destinationCity: String(get(layout.destinationCity) || ''),
    senderName: String(get(layout.senderName) || ''),
    senderCin: String(get(layout.senderCin) || ''),
    senderPhone: formatCellString_(get(layout.senderPhone)),
    senderAddress: String(get(layout.senderAddress) || ''),
    recipientName: String(get(layout.recipientName) || ''),
    recipientPhone: formatCellString_(get(layout.recipientPhone)),
    recipientAddress: String(get(layout.recipientAddress) || ''),
    totalColis: Math.max(1, Number(get(layout.totalColis) || 1)),
    totalWeightKg: Number(get(layout.totalWeightKg) || 0),
    totalPrice: Number(get(layout.totalPrice) || 0),
    currency: normalizeCurrencyOrDefault_(layout.currency >= 0 ? get(layout.currency) : '', 'DH'),
    advanceAmount: Number(get(layout.advanceAmount) || 0),
    remainingAmount: Number(get(layout.remainingAmount) || 0),
    paymentStatus: String(get(layout.paymentStatus) || 'NON_PAYE'),
    paymentMethod: String(get(layout.paymentMethod) || 'ESPECES'),
    status: String(get(layout.status) || 'EN_ATTENTE'),
    isValidated: toBool_(get(layout.isValidated)),
    validatedBy: String(get(layout.validatedBy) || ''),
    remarks: String(get(layout.remarks) || ''),
    retrievalCode: formatCellString_(get(layout.retrievalCode)),
    pickupCin: formatCellString_(get(layout.pickupCin)).toUpperCase(),
    isExternalTransport: toBool_(get(layout.isExternalTransport)),
    externalCarrierName: String(get(layout.externalCarrierName) || ''),
    externalCarrierVoucherRef: formatCellString_(get(layout.externalCarrierVoucherRef)),
    externalCost: Number(get(layout.externalCost) || 0),
    detailArticles: String(get(layout.detailArticles) || ''),
    userId: String(get(layout.userId) || ''),
    createdAt: formatCellString_(get(layout.createdAt)),
    updatedAt: formatCellString_(get(layout.updatedAt)),
    updatedByUserId: String(get(layout.updatedByUserId) || ''),
    version: Math.max(1, Number(get(layout.version) || 1))
  };
}

function normalizeCurrencyOrDefault_(raw, fallback) {
  var c = String(raw || '').trim().toUpperCase();
  if (c === 'DH' || c === 'DHS' || c === 'MAD') return 'DH';
  if (c === 'EUR' || c === 'EURO' || c === '€') return 'EUR';
  return fallback || 'EUR';
}

function normalizeCurrency_(raw) {
  return normalizeCurrencyOrDefault_(raw, 'EUR');
}

function roundCurrency_(val) {
  var n = Number(val || 0);
  if (!isFinite(n)) return 0;
  return Math.round(n * 100) / 100;
}

function convertDetailArticlesDhToEuro_(detail) {
  var str = String(detail || '');
  if (!str) return str;
  return str.replace(/(\d+(?:[.,]\d+)?)\s*(DH|DHS|MAD|EUR|€)\b/gi, function(_, numStr) {
    var val = parseFloat(String(numStr).replace(',', '.'));
    if (!isFinite(val)) return numStr + 'EUR';
    return roundCurrency_(val / 10) + 'EUR';
  });
}

/**
 * À exécuter UNE SEULE FOIS depuis l'éditeur Apps Script si vos anciens bons DH
 * (ex: 1000 DH) ont été marqués "EUR" par erreur (1000 € -> 100 €).
 * Protégé contre une double exécution accidentelle.
 */
function convertOldDhPricesToEuro() {
  var props = PropertiesService.getScriptProperties();
  if (props.getProperty('DH_TO_EUR_FIXED_V1') === 'DONE') {
    Logger.log('Conversion déjà effectuée (DH_TO_EUR_FIXED_V1). Aucune modification.');
    return { converted: 0, skipped: 'already_done' };
  }
  var res = runSheetDhToEuroConversion_(true);
  props.setProperty('DH_TO_EUR_FIXED_V1', 'DONE');
  return res;
}

/**
 * Convertit uniquement les lignes dont la colonne Devise est vide ou "DH"
 * (10 DH = 1 € / 1 € = 10 DH), sans toucher aux bons déjà en EUR.
 */
function convertOnlyDhRowsToEuro() {
  return runSheetDhToEuroConversion_(false);
}

function parseMoneySafe_(val) {
  if (typeof val === 'number') return isFinite(val) ? val : 0;
  var s = String(val || '')
    .replace(/\u00a0/g, '')
    .replace(/\s+/g, '')
    .replace(/(?:DH|DHS|MAD|EUR|€)/gi, '')
    .replace(',', '.');
  var n = parseFloat(s);
  return isFinite(n) ? n : 0;
}

function runSheetDhToEuroConversion_(forceAll) {
  var ss = getSpreadsheet_();
  migrateBonsSheetSchema_(ss);
  var sheet = ensureSheetWithHeaders_(ss, SHEET_BONS, BONS_HEADERS);
  var layout = getBonsLayout_(sheet);
  var lastRow = sheet.getLastRow();
  if (lastRow < 2) return { converted: 0 };

  var range = sheet.getRange(2, 1, lastRow - 1, layout.width);
  var values = range.getValues();
  var nowIso = formatIsoNow_();
  var converted = 0;

  for (var i = 0; i < values.length; i++) {
    var row = values[i];
    if (!String(row[layout.tracking] || '').trim()) continue;
    var rawDev = layout.currency >= 0 ? String(row[layout.currency] || '').trim().toUpperCase() : '';
    var isDhOrEmpty = !rawDev || rawDev === 'DH' || rawDev === 'DHS' || rawDev === 'MAD';
    if (!forceAll && !isDhOrEmpty) continue;

    if (layout.totalPrice >= 0) row[layout.totalPrice] = roundCurrency_(parseMoneySafe_(row[layout.totalPrice]) / 10);
    if (layout.advanceAmount >= 0) row[layout.advanceAmount] = roundCurrency_(parseMoneySafe_(row[layout.advanceAmount]) / 10);
    if (layout.remainingAmount >= 0) row[layout.remainingAmount] = roundCurrency_(parseMoneySafe_(row[layout.remainingAmount]) / 10);
    if (layout.externalCost >= 0) row[layout.externalCost] = roundCurrency_(parseMoneySafe_(row[layout.externalCost]) / 10);
    if (layout.detailArticles >= 0) row[layout.detailArticles] = convertDetailArticlesDhToEuro_(row[layout.detailArticles]);
    if (layout.currency >= 0) row[layout.currency] = 'EUR';
    if (layout.version >= 0) row[layout.version] = Math.max(1, Number(row[layout.version] || 1)) + 1;
    if (layout.updatedAt >= 0) row[layout.updatedAt] = nowIso;
    values[i] = row;
    converted++;
  }

  range.setValues(values);
  SpreadsheetApp.flush();
  Logger.log('Conversion DH -> EUR terminée : ' + converted + ' ligne(s) convertie(s).');
  return { converted: converted };
}

function formatUserDisplayName_(user) {
  var n = String((user && user.name) || (user && user.username) || '').trim();
  var c = String((user && user.agencyCity) || '').trim();
  if (!n) return String((user && user.userId) || '').trim();
  return c ? (n + ' (' + c + ')') : n;
}

function buildUserNameMap_(ss) {
  var map = {};
  try {
    var sheet = ss.getSheetByName(SHEET_USERS);
    if (!sheet || sheet.getLastRow() <= 1) return map;
    var values = sheet.getDataRange().getValues();
    for (var i = 1; i < values.length; i++) {
      var u = rowToUser_(values[i]);
      if (u.userId) {
        map[u.userId] = formatUserDisplayName_(u);
      }
    }
  } catch (e) {}
  return map;
}

function rowToUser_(r) {
  var rawRole = String(r[4] || 'USER').trim().toUpperCase();
  var role = rawRole === 'ADMIN' ? 'ADMIN' : 'USER';
  return {
    userId: String(r[0] || '').trim(),
    username: String(r[1] || '').trim(),
    name: String(r[2] || '').trim(),
    role: role,
    agencyCity: role === 'ADMIN' ? 'Agadir' : (String(r[5] || 'Casablanca').trim() || 'Casablanca'),
    canDelete: role === 'ADMIN' ? true : toBool_(r[6]),
    canValidate: role === 'ADMIN' ? true : (r[7] === '' || r[7] === undefined ? true : toBool_(r[7])),
    active: parseUserActive_(r[8])
  };
}

function parseUserActive_(val) {
  if (val === true) return true;
  if (val === false) return false;
  if (val === null || val === undefined || String(val).trim() === '') return true;
  var s = normalizeForMatch_(val);
  if (
    s === 'suspendu' || s === 'bloque' || s === 'desactive' ||
    s === 'inactif' || s === 'false' || s === 'non' || s === '0' || s === 'no' || s === 'ban'
  ) {
    return false;
  }
  return true;
}

function appendHistory_(ss, entry) {
  var sheet = ensureSheetWithHeaders_(ss, SHEET_HISTORY, HISTORY_HEADERS);
  sheet.appendRow([
    formatIsoNow_(),
    entry.action,
    entry.trackingNumber,
    entry.user.userId,
    entry.user.name,
    entry.user.role,
    entry.oldVersion,
    entry.newVersion,
    entry.changedFields,
    entry.details,
    entry.requestId || ''
  ]);
}

function wasRequestProcessed_(ss, requestId) {
  if (!requestId) return false;
  var cache = CacheService.getScriptCache();
  if (cache.get('req_' + requestId)) return true;

  var histSheet = ss.getSheetByName(SHEET_HISTORY);
  if (!histSheet || histSheet.getLastRow() <= 1) return false;
  var values = histSheet.getDataRange().getValues();
  var start = Math.max(1, values.length - 100);
  for (var i = values.length - 1; i >= start; i--) {
    if (String(values[i][10] || '').trim() === requestId) {
      return true;
    }
  }
  return false;
}

function markRequestProcessed_(requestId) {
  if (!requestId) return;
  CacheService.getScriptCache().put('req_' + requestId, '1', 3600);
}

function hashPin_(pin) {
  var salt = Utilities.getUuid().replace(/-/g, '').substring(0, 16);
  var pepper = PropertiesService.getScriptProperties().getProperty('PIN_PEPPER') || '';
  var digest = sha256Hex_(salt + ':' + pin + ':' + pepper);
  return salt + ':' + digest;
}

function verifyPinHash_(pin, storedValue) {
  var raw = String(storedValue || '').trim();
  if (!raw || raw.indexOf(':') === -1) return false;
  var parts = raw.split(':');
  var salt = parts[0];
  var expected = parts[1];
  var pepper = PropertiesService.getScriptProperties().getProperty('PIN_PEPPER') || '';
  var actual = sha256Hex_(salt + ':' + pin + ':' + pepper);
  return constantTimeEquals_(actual, expected);
}

function signToken_(user, expiresAt) {
  var payloadObj = {
    userId: user.userId,
    username: user.username,
    role: user.role,
    expiresAt: expiresAt
  };
  var payloadB64 = Utilities.base64EncodeWebSafe(JSON.stringify(payloadObj));
  var sig = signHmacSha256_(payloadB64);
  return payloadB64 + '.' + sig;
}

function authenticateToken_(token) {
  var raw = String(token || '').trim();
  var parts = raw.split('.');
  if (parts.length !== 2) {
    return { ok: false, code: 'UNAUTHORIZED', message: 'Jeton d\'authentification absent ou invalide.' };
  }

  var payloadB64 = parts[0];
  var providedSig = parts[1];
  var expectedSig = signHmacSha256_(payloadB64);
  if (!constantTimeEquals_(providedSig, expectedSig)) {
    return { ok: false, code: 'UNAUTHORIZED', message: 'Signature du jeton invalide.' };
  }

  var payloadStr = Utilities.newBlob(Utilities.base64DecodeWebSafe(payloadB64)).getDataAsString();
  var payload = JSON.parse(payloadStr);
  if (!payload || !payload.expiresAt || Date.now() >= Number(payload.expiresAt)) {
    return { ok: false, code: 'SESSION_EXPIRED', message: 'Session expirée. Veuillez vous reconnecter.' };
  }

  // Recharger l'utilisateur réel et son rôle/statut depuis UTILISATEURS
  var ss = getSpreadsheet_();
  var sheet = ensureSheetWithHeaders_(ss, SHEET_USERS, USERS_HEADERS);
  var values = sheet.getDataRange().getValues();
  for (var i = 1; i < values.length; i++) {
    var u = rowToUser_(values[i]);
    if (u.userId === payload.userId) {
      if (!u.active) {
        return { ok: false, code: 'ACCOUNT_SUSPENDED', message: 'Votre compte a été suspendu par l\'administrateur.' };
      }
      return { ok: true, user: u, expiresAt: Number(payload.expiresAt) };
    }
  }

  return { ok: false, code: 'UNAUTHORIZED', message: 'Utilisateur révoqué ou introuvable.' };
}

function signHmacSha256_(data) {
  var secret = PropertiesService.getScriptProperties().getProperty('TOKEN_SECRET') || '';
  var bytes = Utilities.computeHmacSha256Signature(data, secret);
  return Utilities.base64EncodeWebSafe(bytes);
}

function sha256Hex_(input) {
  var bytes = Utilities.computeDigest(Utilities.DigestAlgorithm.SHA_256, input, Utilities.Charset.UTF_8);
  var hex = '';
  for (var i = 0; i < bytes.length; i++) {
    var b = (bytes[i] < 0 ? bytes[i] + 256 : bytes[i]).toString(16);
    if (b.length === 1) hex += '0';
    hex += b;
  }
  return hex;
}

function constantTimeEquals_(a, b) {
  if (!a || !b || a.length !== b.length) return false;
  var diff = 0;
  for (var i = 0; i < a.length; i++) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}

function toBool_(val) {
  if (val === true) return true;
  if (val === false || val === null || val === undefined) return false;
  var s = String(val).trim().toUpperCase();
  return s === 'TRUE' || s === 'OUI' || s === '1' || s === 'YES';
}

function formatCellString_(val) {
  if (val instanceof Date) {
    return Utilities.formatDate(val, Session.getScriptTimeZone() || 'Africa/Casablanca', 'yyyy-MM-dd HH:mm:ss');
  }
  return String(val === null || val === undefined ? '' : val).trim();
}

function formatIsoNow_() {
  return Utilities.formatDate(new Date(), Session.getScriptTimeZone() || 'Africa/Casablanca', 'yyyy-MM-dd HH:mm:ss');
}

function jsonResponse_(obj) {
  return ContentService
    .createTextOutput(JSON.stringify(obj))
    .setMimeType(ContentService.MimeType.JSON);
}
