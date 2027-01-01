/**
 * ============================================================================
 * LOYALIS TRANS — API Google Apps Script pour Google Sheets
 * ============================================================================
 * Onglets gérés automatiquement :
 *   1. BONS         (38 colonnes — base maître de synchronisation + photos Drive)
 *   2. BONS_MAROC   (38 colonnes — bons créés au Maroc, 100% EUR)
 *   3. BONS_FRANCE  (38 colonnes — bons créés en France, 100% EUR)
 *   4. UTILISATEURS (14 colonnes — rôles ADMIN/SUPER_USER/USER + Code PIN 4 chiffres + PIN Version + Création de Groupe)
 *   5. HISTORIQUE   (11 colonnes)
 *   6. PARAMETRES    (Tableau de bord & paramètres généraux, 100% formules compatibles FR/EN)
 *   7. GROUPES       (11 colonnes — groupes de livraison personnels & partagés)
 *   8. DEPARTS       (25 colonnes — groupes de départs Maroc/France & rentabilité)
 *   9. TRANSPORTEURS (4 colonnes — répertoire des transporteurs externes)
 *  10. TRANSFERTS    (18 colonnes — transferts externes nationaux hub → villes éloignées)
 *
 * Sécurité :
 *   - Aucune clé secrète ni ID privé dans l'application mobile.
 *   - Les secrets (SPREADSHEET_ID, PIN_PEPPER, TOKEN_SECRET) vivent uniquement
 *     dans PropertiesService.getScriptProperties().
 *   - Rôles ADMIN, SUPER_USER et USER vérifiés côté serveur à chaque requête.
 *   - Modification du Code PIN (4 chiffres, colonne M) sur Google Sheets ->
 *     met à jour le hash, incrémente PIN Version et déconnecte automatiquement
 *     la session active sur l'application.
 *   - La colonne M (Code PIN) n'est jamais renvoyée par l'API mobile.
 * ============================================================================
 */

var SHEET_BONS = 'BONS';
var SHEET_BONS_MAROC = 'BONS_MAROC';
var SHEET_BONS_FRANCE = 'BONS_FRANCE';
var SHEET_USERS = 'UTILISATEURS';
var SHEET_HISTORY = 'HISTORIQUE';
var SHEET_PARAMETRES = 'PARAMETRES';
var SHEET_GROUPES = 'GROUPES';
var SHEET_DEPARTS = 'DEPARTS';
var SHEET_TRANSPORTEURS = 'TRANSPORTEURS';
var SHEET_TRANSFERTS = 'TRANSFERTS';
var DRIVE_PHOTOS_FOLDER_NAME = 'Loyalis_Photos';

var TOKEN_TTL_MS = 30 * 24 * 60 * 60 * 1000; // 30 jours (révoqué immédiatement si PIN/rôle/statut modifié)

// Palette UNIQUE et cohérente sur TOUS les onglets (BONS, BONS_MAROC, BONS_FRANCE, DEPARTS)
var UNIFIED_STATUS_COLORS_ = {
  OUVERT:        { bg: '#FEF3C7', fg: '#92400E' }, // Ambre (ouvert / en attente)
  EN_ATTENTE:    { bg: '#FEF3C7', fg: '#92400E' }, // Ambre
  EN_TRANSIT:    { bg: '#FFEDD5', fg: '#C2410C' }, // Orange
  ARRIVE_AGENCE: { bg: '#E0F2FE', fg: '#0369A1' }, // Bleu ciel
  LIVRE:         { bg: '#D1FAE5', fg: '#065F46' }, // Vert émeraude
  ANNULE:        { bg: '#FEE2E2', fg: '#991B1B' }  // Rouge
};

var UNIFIED_PAYMENT_COLORS_ = {
  PAYE:     { bg: '#DCFCE7', fg: '#166534' }, // Vert
  AVANCE:   { bg: '#FEF3C7', fg: '#92400E' }, // Ambre
  NON_PAYE: { bg: '#FEE2E2', fg: '#991B1B' }  // Rouge
};

var MONEY_EPSILON_ = 0.009;

var CANONICAL_BONS_LAYOUT_ = {
  width: 38,
  tracking: 0, date: 1, heureCreation: 2, departureCity: 3, destinationCity: 4,
  senderName: 5, senderCin: 6, senderPhone: 7, senderAddress: 8,
  recipientName: 9, recipientPhone: 10, recipientAddress: 11,
  isStudent: -1, totalColis: 12, totalWeightKg: 13,
  totalPrice: 14, advanceAmount: 15, remainingAmount: 16, currency: 17,
  paymentStatus: 18, paymentMethod: 19, status: 20,
  isValidated: 21, validatedBy: 22, remarks: 23,
  retrievalCode: 24, pickupCin: 25,
  isExternalTransport: 26, externalCarrierName: 27, externalCarrierVoucherRef: 28,
  externalCost: 29, detailArticles: 30,
  userId: 31, createdAt: 32, updatedAt: 33, updatedByUserId: 34, version: 35,
  bonReelPhotoUri: 36, casePhotosJson: 37,
  nationalTransferId: 38, nationalCarrierName: 39, nationalTransferCost: 40, nationalDestinationCity: 41
};

function normalizePaymentStatus_(raw) {
  var k = normalizeForMatch_(raw);
  if (!k) return 'NON_PAYE';
  if (k === 'paye' || k === 'paid' || k === 'solde' || k === 'regle') return 'PAYE';
  if (k === 'avance' || k === 'avance versee' || k === 'partiel' || k === 'acompte') return 'AVANCE';
  if (k === 'non paye' || k === 'impaye' || k === 'unpaid' || k === 'non regle') return 'NON_PAYE';
  return 'NON_PAYE';
}

function normalizeVoucherStatus_(raw) {
  var k = normalizeForMatch_(raw);
  if (!k) return 'EN_ATTENTE';
  if (k === 'livre' || k === 'delivered' || k === 'retire') return 'LIVRE';
  if (k === 'arrive agence' || k === 'arrive en agence' || k === 'arrive' || k === 'en agence') return 'ARRIVE_AGENCE';
  if (k === 'en transit' || k === 'transit' || k === 'charge' || k === 'loaded' || k === 'en route') return 'EN_TRANSIT';
  if (k === 'annule' || k === 'cancelled' || k === 'canceled') return 'ANNULE';
  if (k === 'en attente' || k === 'pending' || k === 'ouvert') return 'EN_ATTENTE';
  return 'EN_ATTENTE';
}

function reconcileVoucherFinancials_(rawTotal, rawAdvance, rawPayStatus, rawRemaining, preferStatus) {
  var total = roundCurrency_(Math.max(0, parseMoneySafe_(rawTotal)));
  var adv = roundCurrency_(Math.max(0, parseMoneySafe_(rawAdvance)));
  var paySt = normalizePaymentStatus_(rawPayStatus);
  var rem = 0;

  if (total <= MONEY_EPSILON_) {
    return {
      totalPrice: 0,
      advanceAmount: 0,
      remainingAmount: 0,
      paymentStatus: (paySt === 'PAYE') ? 'PAYE' : 'NON_PAYE'
    };
  }

  if (preferStatus) {
    if (paySt === 'PAYE') {
      adv = total;
      rem = 0;
    } else if (paySt === 'NON_PAYE') {
      adv = 0;
      rem = total;
    } else {
      adv = roundCurrency_(Math.min(adv, total));
      rem = roundCurrency_(Math.max(0, total - adv));
      if (adv >= total - MONEY_EPSILON_) {
        paySt = 'PAYE';
        adv = total;
        rem = 0;
      } else if (adv <= MONEY_EPSILON_) {
        paySt = 'NON_PAYE';
        adv = 0;
        rem = total;
      }
    }
  } else {
    if (paySt === 'PAYE') {
      adv = total;
      rem = 0;
    } else if (adv >= total - MONEY_EPSILON_) {
      adv = total;
      rem = 0;
      paySt = 'PAYE';
    } else if (adv > MONEY_EPSILON_) {
      rem = roundCurrency_(Math.max(0, total - adv));
      paySt = (rem <= MONEY_EPSILON_) ? 'PAYE' : 'AVANCE';
      if (paySt === 'PAYE') {
        adv = total;
        rem = 0;
      }
    } else {
      // Fallback: if caller passed a valid remainingAmount consistent with a paid/partial voucher
      var parsedRem = (rawRemaining !== undefined && rawRemaining !== null && rawRemaining !== '')
        ? roundCurrency_(Math.max(0, parseMoneySafe_(rawRemaining)))
        : total;
      if (paySt === 'AVANCE' && parsedRem < total - MONEY_EPSILON_) {
        adv = roundCurrency_(Math.max(0, total - parsedRem));
        rem = parsedRem;
        if (rem <= MONEY_EPSILON_) {
          paySt = 'PAYE';
          adv = total;
          rem = 0;
        }
      } else {
        adv = 0;
        rem = total;
        paySt = 'NON_PAYE';
      }
    }
  }

  if (rem <= MONEY_EPSILON_) rem = 0;
  return {
    totalPrice: total,
    advanceAmount: adv,
    remainingAmount: rem,
    paymentStatus: paySt
  };
}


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
  'Version',
  'Photo Bon Réel',
  'Photos Colis',
  'Transfert National ID',
  'Transporteur National',
  'Coût Transfert National (€)',
  'Destination Transfert National'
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
  'Dernière Connexion',
  'PIN Version',
  'Code PIN',
  'Création de Groupe'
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
  ensureSheetWithHeaders_(ss, SHEET_TRANSFERTS, TRANSFERTS_HEADERS);
  migrateUserIds_(ss);
  normalizeAllTrackingNumbers_(ss);
  applySheetColorFormatting_(ss);
  syncCountrySheets_(ss);
  rebuildParametersDashboard_(ss);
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
          existingDevises[dr][0] = 'EUR';
        }
      }
      fillRange.setValues(existingDevises);
    }
    changed.push('added_devise_col_' + devColPos);
  }

  // 3b. Ajouter les colonnes Photo Bon Réel et Photos Colis si absentes
  lastCol = sheet.getLastColumn();
  headers = sheet.getRange(1, 1, 1, lastCol).getValues()[0];
  var hasPhotoBonReel = false;
  var hasPhotosColis = false;
  for (var pc = 0; pc < headers.length; pc++) {
    var pNorm = normalizeForMatch_(headers[pc]);
    if (pNorm.indexOf('photo bon') !== -1) hasPhotoBonReel = true;
    if (pNorm.indexOf('photos colis') !== -1 || pNorm === 'photo colis') hasPhotosColis = true;
  }
  if (!hasPhotoBonReel) {
    ensureSheetDimensions_(sheet, 2, lastCol + 1);
    sheet.getRange(1, lastCol + 1).setValue('Photo Bon Réel');
    lastCol = lastCol + 1;
    if (sheet.getMaxRows() > 1) {
      sheet.getRange(2, lastCol, sheet.getMaxRows() - 1, 1).setNumberFormat('@');
    }
    changed.push('added_photo_bon_reel_col_' + lastCol);
  }
  if (!hasPhotosColis) {
    ensureSheetDimensions_(sheet, 2, lastCol + 1);
    sheet.getRange(1, lastCol + 1).setValue('Photos Colis');
    lastCol = lastCol + 1;
    if (sheet.getMaxRows() > 1) {
      sheet.getRange(2, lastCol, sheet.getMaxRows() - 1, 1).setNumberFormat('@');
    }
    changed.push('added_photos_colis_col_' + lastCol);
  }

  // 3c. Ajouter les 4 colonnes Transfert Externe National (Étape 2) si absentes
  var leg2Specs = [
    { name: 'Transfert National ID', fmt: '@' },
    { name: 'Transporteur National', fmt: '@' },
    { name: 'Coût Transfert National (€)', fmt: '#,##0.00" €"' },
    { name: 'Destination Transfert National', fmt: '@' }
  ];
  lastCol = sheet.getLastColumn();
  headers = sheet.getRange(1, 1, 1, lastCol).getValues()[0];
  var normHeadersLeg2 = headers.map(function (h) { return normalizeForMatch_(h); });
  for (var l2 = 0; l2 < leg2Specs.length; l2++) {
    var l2Spec = leg2Specs[l2];
    var l2Norm = normalizeForMatch_(l2Spec.name);
    if (normHeadersLeg2.indexOf(l2Norm) === -1) {
      ensureSheetDimensions_(sheet, 2, lastCol + 1);
      sheet.getRange(1, lastCol + 1).setValue(l2Spec.name);
      lastCol = lastCol + 1;
      normHeadersLeg2.push(l2Norm);
      if (sheet.getMaxRows() > 1) {
        sheet.getRange(2, lastCol, sheet.getMaxRows() - 1, 1).setNumberFormat(l2Spec.fmt);
      }
      changed.push('added_leg2_col_' + l2Spec.name);
    }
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

  // 5. Appliquer le format Euro (€) sur les colonnes de prix
  var layoutAfter = getBonsLayout_(sheet);
  var numDataRows = Math.max(sheet.getLastRow() - 1, 0);
  if (numDataRows > 0) {
    var moneyColsToClean = [layoutAfter.totalPrice, layoutAfter.advanceAmount, layoutAfter.remainingAmount, layoutAfter.externalCost, layoutAfter.nationalTransferCost];
    for (var mc = 0; mc < moneyColsToClean.length; mc++) {
      if (moneyColsToClean[mc] >= 0) {
        try {
          sheet.getRange(2, moneyColsToClean[mc] + 1, numDataRows, 1).setNumberFormat('#,##0.00" €"');
        } catch (ignoredFmt) {}
      }
    }
    changed.push('applied_euro_number_formats');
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
 * FONCTION PRINCIPALE À EXÉCUTER UNE SEULE FOIS (sans risque si relancée) :
 * 1) Migre et nettoie le schéma BONS (100% EUR, formats €, en-têtes "(€)")
 * 2) Convertit uniquement les lignes encore marquées DH/DHS/MAD en EUR (÷ 10), sans jamais re-diviser les lignes déjà en EUR
 * 3) Remplace les anciens User ID compliqués par des identifiants propres (ADMIN-01, USR-001, USR-002...) dans UTILISATEURS, BONS et HISTORIQUE
 * 4) Crée / met à jour les onglets séparés BONS_MAROC et BONS_FRANCE
 * 5) Reconstruit l'onglet PARAMETRES comme un tableau de bord en direct sans erreurs
 */
function updateEntireSheetToEuro() {
  return upgradeLoyalisSheetV2();
}

function upgradeLoyalisSheetV2() {
  var ss = getSpreadsheet_();
  var migRes = migrateBonsSheetSchema_(ss);
  var convRes = runSheetDhToEuroConversion_(false);
  var euroEnforceRes = enforceEuroOnlyOnBons_(ss);
  var userIdRes = migrateUserIds_(ss);
  var ownerRepairRes = repairVoucherOwnersFromHistory_(ss);
  var styleRes = applySheetColorFormatting_(ss);
  var pinSyncRes = syncSheetPinEdits_(ss);
  var splitRes = syncCountrySheets_(ss);
  var dashRes = rebuildParametersDashboard_(ss);
  SpreadsheetApp.flush();
  var summary = {
    migration: migRes,
    conversion: convRes,
    euroEnforced: euroEnforceRes,
    userIds: userIdRes,
    repairedOwners: ownerRepairRes,
    formatting: styleRes,
    pinSyncUpdated: pinSyncRes,
    countrySheets: splitRes,
    dashboard: dashRes
  };
  Logger.log(JSON.stringify(summary));
  return summary;
}

/**
 * Rafraîchit rapidement BONS_MAROC, BONS_FRANCE et le tableau de bord PARAMETRES.
 */
function refreshDashboardAndCountrySheets() {
  var ss = getSpreadsheet_();
  var splitRes = syncCountrySheets_(ss);
  var dashRes = rebuildParametersDashboard_(ss);
  SpreadsheetApp.flush();
  var summary = { countrySheets: splitRes, dashboard: dashRes };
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

/**
 * Réparation complète en 1 clic :
 * 1) Normalise les statuts acheminement & paiement (sans accents) dans BONS
 * 2) Corrige les montants (PAYE => reste = 0 et avance = total, NON_PAYE => avance = 0 et reste = total, 0.009 tolerance)
 * 3) Applique les couleurs UNIFIÉES + règles conditionnelles propres sur BONS, BONS_MAROC, BONS_FRANCE, DEPARTS, etc.
 * 4) Reconstruit le tableau de bord PARAMETRES
 */
function fixAllSheetColorsAndData() {
  var ss = getSpreadsheet_();
  var bonsSheet = ensureSheetWithHeaders_(ss, SHEET_BONS, BONS_HEADERS);
  var layout = getBonsLayout_(bonsSheet);
  var lastRow = bonsSheet.getLastRow();
  var repairedRows = 0;

  if (lastRow >= 2) {
    var numRows = lastRow - 1;
    var width = Math.max(bonsSheet.getLastColumn(), layout.width, BONS_HEADERS.length);
    var dataRange = bonsSheet.getRange(2, 1, numRows, width);
    var values = dataRange.getValues();
    var anyChanged = false;

    for (var i = 0; i < numRows; i++) {
      var row = values[i];
      var trk = layout.tracking >= 0 ? String(row[layout.tracking] || '').trim() : '';
      if (!trk || isVoucherRowDeleted_(row, layout)) continue;

      var rowChanged = false;
      if (layout.currency >= 0 && String(row[layout.currency] || '').trim().toUpperCase() !== 'EUR') {
        row[layout.currency] = 'EUR';
        rowChanged = true;
      }
      if (layout.status >= 0) {
        var normSt = normalizeVoucherStatus_(row[layout.status]);
        if (String(row[layout.status] || '') !== normSt) {
          row[layout.status] = normSt;
          rowChanged = true;
        }
      }
      if (layout.totalPrice >= 0 && layout.advanceAmount >= 0 && layout.remainingAmount >= 0 && layout.paymentStatus >= 0) {
        var fin = reconcileVoucherFinancials_(
          row[layout.totalPrice],
          row[layout.advanceAmount],
          row[layout.paymentStatus],
          row[layout.remainingAmount],
          false
        );
        if (row[layout.totalPrice] !== fin.totalPrice) { row[layout.totalPrice] = fin.totalPrice; rowChanged = true; }
        if (row[layout.advanceAmount] !== fin.advanceAmount) { row[layout.advanceAmount] = fin.advanceAmount; rowChanged = true; }
        if (row[layout.remainingAmount] !== fin.remainingAmount) { row[layout.remainingAmount] = fin.remainingAmount; rowChanged = true; }
        if (String(row[layout.paymentStatus] || '') !== fin.paymentStatus) { row[layout.paymentStatus] = fin.paymentStatus; rowChanged = true; }
      }
      if (rowChanged) {
        values[i] = row;
        anyChanged = true;
        repairedRows++;
      }
    }

    if (anyChanged) {
      dataRange.setValues(values);
    }
  }

  var styleRes = applySheetColorFormatting_(ss);
  var splitRes = syncCountrySheets_(ss, null, true);
  var dashRes = rebuildParametersDashboard_(ss);
  SpreadsheetApp.flush();
  var summary = {
    repairedBonsRows: repairedRows,
    formatting: styleRes,
    countrySheets: splitRes,
    dashboard: dashRes
  };
  Logger.log(JSON.stringify(summary));
  return summary;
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
  setColWidthSafe_(bonsSheet, layout.bonReelPhotoUri, 180);
  setColWidthSafe_(bonsSheet, layout.casePhotosJson, 220);
  setColWidthSafe_(bonsSheet, layout.nationalTransferId, 132);
  setColWidthSafe_(bonsSheet, layout.nationalCarrierName, 165);
  setColWidthSafe_(bonsSheet, layout.nationalTransferCost, 148);
  setColWidthSafe_(bonsSheet, layout.nationalDestinationCity, 165);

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

    // Format numérique Euro propre sur les montants et poids
    var moneyCols = [layout.totalPrice, layout.advanceAmount, layout.remainingAmount, layout.externalCost, layout.nationalTransferCost];
    for (var m = 0; m < moneyCols.length; m++) {
      if (moneyCols[m] >= 0) {
        bonsSheet.getRange(2, moneyCols[m] + 1, numDataRows, 1).setNumberFormat('#,##0.00" €"');
      }
    }
    if (layout.totalWeightKg >= 0) {
      bonsSheet.getRange(2, layout.totalWeightKg + 1, numDataRows, 1).setNumberFormat('0.0');
    }
    if (layout.totalColis >= 0) {
      bonsSheet.getRange(2, layout.totalColis + 1, numDataRows, 1).setNumberFormat('0');
    }
  }

  // 4. Règles de mise en forme conditionnelle (100% EUR)
  applyBonsConditionalFormatting_(bonsSheet, lastCol, layout);
  try { bonsSheet.setTabColor('#EA580C'); } catch (ignoredTab) {}

  // 5. Nettoyer les éventuelles validations obsolètes liées à l'ancien onglet PARAMETRES
  applyCleanBonsDataValidations_(bonsSheet, layout);

  // 6. En-têtes soignés + menu déroulant ACTIF/SUSPENDU sur UTILISATEURS et en-tête HISTORIQUE
  consolidateAndStyleUsersSheet_(ss);
  try {
    var uTab = ss.getSheetByName(SHEET_USERS);
    if (uTab) uTab.setTabColor('#1E3A8A');
  } catch (ignoredUsersTab) {}
  styleSimpleHeaderSheet_(ss, SHEET_HISTORY, HISTORY_HEADERS, '#334155');
  try {
    var histSheet = ss.getSheetByName(SHEET_HISTORY);
    if (histSheet) histSheet.setTabColor('#475569');
  } catch (ignoredHistTab) {}

  // 7. Même identité visuelle pour les 3 nouveaux onglets (GROUPES, DEPARTS, TRANSPORTEURS)
  syncCarriersFromBons_(ss);
  ensureConfiguredScheduleAndFranceTransport_(ss, false);
  styleGroupesSheet_(ss);
  styleDepartsSheet_(ss);
  styleTransporteursSheet_(ss);
  styleTransfertsSheet_(ss);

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

  // 1. Garantir les 14 colonnes (incluant PIN Version, Code PIN et Création de Groupe)
  ensureSheetDimensions_(usersSheet, 101, USERS_HEADERS.length);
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

      var cleanRole = normalizeUserRole_(iRole < lRow.length ? lRow[iRole] : 'USER');
      var cleanStatus = parseUserStatus_(iStat < lRow.length ? lRow[iStat] : 'EN_ATTENTE');
      var canDel = cleanRole === 'ADMIN' ? true : false;
      var rawCanVal = iVal < lRow.length ? lRow[iVal] : '';
      var canVal = cleanRole === 'ADMIN' ? true : (rawCanVal === '' || rawCanVal === undefined ? true : toBool_(rawCanVal));
      var lCity = (iCity < lRow.length ? String(lRow[iCity] || '') : '').trim() || 'Agence';

      var cleanUsername = buildCleanUsername_(lName || lUser, lCity, existingUsernames);
      usersSheet.appendRow([
        lId || generateNextCleanUserId_(usersSheet, cleanRole),
        cleanUsername,
        lName || lUser || 'Utilisateur',
        iPin < lRow.length ? String(lRow[iPin] || '') : '',
        cleanRole,
        lCity,
        canDel ? 'OUI' : 'NON',
        canVal ? 'OUI' : 'NON',
        cleanStatus,
        (iCreated < lRow.length && lRow[iCreated]) ? lRow[iCreated] : formatIsoNow_(),
        (iLast < lRow.length && lRow[iLast]) ? lRow[iLast] : '',
        1,
        '',
        'NON'
      ]);
      if (lId) existingIds[lId.toLowerCase()] = true;
      existingUsernames[cleanUsername.toLowerCase()] = true;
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

  // 3. Normaliser proprement les colonnes Identifiant, Rôle, Peut Supprimer, Peut Valider, Statut, PIN Version, Code PIN
  var lastRow = usersSheet.getLastRow();
  if (lastRow >= 2) {
    var numRows = lastRow - 1;
    var range = usersSheet.getRange(2, 1, numRows, USERS_HEADERS.length);
    var rows = range.getValues();
    var usedUsernames = {};
    // D'abord réserver les identifiants déjà propres
    for (var p = 0; p < numRows; p++) {
      var pr = rows[p];
      if (!String(pr[0] || '').trim() && !String(pr[1] || '').trim() && !String(pr[2] || '').trim()) continue;
      var curUn = String(pr[1] || '').trim().toLowerCase();
      if (isCleanUsername_(curUn) && !usedUsernames[curUn]) {
        usedUsernames[curUn] = true;
      }
    }
    for (var i = 0; i < numRows; i++) {
      var r = rows[i];
      if (!String(r[0] || '').trim() && !String(r[1] || '').trim() && !String(r[2] || '').trim()) continue;
      var oldUn = String(r[1] || '').trim();
      if (!isCleanUsername_(oldUn.toLowerCase())) {
        var newUn = buildCleanUsername_(String(r[2] || oldUn), String(r[5] || ''), usedUsernames);
        r[1] = newUn;
        usedUsernames[newUn.toLowerCase()] = true;
      }
      r[4] = normalizeUserRole_(r[4]);
      r[6] = r[4] === 'ADMIN' ? 'OUI' : 'NON';
      r[7] = r[4] === 'ADMIN' ? 'OUI' : ((r[7] === '' || r[7] === undefined || toBool_(r[7])) ? 'OUI' : 'NON');
      r[8] = parseUserStatus_(r[8]);
      var pv = Number(r[11]);
      r[11] = (!isFinite(pv) || pv < 1) ? 1 : Math.floor(pv);
      if (r[12] === undefined || r[12] === null) r[12] = '';
      r[13] = toBool_(r[13]) ? 'OUI' : 'NON';
    }
    range.setValues(rows).setVerticalAlignment('middle');
    // Assurer le format texte sur Code PIN et PIN Hash (pour préserver les zéros initiaux ex: 0428)
    usersSheet.getRange(2, 13, Math.max(usersSheet.getMaxRows() - 1, 1), 1).setNumberFormat('@').setHorizontalAlignment('center');
    usersSheet.getRange(2, 4, Math.max(usersSheet.getMaxRows() - 1, 1), 1).setNumberFormat('@');
  }

  // 4. En-tête stylisé et largeurs propres
  styleSimpleHeaderSheet_(ss, SHEET_USERS, USERS_HEADERS, '#1E3A8A');
  var widths = [110, 160, 155, 135, 118, 128, 114, 108, 122, 148, 148, 96, 118, 146];
  for (var w = 0; w < widths.length; w++) {
    try {
      usersSheet.setColumnWidth(w + 1, widths[w]);
    } catch (ignoredW) {}
  }

  // 5. Menus déroulants clairs pour tout gérer en un clic dans UTILISATEURS
  var maxRows = Math.max(usersSheet.getMaxRows() - 1, 1);
  var roleRule = SpreadsheetApp.newDataValidation().requireValueInList(['ADMIN', 'SUPER_USER', 'USER'], true).setAllowInvalid(false).build();
  var yesNoRule = SpreadsheetApp.newDataValidation().requireValueInList(['OUI', 'NON'], true).setAllowInvalid(false).build();
  var statusRule = SpreadsheetApp.newDataValidation().requireValueInList(['EN_ATTENTE', 'ACTIF', 'SUSPENDU'], true).setAllowInvalid(false).build();
  usersSheet.getRange(2, 5, maxRows, 1).setDataValidation(roleRule);
  usersSheet.getRange(2, 7, maxRows, 2).setDataValidation(yesNoRule);
  usersSheet.getRange(2, 9, maxRows, 1).setDataValidation(statusRule);
  usersSheet.getRange(2, 14, maxRows, 1).setDataValidation(yesNoRule).setHorizontalAlignment('center');
  // Toujours formater Code PIN (M) en texte brut même sur les nouvelles lignes vides
  usersSheet.getRange(2, 13, maxRows, 1).setNumberFormat('@').setHorizontalAlignment('center');

  // 6. Coloration conditionnelle : SUSPENDU = ligne rouge, EN_ATTENTE = ambre, ACTIF = vert, rôles colorés
  var sep = getFormulaSeparator_(ss);
  var uRules = [
    SpreadsheetApp.newConditionalFormatRule()
      .whenFormulaSatisfied(localizeFormula_('=OR(UPPER(TRIM($I2))="SUSPENDU",UPPER(TRIM($I2))="BLOQUE",UPPER(TRIM($I2))="BLOQUÉ",UPPER(TRIM($I2))="INACTIF",UPPER(TRIM($I2))="FALSE",UPPER(TRIM($I2))="NON")', sep))
      .setBackground('#FEE2E2')
      .setFontColor('#991B1B')
      .setBold(true)
      .setRanges([usersSheet.getRange(2, 1, maxRows, USERS_HEADERS.length)])
      .build(),
    SpreadsheetApp.newConditionalFormatRule()
      .whenFormulaSatisfied(localizeFormula_('=OR(UPPER(TRIM($I2))="EN_ATTENTE",UPPER(TRIM($I2))="PENDING")', sep))
      .setBackground('#FEF3C7')
      .setFontColor('#92400E')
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
      .whenTextEqualTo('SUPER_USER')
      .setBackground('#DBEAFE')
      .setFontColor('#1E40AF')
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
      .setRanges([usersSheet.getRange(2, 7, maxRows, 2), usersSheet.getRange(2, 14, maxRows, 1)])
      .build(),
    SpreadsheetApp.newConditionalFormatRule()
      .whenTextEqualTo('NON')
      .setBackground('#F1F5F9')
      .setFontColor('#475569')
      .setRanges([usersSheet.getRange(2, 7, maxRows, 2), usersSheet.getRange(2, 14, maxRows, 1)])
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
  if (colIdx === layout.bonReelPhotoUri || colIdx === layout.casePhotosJson) {
    return '#0E7490'; // Photos Google Drive
  }
  if (colIdx === layout.nationalTransferId || colIdx === layout.nationalCarrierName || colIdx === layout.nationalTransferCost || colIdx === layout.nationalDestinationCity) {
    return '#7C3AED'; // Étape 2 — Transfert Externe National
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
    var advVal = parseMoneySafe_(rowValues[layout.advanceAmount]);
    if (advVal > MONEY_EPSILON_) paint(layout.advanceAmount, '#F0FDF4', '#166534', 'bold');
  }

  // Statut Paiement (normalisé)
  var normPayKey = '';
  if (layout.paymentStatus >= 0 && layout.paymentStatus < width) {
    normPayKey = normalizePaymentStatus_(rowValues[layout.paymentStatus]);
    var pCol = UNIFIED_PAYMENT_COLORS_[normPayKey];
    if (pCol) {
      paint(layout.paymentStatus, pCol.bg, pCol.fg, 'bold');
    }
  }

  // Reste à Payer (parseMoneySafe + tolérance 0.009 + jamais rouge si PAYE et <= 0.009)
  if (layout.remainingAmount >= 0 && layout.remainingAmount < width) {
    var rawRem = rowValues[layout.remainingAmount];
    if (rawRem !== '' && rawRem !== null && rawRem !== undefined) {
      var remVal = parseMoneySafe_(rawRem);
      if (normPayKey === 'PAYE' && remVal <= MONEY_EPSILON_) {
        paint(layout.remainingAmount, '#DCFCE7', '#166534', 'normal');
      } else if (remVal > MONEY_EPSILON_) {
        paint(layout.remainingAmount, '#FEE2E2', '#991B1B', 'bold');
      } else {
        paint(layout.remainingAmount, '#DCFCE7', '#166534', 'normal');
      }
    }
  }

  // Devise (100% EUR)
  if (layout.currency >= 0 && layout.currency < width) {
    paint(layout.currency, '#DCFCE7', '#166534', 'bold');
  }

  // Statut Acheminement (palette UNIQUE partout)
  if (layout.status >= 0 && layout.status < width) {
    var normStKey = normalizeVoucherStatus_(rowValues[layout.status]);
    var sCol = UNIFIED_STATUS_COLORS_[normStKey];
    if (sCol) {
      paint(layout.status, sCol.bg, sCol.fg, 'bold');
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
        sheet.getRange(rowIndex, moneyCols[m] + 1).setNumberFormat('#,##0.00" €"');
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

function applyBonsConditionalFormatting_(sheet, lastCol, layout, startRowOpt) {
  var firstRow = (startRowOpt && startRowOpt >= 2) ? startRowOpt : 2;
  var totalCols = Math.max(lastCol || 0, BONS_HEADERS.length);
  ensureSheetDimensions_(sheet, firstRow, totalCols);
  var maxRows = Math.max(sheet.getMaxRows() - (firstRow - 1), 1);
  var sep = getFormulaSeparator_(sheet.getParent());
  var rules = [];

  function colRange(idx) {
    return sheet.getRange(firstRow, idx + 1, maxRows, 1);
  }

  // Priorité 1 : lignes supprimées en rouge (toujours au-dessus des autres règles)
  if (layout.remarks >= 0) {
    var remLetter = colIndexToLetter_(layout.remarks);
    var deletedFormula = localizeFormula_('=OR(LEFT(UPPER(TRIM($' + remLetter + firstRow + ')),9)="[SUPPRIMÉ",LEFT(UPPER(TRIM($' + remLetter + firstRow + ')),9)="[SUPPRIME")', sep);
    rules.push(
      SpreadsheetApp.newConditionalFormatRule()
        .whenFormulaSatisfied(deletedFormula)
        .setBackground('#D32F2F')
        .setFontColor('#FFFFFF')
        .setBold(true)
        .setStrikethrough(true)
        .setRanges([sheet.getRange(firstRow, 1, maxRows, totalCols)])
        .build()
    );
  }

  // Statut Paiement (tolère accents, espaces et casse)
  if (layout.paymentStatus >= 0) {
    var pL = '$' + colIndexToLetter_(layout.paymentStatus) + firstRow;
    var pRange = [colRange(layout.paymentStatus)];
    rules.push(
      SpreadsheetApp.newConditionalFormatRule()
        .whenFormulaSatisfied(localizeFormula_('=OR(UPPER(TRIM(' + pL + '))="PAYE",UPPER(TRIM(' + pL + '))="PAYÉ",UPPER(TRIM(' + pL + '))="SOLDE",UPPER(TRIM(' + pL + '))="SOLDÉ")', sep))
        .setBackground(UNIFIED_PAYMENT_COLORS_.PAYE.bg).setFontColor(UNIFIED_PAYMENT_COLORS_.PAYE.fg).setBold(true).setRanges(pRange).build(),
      SpreadsheetApp.newConditionalFormatRule()
        .whenFormulaSatisfied(localizeFormula_('=OR(UPPER(TRIM(' + pL + '))="AVANCE",UPPER(TRIM(' + pL + '))="AVANCE VERSEE",UPPER(TRIM(' + pL + '))="AVANCE VERSÉE")', sep))
        .setBackground(UNIFIED_PAYMENT_COLORS_.AVANCE.bg).setFontColor(UNIFIED_PAYMENT_COLORS_.AVANCE.fg).setBold(true).setRanges(pRange).build(),
      SpreadsheetApp.newConditionalFormatRule()
        .whenFormulaSatisfied(localizeFormula_('=OR(UPPER(TRIM(' + pL + '))="NON_PAYE",UPPER(TRIM(' + pL + '))="NON PAYE",UPPER(TRIM(' + pL + '))="NON PAYÉ",UPPER(TRIM(' + pL + '))="IMPAYE",UPPER(TRIM(' + pL + '))="IMPAYÉ")', sep))
        .setBackground(UNIFIED_PAYMENT_COLORS_.NON_PAYE.bg).setFontColor(UNIFIED_PAYMENT_COLORS_.NON_PAYE.fg).setBold(true).setRanges(pRange).build()
    );
  }

  // Statut Acheminement (palette UNIQUE partout, tolère accents, espaces et casse)
  if (layout.status >= 0) {
    var sL = '$' + colIndexToLetter_(layout.status) + firstRow;
    var sRange = [colRange(layout.status)];
    rules.push(
      SpreadsheetApp.newConditionalFormatRule()
        .whenFormulaSatisfied(localizeFormula_('=OR(UPPER(TRIM(' + sL + '))="LIVRE",UPPER(TRIM(' + sL + '))="LIVRÉ")', sep))
        .setBackground(UNIFIED_STATUS_COLORS_.LIVRE.bg).setFontColor(UNIFIED_STATUS_COLORS_.LIVRE.fg).setBold(true).setRanges(sRange).build(),
      SpreadsheetApp.newConditionalFormatRule()
        .whenFormulaSatisfied(localizeFormula_('=OR(UPPER(TRIM(' + sL + '))="ARRIVE_AGENCE",UPPER(TRIM(' + sL + '))="ARRIVE EN AGENCE",UPPER(TRIM(' + sL + '))="ARRIVÉ EN AGENCE",UPPER(TRIM(' + sL + '))="ARRIVE",UPPER(TRIM(' + sL + '))="ARRIVÉ")', sep))
        .setBackground(UNIFIED_STATUS_COLORS_.ARRIVE_AGENCE.bg).setFontColor(UNIFIED_STATUS_COLORS_.ARRIVE_AGENCE.fg).setBold(true).setRanges(sRange).build(),
      SpreadsheetApp.newConditionalFormatRule()
        .whenFormulaSatisfied(localizeFormula_('=OR(UPPER(TRIM(' + sL + '))="EN_TRANSIT",UPPER(TRIM(' + sL + '))="EN TRANSIT",UPPER(TRIM(' + sL + '))="CHARGE",UPPER(TRIM(' + sL + '))="CHARGÉ")', sep))
        .setBackground(UNIFIED_STATUS_COLORS_.EN_TRANSIT.bg).setFontColor(UNIFIED_STATUS_COLORS_.EN_TRANSIT.fg).setBold(true).setRanges(sRange).build(),
      SpreadsheetApp.newConditionalFormatRule()
        .whenFormulaSatisfied(localizeFormula_('=OR(UPPER(TRIM(' + sL + '))="EN_ATTENTE",UPPER(TRIM(' + sL + '))="EN ATTENTE")', sep))
        .setBackground(UNIFIED_STATUS_COLORS_.EN_ATTENTE.bg).setFontColor(UNIFIED_STATUS_COLORS_.EN_ATTENTE.fg).setBold(true).setRanges(sRange).build(),
      SpreadsheetApp.newConditionalFormatRule()
        .whenFormulaSatisfied(localizeFormula_('=OR(UPPER(TRIM(' + sL + '))="ANNULE",UPPER(TRIM(' + sL + '))="ANNULÉ")', sep))
        .setBackground(UNIFIED_STATUS_COLORS_.ANNULE.bg).setFontColor(UNIFIED_STATUS_COLORS_.ANNULE.fg).setBold(true).setRanges(sRange).build()
    );
  }

  // Reste à Payer (> 0 après arrondi aux centimes en rouge, <= 0 en vert, compatible FR/EN)
  if (layout.remainingAmount >= 0) {
    var rL = '$' + colIndexToLetter_(layout.remainingAmount) + firstRow;
    var remRange = [colRange(layout.remainingAmount)];
    rules.push(
      SpreadsheetApp.newConditionalFormatRule()
        .whenFormulaSatisfied(localizeFormula_('=AND(ISNUMBER(' + rL + '),ROUND(' + rL + ',2)>0)', sep))
        .setBackground('#FEE2E2').setFontColor('#991B1B').setBold(true).setRanges(remRange).build(),
      SpreadsheetApp.newConditionalFormatRule()
        .whenFormulaSatisfied(localizeFormula_('=AND(ISNUMBER(' + rL + '),ROUND(' + rL + ',2)<=0)', sep))
        .setBackground('#DCFCE7').setFontColor('#166534').setRanges(remRange).build()
    );
  }

  // Devise (100% EUR)
  if (layout.currency >= 0) {
    var devRange = [colRange(layout.currency)];
    rules.push(
      SpreadsheetApp.newConditionalFormatRule().whenTextEqualTo('EUR').setBackground('#DCFCE7').setFontColor('#166534').setBold(true).setRanges(devRange).build()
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

  try { sheet.clearConditionalFormatRules(); } catch (ignoredClearCf) {}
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

function ensureSheetDimensions_(sheet, minRows, minCols) {
  var targetCols = Math.max(minCols || 1, 1);
  var curCols = sheet.getMaxColumns();
  if (curCols < targetCols) {
    sheet.insertColumnsAfter(Math.max(curCols, 1), targetCols - curCols);
  }
  var targetRows = Math.max(minRows || 1, 1);
  var curRows = sheet.getMaxRows();
  if (curRows < targetRows) {
    sheet.insertRowsAfter(Math.max(curRows, 1), targetRows - curRows);
  }
}

function safeBreakApartSheet_(sheet) {
  try {
    var rows = Math.max(sheet.getMaxRows(), 1);
    var cols = Math.max(sheet.getMaxColumns(), 1);
    sheet.getRange(1, 1, rows, cols).breakApart();
  } catch (ignoredBa) {}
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

function getFormulaSeparator_(ss) {
  try {
    var locale = String((ss && ss.getSpreadsheetLocale && ss.getSpreadsheetLocale()) || '').toLowerCase();
    var semicolonPrefixes = [
      'fr', 'es', 'de', 'it', 'pt', 'nl', 'pl', 'ru', 'tr', 'cs', 'sk', 'hu',
      'ro', 'bg', 'el', 'sv', 'da', 'nb', 'nn', 'no', 'fi', 'ca', 'hr', 'sl', 'uk', 'vi', 'id'
    ];
    for (var i = 0; i < semicolonPrefixes.length; i++) {
      var p = semicolonPrefixes[i];
      if (locale === p || locale.indexOf(p + '_') === 0 || locale.indexOf(p + '-') === 0) {
        return ';';
      }
    }
    return ',';
  } catch (e) {
    return ',';
  }
}

function localizeFormula_(formula, sep) {
  if (!formula || sep === ',') return formula;
  var out = '';
  var inQuote = false;
  for (var i = 0; i < formula.length; i++) {
    var ch = formula.charAt(i);
    if (ch === '"') {
      if (inQuote && i + 1 < formula.length && formula.charAt(i + 1) === '"') {
        out += '""';
        i++;
      } else {
        inQuote = !inQuote;
        out += ch;
      }
    } else if (ch === ',' && !inQuote) {
      out += sep;
    } else {
      out += ch;
    }
  }
  return out;
}

function setFormulaLocale_(range, formula, ss) {
  var sep = getFormulaSeparator_(ss);
  return range.setFormula(localizeFormula_(formula, sep));
}

/**
 * Crée ou met à jour un compte utilisateur avec PIN à 4 chiffres
 * (stocké haché en colonne D pour l'authentification et visible en colonne M "Code PIN" pour l'admin).
 */
function createOrUpdateUser(userId, username, name, pin4Digits, role, agencyCity, canDelete, canValidate, canCreateGroup) {
  var cleanPin = String(pin4Digits || '').trim();
  if (!/^\d{4}$/.test(cleanPin)) {
    throw new Error('Le code PIN doit contenir exactement 4 chiffres.');
  }
  var normalizedRole = normalizeUserRole_(role);

  var ss = getSpreadsheet_();
  var sheet = ensureSheetWithHeaders_(ss, SHEET_USERS, USERS_HEADERS);
  ensureSheetDimensions_(sheet, 2, USERS_HEADERS.length);
  var pinHash = hashPin_(cleanPin);
  var nowIso = formatIsoNow_();

  var data = sheet.getDataRange().getValues();
  var targetRow = -1;
  var existingUsernames = {};
  for (var i = 1; i < data.length; i++) {
    var rowUn = String(data[i][1] || '').trim().toLowerCase();
    if ((userId && String(data[i][0]).trim() === String(userId).trim()) ||
        (username && rowUn === String(username).trim().toLowerCase())) {
      targetRow = i + 1;
    } else if (rowUn) {
      existingUsernames[rowUn] = true;
    }
  }

  var finalUserId = String(userId || '').trim();
  if (!isCleanUserId_(finalUserId)) {
    finalUserId = (targetRow > 0 && isCleanUserId_(String(data[targetRow - 1][0] || '').trim()))
      ? String(data[targetRow - 1][0]).trim()
      : generateNextCleanUserId_(sheet, normalizedRole);
  }

  var cleanCity = String(agencyCity || '').trim() || 'Agence';
  var cleanName = String(name || '').trim() || String(username || '').trim();
  var finalUsername = String(username || '').trim();
  if (!finalUsername || !isCleanUsername_(finalUsername.toLowerCase())) {
    finalUsername = buildCleanUsername_(cleanName, cleanCity, existingUsernames);
  }

  var prevPinVersion = (targetRow > 0 && data[targetRow - 1].length > 11)
    ? Math.max(1, Number(data[targetRow - 1][11] || 1))
    : 0;

  var prevCanCreateGroup = (targetRow > 0 && data[targetRow - 1].length > 13)
    ? (toBool_(data[targetRow - 1][13]) ? 'OUI' : 'NON')
    : 'NON';
  var finalCanCreateGroup = (canCreateGroup !== undefined)
    ? (Boolean(canCreateGroup) ? 'OUI' : 'NON')
    : prevCanCreateGroup;

  var rowValues = [
    finalUserId,
    finalUsername,
    cleanName,
    pinHash,
    normalizedRole,
    cleanCity,
    normalizedRole === 'ADMIN' ? 'OUI' : (Boolean(canDelete) ? 'OUI' : 'NON'),
    normalizedRole === 'ADMIN' ? 'OUI' : (Boolean(canValidate) ? 'OUI' : 'NON'),
    'ACTIF',
    targetRow > 0 ? (data[targetRow - 1][9] || nowIso) : nowIso,
    targetRow > 0 ? (data[targetRow - 1][10] || '') : '',
    prevPinVersion + 1,
    cleanPin,
    finalCanCreateGroup
  ];

  var writeRow = targetRow > 0 ? targetRow : sheet.getLastRow() + 1;
  if (targetRow > 0) {
    sheet.getRange(targetRow, 1, 1, USERS_HEADERS.length).setValues([rowValues]);
  } else {
    sheet.appendRow(rowValues);
    writeRow = sheet.getLastRow();
  }
  sheet.getRange(writeRow, 4).setNumberFormat('@');
  sheet.getRange(writeRow, 13).setNumberFormat('@').setHorizontalAlignment('center');
  sheet.getRange(writeRow, 14).setHorizontalAlignment('center');
  safeRefreshDerivedSheets_(ss);
}

/**
 * Déclencheur Google Sheets : détecte la modification du Code PIN (col M) ou de PIN Hash (col D),
 * met à jour le hash SHA-256 salé et incrémente PIN Version pour déconnecter la session active.
 */
function onEdit(e) {
  try {
    if (!e || !e.range) return;
    var sheet = e.range.getSheet();
    if (!sheet) return;
    var sheetName = sheet.getName();
    var col = e.range.getColumn();
    var row = e.range.getRow();
    var ss = e.source || getSpreadsheet_();

    if (sheetName === SHEET_USERS) {
      if (row < 2) return;
      if (col === 4 || col === 13) {
        syncSheetPinEdits_(ss);
      }
      return;
    }

    if (sheetName === SHEET_BONS) {
      var layout = getBonsLayout_(sheet);
      var startRow = e.range.getRow();
      var startCol = e.range.getColumn();
      var numRows = e.range.getNumRows();
      var numCols = e.range.getNumColumns();
      var rangeValues = e.range.getValues();
      var editedCarriers = [];
      var nowIso = formatIsoNow_();
      var anyRowTouched = false;

      for (var ro = 0; ro < numRows; ro++) {
        var r = startRow + ro;
        if (r < 2) continue;
        var rowUpdated = false;
        for (var co = 0; co < numCols; co++) {
          var c = startCol + co;
          if ((layout.updatedAt >= 0 && c === layout.updatedAt + 1) ||
              (layout.version >= 0 && c === layout.version + 1)) {
            continue;
          }
          var cellVal = rangeValues[ro][co];
          rowUpdated = true;
          if (layout.tracking >= 0 && c === layout.tracking + 1) {
            var normTrkEdit = normalizeTrackingNumber_(cellVal);
            if (normTrkEdit) {
              sheet.getRange(r, c).setNumberFormat('@').setValue(normTrkEdit);
              rangeValues[ro][co] = normTrkEdit;
            }
          }
          if (layout.date >= 0 && c === layout.date + 1) {
            var normDate = formatSheetDateIso_(cellVal);
            if (normDate) {
              sheet.getRange(r, c).setNumberFormat('@').setValue(normDate);
            }
          }
          if (layout.isExternalTransport >= 0 && c === layout.isExternalTransport + 1) {
            if (!toBool_(cellVal)) {
              if (layout.externalCarrierName >= 0) sheet.getRange(r, layout.externalCarrierName + 1).setValue('');
              if (layout.externalCarrierVoucherRef >= 0) sheet.getRange(r, layout.externalCarrierVoucherRef + 1).setValue('');
              if (layout.externalCost >= 0) sheet.getRange(r, layout.externalCost + 1).setValue(0);
            }
          }
          if (layout.isValidated >= 0 && c === layout.isValidated + 1) {
            if (!toBool_(cellVal) && layout.validatedBy >= 0) {
              sheet.getRange(r, layout.validatedBy + 1).setValue('');
            }
          }
          if (layout.externalCarrierName >= 0 && c === layout.externalCarrierName + 1) {
            var editedCarrier = String(cellVal || '').trim();
            if (editedCarrier) {
              editedCarriers.push(editedCarrier);
            }
          }
          if (layout.detailArticles >= 0 && c === layout.detailArticles + 1) {
            var rawEditDetail = String(cellVal || '');
            var cleanEditDetail = stripItemStatusTags_(rawEditDetail);
            if (cleanEditDetail !== rawEditDetail.trim()) {
              sheet.getRange(r, c).setValue(cleanEditDetail);
            }
          }
        }
        if (rowUpdated) {
          anyRowTouched = true;
          try {
            recalculateVoucherRowFinancials_(sheet, r, layout, numCols === 1 ? (startCol - 1) : -1);
          } catch (ignoredCalc) {}
          if (layout.updatedAt >= 0) {
            sheet.getRange(r, layout.updatedAt + 1).setValue(nowIso);
          }
          if (layout.version >= 0) {
            var curVer = Number(sheet.getRange(r, layout.version + 1).getValue()) || 1;
            sheet.getRange(r, layout.version + 1).setValue(curVer + 1);
          }
          try {
            var latestRow = sheet.getRange(r, 1, 1, Math.max(layout.width, BONS_HEADERS.length)).getValues()[0];
            styleVoucherRow_(sheet, r, latestRow, layout);
          } catch (ignoredStyleRow) {}
        }
      }
      if (anyRowTouched) {
        for (var ci = 0; ci < editedCarriers.length; ci++) {
          try { ensureCarrierSaved_(ss, editedCarriers[ci], ''); } catch (ignoredC) {}
        }
        safeRefreshDerivedSheets_(ss);
      }
      return;
    }

    if (sheetName === SHEET_BONS_MAROC || sheetName === SHEET_BONS_FRANCE) {
      var mStartRow = e.range.getRow();
      var mStartCol = e.range.getColumn();
      var mNumRows = e.range.getNumRows();
      var mNumCols = e.range.getNumColumns();
      var mValues = e.range.getValues();
      var bonsSheet = ss.getSheetByName(SHEET_BONS);
      if (!bonsSheet || bonsSheet.getLastRow() < 2) return;
      var bLayout = getBonsLayout_(bonsSheet);
      var bVals = bonsSheet.getDataRange().getValues();
      var rowByTracking = {};
      for (var bi = 1; bi < bVals.length; bi++) {
        var tkKey = trackingMatchKey_(bVals[bi][bLayout.tracking]);
        if (tkKey) rowByTracking[tkKey] = bi + 1;
      }
      var mNowIso = formatIsoNow_();
      var mirrorTouched = false;
      var mirrorCarriers = [];

      for (var mro = 0; mro < mNumRows; mro++) {
        var mr = mStartRow + mro;
        if (mr < 3) continue; // Lignes 1-2 = bandeau & en-têtes
        var trkRawCell = sheet.getRange(mr, 1).getValue();
        var trk = normalizeTrackingNumber_(trkRawCell);
        if (!trk) continue;
        if (mStartCol === 1 && String(trkRawCell || '').trim() !== trk) {
          sheet.getRange(mr, 1).setNumberFormat('@').setValue(trk);
        }
        var targetRow = rowByTracking[trackingMatchKey_(trk)] || -1;
        if (targetRow <= 0) continue;
        var mRowChanged = false;
        var lastEditedDestCol = -1;
        for (var mco = 0; mco < mNumCols; mco++) {
          var mc = mStartCol + mco;
          if (mc > BONS_HEADERS.length) continue;
          var editedVal = mValues[mro][mco];
          if (mc === 2) {
            var isoMirror = formatSheetDateIso_(editedVal);
            if (isoMirror) {
              sheet.getRange(mr, mc).setNumberFormat('@').setValue(isoMirror);
              bonsSheet.getRange(targetRow, bLayout.date + 1).setNumberFormat('@').setValue(isoMirror);
              mRowChanged = true;
            } else if (String(editedVal === null || editedVal === undefined ? '' : editedVal).trim() === '') {
              bonsSheet.getRange(targetRow, bLayout.date + 1).setValue('');
              mRowChanged = true;
            }
          } else {
            var destCol = findBonsColumnForCanonicalIndex_(bLayout, mc - 1);
            if (destCol >= 0) {
              lastEditedDestCol = destCol;
              bonsSheet.getRange(targetRow, destCol + 1).setValue(editedVal);
              mRowChanged = true;
              if (destCol === bLayout.isExternalTransport && !toBool_(editedVal)) {
                if (bLayout.externalCarrierName >= 0) {
                  bonsSheet.getRange(targetRow, bLayout.externalCarrierName + 1).setValue('');
                  sheet.getRange(mr, 28).setValue('');
                }
                if (bLayout.externalCarrierVoucherRef >= 0) {
                  bonsSheet.getRange(targetRow, bLayout.externalCarrierVoucherRef + 1).setValue('');
                  sheet.getRange(mr, 29).setValue('');
                }
                if (bLayout.externalCost >= 0) {
                  bonsSheet.getRange(targetRow, bLayout.externalCost + 1).setValue(0);
                  sheet.getRange(mr, 30).setValue(0);
                }
              }
              if (destCol === bLayout.externalCarrierName) {
                var mCar = String(editedVal || '').trim();
                if (mCar) mirrorCarriers.push(mCar);
              }
              if (destCol === bLayout.isValidated && !toBool_(editedVal)) {
                if (bLayout.validatedBy >= 0) {
                  bonsSheet.getRange(targetRow, bLayout.validatedBy + 1).setValue('');
                  sheet.getRange(mr, 23).setValue('');
                }
              }
              if (destCol === bLayout.detailArticles) {
                var rawMirrorDetail = String(editedVal || '');
                var cleanMirrorDetail = stripItemStatusTags_(rawMirrorDetail);
                if (cleanMirrorDetail !== rawMirrorDetail.trim()) {
                  bonsSheet.getRange(targetRow, destCol + 1).setValue(cleanMirrorDetail);
                  sheet.getRange(mr, mc).setValue(cleanMirrorDetail);
                }
              }
            }
          }
        }
        if (mRowChanged) {
          mirrorTouched = true;
          try {
            recalculateVoucherRowFinancials_(bonsSheet, targetRow, bLayout, mNumCols === 1 ? lastEditedDestCol : -1);
          } catch (ignoredMCalc) {}
          if (bLayout.updatedAt >= 0) {
            bonsSheet.getRange(targetRow, bLayout.updatedAt + 1).setValue(mNowIso);
          }
          if (bLayout.version >= 0) {
            var vNum = Number(bonsSheet.getRange(targetRow, bLayout.version + 1).getValue()) || 1;
            bonsSheet.getRange(targetRow, bLayout.version + 1).setValue(vNum + 1);
          }
          try {
            var updatedBRow = bonsSheet.getRange(targetRow, 1, 1, Math.max(bLayout.width, BONS_HEADERS.length)).getValues()[0];
            styleVoucherRow_(bonsSheet, targetRow, updatedBRow, bLayout);
          } catch (ignoredMStyle) {}
        }
      }
      if (mirrorTouched) {
        for (var mci = 0; mci < mirrorCarriers.length; mci++) {
          try { ensureCarrierSaved_(ss, mirrorCarriers[mci], ''); } catch (ignoredMc) {}
        }
        safeRefreshDerivedSheets_(ss);
      }
      return;
    }

    if (sheetName === SHEET_DEPARTS) {
      sheet = ensureSheetWithHeaders_(ss, SHEET_DEPARTS, DEPARTS_HEADERS);
      var dStartRow = e.range.getRow();
      var dStartCol = e.range.getColumn();
      var dNumRows = e.range.getNumRows();
      var dNumCols = e.range.getNumColumns();
      var depTouched = false;
      var depPropagatedBons = false;
      var dNowStr = formatIsoNow_();
      for (var dro = 0; dro < dNumRows; dro++) {
        var dr = dStartRow + dro;
        if (dr < 2) continue;
        if (dNumCols === 1 && dStartCol === 19) continue;
        var depRow = sheet.getRange(dr, 1, 1, DEPARTS_HEADERS.length).getValues()[0];
        if (!String(depRow[17] || '').trim()) continue;
        var origin = String(depRow[1] || 'MAROC').trim().toUpperCase();
        var startIso = formatSheetDateIso_(depRow[2]);
        var endIso = formatSheetDateIso_(depRow[3]);
        var rawStatus = String(depRow[4] || 'OUVERT').trim().toUpperCase();
        var isOpen = (rawStatus === 'OUVERT');
        if (startIso) {
          sheet.getRange(dr, 3).setNumberFormat('@').setValue(startIso);
        }
        if (isOpen) {
          sheet.getRange(dr, 4).setValue('');
        } else if (endIso) {
          sheet.getRange(dr, 4).setNumberFormat('@').setValue(endIso);
        }
        var newName = buildDepartureName_(origin, startIso, isOpen ? '' : endIso, isOpen);
        sheet.getRange(dr, 1).setValue(newName);

        var cCarrierEdit = String(depRow[12] || '').trim();
        var cleanTracksCell = formatTrackingListCell_(depRow[8]);
        if (String(depRow[8] || '') !== cleanTracksCell) {
          sheet.getRange(dr, 9).setNumberFormat('@').setValue(cleanTracksCell);
        }

        var cCostEdit = Math.round(Math.max(0, parseMoneySafe_(depRow[13])) * 100) / 100;
        var cPaidEdit = Math.round(Math.max(0, parseMoneySafe_(depRow[14])) * 100) / 100;
        var touchedStatus = (dStartCol <= 5 && dStartCol + dNumCols - 1 >= 5);
        var touchedStatusOrCarrier = touchedStatus ||
          (dStartCol <= 13 && dStartCol + dNumCols - 1 >= 13) ||
          (dStartCol <= 14 && dStartCol + dNumCols - 1 >= 14);
        if (!isOpen && touchedStatus) {
          try {
            var stPropRes = applyDepartureStatusToBonsBatch_(ss, cleanTracksCell, rawStatus, null, newName, null);
            if (stPropRes.updatedCount > 0) depPropagatedBons = true;
          } catch (ignoredStProp) {}
        }
        if (!isOpen && touchedStatusOrCarrier && (rawStatus === 'EN_TRANSIT' || !touchedStatus)) {
          try {
            var propRes = applyDepartureCarrierToBonsBatch_(ss, cleanTracksCell, cCarrierEdit, cCostEdit, null, newName);
            if (propRes.updatedCount > 0) depPropagatedBons = true;
          } catch (ignoredProp) {}
        }

        var manualStatsFlag = String(depRow[19] || '').trim().toUpperCase();
        var editedStatsCols = (dStartCol <= 8 && dStartCol + dNumCols - 1 >= 6) ||
          (dStartCol <= 12 && dStartCol + dNumCols - 1 >= 10) ||
          (dStartCol <= 17 && dStartCol + dNumCols - 1 >= 17);
        var editedManualFlagCol = (dStartCol <= 20 && dStartCol + dNumCols - 1 >= 20);
        var keepManualStats = false;
        if (editedManualFlagCol) {
          keepManualStats = (manualStatsFlag === 'OUI');
        } else if (editedStatsCols) {
          manualStatsFlag = 'OUI';
          keepManualStats = true;
          sheet.getRange(dr, 20).setValue('OUI');
        } else {
          keepManualStats = (manualStatsFlag === 'OUI');
        }

        var depStats = computeDepartureStatsFromBons_(ss, cleanTracksCell);
        var effectiveStatus = resolveEffectiveDepartureStatus_(rawStatus, depStats);
        sheet.getRange(dr, 5).setValue(effectiveStatus);

        var editedCostCol = (dStartCol <= 14 && dStartCol + dNumCols - 1 >= 14);
        var effectiveExtCost = (keepManualStats || editedCostCol)
          ? cCostEdit
          : (depStats.extCost > 0 ? depStats.extCost : cCostEdit);
        var cSubRem = computeSubcontractRemaining_(effectiveExtCost, cPaidEdit);
        var effCa = keepManualStats ? roundCurrency_(parseMoneySafe_(depRow[9])) : depStats.ca;
        var effMargin = keepManualStats
          ? roundCurrency_(parseMoneySafe_(depRow[16]))
          : roundCurrency_(effCa - effectiveExtCost);

        if (!keepManualStats) {
          sheet.getRange(dr, 6, 1, 3).setValues([[depStats.count, depStats.colis, depStats.weight]]);
          sheet.getRange(dr, 10, 1, 3).setValues([[depStats.ca, depStats.collected, depStats.remaining]]);
        }
        sheet.getRange(dr, 14, 1, 4).setNumberFormat('#,##0.00" €"').setValues([[effectiveExtCost, cPaidEdit, cSubRem, effMargin]]);
        sheet.getRange(dr, 19).setNumberFormat('@').setValue(dNowStr);
        if (effectiveStatus === 'EN_TRANSIT' && touchedStatusOrCarrier) {
          try {
            ensureOpenDepartureForOrigin_(ss, origin, formatSheetDateIso_(new Date()), String(depRow[17] || '').trim());
          } catch (ignoredAutoOpen) {}
        }
        depTouched = true;
      }
      if (depTouched) {
        if (depPropagatedBons) {
          safeRefreshDerivedSheets_(ss);
        } else {
          try { reconcileDepartsVouchersByDateWindow_(ss); } catch (ignoredRecD) {}
          try { styleDepartsSheet_(ss); } catch (ignoredDs) {}
          try { refreshTransporteursStats_(ss); } catch (ignoredTrD) {}
        }
      }
      return;
    }

    if (sheetName === SHEET_GROUPES) {
      var gStartRow = e.range.getRow();
      var gStartCol = e.range.getColumn();
      var gNumRows = e.range.getNumRows();
      var gNumCols = e.range.getNumColumns();
      if (gNumCols === 1 && gStartCol === 10) return;
      var gNowStr = formatIsoNow_();
      for (var gro = 0; gro < gNumRows; gro++) {
        var gr = gStartRow + gro;
        if (gr < 2) continue;
        var curCreated = formatTimestampDateTime_(sheet.getRange(gr, 9).getValue()) || gNowStr;
        sheet.getRange(gr, 9, 1, 2).setNumberFormat('@').setValues([[curCreated, gNowStr]]);
      }
      return;
    }

    if (sheetName === SHEET_TRANSPORTEURS) {
      var tStartRow = e.range.getRow();
      var tStartCol = e.range.getColumn();
      var tNumRows = e.range.getNumRows();
      var tNumCols = e.range.getNumColumns();
      if (tNumCols === 1 && tStartCol === 10) return;
      var tNowIso = formatIsoNow_();
      for (var tro = 0; tro < tNumRows; tro++) {
        var tr = tStartRow + tro;
        if (tr < 2) continue;
        var tCreated = formatTimestampDateTime_(sheet.getRange(tr, 9).getValue()) || tNowIso;
        sheet.getRange(tr, 9, 1, 2).setNumberFormat('@').setValues([[tCreated, tNowIso]]);
      }
      return;
    }
  } catch (err) {
    Logger.log('onEdit warning: ' + err);
  }
}

/**
 * Détecte tout code PIN à 4 chiffres modifié dans UTILISATEURS (col M "Code PIN" ou col D),
 * le hache automatiquement en col D, conserve le PIN lisible en col M pour l'admin,
 * et incrémente la colonne L (PIN Version) pour révoquer immédiatement l'ancienne session.
 */
function syncSheetPinEdits_(ss) {
  try {
    var sheet = ss.getSheetByName(SHEET_USERS);
    if (!sheet || sheet.getLastRow() < 2) return 0;
    ensureSheetDimensions_(sheet, 2, USERS_HEADERS.length);
    var numRows = sheet.getLastRow() - 1;
    var range = sheet.getRange(2, 1, numRows, USERS_HEADERS.length);
    var rows = range.getValues();
    var modified = 0;

    for (var i = 0; i < numRows; i++) {
      var r = rows[i];
      if (!String(r[0] || '').trim() && !String(r[1] || '').trim() && !String(r[2] || '').trim()) continue;
      var changed = false;
      var currentVersion = Math.max(1, Math.floor(Number(r[11]) || 1));
      var rawVisiblePin = String(r[12] === null || r[12] === undefined ? '' : r[12]).trim();
      var rawHashCol = String(r[3] === null || r[3] === undefined ? '' : r[3]).trim();

      if (/^\d{4}$/.test(rawVisiblePin)) {
        if (!rawHashCol || !verifyPinHash_(rawVisiblePin, rawHashCol)) {
          r[3] = hashPin_(rawVisiblePin);
          r[12] = rawVisiblePin;
          r[11] = currentVersion + 1;
          changed = true;
        }
      } else if (/^\d{4}$/.test(rawHashCol)) {
        r[3] = hashPin_(rawHashCol);
        r[12] = rawHashCol;
        r[11] = currentVersion + 1;
        changed = true;
      } else if (!isFinite(Number(r[11])) || Number(r[11]) < 1) {
        r[11] = 1;
        changed = true;
      }

      if (changed) {
        rows[i] = r;
        modified++;
      }
    }

    if (modified > 0) {
      sheet.getRange(2, 4, numRows, 1).setNumberFormat('@');
      sheet.getRange(2, 13, numRows, 1).setNumberFormat('@').setHorizontalAlignment('center');
      range.setValues(rows);
      SpreadsheetApp.flush();
    }
    return modified;
  } catch (err) {
    Logger.log('syncSheetPinEdits_ warning: ' + err);
    return 0;
  }
}

function doGet(e) {
  return jsonResponse_({
    success: true,
    service: 'Loyalis Trans Google Sheets API',
    version: '3.2.1',
    pinLength: 4,
    currency: 'EUR',
    timestamp: formatIsoNow_()
  });
}

function doPost(e) {
  try {
    if (!e || !e.postData || !e.postData.contents) {
      return jsonResponse_({ success: false, code: 'BAD_REQUEST', message: 'Corps JSON manquant.' });
    }

    var body;
    try {
      body = JSON.parse(e.postData.contents);
    } catch (jsonErr) {
      return jsonResponse_({ success: false, code: 'BAD_REQUEST', message: 'JSON invalide.' });
    }
    if (!body || typeof body !== 'object') {
      return jsonResponse_({ success: false, code: 'BAD_REQUEST', message: 'Corps JSON invalide.' });
    }
    var action = String(body.action || '').trim();

    if (action === 'ping') {
      getSpreadsheet_(); // Vérifie que le classeur est accessible
      return jsonResponse_({
        success: true,
        service: 'Loyalis Trans Google Sheets API',
        version: '3.2.1',
        pinLength: 4,
        message: 'Connexion Google Sheets active (API v3.2.1 • PIN 4 chiffres)'
      });
    }

    if (action === 'listAccounts') {
      return handleListAccounts_();
    }

    if (action === 'registerAccount') {
      return withScriptLock_(function () {
        return handleRegisterAccount_(body);
      });
    }

    if (action === 'login') {
      return handleLogin_(body);
    }

    if (action === 'loginUser') {
      return jsonResponse_({
        success: false,
        code: 'REGISTRATION_REQUIRED',
        message: 'La connexion sans code PIN est désactivée. Sélectionnez votre compte et saisissez votre code PIN, ou créez un nouveau compte.'
      });
    }

    // Toutes les autres actions exigent un jeton HMAC valide, un compte ACTIF et une version de PIN intacte
    var session = authenticateToken_(body.token);
    if (!session.ok) {
      return jsonResponse_({ success: false, code: session.code, message: session.message });
    }

    switch (action) {
      case 'whoami':
        return jsonResponse_({
          success: true,
          expiresAt: session.expiresAt,
          user: serializeSessionUser_(session.user)
        });
      case 'syncBundle':
        return handleSyncBundle_(session.user);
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
      case 'uploadPhoto':
        return withScriptLock_(function () {
          return handleUploadPhoto_(session.user, body);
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
          safeRefreshDerivedSheets_(getSpreadsheet_());
          return jsonResponse_({ success: true, result: fmtRes, message: 'Couleurs, onglets Maroc/France et tableau de bord mis à jour.' });
        });
      case 'upgradeSheet':
        if (session.user.role !== 'ADMIN') {
          return jsonResponse_({ success: false, code: 'FORBIDDEN', message: 'Mise à niveau réservée à l\'administrateur.' });
        }
        return withScriptLock_(function () {
          var upRes = upgradeLoyalisSheetV2();
          return jsonResponse_({ success: true, result: upRes, message: 'Classeur mis à niveau (100% EUR, Maroc/France, IDs propres, tableau de bord).' });
        });
      case 'refreshDashboard':
        if (session.user.role !== 'ADMIN') {
          return jsonResponse_({ success: false, code: 'FORBIDDEN', message: 'Action réservée à l\'administrateur.' });
        }
        return withScriptLock_(function () {
          var dRes = refreshDashboardAndCountrySheets();
          return jsonResponse_({ success: true, result: dRes, message: 'Onglets Maroc/France et tableau de bord actualisés.' });
        });
      case 'listGroupEligibleAccounts':
        return handleListGroupEligibleAccounts_(session.user);
      case 'listDeliveryGroups':
        return handleListDeliveryGroups_(session.user);
      case 'upsertDeliveryGroup':
        return withScriptLock_(function () {
          return handleUpsertDeliveryGroup_(session.user, body);
        });
      case 'sendDeliveryGroup':
        return withScriptLock_(function () {
          return handleSendDeliveryGroup_(session.user, body);
        });
      case 'deleteDeliveryGroup':
        return withScriptLock_(function () {
          return handleDeleteDeliveryGroup_(session.user, body);
        });
      case 'listDepartures':
        return handleListDepartures_(session.user);
      case 'upsertDeparture':
        return withScriptLock_(function () {
          return handleUpsertDeparture_(session.user, body);
        });
      case 'deleteDeparture':
        return withScriptLock_(function () {
          return handleDeleteDeparture_(session.user, body);
        });
      case 'listCarriers':
        return handleListCarriers_();
      case 'saveCarrier':
        return withScriptLock_(function () {
          return handleSaveCarrier_(session.user, body);
        });
      case 'listTransfers':
        return handleListTransfers_(session.user);
      case 'upsertTransfer':
        return withScriptLock_(function () {
          return handleUpsertTransfer_(session.user, body);
        });
      case 'deleteTransfer':
        return withScriptLock_(function () {
          return handleDeleteTransfer_(session.user, body);
        });
      case 'assignNationalTransfer':
        return withScriptLock_(function () {
          return handleAssignNationalTransferToVoucher_(session.user, body);
        });
      case 'cleanupExpiredPhotos':
        if (session.user.role !== 'ADMIN' && session.user.role !== 'SUPER_USER') {
          return jsonResponse_({
            success: false,
            code: 'FORBIDDEN',
            message: 'Action réservée à l\'administrateur ou au super utilisateur.'
          });
        }
        return withScriptLock_(function () {
          var cleanRes = cleanupExpiredVoucherPhotos_(getSpreadsheet_());
          return jsonResponse_({
            success: true,
            result: cleanRes,
            message: cleanRes.cleanedVouchers + ' bon(s) nettoyé(s) (7j livrés / 40j en attente-transit).'
          });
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

function serializeSessionUser_(user) {
  return {
    userId: user.userId,
    username: user.username,
    name: user.name,
    role: user.role,
    agencyCity: user.agencyCity,
    canDelete: user.role === 'ADMIN',
    canValidate: user.canValidate,
    canCreateGroup: Boolean(user.canCreateGroup),
    status: user.status,
    pinVersion: Number(user.pinVersion || 1)
  };
}

/**
 * Liste publique des comptes créés (pour l'écran de sélection de compte).
 * Ne divulgue JAMAIS le rôle, le hash du PIN ni la version du PIN.
 */
function handleListAccounts_() {
  var ss = getSpreadsheet_();
  syncSheetPinEdits_(ss);
  var sheet = ensureSheetWithHeaders_(ss, SHEET_USERS, USERS_HEADERS);
  var values = sheet.getDataRange().getValues();
  var accounts = [];

  for (var i = 1; i < values.length; i++) {
    var r = values[i];
    var userId = String(r[0] || '').trim();
    var fullName = String(r[2] || r[1] || '').trim();
    if (!userId && !fullName) continue;
    var status = parseUserStatus_(r[8]);
    if (status === 'SUSPENDU') continue; // Les comptes suspendus n'apparaissent plus dans le sélecteur
    accounts.push({
      userId: userId,
      fullName: fullName,
      agencyCity: String(r[5] || '').trim(),
      status: status
    });
  }

  return jsonResponse_({
    success: true,
    accounts: accounts
  });
}

/**
 * Inscription manuelle depuis l'application :
 * Nom + Lieu de l'agence + Code PIN (4 chiffres).
 * Enregistré dans UTILISATEURS avec le statut EN_ATTENTE jusqu'à validation
 * et attribution du rôle (ADMIN / SUPER_USER / USER) par l'administrateur sur Google Sheets.
 * Le code PIN (4 chiffres) est enregistré en colonne M ("Code PIN") pour consultation/modification
 * par l'administrateur sur le Sheet, et haché en colonne D pour l'authentification.
 */
function handleRegisterAccount_(body) {
  var fullName = String(body.fullName || body.name || '').trim();
  var agencyCity = String(body.agencyCity || body.city || '').trim();
  var pin = String(body.pin || '').trim();

  if (fullName.length < 2) {
    return jsonResponse_({
      success: false,
      code: 'VALIDATION_ERROR',
      message: 'Veuillez saisir votre nom complet (au moins 2 caractères).'
    });
  }
  if (agencyCity.length < 2) {
    return jsonResponse_({
      success: false,
      code: 'VALIDATION_ERROR',
      message: 'Veuillez saisir le lieu de votre agence.'
    });
  }
  if (!/^\d{4}$/.test(pin)) {
    return jsonResponse_({
      success: false,
      code: 'VALIDATION_ERROR',
      message: 'Le code PIN doit contenir exactement 4 chiffres.'
    });
  }

  var ss = getSpreadsheet_();
  syncSheetPinEdits_(ss);
  var sheet = ensureSheetWithHeaders_(ss, SHEET_USERS, USERS_HEADERS);
  ensureSheetDimensions_(sheet, 2, USERS_HEADERS.length);
  var values = sheet.getDataRange().getValues();

  var existingUsernames = {};
  for (var i = 1; i < values.length; i++) {
    var row = values[i];
    var rName = String(row[2] || '').trim().toLowerCase();
    var rCity = String(row[5] || '').trim().toLowerCase();
    var rUser = String(row[1] || '').trim().toLowerCase();
    if (rUser) existingUsernames[rUser] = true;
    if (rName === fullName.toLowerCase() && rCity === agencyCity.toLowerCase()) {
      return jsonResponse_({
        success: false,
        code: 'ACCOUNT_EXISTS',
        message: 'Un compte existe déjà pour ' + fullName + ' (' + agencyCity + '). Sélectionnez-le dans la liste.'
      });
    }
  }

  var username = buildCleanUsername_(fullName, agencyCity, existingUsernames);
  var userId = generateNextCleanUserId_(sheet, 'USER');
  var pinHash = hashPin_(pin);
  var nowIso = formatIsoNow_();

  sheet.appendRow([
    userId,
    username,
    fullName,
    pinHash,
    'USER',
    agencyCity,
    'NON',
    'OUI',
    'EN_ATTENTE',
    nowIso,
    '',
    1,
    pin,
    'NON'
  ]);
  var newRowIdx = sheet.getLastRow();
  sheet.getRange(newRowIdx, 4).setNumberFormat('@');
  sheet.getRange(newRowIdx, 13).setNumberFormat('@').setHorizontalAlignment('center');
  sheet.getRange(newRowIdx, 14).setHorizontalAlignment('center');

  appendHistory_(ss, {
    action: 'DEMANDE_COMPTE',
    trackingNumber: '',
    user: { userId: userId, name: fullName, role: 'USER' },
    oldVersion: 0,
    newVersion: 1,
    changedFields: 'Création compte en attente de validation',
    details: 'Nom: ' + fullName + ' | Identifiant: ' + username + ' | Agence: ' + agencyCity + ' | Statut: EN_ATTENTE',
    requestId: String(body.requestId || '').trim()
  });

  safeRefreshDerivedSheets_(ss);

  return jsonResponse_({
    success: true,
    message: 'Compte créé ! En attente de validation et d\'attribution du profil sur Google Sheets.',
    account: {
      userId: userId,
      fullName: fullName,
      agencyCity: agencyCity,
      status: 'EN_ATTENTE'
    }
  });
}

function handleLogin_(body) {
  var userIdInput = String(body.userId || '').trim();
  var username = String(body.username || '').trim();
  var pin = String(body.pin || '').trim();
  if ((!userIdInput && !username) || !/^\d{4}$/.test(pin)) {
    return jsonResponse_({
      success: false,
      code: 'INVALID_CREDENTIALS',
      message: 'Sélectionnez un compte et saisissez un code PIN à 4 chiffres.'
    });
  }

  var loginCache = null;
  try { loginCache = CacheService.getScriptCache(); } catch (ignoredCacheErr) {}
  var inputLockKey = 'LOGIN_FAIL_' + String(userIdInput || username).toLowerCase().replace(/[^a-z0-9_.-]/g, '_');
  if (loginCache) {
    var inputAttempts = Number(loginCache.get(inputLockKey) || 0) || 0;
    if (inputAttempts >= 5) {
      return jsonResponse_({
        success: false,
        code: 'RATE_LIMITED',
        message: 'Trop de tentatives. Compte temporairement bloqué pendant 15 minutes.'
      });
    }
  }

  var ss = getSpreadsheet_();
  syncSheetPinEdits_(ss);
  var sheet = ensureSheetWithHeaders_(ss, SHEET_USERS, USERS_HEADERS);
  var values = sheet.getDataRange().getValues();

  var matchedRowIndex = -1;
  var matchedUser = null;
  for (var i = 1; i < values.length; i++) {
    var row = values[i];
    var rowId = String(row[0] || '').trim().toLowerCase();
    var rowUn = String(row[1] || '').trim().toLowerCase();
    if ((userIdInput && rowId === userIdInput.toLowerCase()) ||
        (username && rowUn === username.toLowerCase())) {
      matchedRowIndex = i + 1;
      matchedUser = rowToUser_(row, values[0]);
      break;
    }
  }

  if (!matchedUser) {
    if (loginCache) {
      var nfAttempts = (Number(loginCache.get(inputLockKey) || 0) || 0) + 1;
      loginCache.put(inputLockKey, String(nfAttempts), 900);
    }
    return jsonResponse_({
      success: false,
      code: 'INVALID_CREDENTIALS',
      message: 'Compte introuvable.'
    });
  }

  var userLockKey = 'LOGIN_FAIL_' + String(matchedUser.userId || userIdInput || username).toLowerCase().replace(/[^a-z0-9_.-]/g, '_');
  if (loginCache && userLockKey !== inputLockKey) {
    var userAttempts = Number(loginCache.get(userLockKey) || 0) || 0;
    if (userAttempts >= 5) {
      return jsonResponse_({
        success: false,
        code: 'RATE_LIMITED',
        message: 'Trop de tentatives. Compte temporairement bloqué pendant 15 minutes.'
      });
    }
  }

  if (matchedUser.status === 'EN_ATTENTE') {
    return jsonResponse_({
      success: false,
      code: 'ACCOUNT_PENDING',
      message: 'Ce compte est en attente de validation par l\'administrateur sur Google Sheets.'
    });
  }

  if (matchedUser.status !== 'ACTIF') {
    return jsonResponse_({
      success: false,
      code: 'ACCOUNT_SUSPENDED',
      message: 'Votre compte a été suspendu par l\'administrateur.'
    });
  }

  if (!verifyPinHash_(pin, String(values[matchedRowIndex - 1][3] || ''))) {
    if (loginCache) {
      var failCount = Math.max(
        Number(loginCache.get(inputLockKey) || 0) || 0,
        Number(loginCache.get(userLockKey) || 0) || 0
      ) + 1;
      loginCache.put(inputLockKey, String(failCount), 900);
      if (userLockKey !== inputLockKey) {
        loginCache.put(userLockKey, String(failCount), 900);
      }
      if (failCount >= 5) {
        return jsonResponse_({
          success: false,
          code: 'RATE_LIMITED',
          message: 'Trop de tentatives. Compte temporairement bloqué pendant 15 minutes.'
        });
      }
    }
    return jsonResponse_({
      success: false,
      code: 'INVALID_CREDENTIALS',
      message: 'Code PIN incorrect.'
    });
  }

  if (loginCache) {
    loginCache.remove(inputLockKey);
    if (userLockKey !== inputLockKey) {
      loginCache.remove(userLockKey);
    }
  }

  var nowIso = formatIsoNow_();
  sheet.getRange(matchedRowIndex, 11).setValue(nowIso);

  var expiresAt = Date.now() + TOKEN_TTL_MS;
  var token = signToken_(matchedUser, expiresAt);

  return jsonResponse_({
    success: true,
    token: token,
    expiresAt: expiresAt,
    user: serializeSessionUser_(matchedUser)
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
    .replace(/[^a-z0-9]+/g, '.')
    .replace(/\.{2,}/g, '.')
    .replace(/^\.+|\.+$/g, '') || 'agent';
}

function isCleanUsername_(un) {
  if (!un) return false;
  if (un.indexOf('user.') === 0) return false;
  if (un.indexOf('_') !== -1) return false;
  return /^[a-z0-9]+(?:\.[a-z0-9]+)*$/.test(un);
}

function buildCleanUsername_(fullName, agencyCity, existingUsernames) {
  var existing = existingUsernames || {};
  var base = slugify_(fullName);
  if (!existing[base]) return base;
  var citySlug = slugify_(agencyCity);
  if (citySlug && citySlug !== 'agent') {
    var withCity = base + '.' + citySlug;
    if (!existing[withCity]) return withCity;
  }
  var n = 2;
  while (existing[base + n]) {
    n++;
  }
  return base + n;
}

function normalizeAgentToken_(raw) {
  return String(raw || '')
    .toLowerCase()
    .replace(/[àáâãäå]/g, 'a')
    .replace(/[èéêë]/g, 'e')
    .replace(/[ìíîï]/g, 'i')
    .replace(/[òóôõö]/g, 'o')
    .replace(/[ùúûü]/g, 'u')
    .replace(/[ç]/g, 'c')
    .replace(/\s+/g, ' ')
    .trim();
}

function doesValidatedByMatchUser_(validatedBy, user) {
  var raw = String(validatedBy || '').trim();
  if (!raw || !user) return false;
  var rawNorm = normalizeAgentToken_(raw);
  if (!rawNorm) return false;
  var base = raw.split('(')[0].split('•')[0].split(' - ')[0];
  var baseNorm = normalizeAgentToken_(base);
  var candidates = [
    normalizeAgentToken_(user.name),
    normalizeAgentToken_(user.username),
    normalizeAgentToken_(String(user.username || '').replace(/\./g, ' ')),
    normalizeAgentToken_(user.userId)
  ];
  for (var i = 0; i < candidates.length; i++) {
    var c = candidates[i];
    if (!c) continue;
    if (rawNorm === c || (baseNorm && baseNorm === c)) return true;
  }
  return false;
}

function shouldMaskVoucherAmountsForUser_(user, voucher) {
  if (!user || !voucher) return false;
  if (user.role !== 'USER') return false;
  var valBy = String(voucher.validatedBy || '').trim();
  var isAttributed;
  if (valBy) {
    isAttributed = doesValidatedByMatchUser_(valBy, user);
  } else {
    var vOwner = String(voucher.userId || '').trim().toLowerCase();
    var uId = String(user.userId || '').trim().toLowerCase();
    isAttributed = Boolean(vOwner && uId && vOwner === uId);
  }
  if (isAttributed) return false;
  var paySt = normalizeForMatch_(voucher.paymentStatus || '');
  return paySt === 'paye';
}

function stripItemStatusTags_(detail) {
  var str = String(detail || '');
  if (!str) return '';
  return str
    .replace(/\s*[\[\(]\s*(?:PENDING|LOADED|DELIVERED|EN_ATTENTE|EN_TRANSIT|ARRIVE_AGENCE|CHARGE|CHARGÉ|LIVRE|LIVRÉ|ANNULE|ANNULÉ)\s*[\]\)]\s*/gi, ' ')
    .replace(/(?:\s*[-–•:|]\s*|\s+)(?:PENDING|LOADED|DELIVERED)\s*$/gi, '')
    .replace(/\s{2,}/g, ' ')
    .replace(/\s*\|\s*\|\s*/g, ' | ')
    .replace(/^\s*[|\-–•]+\s*|\s*[|\-–•]+\s*$/g, '')
    .trim();
}

function cleanupItemStatusTagsInSheet_(sheet, colIdx0, startRow) {
  if (!sheet || colIdx0 < 0) return 0;
  var firstRow = startRow || 2;
  var lastRow = sheet.getLastRow();
  if (lastRow < firstRow) return 0;
  var numRows = lastRow - firstRow + 1;
  var range = sheet.getRange(firstRow, colIdx0 + 1, numRows, 1);
  var vals = range.getValues();
  var changed = 0;
  for (var i = 0; i < numRows; i++) {
    var orig = vals[i][0];
    if (orig === '' || orig === null || orig === undefined) continue;
    var origStr = String(orig);
    var cleaned = stripItemStatusTags_(origStr);
    if (cleaned !== origStr) {
      vals[i][0] = cleaned;
      changed++;
    }
  }
  if (changed > 0) {
    range.setValues(vals);
  }
  return changed;
}

function stripPricesFromDetailArticles_(detail) {
  var str = stripItemStatusTags_(detail);
  if (!str) return '';
  return str.replace(/\b\d+(?:[.,]\d+)?\s*(?:EUR|DH|DHS|MAD|€)\b/gi, '—');
}

function applyVoucherMaskingIfNeeded_(user, voucher) {
  if (!voucher) return voucher;
  if (shouldMaskVoucherAmountsForUser_(user, voucher)) {
    var copy = {};
    for (var k in voucher) {
      if (Object.prototype.hasOwnProperty.call(voucher, k)) copy[k] = voucher[k];
    }
    copy.totalPrice = 0;
    copy.advanceAmount = 0;
    copy.remainingAmount = 0;
    copy.externalCost = 0;
    copy.detailArticles = stripPricesFromDetailArticles_(copy.detailArticles);
    copy.amountsHidden = true;
    return copy;
  }
  voucher.amountsHidden = false;
  return voucher;
}

function handleListVouchers_(user) {
  var ss = getSpreadsheet_();
  var sheet = ensureSheetWithHeaders_(ss, SHEET_BONS, BONS_HEADERS);
  var layout = getBonsLayout_(sheet);
  var userNameMap = buildUserNameMap_(ss);
  var values = sheet.getDataRange().getValues();
  var result = [];
  var cleanedAnyRow = false;
  var nowIso = formatIsoNow_();
  var dirtyDetailCol = null;
  var dirtyUpdatedCol = null;
  var dirtyVersionCol = null;

  for (var i = 1; i < values.length; i++) {
    var row = values[i];
    var tracking = String(row[layout.tracking] || '').trim();
    if (!tracking) continue;
    if (isVoucherRowDeleted_(row, layout)) continue;

    if (layout.detailArticles >= 0) {
      var rawDetCell = String(row[layout.detailArticles] || '');
      var cleanDetCell = stripItemStatusTags_(rawDetCell);
      if (cleanDetCell !== rawDetCell) {
        if (!cleanedAnyRow && values.length > 1) {
          dirtyDetailCol = values.slice(1).map(function (r) { return [r[layout.detailArticles]]; });
          if (layout.updatedAt >= 0) {
            dirtyUpdatedCol = values.slice(1).map(function (r) { return [r[layout.updatedAt]]; });
          }
          if (layout.version >= 0) {
            dirtyVersionCol = values.slice(1).map(function (r) { return [r[layout.version]]; });
          }
        }
        row[layout.detailArticles] = cleanDetCell;
        dirtyDetailCol[i - 1] = [cleanDetCell];
        if (layout.updatedAt >= 0) {
          row[layout.updatedAt] = nowIso;
          dirtyUpdatedCol[i - 1] = [nowIso];
        }
        if (layout.version >= 0) {
          var bumpedVer = (Number(row[layout.version]) || 1) + 1;
          row[layout.version] = bumpedVer;
          dirtyVersionCol[i - 1] = [bumpedVer];
        }
        cleanedAnyRow = true;
      }
    }

    var voucher = rowToVoucher_(row, layout);
    voucher.createdByName = userNameMap[voucher.userId] || voucher.validatedBy || voucher.userId || '';
    voucher = applyVoucherMaskingIfNeeded_(user, voucher);
    result.push(voucher);
  }

  if (cleanedAnyRow) {
    var numDataRows = values.length - 1;
    sheet.getRange(2, layout.detailArticles + 1, numDataRows, 1).setValues(dirtyDetailCol);
    if (layout.updatedAt >= 0 && dirtyUpdatedCol) {
      sheet.getRange(2, layout.updatedAt + 1, numDataRows, 1).setValues(dirtyUpdatedCol);
    }
    if (layout.version >= 0 && dirtyVersionCol) {
      sheet.getRange(2, layout.version + 1, numDataRows, 1).setValues(dirtyVersionCol);
    }
    try {
      var marocSheet = ss.getSheetByName(SHEET_BONS_MAROC);
      if (marocSheet) cleanupItemStatusTagsInSheet_(marocSheet, 30, 3);
      var franceSheet = ss.getSheetByName(SHEET_BONS_FRANCE);
      if (franceSheet) cleanupItemStatusTagsInSheet_(franceSheet, 30, 3);
    } catch (ignoreMirrorClean) {}
  }

  return jsonResponse_({
    success: true,
    vouchers: result,
    user: user ? serializeSessionUser_(user) : null
  });
}

function handleSyncBundle_(user) {
  var ss = getSpreadsheet_();
  var userNameMap = buildUserNameMap_(ss);

  // 1. Bons (lecture unique sans réécriture de mise en forme)
  var vouchers = [];
  var bonsSheet = ss.getSheetByName(SHEET_BONS);
  if (bonsSheet && bonsSheet.getLastRow() >= 2) {
    var layout = getBonsLayout_(bonsSheet);
    var bValues = bonsSheet.getDataRange().getValues();
    for (var i = 1; i < bValues.length; i++) {
      var row = bValues[i];
      var tracking = layout.tracking >= 0 ? String(row[layout.tracking] || '').trim() : '';
      if (!tracking) continue;
      if (isVoucherRowDeleted_(row, layout)) continue;
      var voucher = rowToVoucher_(row, layout);
      voucher.createdByName = userNameMap[voucher.userId] || voucher.validatedBy || voucher.userId || '';
      voucher = applyVoucherMaskingIfNeeded_(user, voucher);
      vouchers.push(voucher);
    }
  }

  // 2. Transporteurs (lecture unique)
  var carriers = [];
  var carriersSheet = ss.getSheetByName(SHEET_TRANSPORTEURS);
  if (carriersSheet && carriersSheet.getLastRow() >= 2) {
    var cValues = carriersSheet.getDataRange().getValues();
    var cByKey = {};
    for (var ci = 1; ci < cValues.length; ci++) {
      var cName = String(cValues[ci][0] || '').trim();
      if (!cName) continue;
      var cKey = normalizeForMatch_(cName);
      if (cByKey[cKey]) continue;
      cByKey[cKey] = true;
      carriers.push({
        name: cName,
        phone: String(cValues[ci][1] || '').trim(),
        updatedAt: String(cValues[ci][9] || cValues[ci][8] || '')
      });
    }
  }

  // 3. Départs (lecture unique)
  var departures = [];
  var depSheet = ss.getSheetByName(SHEET_DEPARTS);
  if (depSheet && depSheet.getLastRow() >= 2) {
    migrateDepartsSheetIfNeeded_(depSheet);
    var dValues = depSheet.getDataRange().getValues();
    for (var di = 1; di < dValues.length; di++) {
      var dep = rowToDepartureObj_(dValues[di]);
      if (!dep.id) continue;
      departures.push(dep);
    }
  }

  // 4. Groupes de livraison (lecture unique sans verrou)
  var deliveryGroups = [];
  var grpSheet = ss.getSheetByName(SHEET_GROUPES);
  if (grpSheet && grpSheet.getLastRow() >= 2) {
    var gValues = grpSheet.getDataRange().getValues();
    var actorId = String((user && user.userId) || '').trim().toLowerCase();
    for (var gi = 1; gi < gValues.length; gi++) {
      var g = rowToGroupObj_(gValues[gi]);
      if (!g.id || g.deleted) continue;
      if (g.ownerUserId.toLowerCase() === actorId || g.sharedToUserId.toLowerCase() === actorId) {
        deliveryGroups.push(g);
      }
    }
  }

  // 5. Transferts externes nationaux (lecture unique)
  var transfers = [];
  var trfSheet = ss.getSheetByName(SHEET_TRANSFERTS);
  if (trfSheet && trfSheet.getLastRow() >= 2) {
    var tValues = trfSheet.getDataRange().getValues();
    for (var ti = 1; ti < tValues.length; ti++) {
      var trf = rowToTransferObj_(tValues[ti]);
      if (!trf.id) continue;
      transfers.push(trf);
    }
  }

  return jsonResponse_({
    success: true,
    vouchers: vouchers,
    carriers: carriers,
    departures: departures,
    deliveryGroups: deliveryGroups,
    transfers: transfers,
    user: user ? serializeSessionUser_(user) : null
  });
}

function handleCreateVoucher_(user, body) {
  var requestId = String(body.requestId || '').trim();
  var input = body.voucher || {};
  var tracking = normalizeTrackingNumber_(input.trackingNumber);
  if (!tracking) {
    return jsonResponse_({ success: false, code: 'VALIDATION_ERROR', message: 'N° Suivi obligatoire.' });
  }
  input.trackingNumber = tracking;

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
  var normalizedInput = normalizeVoucherInput_(input);
  var existing = findVoucherRowByTracking_(bonsSheet, tracking, layout);
  if (existing) {
    var existingObj = existing.voucher || {};
    var sameDate = String(existingObj.date || '').trim() === String(normalizedInput.date || '').trim();
    var sameSender = String(existingObj.senderName || '').trim().toLowerCase() === String(normalizedInput.senderName || '').trim().toLowerCase();
    var sameRecipient = String(existingObj.recipientName || '').trim().toLowerCase() === String(normalizedInput.recipientName || '').trim().toLowerCase();
    var existingPrice = Number(existingObj.totalPrice || 0);
    var inputPrice = Number(normalizedInput.totalPrice || 0);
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
  var voucherObj = normalizedInput;
  voucherObj.userId = user.userId; // Toujours imposé côté serveur
  if (!String(voucherObj.validatedBy || '').trim()) {
    voucherObj.validatedBy = String(user.name || user.username || user.userId || '').trim();
  }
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
    details: 'Prix: ' + voucherObj.totalPrice + ' € | Colis: ' + voucherObj.totalColis + (voucherObj.pickupCin ? ' | CIN Retrait: ' + voucherObj.pickupCin : ''),
    requestId: requestId
  });
  if (voucherObj.isExternalTransport && voucherObj.externalCarrierName) {
    try { ensureCarrierSaved_(ss, voucherObj.externalCarrierName, voucherObj.externalCarrierPhone || ''); } catch (ignoredCarrier) {}
  }
  markRequestProcessed_(requestId);
  try { attachVoucherToOpenDeparture_(ss, voucherObj); } catch (ignoredAttach) {}
  safeRefreshDerivedSheets_(ss);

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
  var originalTracking = normalizeTrackingNumber_(body.originalTrackingNumber || input.trackingNumber);
  var newTracking = normalizeTrackingNumber_(input.trackingNumber || originalTracking);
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

  // Restriction v3.0 : un profil USER ne peut modifier les détails complets que de SES propres bons.
  // En revanche, TOUS les profils (y compris USER) peuvent mettre à jour le STATUT et la CIN Retrait (facultative)
  // de n'importe quel bon. Pour ajouter un transport national, utiliser assignNationalTransfer.
  var actorRole = String((user && user.role) || 'USER').trim().toUpperCase();
  var existingOwnerId = String(existing.userId || '').trim().toLowerCase();
  var actorUserId = String((user && user.userId) || '').trim().toLowerCase();
  var isNonOwnerUser = (actorRole === 'USER' && existingOwnerId && existingOwnerId !== actorUserId);
  var candidateInput = normalizeVoucherInput_(input);
  var wasMaskedForUser = shouldMaskVoucherAmountsForUser_(user, existing);
  if (isNonOwnerUser) {
    if (hasNonStatusCinVoucherChanges_(existing, candidateInput, wasMaskedForUser, originalTracking, newTracking)) {
      return jsonResponse_({
        success: false,
        code: 'FORBIDDEN',
        message: 'Accès refusé : un profil USER peut mettre à jour le Statut et la CIN Retrait, mais ne peut pas modifier les autres informations du bon d\'un autre utilisateur.'
      });
    }
  }

  // Si le N° Suivi est renommé, vérifier qu'il n'entre pas en collision
  if (trackingMatchKey_(newTracking) !== trackingMatchKey_(originalTracking)) {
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
      serverVoucher: applyVoucherMaskingIfNeeded_(user, existing)
    });
  }

  var nowIso = formatIsoNow_();
  var updated;
  if (isNonOwnerUser) {
    // Protection stricte serveur : seuls status et pickupCin sont appliqués sur le bon existant
    updated = Object.assign({}, existing);
    updated.status = candidateInput.status || existing.status;
    updated.pickupCin = String(candidateInput.pickupCin || '').trim().toUpperCase();
    updated.trackingNumber = existing.trackingNumber;
  } else {
    updated = candidateInput;
    updated.trackingNumber = newTracking;
    // Préserver les URLs Google Drive existantes si le client n'envoie pas d'URLs distantes
    updated.bonReelPhotoUri = mergePhotoUrlValue_(updated.bonReelPhotoUri, existing.bonReelPhotoUri);
    updated.casePhotosJson = mergeCasePhotosJson_(updated.casePhotosJson, existing.casePhotosJson);
    // Protection serveur : un USER ne peut ni voir ni écraser les prix d'un bon PAYÉ d'un autre utilisateur
    if (wasMaskedForUser) {
      updated.totalPrice = existing.totalPrice;
      updated.advanceAmount = existing.advanceAmount;
      updated.remainingAmount = existing.remainingAmount;
      updated.externalCost = existing.externalCost;
      updated.paymentStatus = existing.paymentStatus;
      updated.paymentMethod = existing.paymentMethod;
      updated.detailArticles = existing.detailArticles;
    }
    // Seul ADMIN ou agent ayant canValidate peut marquer Validé Direction
    if (!user.canValidate && user.role !== 'ADMIN') {
      updated.isValidated = existing.isValidated;
      updated.validatedBy = existing.validatedBy;
    }
  }
  // Conserver strictement le créateur d'origine (repli sur l'historique CREATION si la cellule était vide)
  updated.userId = String(existing.userId || '').trim() || findCreatorUserIdFromHistory_(ss, originalTracking) || '';
  updated.createdAt = existing.createdAt || nowIso;
  updated.updatedAt = nowIso;
  updated.updatedByUserId = user.userId;
  updated.version = Number(existing.version || 1) + 1;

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
    details: 'Statut: ' + updated.status + ' | Paiement: ' + updated.paymentStatus + (wasMaskedForUser ? '' : (' | Prix: ' + updated.totalPrice + ' €')) + (updated.pickupCin ? ' | CIN Retrait: ' + updated.pickupCin : ''),
    requestId: requestId
  });
  if (updated.isExternalTransport && updated.externalCarrierName) {
    try { ensureCarrierSaved_(ss, updated.externalCarrierName, updated.externalCarrierPhone || ''); } catch (ignoredCarrier2) {}
  }
  markRequestProcessed_(requestId);
  safeRefreshDerivedSheets_(ss);

  var userNameMap = buildUserNameMap_(ss);
  updated.createdByName = userNameMap[updated.userId] || existing.validatedBy || updated.userId || '';
  return jsonResponse_({
    success: true,
    message: 'Bon mis à jour (v' + updated.version + ').',
    voucher: applyVoucherMaskingIfNeeded_(user, updated)
  });
}

function handleDeleteVoucher_(user, body) {
  var requestId = String(body.requestId || '').trim();
  var tracking = normalizeTrackingNumber_(body.trackingNumber);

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

  // Seul ADMIN peut supprimer tout bon ; SUPER_USER et USER uniquement leurs propres bons
  if (user.role !== 'ADMIN') {
    var delOwner = String(found.voucher.userId || '').trim().toLowerCase();
    var delActor = String(user.userId || '').trim().toLowerCase();
    if (!delOwner || delOwner !== delActor) {
      return jsonResponse_({
        success: false,
        code: 'FORBIDDEN',
        message: 'Accès refusé : vous ne pouvez supprimer que vos propres bons.'
      });
    }
  }

  // Conservation intégrale de la ligne dans BONS : TOUTE LA LIGNE est colorée en ROUGE
  // pour permettre à l'Admin de voir immédiatement tout ce qui a été supprimé.
  var remarksIdx = layout.remarks >= 0 ? layout.remarks : 23;
  var existingRemark = String(found.rawRow[remarksIdx] || '').trim();
  var deletedTag = '[SUPPRIMÉ par ' + user.name + ' le ' + nowIso + ']';
  var newRemark = existingRemark ? (deletedTag + ' ' + existingRemark) : deletedTag;

  if (layout.remarks >= 0) bonsSheet.getRange(found.rowIndex, layout.remarks + 1).setValue(newRemark);
  if (layout.updatedAt >= 0) bonsSheet.getRange(found.rowIndex, layout.updatedAt + 1).setValue(nowIso);
  if (layout.updatedByUserId >= 0) bonsSheet.getRange(found.rowIndex, layout.updatedByUserId + 1).setValue(user.userId);
  if (layout.version >= 0) bonsSheet.getRange(found.rowIndex, layout.version + 1).setValue(oldVersion + 1);

  var fullWidth = Math.max(layout.width, bonsSheet.getLastColumn(), BONS_HEADERS.length);
  bonsSheet.getRange(found.rowIndex, 1, 1, fullWidth)
    .setBackground('#D32F2F')
    .setFontColor('#FFFFFF')
    .setFontWeight('bold')
    .setFontLine('line-through');

  appendHistory_(ss, {
    action: user.role === 'ADMIN' ? 'SUPPRESSION' : 'SUPPRESSION_UTILISATEUR',
    trackingNumber: tracking,
    user: user,
    oldVersion: oldVersion,
    newVersion: oldVersion + 1,
    changedFields: 'Bon supprimé sur l\'application (ligne entière en rouge dans BONS)',
    details: 'Créé Le: ' + found.voucher.createdAt + ' | Supprimé par ' + user.name + ' (' + user.userId + ' / ' + user.role + ') — Ligne conservée en ROUGE',
    requestId: requestId
  });
  markRequestProcessed_(requestId);
  safeRefreshDerivedSheets_(ss);

  return jsonResponse_({
    success: true,
    softDeleted: true,
    message: 'Bon #' + tracking + ' supprimé de l\'application et marqué en rouge sur Google Sheets.'
  });
}

// ============================================================================
// UPLOAD PHOTOS VERS GOOGLE DRIVE (Partage par lien — lecture directe Coil)
// ============================================================================

function isRemoteHttpUrl_(val) {
  var s = String(val || '').trim();
  return s.indexOf('https://') === 0 || s.indexOf('http://') === 0;
}

function mergePhotoUrlValue_(incoming, existing) {
  var inc = String(incoming || '').trim();
  if (isRemoteHttpUrl_(inc)) return inc;
  var ex = String(existing || '').trim();
  return isRemoteHttpUrl_(ex) ? ex : '';
}

function parseUrlArrayJson_(raw) {
  try {
    var parsed = JSON.parse(String(raw || '[]'));
    if (Array.isArray(parsed)) {
      var out = [];
      for (var i = 0; i < parsed.length; i++) {
        var u = String(parsed[i] || '').trim();
        if (isRemoteHttpUrl_(u) && out.indexOf(u) === -1) out.push(u);
      }
      return out;
    }
  } catch (ignored) {}
  return [];
}

function mergeCasePhotosJson_(incoming, existing) {
  var merged = parseUrlArrayJson_(existing);
  var incList = parseUrlArrayJson_(incoming);
  for (var i = 0; i < incList.length; i++) {
    if (merged.indexOf(incList[i]) === -1) merged.push(incList[i]);
  }
  return JSON.stringify(merged);
}

function getOrCreateChildFolder_(parentFolder, name) {
  var iter = parentFolder.getFoldersByName(name);
  if (iter && iter.hasNext()) {
    return iter.next();
  }
  return parentFolder.createFolder(name);
}

function handleUploadPhoto_(user, body) {
  var tracking = normalizeTrackingNumber_(body.trackingNumber);
  var photoType = String(body.photoType || 'COLIS').trim().toUpperCase();
  var fileNameRaw = String(body.fileName || (photoType.toLowerCase() + '_' + Date.now() + '.jpg')).trim();
  var base64Data = String(body.base64Data || '').trim();

  if (!tracking) {
    return jsonResponse_({ success: false, code: 'VALIDATION_ERROR', message: 'N° Suivi requis pour enregistrer la photo.' });
  }
  if (!base64Data) {
    return jsonResponse_({ success: false, code: 'VALIDATION_ERROR', message: 'Données image manquantes.' });
  }

  // Nettoyer un éventuel préfixe data:image/jpeg;base64,
  var commaIdx = base64Data.indexOf(',');
  if (commaIdx !== -1 && base64Data.indexOf('base64') !== -1) {
    base64Data = base64Data.substring(commaIdx + 1);
  }
  base64Data = base64Data.replace(/\s+/g, '');
  if (!base64Data) {
    return jsonResponse_({ success: false, code: 'VALIDATION_ERROR', message: 'Données image manquantes.' });
  }
  if (base64Data.length > 14000000) {
    return jsonResponse_({ success: false, code: 'VALIDATION_ERROR', message: 'Image trop volumineuse (max 10 Mo).' });
  }

  var decodedBytes;
  try {
    decodedBytes = Utilities.base64Decode(base64Data);
  } catch (decodeErr) {
    return jsonResponse_({ success: false, code: 'VALIDATION_ERROR', message: 'Données image base64 invalides.' });
  }
  var isJpeg = decodedBytes && decodedBytes.length >= 3 &&
    (decodedBytes[0] & 0xFF) === 0xFF &&
    (decodedBytes[1] & 0xFF) === 0xD8 &&
    (decodedBytes[2] & 0xFF) === 0xFF;
  var isPng = decodedBytes && decodedBytes.length >= 4 &&
    (decodedBytes[0] & 0xFF) === 0x89 &&
    (decodedBytes[1] & 0xFF) === 0x50 &&
    (decodedBytes[2] & 0xFF) === 0x4E &&
    (decodedBytes[3] & 0xFF) === 0x47;
  if (!isJpeg && !isPng) {
    return jsonResponse_({ success: false, code: 'VALIDATION_ERROR', message: 'Format image non autorisé (JPEG ou PNG uniquement).' });
  }

  var ss = getSpreadsheet_();
  var bonsSheet = ensureSheetWithHeaders_(ss, SHEET_BONS, BONS_HEADERS);
  var layout = getBonsLayout_(bonsSheet);
  if (layout.bonReelPhotoUri < 0 || layout.casePhotosJson < 0) {
    migrateBonsSheetSchema_(ss);
    layout = getBonsLayout_(bonsSheet);
  }

  var found = findVoucherRowByTracking_(bonsSheet, tracking, layout);
  if (!found) {
    return jsonResponse_({
      success: false,
      code: 'NOT_FOUND',
      message: 'Bon #' + tracking + ' introuvable sur Google Sheets. Synchronisez le bon d\'abord.'
    });
  }

  var safeFolderName = tracking.replace(/[^a-zA-Z0-9_-]/g, '_') || 'bon';
  var safeFileName = fileNameRaw.replace(/[^a-zA-Z0-9._-]/g, '_') || ('photo_' + Date.now() + (isPng ? '.png' : '.jpg'));
  if (!/\.jpe?g$|\.png$/i.test(safeFileName)) safeFileName += (isPng ? '.png' : '.jpg');

  var rootFolder = getOrCreateChildFolder_(DriveApp.getRootFolder(), DRIVE_PHOTOS_FOLDER_NAME);
  var voucherFolder = getOrCreateChildFolder_(rootFolder, safeFolderName);
  var mimeType = isPng ? 'image/png' : 'image/jpeg';
  var blob = Utilities.newBlob(decodedBytes, mimeType, safeFileName);
  var file = voucherFolder.createFile(blob);
  file.setSharing(DriveApp.Access.ANYONE_WITH_LINK, DriveApp.Permission.VIEW);

  var photoUrl = 'https://lh3.googleusercontent.com/d/' + file.getId();
  var existing = found.voucher;
  var newBonReel = existing.bonReelPhotoUri || '';
  var newCaseList = parseUrlArrayJson_(existing.casePhotosJson);

  if (photoType === 'BON_REEL') {
    newBonReel = photoUrl;
    if (layout.bonReelPhotoUri >= 0) {
      bonsSheet.getRange(found.rowIndex, layout.bonReelPhotoUri + 1).setNumberFormat('@').setValue(newBonReel);
    }
  } else {
    if (newCaseList.indexOf(photoUrl) === -1) newCaseList.push(photoUrl);
    if (layout.casePhotosJson >= 0) {
      bonsSheet.getRange(found.rowIndex, layout.casePhotosJson + 1).setNumberFormat('@').setValue(JSON.stringify(newCaseList));
    }
  }

  var nowIso = formatIsoNow_();
  if (layout.updatedAt >= 0) bonsSheet.getRange(found.rowIndex, layout.updatedAt + 1).setValue(nowIso);
  if (layout.updatedByUserId >= 0) bonsSheet.getRange(found.rowIndex, layout.updatedByUserId + 1).setValue(user.userId);

  return jsonResponse_({
    success: true,
    photoUrl: photoUrl,
    photoType: photoType,
    trackingNumber: tracking,
    bonReelPhotoUri: newBonReel,
    casePhotosJson: JSON.stringify(newCaseList)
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
      trackingNumber: normalizeTrackingNumber_(row[2]),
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
    ensureSheetDimensions_(sheet, 2, headers.length);
    sheet.getRange(1, 1, 1, headers.length).setValues([headers]);
    sheet.setFrozenRows(1);
  } else if (sheet.getLastRow() === 0) {
    ensureSheetDimensions_(sheet, 2, headers.length);
    sheet.getRange(1, 1, 1, headers.length).setValues([headers]);
    sheet.setFrozenRows(1);
  } else {
    ensureSheetDimensions_(sheet, 2, headers.length);
    if (name === SHEET_USERS && sheet.getLastRow() >= 1) {
      try {
        var hdrCell = sheet.getRange(1, 14);
        var hdrVal = String(hdrCell.getValue() || '').trim();
        if (!hdrVal) {
          hdrCell.setValue('Création de Groupe')
            .setBackground('#1E3A8A')
            .setFontColor('#FFFFFF')
            .setFontWeight('bold')
            .setHorizontalAlignment('center')
            .setVerticalAlignment('middle');
          var yesNo = SpreadsheetApp.newDataValidation().requireValueInList(['OUI', 'NON'], true).setAllowInvalid(false).build();
          var mRows = Math.max(sheet.getMaxRows() - 1, 1);
          sheet.getRange(2, 14, mRows, 1).setDataValidation(yesNo).setHorizontalAlignment('center');
          sheet.setColumnWidth(14, 146);
        }
      } catch (ignoredUsersCol) {}
    } else if (name === SHEET_DEPARTS && sheet.getLastRow() >= 1) {
      migrateDepartsSheetIfNeeded_(sheet);
    }
  }
  return sheet;
}

function getBonsLayout_(sheet) {
  var lastCol = Math.min(Math.max(sheet.getLastColumn(), BONS_HEADERS.length), sheet.getMaxColumns());
  var rawHeaders = sheet.getLastRow() >= 1 && lastCol >= 1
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
    currency: findIdx(['Devise', 'Currency'], 17),
    paymentStatus: findIdx(['Statut Paiement'], 18),
    paymentMethod: findIdx(['Mode Règlement', 'Mode Paiement'], 19),
    status: findIdx(['Statut Acheminement', 'Statut'], 20),
    isValidated: findIdx(['Validé Direction'], 21),
    validatedBy: findIdx(['Validé Par'], 22),
    remarks: findIdx(['Remarque / Consigne', 'Remarque'], 23),
    retrievalCode: findIdx(['Code Retrait'], 24),
    pickupCin: findIdx(['CIN Retrait', 'Retrait CIN'], 25),
    isExternalTransport: findIdx(['Transport Externe'], 26),
    externalCarrierName: findIdx(['Transporteur Externe'], 27),
    externalCarrierVoucherRef: findIdx(['Réf Bon Externe'], 28),
    externalCost: findIdx(['Coût Sous-Traitance (€)', 'Coût Sous-Traitance (DH)', 'Coût'], 29),
    detailArticles: findIdx(['Détail Articles', 'Articles'], 30),
    userId: (function () {
      var exactCandidates = ['User ID', 'Créé Par (User ID)', 'Créé Par', 'Owner ID'];
      for (var n = 0; n < exactCandidates.length; n++) {
        var target = normalizeForMatch_(exactCandidates[n]);
        for (var c = 0; c < normalized.length; c++) {
          if (normalized[c] === target) return c;
        }
      }
      return findIdxExcluding('User ID', 'Modifi', 31);
    })(),
    createdAt: findIdx(['Créé Le'], 32),
    updatedAt: findIdx(['Modifié Le'], 33),
    updatedByUserId: findIdx(['Modifié Par (User ID)', 'Modifié Par'], 34),
    version: findIdx(['Version'], 35),
    bonReelPhotoUri: findIdx(['Photo Bon Réel', 'Photo Bon'], 36),
    casePhotosJson: findIdx(['Photos Colis', 'Photo Colis'], 37),
    nationalTransferId: findIdx(['Transfert National ID', 'Code Transfert National'], 38),
    nationalCarrierName: findIdx(['Transporteur National', 'Transport National'], 39),
    nationalTransferCost: findIdx(['Coût Transfert National (€)', 'Cout Transfert National'], 40),
    nationalDestinationCity: findIdx(['Destination Transfert National', 'Ville Transfert National'], 41)
  };
}

function getCreatorMapFromHistory_(ss) {
  var map = {};
  try {
    var histSheet = ss.getSheetByName(SHEET_HISTORY);
    if (!histSheet || histSheet.getLastRow() < 2) return map;
    var migrationMap = {};
    try {
      var rawMig = PropertiesService.getScriptProperties().getProperty('USER_ID_MIGRATION_MAP');
      if (rawMig) migrationMap = JSON.parse(rawMig) || {};
    } catch (ignoredMig) {}
    var hVals = histSheet.getRange(2, 1, histSheet.getLastRow() - 1, 4).getValues();
    for (var i = 0; i < hVals.length; i++) {
      var action = normalizeForMatch_(hVals[i][1] || '');
      if (action !== 'creation') continue;
      var trackingKey = trackingMatchKey_(hVals[i][2]);
      var rawUid = String(hVals[i][3] || '').trim();
      if (!trackingKey || !rawUid) continue;
      var resolvedUid = migrationMap[rawUid] ? String(migrationMap[rawUid]).trim() : rawUid;
      if (!map[trackingKey] && resolvedUid) {
        map[trackingKey] = resolvedUid;
      }
    }
  } catch (err) {
    Logger.log('getCreatorMapFromHistory_ warning: ' + err);
  }
  return map;
}

function findCreatorUserIdFromHistory_(ss, trackingNumber) {
  var key = trackingMatchKey_(trackingNumber);
  if (!key) return '';
  var map = getCreatorMapFromHistory_(ss);
  return map[key] || '';
}

function repairVoucherOwnersFromHistory_(ss) {
  var repaired = 0;
  try {
    var bonsSheet = ss.getSheetByName(SHEET_BONS);
    if (!bonsSheet || bonsSheet.getLastRow() < 2) return { repaired: 0 };
    var creatorMap = getCreatorMapFromHistory_(ss);
    var layout = getBonsLayout_(bonsSheet);
    if (layout.tracking < 0 || layout.userId < 0 || layout.userId === layout.updatedByUserId) {
      return { repaired: 0 };
    }
    var count = bonsSheet.getLastRow() - 1;
    var trkVals = bonsSheet.getRange(2, layout.tracking + 1, count, 1).getValues();
    var uidRange = bonsSheet.getRange(2, layout.userId + 1, count, 1);
    var uidVals = uidRange.getValues();
    var changed = false;
    for (var i = 0; i < count; i++) {
      var tKey = trackingMatchKey_(trkVals[i][0]);
      if (!tKey || !creatorMap[tKey]) continue;
      var currentUid = String(uidVals[i][0] || '').trim();
      var trueCreator = creatorMap[tKey];
      if (currentUid !== trueCreator) {
        uidVals[i][0] = trueCreator;
        changed = true;
        repaired++;
      }
    }
    if (changed) {
      uidRange.setNumberFormat('@').setValues(uidVals);
    }
  } catch (err) {
    Logger.log('repairVoucherOwnersFromHistory_ warning: ' + err);
  }
  return { repaired: repaired };
}

function formatTextColumns_(sheet, rowIndex, layout) {
  // Préserve les zéros initiaux et lettres sur N° Suivi, Date, Heure, Téléphones, CIN Retrait, Code Retrait, Photos
  var indices = [
    layout.tracking, layout.date, layout.heureCreation, layout.senderCin,
    layout.senderPhone, layout.recipientPhone, layout.retrievalCode, layout.pickupCin,
    layout.externalCarrierVoucherRef, layout.userId, layout.createdAt, layout.updatedAt,
    layout.updatedByUserId, layout.bonReelPhotoUri, layout.casePhotosJson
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
  var remarksIdx = (layout && layout.remarks >= 0) ? layout.remarks : 23;
  var rem = String(row && row.length > remarksIdx ? row[remarksIdx] : '').trim().toUpperCase();
  return rem.indexOf('[SUPPRIMÉ') === 0 || rem.indexOf('[SUPPRIME') === 0;
}

function findVoucherRowByTracking_(sheet, tracking, layout) {
  var activeLayout = layout || getBonsLayout_(sheet);
  var target = trackingMatchKey_(tracking);
  if (!target) return null;
  var values = sheet.getDataRange().getValues();
  for (var i = values.length - 1; i >= 1; i--) {
    var rowTracking = trackingMatchKey_(values[i][activeLayout.tracking]);
    if (rowTracking && rowTracking === target && !isVoucherRowDeleted_(values[i], activeLayout)) {
      return { rowIndex: i + 1, voucher: rowToVoucher_(values[i], activeLayout), rawRow: values[i] };
    }
  }
  return null;
}

function normalizeVoucherInput_(v) {
  var rawCurrency = String(v.currency || '').trim().toUpperCase();
  var isLegacyDh = (rawCurrency === 'DH' || rawCurrency === 'DHS' || rawCurrency === 'MAD');
  var divisor = isLegacyDh ? 10 : 1;

  var rawTotal = roundCurrency_(parseMoneySafe_(v.totalPrice || 0) / divisor);
  var rawAdv = roundCurrency_(parseMoneySafe_(v.advanceAmount || 0) / divisor);
  var rawRem = (typeof v.remainingAmount === 'number')
    ? roundCurrency_(v.remainingAmount / divisor)
    : roundCurrency_(Math.max(0, rawTotal - rawAdv));
  var fin = reconcileVoucherFinancials_(rawTotal, rawAdv, v.paymentStatus || 'NON_PAYE', rawRem, false);
  var totalPrice = fin.totalPrice;
  var advanceAmount = fin.advanceAmount;
  var remaining = fin.remainingAmount;
  var isExt = toBool_(v.isExternalTransport);
  var externalCost = isExt ? roundCurrency_(parseMoneySafe_(v.externalCost || 0) / divisor) : 0;
  var detailArticles = stripItemStatusTags_(String(v.detailArticles || '').trim());
  if (isLegacyDh) {
    detailArticles = convertDetailArticlesDhToEuro_(detailArticles);
  } else {
    detailArticles = detailArticles.replace(/(\d+(?:[.,]\d+)?)\s*(DH|DHS|MAD)\b/gi, function(_, numStr) {
      var val = parseFloat(String(numStr).replace(',', '.'));
      return isFinite(val) ? (roundCurrency_(val / 10) + 'EUR') : (numStr + 'EUR');
    });
  }
  detailArticles = stripItemStatusTags_(detailArticles);

  return {
    trackingNumber: normalizeTrackingNumber_(v.trackingNumber),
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
    currency: 'EUR',
    advanceAmount: advanceAmount,
    remainingAmount: remaining,
    paymentStatus: fin.paymentStatus,
    paymentMethod: String(v.paymentMethod || 'ESPECES').trim(),
    status: normalizeVoucherStatus_(v.status || 'EN_ATTENTE'),
    isValidated: toBool_(v.isValidated),
    validatedBy: String(v.validatedBy || '').trim(),
    remarks: String(v.remarks || '').trim(),
    retrievalCode: String(v.retrievalCode || '').trim(),
    pickupCin: String(v.pickupCin || '').trim().toUpperCase(),
    isExternalTransport: isExt,
    externalCarrierName: isExt ? String(v.externalCarrierName || '').trim() : '',
    externalCarrierVoucherRef: isExt ? String(v.externalCarrierVoucherRef || '').trim() : '',
    externalCost: externalCost,
    detailArticles: detailArticles,
    userId: String(v.userId || '').trim(),
    createdAt: String(v.createdAt || '').trim(),
    updatedAt: String(v.updatedAt || '').trim(),
    updatedByUserId: String(v.updatedByUserId || '').trim(),
    version: Math.max(1, Number(v.version || 1)),
    bonReelPhotoUri: isRemoteHttpUrl_(v.bonReelPhotoUri) ? String(v.bonReelPhotoUri).trim() : '',
    casePhotosJson: JSON.stringify(parseUrlArrayJson_(v.casePhotosJson)),
    nationalTransferId: String(v.nationalTransferId || '').trim().toUpperCase(),
    nationalCarrierName: String(v.nationalCarrierName || '').trim(),
    nationalTransferCost: roundCurrency_(Math.max(0, parseMoneySafe_(v.nationalTransferCost || 0))),
    nationalDestinationCity: String(v.nationalDestinationCity || '').trim()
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
  if (layout.bonReelPhotoUri >= 0) put(layout.bonReelPhotoUri, v.bonReelPhotoUri || '');
  if (layout.casePhotosJson >= 0) put(layout.casePhotosJson, v.casePhotosJson || '[]');
  if (layout.nationalTransferId >= 0) put(layout.nationalTransferId, v.nationalTransferId || '');
  if (layout.nationalCarrierName >= 0) put(layout.nationalCarrierName, v.nationalCarrierName || '');
  if (layout.nationalTransferCost >= 0) put(layout.nationalTransferCost, v.nationalTransferCost || 0);
  if (layout.nationalDestinationCity >= 0) put(layout.nationalDestinationCity, v.nationalDestinationCity || '');

  return row;
}

function rowToVoucher_(r, layout) {
  function get(idx) {
    return (idx >= 0 && r && idx < r.length) ? r[idx] : '';
  }

  var rawDev = String(layout.currency >= 0 ? get(layout.currency) : '').trim().toUpperCase();
  var isLegacyDh = (rawDev === 'DH' || rawDev === 'DHS' || rawDev === 'MAD');
  var divisor = isLegacyDh ? 10 : 1;
  var rawDetail = String(get(layout.detailArticles) || '');

  var rTotal = roundCurrency_(parseMoneySafe_(get(layout.totalPrice)) / divisor);
  var rAdv = roundCurrency_(parseMoneySafe_(get(layout.advanceAmount)) / divisor);
  var rRem = roundCurrency_(parseMoneySafe_(get(layout.remainingAmount)) / divisor);
  var rFin = reconcileVoucherFinancials_(rTotal, rAdv, get(layout.paymentStatus) || 'NON_PAYE', rRem, false);

  return {
    trackingNumber: normalizeTrackingNumber_(formatCellString_(get(layout.tracking))),
    date: formatSheetDateIso_(get(layout.date)),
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
    totalPrice: rFin.totalPrice,
    currency: 'EUR',
    advanceAmount: rFin.advanceAmount,
    remainingAmount: rFin.remainingAmount,
    paymentStatus: rFin.paymentStatus,
    paymentMethod: String(get(layout.paymentMethod) || 'ESPECES'),
    status: normalizeVoucherStatus_(get(layout.status) || 'EN_ATTENTE'),
    isValidated: toBool_(get(layout.isValidated)),
    validatedBy: String(get(layout.validatedBy) || ''),
    remarks: String(get(layout.remarks) || ''),
    retrievalCode: formatCellString_(get(layout.retrievalCode)),
    pickupCin: formatCellString_(get(layout.pickupCin)).toUpperCase(),
    isExternalTransport: toBool_(get(layout.isExternalTransport)),
    externalCarrierName: toBool_(get(layout.isExternalTransport)) ? String(get(layout.externalCarrierName) || '').trim() : '',
    externalCarrierVoucherRef: toBool_(get(layout.isExternalTransport)) ? formatCellString_(get(layout.externalCarrierVoucherRef)) : '',
    externalCost: toBool_(get(layout.isExternalTransport)) ? roundCurrency_(parseMoneySafe_(get(layout.externalCost)) / divisor) : 0,
    detailArticles: stripItemStatusTags_(isLegacyDh ? convertDetailArticlesDhToEuro_(rawDetail) : rawDetail),
    userId: String(get(layout.userId) || ''),
    createdAt: formatCellString_(get(layout.createdAt)),
    updatedAt: formatCellString_(get(layout.updatedAt)),
    updatedByUserId: String(get(layout.updatedByUserId) || ''),
    version: Math.max(1, Number(get(layout.version) || 1)),
    bonReelPhotoUri: isRemoteHttpUrl_(get(layout.bonReelPhotoUri)) ? String(get(layout.bonReelPhotoUri)).trim() : '',
    casePhotosJson: String(get(layout.casePhotosJson) || '[]').trim() || '[]',
    nationalTransferId: formatCellString_(get(layout.nationalTransferId)).toUpperCase(),
    nationalCarrierName: String(get(layout.nationalCarrierName) || '').trim(),
    nationalTransferCost: roundCurrency_(Math.max(0, parseMoneySafe_(get(layout.nationalTransferCost)))),
    nationalDestinationCity: String(get(layout.nationalDestinationCity) || '').trim()
  };
}

function normalizeCurrencyOrDefault_(raw, fallback) {
  return 'EUR';
}

function normalizeCurrency_(raw) {
  return 'EUR';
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
  var cacheKey = 'LOYALIS_USER_NAME_MAP_V1';
  try {
    var cached = CacheService.getScriptCache().get(cacheKey);
    if (cached) {
      var parsed = JSON.parse(cached);
      if (parsed && typeof parsed === 'object') return parsed;
    }
  } catch (ignoredCacheRead) {}
  var map = {};
  try {
    var sheet = ss.getSheetByName(SHEET_USERS);
    if (!sheet || sheet.getLastRow() <= 1) return map;
    var values = sheet.getDataRange().getValues();
    for (var i = 1; i < values.length; i++) {
      var u = rowToUser_(values[i], values[0]);
      if (u.userId) {
        map[u.userId] = formatUserDisplayName_(u);
      }
    }
    try {
      CacheService.getScriptCache().put(cacheKey, JSON.stringify(map), 60);
    } catch (ignoredCachePut) {}
  } catch (e) {}
  return map;
}

function normalizeUserRole_(raw) {
  var s = String(raw || 'USER').trim().toUpperCase().replace(/[\s-]+/g, '_');
  if (s === 'ADMIN') return 'ADMIN';
  if (s === 'SUPER_USER' || s === 'SUPERUSER') return 'SUPER_USER';
  return 'USER';
}

function parseUserStatus_(val) {
  if (val === true) return 'ACTIF';
  if (val === false) return 'SUSPENDU';
  if (val === null || val === undefined || String(val).trim() === '') return 'EN_ATTENTE';
  var s = normalizeForMatch_(val);
  if (s === 'en attente' || s === 'attente' || s === 'pending' || s === 'a valider') {
    return 'EN_ATTENTE';
  }
  if (
    s === 'suspendu' || s === 'bloque' || s === 'desactive' ||
    s === 'inactif' || s === 'false' || s === 'non' || s === '0' || s === 'no' || s === 'ban'
  ) {
    return 'SUSPENDU';
  }
  return 'ACTIF';
}

function findCreateGroupColIndex_(headers) {
  if (headers && headers.length) {
    for (var i = 0; i < headers.length; i++) {
      var h = normalizeForMatch_(headers[i]);
      if (h.indexOf('creation de groupe') !== -1 || h.indexOf('groupe') !== -1) {
        return i;
      }
    }
  }
  return 13; // Colonne N par défaut
}

function rowToUser_(r, headers) {
  var role = normalizeUserRole_(r[4]);
  var status = parseUserStatus_(r[8]);
  var pv = r.length > 11 ? Number(r[11]) : 1;
  var groupColIdx = findCreateGroupColIndex_(headers);
  return {
    userId: String(r[0] || '').trim(),
    username: String(r[1] || '').trim(),
    name: String(r[2] || '').trim(),
    role: role,
    agencyCity: String(r[5] || '').trim(),
    canDelete: role === 'ADMIN',
    canValidate: role === 'ADMIN' ? true : (r[7] === '' || r[7] === undefined ? true : toBool_(r[7])),
    canCreateGroup: (groupColIdx >= 0 && r.length > groupColIdx) ? toBool_(r[groupColIdx]) : false,
    status: status,
    active: status === 'ACTIF',
    pinVersion: (!isFinite(pv) || pv < 1) ? 1 : Math.floor(pv)
  };
}

function parseUserActive_(val) {
  return parseUserStatus_(val) === 'ACTIF';
}

function appendHistory_(ss, entry) {
  var sheet = ensureSheetWithHeaders_(ss, SHEET_HISTORY, HISTORY_HEADERS);
  var normTracking = normalizeTrackingNumber_(entry.trackingNumber);
  sheet.appendRow([
    formatIsoNow_(),
    entry.action,
    normTracking,
    entry.user.userId,
    entry.user.name,
    entry.user.role,
    entry.oldVersion,
    entry.newVersion,
    entry.changedFields,
    entry.details,
    entry.requestId || ''
  ]);
  try {
    var lastRow = sheet.getLastRow();
    if (lastRow >= 2) {
      sheet.getRange(lastRow, 3).setNumberFormat('@').setValue(normTracking);
    }
  } catch (ignoredHistFmt) {}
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
    pinVersion: Number(user.pinVersion || 1),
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

  var payload;
  try {
    var payloadStr = Utilities.newBlob(Utilities.base64DecodeWebSafe(payloadB64)).getDataAsString();
    payload = JSON.parse(payloadStr);
  } catch (payloadErr) {
    return { ok: false, code: 'UNAUTHORIZED', message: 'Jeton corrompu ou invalide.' };
  }
  if (!payload || !payload.expiresAt || Date.now() >= Number(payload.expiresAt)) {
    return { ok: false, code: 'SESSION_EXPIRED', message: 'Session expirée. Veuillez vous reconnecter.' };
  }

  // Résolution transparente des anciens User ID migrés (garde les sessions actives)
  var targetUserId = String(payload.userId || '').trim();
  try {
    var mapJson = PropertiesService.getScriptProperties().getProperty('USER_ID_MIGRATION_MAP');
    if (mapJson) {
      var idMap = JSON.parse(mapJson);
      if (idMap && idMap[targetUserId]) {
        targetUserId = idMap[targetUserId];
      }
    }
  } catch (ignoredMapErr) {}

  // Synchroniser d'éventuelles modifications de PIN faites directement sur Google Sheets
  var ss = getSpreadsheet_();
  syncSheetPinEdits_(ss);

  // Recharger l'utilisateur réel, son rôle, son statut et sa version de PIN depuis UTILISATEURS
  var sheet = ensureSheetWithHeaders_(ss, SHEET_USERS, USERS_HEADERS);
  var values = sheet.getDataRange().getValues();
  for (var i = 1; i < values.length; i++) {
    var u = rowToUser_(values[i], values[0]);
    if (u.userId === targetUserId || u.userId === payload.userId) {
      if (u.status === 'EN_ATTENTE') {
        return { ok: false, code: 'ACCOUNT_PENDING', message: 'Votre compte est en attente de validation par l\'administrateur.' };
      }
      if (u.status !== 'ACTIF') {
        return { ok: false, code: 'ACCOUNT_SUSPENDED', message: 'Votre compte a été suspendu par l\'administrateur.' };
      }
      var tokenPinVersion = Number(payload.pinVersion || 1);
      if (tokenPinVersion !== Number(u.pinVersion || 1)) {
        return { ok: false, code: 'SESSION_REVOKED', message: 'Votre code PIN a été modifié sur Google Sheets. Veuillez vous reconnecter.' };
      }
      if (payload.role && String(payload.role) !== String(u.role)) {
        return { ok: false, code: 'SESSION_REVOKED', message: 'Vos accès ont été mis à jour. Veuillez vous reconnecter.' };
      }
      return { ok: true, user: u, expiresAt: Number(payload.expiresAt) };
    }
  }

  return { ok: false, code: 'UNAUTHORIZED', message: 'Utilisateur révoqué ou introuvable.' };
}

function signHmacSha256_(data) {
  var props = PropertiesService.getScriptProperties();
  var secret = props.getProperty('TOKEN_SECRET') || '';
  if (!secret) {
    secret = Utilities.getUuid() + '-' + Utilities.getUuid();
    props.setProperty('TOKEN_SECRET', secret);
  }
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
  var s = String(val)
    .trim()
    .toUpperCase()
    .replace(/[ÉÈÊË]/g, 'E')
    .replace(/[ÀÁÂ]/g, 'A');
  return s === 'TRUE' || s === 'OUI' || s === '1' || s === 'YES' ||
    s === 'VRAI' || s === 'ACTIF' || s === 'ACTIVE' || s === 'OK' || s === 'X';
}

function formatCellString_(val) {
  if (val instanceof Date) {
    return Utilities.formatDate(val, Session.getScriptTimeZone() || 'Africa/Casablanca', 'yyyy-MM-dd HH:mm:ss');
  }
  return String(val === null || val === undefined ? '' : val).trim();
}

function formatSheetDateIso_(val) {
  if (val === null || val === undefined || val === '') return '';
  if (val instanceof Date && !isNaN(val.getTime())) {
    return Utilities.formatDate(val, Session.getScriptTimeZone() || 'Africa/Casablanca', 'yyyy-MM-dd');
  }
  var s = String(val).trim();
  if (!s) return '';
  var isoMatch = s.match(/^(\d{4})-(\d{2})-(\d{2})/);
  if (isoMatch) return isoMatch[1] + '-' + isoMatch[2] + '-' + isoMatch[3];
  var dmyMatch = s.match(/^(\d{1,2})[\/\-](\d{1,2})[\/\-](\d{4})/);
  if (dmyMatch) {
    var dd = ('0' + dmyMatch[1]).slice(-2);
    var mm = ('0' + dmyMatch[2]).slice(-2);
    return dmyMatch[3] + '-' + mm + '-' + dd;
  }
  var parsed = new Date(s);
  if (!isNaN(parsed.getTime())) {
    return Utilities.formatDate(parsed, Session.getScriptTimeZone() || 'Africa/Casablanca', 'yyyy-MM-dd');
  }
  return '';
}

function formatDisplayDateFr_(isoStr) {
  var iso = formatSheetDateIso_(isoStr);
  if (!iso) return String(isoStr || '').trim();
  var parts = iso.split('-');
  if (parts.length !== 3) return iso;
  return parts[2] + '/' + parts[1] + '/' + parts[0];
}

function buildDepartureName_(originCountry, startIso, endIso, isOpen) {
  var label = String(originCountry || 'MAROC').trim().toUpperCase().indexOf('F') === 0 ? 'France' : 'Maroc';
  var startDisp = formatDisplayDateFr_(startIso || formatSheetDateIso_(new Date()));
  var cleanEnd = formatSheetDateIso_(endIso);
  if (!isOpen && cleanEnd) {
    return 'Départ ' + label + ' du ' + startDisp + ' au ' + formatDisplayDateFr_(cleanEnd);
  }
  return 'Départ ' + label + ' du ' + startDisp;
}

function findBonsColumnForCanonicalIndex_(layout, canonicalIdx) {
  var keys = [
    'tracking', 'date', 'heureCreation', 'departureCity', 'destinationCity',
    'senderName', 'senderCin', 'senderPhone', 'senderAddress',
    'recipientName', 'recipientPhone', 'recipientAddress',
    'totalColis', 'totalWeightKg', 'totalPrice', 'advanceAmount', 'remainingAmount',
    'currency', 'paymentStatus', 'paymentMethod', 'status',
    'isValidated', 'validatedBy', 'remarks', 'retrievalCode', 'pickupCin',
    'isExternalTransport', 'externalCarrierName', 'externalCarrierVoucherRef', 'externalCost',
    'detailArticles', 'userId', 'createdAt', 'updatedAt', 'updatedByUserId', 'version',
    'bonReelPhotoUri', 'casePhotosJson'
  ];
  if (canonicalIdx < 0 || canonicalIdx >= keys.length) return -1;
  var prop = keys[canonicalIdx];
  return (layout[prop] !== undefined && layout[prop] >= 0) ? layout[prop] : -1;
}

function formatIsoNow_() {
  return Utilities.formatDate(new Date(), Session.getScriptTimeZone() || 'Africa/Casablanca', 'yyyy-MM-dd HH:mm:ss');
}

function parseTimestampMillis_(val, fallbackMs) {
  var fb = (fallbackMs === undefined || fallbackMs === null) ? 0 : fallbackMs;
  if (val === null || val === undefined || val === '') return fb;
  if (val instanceof Date && !isNaN(val.getTime())) {
    return val.getTime();
  }
  if (typeof val === 'number') {
    if (!isFinite(val) || val <= 0) return fb;
    return val < 100000000000 ? Math.round(val * 1000) : Math.round(val);
  }
  var s = String(val).trim();
  if (!s || s === '0') return fb;
  if (/^\d{10,15}(?:\.\d+)?$/.test(s)) {
    var num = Number(s);
    if (!isFinite(num) || num <= 0) return fb;
    return num < 100000000000 ? Math.round(num * 1000) : Math.round(num);
  }
  var isoMatch = s.match(/^(\d{4})-(\d{2})-(\d{2})[ T](\d{2}):(\d{2})(?::(\d{2}))?/);
  if (isoMatch) {
    var dtIso = new Date(
      Number(isoMatch[1]),
      Number(isoMatch[2]) - 1,
      Number(isoMatch[3]),
      Number(isoMatch[4]),
      Number(isoMatch[5]),
      Number(isoMatch[6] || 0)
    );
    if (!isNaN(dtIso.getTime())) return dtIso.getTime();
  }
  var dmyMatch = s.match(/^(\d{1,2})[\/\-](\d{1,2})[\/\-](\d{4})(?:[ T]+(\d{1,2}):(\d{2})(?::(\d{2}))?)?/);
  if (dmyMatch) {
    var dtDmy = new Date(
      Number(dmyMatch[3]),
      Number(dmyMatch[2]) - 1,
      Number(dmyMatch[1]),
      Number(dmyMatch[4] || 0),
      Number(dmyMatch[5] || 0),
      Number(dmyMatch[6] || 0)
    );
    if (!isNaN(dtDmy.getTime())) return dtDmy.getTime();
  }
  var parsed = new Date(s);
  if (!isNaN(parsed.getTime()) && parsed.getTime() > 0) {
    return parsed.getTime();
  }
  return fb;
}

function formatTimestampDateTime_(val) {
  var ms = parseTimestampMillis_(val, 0);
  if (!ms || ms <= 0) return '';
  return Utilities.formatDate(new Date(ms), Session.getScriptTimeZone() || 'Africa/Casablanca', 'yyyy-MM-dd HH:mm:ss');
}

function jsonResponse_(obj) {
  return ContentService
    .createTextOutput(JSON.stringify(obj))
    .setMimeType(ContentService.MimeType.JSON);
}

// ============================================================================
// V2 : SÉPARATION MAROC / FRANCE, IDs UTILISATEURS PROPRES, 100% EUR,
//      ET TABLEAU DE BORD PARAMETRES EN DIRECT (FORMULES SANS ERREURS)
// ============================================================================

function recalculateVoucherRowFinancials_(sheet, rowIdx, layout, editedColIdx) {
  if (!sheet || rowIdx < 2 || !layout) return;
  if (layout.totalPrice < 0 || layout.advanceAmount < 0 || layout.remainingAmount < 0 || layout.paymentStatus < 0) return;
  var width = Math.max(layout.width, BONS_HEADERS.length);
  var row = sheet.getRange(rowIdx, 1, 1, width).getValues()[0];
  var payEdited = (editedColIdx === layout.paymentStatus);
  var advEdited = (editedColIdx === layout.advanceAmount);
  var total = roundCurrency_(Math.max(0, parseMoneySafe_(row[layout.totalPrice])));
  var adv = roundCurrency_(Math.max(0, parseMoneySafe_(row[layout.advanceAmount])));
  var paySt = normalizePaymentStatus_(row[layout.paymentStatus]);
  var fin;

  if (payEdited) {
    fin = reconcileVoucherFinancials_(total, adv, paySt, row[layout.remainingAmount], true);
  } else if (advEdited) {
    var advPay = (total > MONEY_EPSILON_ && adv >= total - MONEY_EPSILON_)
      ? 'PAYE'
      : ((adv > MONEY_EPSILON_) ? 'AVANCE' : 'NON_PAYE');
    fin = reconcileVoucherFinancials_(total, adv, advPay, row[layout.remainingAmount], false);
  } else {
    fin = reconcileVoucherFinancials_(total, adv, paySt, row[layout.remainingAmount], false);
  }

  sheet.getRange(rowIdx, layout.advanceAmount + 1).setValue(fin.advanceAmount);
  sheet.getRange(rowIdx, layout.remainingAmount + 1).setValue(fin.remainingAmount);
  sheet.getRange(rowIdx, layout.paymentStatus + 1).setValue(fin.paymentStatus);
  if (layout.status >= 0) {
    var normSt = normalizeVoucherStatus_(row[layout.status]);
    if (String(row[layout.status] || '') !== normSt) {
      sheet.getRange(rowIdx, layout.status + 1).setValue(normSt);
    }
  }
}

function hasNonStatusCinVoucherChanges_(existing, candidate, ignoreMaskedFields, originalTracking, newTracking) {
  if (trackingMatchKey_(newTracking) !== trackingMatchKey_(originalTracking)) return true;
  var strEq = function(a, b) {
    return String(a || '').trim() === String(b || '').trim();
  };
  var strUpperEq = function(a, b) {
    return String(a || '').trim().toUpperCase() === String(b || '').trim().toUpperCase();
  };
  var numEq = function(a, b) {
    return Math.abs((Number(a) || 0) - (Number(b) || 0)) < 0.01;
  };
  if (formatSheetDateIso_(existing.date) !== formatSheetDateIso_(candidate.date)) return true;
  if (!strEq(existing.departureCity, candidate.departureCity)) return true;
  if (!strEq(existing.destinationCity, candidate.destinationCity)) return true;
  if (!strEq(existing.senderName, candidate.senderName)) return true;
  if (!strEq(existing.senderCin, candidate.senderCin)) return true;
  if (!strEq(existing.senderPhone, candidate.senderPhone)) return true;
  if (!strEq(existing.senderAddress, candidate.senderAddress)) return true;
  if (!strEq(existing.recipientName, candidate.recipientName)) return true;
  if (!strEq(existing.recipientPhone, candidate.recipientPhone)) return true;
  if (!strEq(existing.recipientAddress, candidate.recipientAddress)) return true;
  if (!numEq(existing.totalColis, candidate.totalColis)) return true;
  if (!numEq(existing.totalWeightKg, candidate.totalWeightKg)) return true;
  if (!strEq(existing.remarks, candidate.remarks)) return true;
  if (!strEq(existing.retrievalCode, candidate.retrievalCode)) return true;
  if (Boolean(existing.isExternalTransport) !== Boolean(candidate.isExternalTransport)) return true;
  if (!strEq(existing.externalCarrierName, candidate.externalCarrierName)) return true;
  if (!strEq(existing.externalCarrierVoucherRef, candidate.externalCarrierVoucherRef)) return true;
  if (Boolean(existing.isValidated) !== Boolean(candidate.isValidated)) return true;
  if (!ignoreMaskedFields) {
    if (!numEq(existing.totalPrice, candidate.totalPrice)) return true;
    if (!numEq(existing.advanceAmount, candidate.advanceAmount)) return true;
    if (!numEq(existing.remainingAmount, candidate.remainingAmount)) return true;
    if (!numEq(existing.externalCost, candidate.externalCost)) return true;
    if (!strUpperEq(existing.currency, candidate.currency)) return true;
    if (!strUpperEq(existing.paymentStatus, candidate.paymentStatus)) return true;
    if (!strUpperEq(existing.paymentMethod, candidate.paymentMethod)) return true;
    if (!strEq(existing.detailArticles, candidate.detailArticles)) return true;
  }
  return false;
}

function ensureOpenDepartureForOrigin_(ss, originCountry, preferredStartIso, excludeDepId) {
  var depSheet = ensureSheetWithHeaders_(ss, SHEET_DEPARTS, DEPARTS_HEADERS);
  ensureDepartsStatusValidation_(depSheet);
  var normOrigin = String(originCountry || 'MAROC').trim().toUpperCase().indexOf('F') === 0 ? 'FRANCE' : 'MAROC';
  var excludeKey = String(excludeDepId || '').trim();
  var lastRow = depSheet.getLastRow();
  var bestOpen = null;
  if (lastRow >= 2) {
    var rows = depSheet.getRange(2, 1, lastRow - 1, DEPARTS_HEADERS.length).getValues();
    for (var i = 0; i < rows.length; i++) {
      var r = rows[i];
      var rId = String(r[17] || '').trim();
      if (!rId || (excludeKey && rId === excludeKey)) continue;
      var rOrigin = String(r[1] || 'MAROC').trim().toUpperCase().indexOf('F') === 0 ? 'FRANCE' : 'MAROC';
      var rStatus = normalizeDepartureStatus_(r[4]);
      if (rOrigin === normOrigin && rStatus === 'OUVERT') {
        var rStart = formatSheetDateIso_(r[2]);
        if (!bestOpen || rStart >= bestOpen.startIso) {
          bestOpen = {
            sheet: depSheet,
            rowIndex: i + 2,
            id: rId,
            origin: rOrigin,
            startIso: rStart,
            tracks: parseTrackingListCell_(r[8]),
            rowVals: r,
            created: false
          };
        }
      }
    }
  }
  if (bestOpen) return bestOpen;

  var startIso = formatSheetDateIso_(preferredStartIso) || formatSheetDateIso_(new Date());
  var shortCode = (typeof Utilities !== 'undefined' && Utilities.getUuid)
    ? Utilities.getUuid().substring(0, 8).toUpperCase()
    : (String(Date.now()).slice(-6) + String(Math.floor(Math.random() * 90 + 10)));
  var newId = 'DEP-' + (normOrigin === 'FRANCE' ? 'FR' : 'MA') + '-' + shortCode;
  var newName = buildDepartureName_(normOrigin, startIso, '', true);
  var nowStr = formatTimestampDateTime_(Date.now());
  var newRow = [
    newName, normOrigin, startIso, '', 'OUVERT',
    0, 0, 0, '',
    0, 0, 0,
    '', 0, 0, 0, 0,
    newId, nowStr, ''
  ];
  safeAppendRowWithValidationRecovery_(depSheet, newRow);
  var appRow = depSheet.getLastRow();
  depSheet.getRange(appRow, 3, 1, 2).setNumberFormat('@');
  depSheet.getRange(appRow, 9, 1, 1).setNumberFormat('@').setWrap(true);
  depSheet.getRange(appRow, 10, 1, 3).setNumberFormat('#,##0.00" €"');
  depSheet.getRange(appRow, 14, 1, 4).setNumberFormat('#,##0.00" €"');
  depSheet.getRange(appRow, 18, 1, 2).setNumberFormat('@');
  return {
    sheet: depSheet,
    rowIndex: appRow,
    id: newId,
    origin: normOrigin,
    startIso: startIso,
    tracks: [],
    rowVals: newRow,
    created: true
  };
}

function attachVoucherToOpenDeparture_(ss, voucherObj) {
  if (!voucherObj) return { attached: false, departureId: '', createdDeparture: false };
  var trkRaw = normalizeTrackingNumber_(voucherObj.trackingNumber);
  var trkKey = trackingMatchKey_(trkRaw);
  if (!trkKey) return { attached: false, departureId: '', createdDeparture: false };
  var vOrigin = resolveOriginCountry_(
    voucherObj.departureCity || '',
    voucherObj.senderPhone || '',
    voucherObj.senderAddress || '',
    voucherObj.destinationCity || ''
  );
  var openDep = ensureOpenDepartureForOrigin_(ss, vOrigin, voucherObj.date || new Date(), '');
  var tracks = openDep.tracks || [];
  for (var i = 0; i < tracks.length; i++) {
    if (trackingMatchKey_(tracks[i]) === trkKey) {
      return { attached: false, departureId: openDep.id, createdDeparture: openDep.created };
    }
  }
  tracks.push(trkRaw);
  var tracksCell = formatTrackingListCell_(tracks.join(', '));
  var cellRange = openDep.sheet.getRange(openDep.rowIndex, 9, 1, 1);
  cellRange.setNumberFormat('@').setWrap(true);
  safeSetValuesWithValidationRecovery_(openDep.sheet, cellRange, [[tracksCell]]);
  openDep.sheet.getRange(openDep.rowIndex, 19, 1, 1).setNumberFormat('@').setValue(formatTimestampDateTime_(Date.now()));
  return { attached: true, departureId: openDep.id, createdDeparture: openDep.created };
}

function reconcileDepartsVouchersByDateWindow_(ss, preloadedBons) {
  var depSheet = ss.getSheetByName(SHEET_DEPARTS);
  if (!depSheet || depSheet.getLastRow() < 2) return 0;
  depSheet = ensureSheetWithHeaders_(ss, SHEET_DEPARTS, DEPARTS_HEADERS);
  var bonsData = preloadedBons || loadPreloadedBonsData_(ss);
  if (!bonsData || !bonsData.layout || bonsData.values.length < 2) return 0;

  var numDepRows = depSheet.getLastRow() - 1;
  var depRange = depSheet.getRange(2, 1, numDepRows, DEPARTS_HEADERS.length);
  var depRows = depRange.getValues();
  var depsMeta = [];
  var globalAssignedSet = {};
  for (var di = 0; di < numDepRows; di++) {
    var dr = depRows[di];
    var dId = String(dr[17] || '').trim();
    if (!dId) continue;
    var origin = String(dr[1] || 'MAROC').trim().toUpperCase();
    var startIso = formatSheetDateIso_(dr[2]);
    var status = String(dr[4] || 'OUVERT').trim().toUpperCase();
    var isOpen = (status === 'OUVERT');
    var endIso = isOpen ? '' : formatSheetDateIso_(dr[3]);
    var tracks = parseTrackingListCell_(dr[8]);
    var trackSet = {};
    for (var ti = 0; ti < tracks.length; ti++) {
      var tk = trackingMatchKey_(tracks[ti]);
      if (tk) {
        trackSet[tk] = true;
        globalAssignedSet[tk] = true;
      }
    }
    depsMeta.push({
      rowIdx: di,
      id: dId,
      origin: origin,
      startIso: startIso,
      endIso: endIso,
      isOpen: isOpen,
      tracks: tracks,
      trackSet: trackSet,
      changed: false
    });
  }
  if (depsMeta.length === 0) return 0;

  var bLayout = bonsData.layout;
  var bValues = bonsData.values;
  for (var bi = 1; bi < bValues.length; bi++) {
    var br = bValues[bi];
    if (isVoucherRowDeleted_(br, bLayout)) continue;
    var trkRaw = bLayout.tracking >= 0 ? normalizeTrackingNumber_(br[bLayout.tracking]) : '';
    if (!trkRaw) continue;
    var trkKey = trackingMatchKey_(trkRaw);
    if (globalAssignedSet[trkKey]) continue;
    var vDate = bLayout.date >= 0 ? formatSheetDateIso_(br[bLayout.date]) : '';
    if (!vDate) continue;
    var depCity = bLayout.departureCity >= 0 ? String(br[bLayout.departureCity] || '') : '';
    var sPhone = bLayout.senderPhone >= 0 ? String(br[bLayout.senderPhone] || '') : '';
    var sAddr = bLayout.senderAddress >= 0 ? String(br[bLayout.senderAddress] || '') : '';
    var dstCity = bLayout.destinationCity >= 0 ? String(br[bLayout.destinationCity] || '') : '';
    var vOrigin = resolveOriginCountry_(depCity, sPhone, sAddr, dstCity);

    var bestClosed = null;
    var bestOpen = null;
    for (var k = 0; k < depsMeta.length; k++) {
      var dm = depsMeta[k];
      if (dm.origin !== vOrigin || !dm.startIso) continue;
      if (!dm.isOpen && dm.endIso) {
        if (vDate >= dm.startIso && vDate <= dm.endIso) {
          if (!bestClosed || dm.startIso > bestClosed.startIso) bestClosed = dm;
        }
      } else {
        if (vDate >= dm.startIso) {
          if (!bestOpen || dm.startIso > bestOpen.startIso) bestOpen = dm;
        }
      }
    }
    var target = bestClosed || bestOpen;
    if (!target || target.trackSet[trkKey]) continue;
    target.tracks.push(trkRaw);
    target.trackSet[trkKey] = true;
    globalAssignedSet[trkKey] = true;
    target.changed = true;
  }

  var updatedDeps = 0;
  for (var u = 0; u < depsMeta.length; u++) {
    if (!depsMeta[u].changed) continue;
    depRows[depsMeta[u].rowIdx][8] = formatTrackingListCell_(depsMeta[u].tracks.join(', '));
    updatedDeps++;
  }
  if (updatedDeps > 0) {
    depSheet.getRange(2, 9, numDepRows, 1).setNumberFormat('@');
    safeSetValuesWithValidationRecovery_(depSheet, depRange, depRows);
  }
  return updatedDeps;
}

function safeRefreshDerivedSheets_(ss, preloadedBons, options) {
  var opts = options || {};
  var bonsData = preloadedBons || null;
  try {
    bonsData = bonsData || loadPreloadedBonsData_(ss);
  } catch (loadErr) {
    bonsData = null;
  }
  try {
    reconcileDepartsVouchersByDateWindow_(ss, bonsData);
  } catch (recErr) {
    Logger.log('Avertissement reconcileDepartsVouchersByDateWindow_ : ' + recErr);
  }
  try {
    refreshDepartsStatsAndStatuses_(ss, bonsData);
  } catch (depErr) {
    Logger.log('Avertissement refreshDepartsStatsAndStatuses_ : ' + depErr);
  }
  try {
    syncCountrySheets_(ss, bonsData, opts.fullFormat === true);
  } catch (splitErr) {
    Logger.log('Avertissement syncCountrySheets_ : ' + splitErr);
  }
  try {
    // PARAMETRES utilise des formules Google Sheets en direct : inutile de tout reconstruire à chaque bon
    if (opts.forceRebuildDashboard === true || !ss.getSheetByName(SHEET_PARAMETRES)) {
      rebuildParametersDashboard_(ss);
    }
  } catch (dashErr) {
    Logger.log('Avertissement rebuildParametersDashboard_ : ' + dashErr);
  }
  try {
    refreshTransporteursStats_(ss, bonsData);
  } catch (trErr) {
    Logger.log('Avertissement refreshTransporteursStats_ : ' + trErr);
  }
}

function getHeaderIndex_(headers, exactName) {
  var target = normalizeForMatch_(exactName);
  for (var i = 0; i < headers.length; i++) {
    if (normalizeForMatch_(headers[i]) === target) return i;
  }
  return -1;
}

function enforceEuroOnlyOnBons_(ss) {
  var sheet = ensureSheetWithHeaders_(ss, SHEET_BONS, BONS_HEADERS);
  var layout = getBonsLayout_(sheet);
  var lastRow = sheet.getLastRow();
  if (lastRow < 2) return { updatedRows: 0 };

  var numRows = lastRow - 1;
  var range = sheet.getRange(2, 1, numRows, layout.width);
  var values = range.getValues();
  var updated = 0;

  for (var i = 0; i < numRows; i++) {
    var row = values[i];
    if (!String(row[layout.tracking] || '').trim()) continue;
    var rowChanged = false;
    if (layout.currency >= 0 && String(row[layout.currency] || '').trim().toUpperCase() !== 'EUR') {
      row[layout.currency] = 'EUR';
      rowChanged = true;
    }
    if (layout.detailArticles >= 0) {
      var rawDet = String(row[layout.detailArticles] || '');
      if (/\b(?:DH|DHS|MAD)\b/i.test(rawDet)) {
        row[layout.detailArticles] = rawDet.replace(/(\d+(?:[.,]\d+)?)\s*(DH|DHS|MAD)\b/gi, function(_, numStr) {
          var v = parseFloat(String(numStr).replace(',', '.'));
          return isFinite(v) ? (roundCurrency_(v / 10) + 'EUR') : (numStr + 'EUR');
        });
        rowChanged = true;
      }
    }
    if (rowChanged) {
      values[i] = row;
      updated++;
    }
  }

  if (updated > 0) {
    range.setValues(values);
  }
  var moneyCols = [layout.totalPrice, layout.advanceAmount, layout.remainingAmount, layout.externalCost];
  for (var m = 0; m < moneyCols.length; m++) {
    if (moneyCols[m] >= 0) {
      try {
        sheet.getRange(2, moneyCols[m] + 1, numRows, 1).setNumberFormat('#,##0.00" €"');
      } catch (ignoredFmt) {}
    }
  }
  return { updatedRows: updated };
}

function applyCleanBonsDataValidations_(bonsSheet, layout) {
  try {
    ensureSheetDimensions_(bonsSheet, 2, Math.max((layout && layout.width) || 0, BONS_HEADERS.length));
    var maxRows = Math.max(bonsSheet.getMaxRows() - 1, 1);
    if (layout.tracking >= 0) {
      bonsSheet.getRange(2, layout.tracking + 1, maxRows, 1).setNumberFormat('@');
    }
    if (layout.currency >= 0) {
      var eurRule = SpreadsheetApp.newDataValidation().requireValueInList(['EUR'], true).setAllowInvalid(false).build();
      bonsSheet.getRange(2, layout.currency + 1, maxRows, 1).setDataValidation(eurRule);
    }
    if (layout.paymentStatus >= 0) {
      var payRule = SpreadsheetApp.newDataValidation().requireValueInList(['PAYE', 'AVANCE', 'NON_PAYE'], true).setAllowInvalid(true).build();
      bonsSheet.getRange(2, layout.paymentStatus + 1, maxRows, 1).setDataValidation(payRule);
    }
    if (layout.paymentMethod >= 0) {
      var methodRule = SpreadsheetApp.newDataValidation().requireValueInList(['ESPECES', 'VIREMENT', 'CHEQUE', 'A_LA_LIVRAISON'], true).setAllowInvalid(true).build();
      bonsSheet.getRange(2, layout.paymentMethod + 1, maxRows, 1).setDataValidation(methodRule);
    }
    if (layout.status >= 0) {
      var stRule = SpreadsheetApp.newDataValidation().requireValueInList(['EN_ATTENTE', 'EN_TRANSIT', 'ARRIVE_AGENCE', 'LIVRE', 'ANNULE'], true).setAllowInvalid(true).build();
      bonsSheet.getRange(2, layout.status + 1, maxRows, 1).setDataValidation(stRule);
    }
    if (layout.isValidated >= 0) {
      var ynRule = SpreadsheetApp.newDataValidation().requireValueInList(['OUI', 'NON'], true).setAllowInvalid(true).build();
      bonsSheet.getRange(2, layout.isValidated + 1, maxRows, 1).setDataValidation(ynRule);
    }
    if (layout.isExternalTransport >= 0) {
      var extRule = SpreadsheetApp.newDataValidation().requireValueInList(['OUI', 'NON'], true).setAllowInvalid(true).build();
      bonsSheet.getRange(2, layout.isExternalTransport + 1, maxRows, 1).setDataValidation(extRule);
    }
  } catch (dvErr) {
    Logger.log('applyCleanBonsDataValidations_ warning: ' + dvErr);
  }
}

// ---------- Identifiants utilisateurs propres (ADMIN-01, USR-001...) ----------

function isCleanUserId_(id) {
  var s = String(id || '').trim().toUpperCase();
  return /^ADMIN-\d{2,3}$/.test(s) || /^USR-\d{3,4}$/.test(s);
}

var TRACKING_DIGIT_WIDTH = 6;

function padLeft_(num, width) {
  var s = String(num);
  while (s.length < width) s = '0' + s;
  return s;
}

function padTrackingDigits_(rawDigits) {
  var stripped = String(rawDigits || '').replace(/^0+/, '');
  if (!stripped) stripped = '0';
  return padLeft_(stripped, TRACKING_DIGIT_WIDTH);
}

/**
 * Standardise tout numéro de bon sur 6 chiffres :
 * - "120" -> "000120"
 * - "00120" -> "000120"
 * - "0000120" -> "000120"
 * - "LT-120" -> "LT-000120"
 * - "LT-00401" -> "LT-000401"
 * - "1234567" -> "1234567" (aucune troncature)
 */
function normalizeTrackingNumber_(raw) {
  var clean = String(raw === null || raw === undefined ? '' : raw).trim().replace(/^'+/, '').trim();
  if (!clean) return '';
  var pure = clean.match(/^#?(\d+)$/);
  if (pure) return padTrackingDigits_(pure[1]);
  var delimited = clean.match(/^(.*?[-_\s]+)(\d+)$/);
  if (delimited) return delimited[1].toUpperCase() + padTrackingDigits_(delimited[2]);
  var alpha = clean.match(/^([A-Za-z]+)(\d+)$/);
  if (alpha) return alpha[1].toUpperCase() + padTrackingDigits_(alpha[2]);
  return clean;
}

function trackingMatchKey_(raw) {
  return normalizeTrackingNumber_(raw).toLowerCase();
}

function normalizeTrackingListJson_(rawJson) {
  var arr = [];
  try {
    var parsed = JSON.parse(String(rawJson || '[]'));
    if (Array.isArray(parsed)) arr = parsed;
  } catch (e) {
    arr = [];
  }
  var seen = {};
  var out = [];
  for (var i = 0; i < arr.length; i++) {
    var norm = normalizeTrackingNumber_(arr[i]);
    var k = norm.toLowerCase();
    if (!norm || seen[k]) continue;
    seen[k] = true;
    out.push(norm);
  }
  return JSON.stringify(out);
}

function normalizeAllTrackingNumbers() {
  var ss = getSpreadsheet_();
  var res = normalizeAllTrackingNumbers_(ss);
  safeRefreshDerivedSheets_(ss);
  Logger.log(JSON.stringify(res));
  return res;
}

function normalizeAllTrackingNumbers_(ss) {
  var summary = { bons: 0, maroc: 0, france: 0, history: 0, groupes: 0, departs: 0, transferts: 0 };

  function normalizeColumn_(sheet, startRow, col1Based) {
    if (!sheet || col1Based <= 0) return 0;
    var lastRow = sheet.getLastRow();
    var maxRows = Math.max(sheet.getMaxRows() - startRow + 1, 1);
    try { sheet.getRange(startRow, col1Based, maxRows, 1).setNumberFormat('@'); } catch (ignoredColFmt) {}
    if (lastRow < startRow) return 0;
    var count = lastRow - startRow + 1;
    var range = sheet.getRange(startRow, col1Based, count, 1);
    var vals = range.getValues();
    var changed = 0;
    for (var i = 0; i < count; i++) {
      var orig = vals[i][0];
      var origStr = String(orig === null || orig === undefined ? '' : orig);
      if (!origStr.trim()) continue;
      var norm = normalizeTrackingNumber_(orig);
      if (norm && norm !== origStr) {
        vals[i][0] = norm;
        changed++;
      }
    }
    if (changed > 0) {
      range.setNumberFormat('@').setValues(vals);
    }
    return changed;
  }

  function normalizeJsonListColumn_(sheet, startRow, col1Based) {
    if (!sheet || col1Based <= 0) return 0;
    var lastRow = sheet.getLastRow();
    if (lastRow < startRow) return 0;
    var count = lastRow - startRow + 1;
    var range = sheet.getRange(startRow, col1Based, count, 1);
    var vals = range.getValues();
    var changed = 0;
    for (var i = 0; i < count; i++) {
      var origStr = String(vals[i][0] || '[]');
      var norm = normalizeTrackingListJson_(origStr);
      if (norm !== origStr) {
        vals[i][0] = norm;
        changed++;
      }
    }
    if (changed > 0) {
      range.setNumberFormat('@').setValues(vals);
    }
    return changed;
  }

  var bonsSheet = ss.getSheetByName(SHEET_BONS);
  if (bonsSheet) {
    var bLayout = getBonsLayout_(bonsSheet);
    if (bLayout.tracking >= 0) {
      summary.bons = normalizeColumn_(bonsSheet, 2, bLayout.tracking + 1);
    }
  }
  var maSheet = ss.getSheetByName(SHEET_BONS_MAROC);
  if (maSheet) summary.maroc = normalizeColumn_(maSheet, 3, 1);
  var frSheet = ss.getSheetByName(SHEET_BONS_FRANCE);
  if (frSheet) summary.france = normalizeColumn_(frSheet, 3, 1);
  var histSheet = ss.getSheetByName(SHEET_HISTORY);
  if (histSheet) summary.history = normalizeColumn_(histSheet, 2, 3);
  var grpSheet = ss.getSheetByName(SHEET_GROUPES);
  if (grpSheet) summary.groupes = normalizeJsonListColumn_(grpSheet, 2, 7);
  var depSheet = ss.getSheetByName(SHEET_DEPARTS);
  if (depSheet && depSheet.getLastRow() >= 2) {
    migrateDepartsSheetIfNeeded_(depSheet);
    var depNumRows = depSheet.getLastRow() - 1;
    var depTrackRange = depSheet.getRange(2, 9, depNumRows, 1);
    var depTrackVals = depTrackRange.getValues();
    var depChanged = 0;
    for (var dt = 0; dt < depNumRows; dt++) {
      var origCell = String(depTrackVals[dt][0] || '');
      var cleanCell = formatTrackingListCell_(origCell);
      if (cleanCell !== origCell) {
        depTrackVals[dt][0] = cleanCell;
        depChanged++;
      }
    }
    if (depChanged > 0) {
      depTrackRange.setNumberFormat('@');
      safeSetValuesWithValidationRecovery_(depSheet, depTrackRange, depTrackVals);
    }
    summary.departs = depChanged;
  }
  var trfSheet = ss.getSheetByName(SHEET_TRANSFERTS);
  if (trfSheet) summary.transferts = normalizeJsonListColumn_(trfSheet, 2, 11);

  return summary;
}

function generateNextCleanUserId_(usersSheet, role, reservedSet) {
  var isAdmin = String(role || 'USER').trim().toUpperCase() === 'ADMIN';
  var prefix = isAdmin ? 'ADMIN-' : 'USR-';
  var padWidth = isAdmin ? 2 : 3;
  var pattern = isAdmin ? /^ADMIN-(\d{2,3})$/i : /^USR-(\d{3,4})$/i;
  var used = {};
  var maxNum = 0;

  function registerId(rawId) {
    var clean = String(rawId || '').trim().toUpperCase();
    if (!clean) return;
    used[clean] = true;
    var m = clean.match(pattern);
    if (m) {
      var n = parseInt(m[1], 10);
      if (isFinite(n) && n > maxNum) maxNum = n;
    }
  }

  if (reservedSet) {
    for (var k in reservedSet) {
      if (Object.prototype.hasOwnProperty.call(reservedSet, k)) registerId(k);
    }
  }

  if (usersSheet && usersSheet.getLastRow() >= 2) {
    var colValues = usersSheet.getRange(2, 1, usersSheet.getLastRow() - 1, 1).getValues();
    for (var i = 0; i < colValues.length; i++) {
      registerId(colValues[i][0]);
    }
  }

  var nextNum = maxNum + 1;
  var candidate = prefix + padLeft_(nextNum, padWidth);
  while (used[candidate.toUpperCase()]) {
    nextNum++;
    candidate = prefix + padLeft_(nextNum, padWidth);
  }
  return candidate;
}

function migrateUserIds() {
  var ss = getSpreadsheet_();
  var res = migrateUserIds_(ss);
  safeRefreshDerivedSheets_(ss);
  Logger.log(JSON.stringify(res));
  return res;
}

function migrateUserIds_(ss) {
  var usersSheet = ensureSheetWithHeaders_(ss, SHEET_USERS, USERS_HEADERS);
  var lastRow = usersSheet.getLastRow();
  if (lastRow < 2) return { migrated: 0, idMap: {} };

  var numRows = lastRow - 1;
  var userRange = usersSheet.getRange(2, 1, numRows, USERS_HEADERS.length);
  var userRows = userRange.getValues();

  // Conserver d'abord tous les IDs déjà propres et uniques
  var reserved = {};
  var seenClean = {};
  for (var a = 0; a < numRows; a++) {
    var curId = String(userRows[a][0] || '').trim().toUpperCase();
    var curRole = normalizeUserRole_(userRows[a][4]);
    var matchesRole = curRole === 'ADMIN' ? /^ADMIN-\d{2,3}$/.test(curId) : /^USR-\d{3,4}$/.test(curId);
    if (matchesRole && !seenClean[curId]) {
      reserved[curId] = true;
      seenClean[curId] = true;
    }
  }

  var idMap = {};
  var assignedInPass = {};
  var migrated = 0;
  for (var i = 0; i < numRows; i++) {
    var row = userRows[i];
    if (!String(row[0] || '').trim() && !String(row[1] || '').trim() && !String(row[2] || '').trim()) continue;
    var oldId = String(row[0] || '').trim();
    var oldUpper = oldId.toUpperCase();
    var role = normalizeUserRole_(row[4]);
    var matchesRoleNow = role === 'ADMIN' ? /^ADMIN-\d{2,3}$/.test(oldUpper) : /^USR-\d{3,4}$/.test(oldUpper);

    if (matchesRoleNow && !assignedInPass[oldUpper]) {
      assignedInPass[oldUpper] = true;
      row[0] = oldUpper;
      continue;
    }

    var newId = generateNextCleanUserId_(null, role, reserved);
    reserved[newId.toUpperCase()] = true;
    assignedInPass[newId.toUpperCase()] = true;
    if (oldId && oldId !== newId) {
      idMap[oldId] = newId;
    }
    row[0] = newId;
    userRows[i] = row;
    migrated++;
  }

  if (migrated > 0) {
    userRange.setValues(userRows);
  }

  // Persister le mapping dans PropertiesService pour ne pas déconnecter les sessions ouvertes
  var fullMap = {};
  try {
    var existingJson = PropertiesService.getScriptProperties().getProperty('USER_ID_MIGRATION_MAP');
    if (existingJson) {
      var parsed = JSON.parse(existingJson);
      for (var ek in parsed) {
        if (Object.prototype.hasOwnProperty.call(parsed, ek)) fullMap[ek] = parsed[ek];
      }
    }
  } catch (ignoredReadMap) {}
  var hasNewMapping = false;
  for (var mk in idMap) {
    if (Object.prototype.hasOwnProperty.call(idMap, mk)) {
      fullMap[mk] = idMap[mk];
      hasNewMapping = true;
    }
  }
  if (hasNewMapping) {
    try {
      PropertiesService.getScriptProperties().setProperty('USER_ID_MIGRATION_MAP', JSON.stringify(fullMap));
    } catch (ignoredSaveMap) {}
  }

  // Mettre à jour les références dans BONS (User ID + Modifié Par)
  var bonsUpdated = 0;
  var bonsSheet = ss.getSheetByName(SHEET_BONS);
  if (bonsSheet && bonsSheet.getLastRow() >= 2 && hasNewMapping) {
    var bLayout = getBonsLayout_(bonsSheet);
    var bCount = bonsSheet.getLastRow() - 1;
    if (bLayout.userId >= 0) {
      var uRange = bonsSheet.getRange(2, bLayout.userId + 1, bCount, 1);
      var uVals = uRange.getValues();
      var uCh = false;
      for (var bi = 0; bi < bCount; bi++) {
        var bOld = String(uVals[bi][0] || '').trim();
        if (idMap[bOld]) {
          uVals[bi][0] = idMap[bOld];
          uCh = true;
          bonsUpdated++;
        }
      }
      if (uCh) uRange.setValues(uVals);
    }
    if (bLayout.updatedByUserId >= 0) {
      var mRange = bonsSheet.getRange(2, bLayout.updatedByUserId + 1, bCount, 1);
      var mVals = mRange.getValues();
      var mCh = false;
      for (var mi = 0; mi < bCount; mi++) {
        var mOld = String(mVals[mi][0] || '').trim();
        if (idMap[mOld]) {
          mVals[mi][0] = idMap[mOld];
          mCh = true;
        }
      }
      if (mCh) mRange.setValues(mVals);
    }
  }

  // Mettre à jour les références dans HISTORIQUE (User ID)
  var histUpdated = 0;
  var histSheet = ss.getSheetByName(SHEET_HISTORY);
  if (histSheet && histSheet.getLastRow() >= 2 && hasNewMapping) {
    var hCount = histSheet.getLastRow() - 1;
    var hRange = histSheet.getRange(2, 4, hCount, 1);
    var hVals = hRange.getValues();
    var hCh = false;
    for (var hi = 0; hi < hCount; hi++) {
      var hOld = String(hVals[hi][0] || '').trim();
      if (idMap[hOld]) {
        hVals[hi][0] = idMap[hOld];
        hCh = true;
        histUpdated++;
      }
    }
    if (hCh) hRange.setValues(hVals);
  }

  return { migrated: migrated, bonsUpdated: bonsUpdated, histUpdated: histUpdated, idMap: idMap };
}

// ---------- Détection pays d'origine (alignée avec Voucher.kt) ----------

var FRENCH_CITY_KEYS_ = {
  paris:1, lyon:1, marseille:1, toulouse:1, bordeaux:1, lille:1, nantes:1,
  strasbourg:1, montpellier:1, nice:1, rennes:1, reims:1, grenoble:1, dijon:1,
  angers:1, saintetienne:1, stetienne:1, toulon:1, lehavre:1, nimes:1,
  clermontferrand:1, clermont:1, roubaix:1, tourcoing:1, saintdenis:1, stdenis:1,
  creteil:1, versailles:1, argenteuil:1, avignon:1, perpignan:1, orleans:1,
  tours:1, metz:1, nancy:1, rouen:1, caen:1, amiens:1, mulhouse:1, limoges:1,
  poitiers:1, pau:1, bayonne:1, larochelle:1, annecy:1, chambery:1, valence:1,
  beziers:1, aubervilliers:1, colombes:1, aulnaysousbois:1, aulnay:1, nanterre:1,
  boulognebillancourt:1, boulogne:1, vitrysurseine:1, vitry:1, asnieres:1,
  asnieressurseine:1, bobigny:1, montreuil:1, villeurbanne:1, venissieux:1,
  vaulxenvelin:1, evry:1, evrycourcouronnes:1, corbeil:1, corbeilessonnes:1,
  melun:1, meaux:1, pontoise:1, sarcelles:1, cergy:1, ivry:1, ivrysurseine:1,
  champigny:1, champignysurmarne:1, fontenay:1, noisy:1, noisylegrand:1,
  noisylesec:1, bondy:1, drancy:1, pantin:1, levallois:1, levalloisperret:1,
  clichy:1, gennevilliers:1, courbevoie:1, puteaux:1, suresnes:1, issy:1,
  issylesmoulineaux:1, antony:1, massy:1, palaiseau:1, chartres:1, blois:1,
  bourges:1, lemans:1, brest:1, quimper:1, vannes:1, lorient:1, saintmalo:1,
  laval:1, troyes:1, chalon:1, chalonsursaone:1, macon:1, auxerre:1, besancon:1,
  belfort:1, colmar:1, dunkerque:1, calais:1, boulognesurmer:1, douai:1,
  valenciennes:1, arras:1, bethune:1, lens:1, beauvais:1, compiegne:1,
  charleville:1, epinal:1, thionville:1, ajaccio:1, bastia:1, brive:1, agen:1,
  tarbes:1, albi:1, castres:1, carcassonne:1, narbonne:1, sete:1, arles:1,
  aixenprovence:1, aix:1, martigues:1, aubagne:1, frejus:1, cannes:1, antibes:1,
  grasse:1, cagnes:1, menton:1, laseyne:1, hyeres:1, gap:1, romans:1,
  montelimar:1, roanne:1, bourgoin:1, vienne:1, villefranche:1, thonon:1,
  annemasse:1, saintnazaire:1, cholet:1, larochesuryon:1, niort:1, angouleme:1,
  perigueux:1, bergerac:1, chateauroux:1, nevers:1, moulins:1, vichy:1,
  aurillac:1, rodez:1, cahors:1, montauban:1, auch:1, biarritz:1, hendaye:1,
  saintjeandeluz:1, dax:1, montdemarsan:1, cognac:1, saintes:1, trappes:1,
  mantes:1, manteslajolie:1, poissy:1, lesmureaux:1, dreux:1, villeneuve:1,
  savigny:1, grigny:1, risorangis:1, etampes:1, stains:1, epinay:1,
  epinaysurseine:1, pierrefitte:1, lacourneuve:1, leblancmesnil:1,
  sevran:1, tremblay:1, villepinte:1, neuilly:1, rueil:1, rueilmalmaison:1,
  meudon:1, clamart:1, bagneux:1, montrouge:1, malakoff:1, chatillon:1,
  chaville:1, stcloud:1, saintcloud:1, france:1, idf:1, iledefrance:1
};

var MOROCCAN_CITY_KEYS_ = {
  casablanca:1, casa:1, agadir:1, marrakech:1, marrakesh:1, rabat:1, tanger:1,
  tangier:1, fes:1, fez:1, meknes:1, oujda:1, laayoune:1, dakhla:1, tetouan:1,
  kenitra:1, safi:1, mohammedia:1, eljadida:1, jadida:1, benimellal:1, nador:1,
  taroudant:1, tiznit:1, guelmim:1, errachidia:1, ouarzazate:1, essaouira:1,
  khouribga:1, settat:1, berrechid:1, taza:1, alhoceima:1, hoceima:1, inezgane:1,
  aitmelloul:1, sale:1, temara:1, skhirat:1, khemisset:1, larache:1,
  ksarelkebir:1, chefchaouen:1, asilah:1, martil:1, fnideq:1, mdiq:1, berkane:1,
  taourirt:1, guercif:1, sidikacem:1, sidislimane:1, ifrane:1, azrou:1,
  khenifra:1, midelt:1, tinghir:1, zagora:1, boujdour:1, smara:1, tantan:1,
  sidiifni:1, tata:1, ouladteima:1, biougra:1, tafraout:1, massa:1, chtouka:1,
  benguerir:1, youssoufia:1, chichaoua:1, kelaatsraghna:1, kelaa:1, azemmour:1,
  sidibennour:1, benslimane:1, bouskoura:1, darbouazza:1, nouaceur:1, mediouna:1,
  titmellil:1, zenata:1, fquihbensalah:1, kasbatadla:1, azilal:1, demnate:1,
  ouazzane:1, sefrou:1, boulemane:1, drarga:1, dcheira:1, tikiouine:1, maroc:1,
  morocco:1
};

function normalizeCityKey_(val) {
  return String(val || '')
    .trim()
    .toLowerCase()
    .replace(/[àáâãäå]/g, 'a')
    .replace(/[èéêë]/g, 'e')
    .replace(/[ìíîï]/g, 'i')
    .replace(/[òóôõö]/g, 'o')
    .replace(/[ùúûü]/g, 'u')
    .replace(/[ç]/g, 'c')
    .replace(/[^a-z0-9]/g, '');
}

function detectCountryFromCity_(city) {
  var raw = String(city || '').trim();
  if (!raw) return null;

  var frMarker = /(\(\s*fr\s*\)|\bfrance\b|\bfr$)/i;
  var maMarker = /(\(\s*ma\s*\)|\bmaroc\b|\bmorocco\b|\bma$)/i;
  if (frMarker.test(raw)) return 'FRANCE';
  if (maMarker.test(raw)) return 'MAROC';

  var norm = normalizeCityKey_(raw);
  if (!norm) return null;
  if (FRENCH_CITY_KEYS_[norm]) return 'FRANCE';
  if (MOROCCAN_CITY_KEYS_[norm]) return 'MAROC';

  var tokens = raw.split(/[,;/\-\s()]+/);
  for (var i = 0; i < tokens.length; i++) {
    var t = normalizeCityKey_(tokens[i]);
    if (t.length >= 3 && FRENCH_CITY_KEYS_[t]) return 'FRANCE';
  }
  for (var j = 0; j < tokens.length; j++) {
    var t2 = normalizeCityKey_(tokens[j]);
    if (t2.length >= 3 && MOROCCAN_CITY_KEYS_[t2]) return 'MAROC';
  }

  if (norm.indexOf('france') !== -1) return 'FRANCE';
  if (norm.indexOf('maroc') !== -1 || norm.indexOf('morocco') !== -1) return 'MAROC';
  return null;
}

function resolveOriginCountry_(departureCity, senderPhone, senderAddress, destinationCity) {
  var fromDep = detectCountryFromCity_(departureCity);
  if (fromDep) return fromDep;

  var rawPhone = String(senderPhone || '').trim().replace(/[\s\-().]/g, '');
  if (rawPhone.indexOf('+33') === 0 || rawPhone.indexOf('0033') === 0) return 'FRANCE';
  if (rawPhone.indexOf('+212') === 0 || rawPhone.indexOf('00212') === 0) return 'MAROC';
  if (rawPhone.indexOf('33') === 0 && rawPhone.length >= 11) return 'FRANCE';
  if (rawPhone.indexOf('212') === 0 && rawPhone.length >= 12) return 'MAROC';

  var address = String(senderAddress || '').trim();
  if (address) {
    var fromAddr = detectCountryFromCity_(address);
    if (fromAddr) return fromAddr;
  }

  var fromDest = detectCountryFromCity_(destinationCity);
  if (fromDest === 'MAROC') return 'FRANCE';
  if (fromDest === 'FRANCE') return 'MAROC';

  return 'MAROC';
}

// ---------- Onglets séparés BONS_MAROC et BONS_FRANCE (100% EUR) ----------

function syncCountrySheets() {
  var ss = getSpreadsheet_();
  var res = syncCountrySheets_(ss);
  Logger.log(JSON.stringify(res));
  return res;
}

function writeCountrySheetFast_(sheet, rows) {
  var width = BONS_HEADERS.length;
  var prevLastRow = sheet.getLastRow();
  var prevDataRows = Math.max(0, prevLastRow - 2);
  var canonicalLayout = Object.assign({}, CANONICAL_BONS_LAYOUT_, { width: width });
  if (rows.length > 0) {
    ensureSheetDimensions_(sheet, Math.max(rows.length + 5, 20), width);
    sheet.getRange(3, 1, rows.length, 1).setNumberFormat('@');
    var dataRange = sheet.getRange(3, 1, rows.length, width);
    dataRange.setValues(rows).setVerticalAlignment('middle');

    // Toujours repeindre les styles statiques pour éviter les anciens fonds rouges/verts collés
    var bgs = [];
    var fgs = [];
    var fws = [];
    var fls = [];
    for (var r = 0; r < rows.length; r++) {
      var st = computeVoucherRowStyle_(rows[r], r + 3, width, canonicalLayout);
      bgs.push(st.bgs);
      fgs.push(st.fgs);
      fws.push(st.fws);
      fls.push(st.fls);
    }
    dataRange.setBackgrounds(bgs).setFontColors(fgs).setFontWeights(fws).setFontLines(fls);

    var moneyCols = [14, 15, 16, 29];
    for (var mc = 0; mc < moneyCols.length; mc++) {
      sheet.getRange(3, moneyCols[mc] + 1, rows.length, 1).setNumberFormat('#,##0.00" €"');
    }
    sheet.getRange(3, 13, rows.length, 1).setNumberFormat('0');
    sheet.getRange(3, 14, rows.length, 1).setNumberFormat('0.0');
  }
  if (prevDataRows > rows.length) {
    var staleRange = sheet.getRange(3 + rows.length, 1, prevDataRows - rows.length, width);
    staleRange.clearContent();
    try { staleRange.setBackground('#FFFFFF').setFontColor('#1E293B').setFontWeight('normal').setFontLine('none'); } catch (ignoredReset) {}
  }
  try {
    applyBonsConditionalFormatting_(sheet, width, canonicalLayout, 3);
  } catch (ignoredCountryCf) {}
}

function syncCountrySheets_(ss, preloadedBons, fullFormat) {
  var bonsData = preloadedBons || loadPreloadedBonsData_(ss);
  var layout, values;
  if (bonsData && bonsData.layout && bonsData.values) {
    layout = bonsData.layout;
    values = bonsData.values;
  } else {
    var bonsSheet = ensureSheetWithHeaders_(ss, SHEET_BONS, BONS_HEADERS);
    layout = getBonsLayout_(bonsSheet);
    values = bonsSheet.getDataRange().getValues();
  }
  var marocRows = [];
  var franceRows = [];

  for (var i = 1; i < values.length; i++) {
    var r = values[i];
    var tracking = String(layout.tracking >= 0 ? (r[layout.tracking] || '') : '').trim();
    if (!tracking) continue;
    if (isVoucherRowDeleted_(r, layout)) continue;

    var v = rowToVoucher_(r, layout);
    var canonicalRow = voucherToRow_(v, {
      width: BONS_HEADERS.length,
      tracking: 0, date: 1, heureCreation: 2, departureCity: 3, destinationCity: 4,
      senderName: 5, senderCin: 6, senderPhone: 7, senderAddress: 8,
      recipientName: 9, recipientPhone: 10, recipientAddress: 11,
      isStudent: -1, totalColis: 12, totalWeightKg: 13,
      totalPrice: 14, advanceAmount: 15, remainingAmount: 16, currency: 17,
      paymentStatus: 18, paymentMethod: 19, status: 20,
      isValidated: 21, validatedBy: 22, remarks: 23,
      retrievalCode: 24, pickupCin: 25,
      isExternalTransport: 26, externalCarrierName: 27, externalCarrierVoucherRef: 28,
      externalCost: 29, detailArticles: 30,
      userId: 31, createdAt: 32, updatedAt: 33, updatedByUserId: 34, version: 35,
      bonReelPhotoUri: 36, casePhotosJson: 37
    });

    var country = resolveOriginCountry_(v.departureCity, v.senderPhone, v.senderAddress, v.destinationCity);
    if (country === 'FRANCE') {
      franceRows.push(canonicalRow);
    } else {
      marocRows.push(canonicalRow);
    }
  }

  var maSheet = ss.getSheetByName(SHEET_BONS_MAROC);
  var frSheet = ss.getSheetByName(SHEET_BONS_FRANCE);
  var canFastUpdateMa = !fullFormat && maSheet && maSheet.getLastRow() >= 2 && maSheet.getMaxColumns() >= BONS_HEADERS.length;
  var canFastUpdateFr = !fullFormat && frSheet && frSheet.getLastRow() >= 2 && frSheet.getMaxColumns() >= BONS_HEADERS.length;

  if (canFastUpdateMa) {
    writeCountrySheetFast_(maSheet, marocRows);
  } else {
    writeCountrySheet_(ss, SHEET_BONS_MAROC, '🇲🇦 BONS MAROC — Départ Maroc (100% EUR)', '#B91C1C', '#991B1B', '#FEF2F2', '#7F1D1D', marocRows);
  }
  if (canFastUpdateFr) {
    writeCountrySheetFast_(frSheet, franceRows);
  } else {
    writeCountrySheet_(ss, SHEET_BONS_FRANCE, '🇫🇷 BONS FRANCE — Départ France (100% EUR)', '#1D4ED8', '#1E3A8A', '#EFF6FF', '#1E3A8A', franceRows);
  }

  return { marocCount: marocRows.length, franceCount: franceRows.length };
}

function writeCountrySheet_(ss, sheetName, bannerTitle, tabColor, headerBgColor, summaryBgColor, summaryFgColor, rows) {
  var sheet = ss.getSheetByName(sheetName);
  if (!sheet) {
    sheet = ss.insertSheet(sheetName);
  }
  try {
    var existingFilter = sheet.getFilter();
    if (existingFilter) existingFilter.remove();
  } catch (ignoredRmF) {}

  safeBreakApartSheet_(sheet);
  sheet.clear();
  try { sheet.setTabColor(tabColor); } catch (ignoredTc) {}

  var width = BONS_HEADERS.length;
  // Google Sheets crée les nouveaux onglets avec 26 colonnes (A-Z) par défaut :
  // on garantit 38 colonnes (A-AL) et assez de lignes avant toute écriture/fusion.
  ensureSheetDimensions_(sheet, Math.max(rows.length + 10, 50), width);
  var canonicalLayout = {
    width: width,
    tracking: 0, date: 1, heureCreation: 2, departureCity: 3, destinationCity: 4,
    senderName: 5, senderCin: 6, senderPhone: 7, senderAddress: 8,
    recipientName: 9, recipientPhone: 10, recipientAddress: 11,
    totalColis: 12, totalWeightKg: 13,
    totalPrice: 14, advanceAmount: 15, remainingAmount: 16, currency: 17,
    paymentStatus: 18, paymentMethod: 19, status: 20,
    isValidated: 21, validatedBy: 22, remarks: 23,
    retrievalCode: 24, pickupCin: 25,
    isExternalTransport: 26, externalCarrierName: 27, externalCarrierVoucherRef: 28,
    externalCost: 29, detailArticles: 30,
    userId: 31, createdAt: 32, updatedAt: 33, updatedByUserId: 34, version: 35,
    bonReelPhotoUri: 36, casePhotosJson: 37
  };

  // Ligne 1 : Barre de résumé en direct (compatible FR/EN via setFormulaLocale_)
  sheet.getRange(1, 1, 1, 12).merge().setValue(bannerTitle);
  setFormulaLocale_(sheet.getRange(1, 13), '=SUM(M3:M)', ss);
  setFormulaLocale_(sheet.getRange(1, 14), '=SUM(N3:N)', ss);
  setFormulaLocale_(sheet.getRange(1, 15), '=SUM(O3:O)', ss);
  setFormulaLocale_(sheet.getRange(1, 16), '=SUM(P3:P)', ss);
  setFormulaLocale_(sheet.getRange(1, 17), '=SUM(Q3:Q)', ss);
  sheet.getRange(1, 18).setValue('EUR');
  setFormulaLocale_(sheet.getRange(1, 19, 1, 11).merge(), '="Bons actifs : "&COUNTA(A3:A)&"  |  Livrés : "&COUNTIF(U3:U,"LIVRE")&"  |  Reste : "&ROUND(SUM(Q3:Q),2)&" €"', ss);
  setFormulaLocale_(sheet.getRange(1, 30), '=SUM(AD3:AD)', ss);
  sheet.getRange(1, 31, 1, width - 30).merge().setValue('Synchronisé automatiquement depuis BONS (avec photos Google Drive)');

  sheet.getRange(1, 1, 1, width)
    .setBackground(summaryBgColor)
    .setFontColor(summaryFgColor)
    .setFontWeight('bold')
    .setFontSize(10)
    .setVerticalAlignment('middle');
  sheet.getRange(1, 1, 1, 1).setHorizontalAlignment('left').setFontSize(11);
  sheet.getRange(1, 13, 1, 6).setHorizontalAlignment('right');
  sheet.getRange(1, 18).setHorizontalAlignment('center');
  sheet.getRange(1, 30).setHorizontalAlignment('right');
  sheet.getRange(1, 13).setNumberFormat('0" colis"');
  sheet.getRange(1, 14).setNumberFormat('0.0" kg"');
  sheet.getRange(1, 15, 1, 3).setNumberFormat('#,##0.00" €"');
  sheet.getRange(1, 30).setNumberFormat('#,##0.00" €"');
  sheet.setRowHeight(1, 32);

  // Ligne 2 : En-têtes des 38 colonnes
  sheet.getRange(2, 1, 1, width).setValues([BONS_HEADERS])
    .setBackground(headerBgColor)
    .setFontColor('#FFFFFF')
    .setFontWeight('bold')
    .setFontSize(10)
    .setHorizontalAlignment('center')
    .setVerticalAlignment('middle')
    .setWrap(true);
  sheet.setRowHeight(2, 36);
  sheet.setFrozenRows(2);

  // Largeurs confortables
  setColWidthSafe_(sheet, 0, 118);
  setColWidthSafe_(sheet, 1, 98);
  setColWidthSafe_(sheet, 3, 128);
  setColWidthSafe_(sheet, 4, 128);
  setColWidthSafe_(sheet, 5, 148);
  setColWidthSafe_(sheet, 7, 132);
  setColWidthSafe_(sheet, 9, 148);
  setColWidthSafe_(sheet, 10, 132);
  setColWidthSafe_(sheet, 12, 92);
  setColWidthSafe_(sheet, 13, 98);
  setColWidthSafe_(sheet, 14, 116);
  setColWidthSafe_(sheet, 15, 116);
  setColWidthSafe_(sheet, 16, 116);
  setColWidthSafe_(sheet, 17, 74);
  setColWidthSafe_(sheet, 18, 120);
  setColWidthSafe_(sheet, 20, 140);
  setColWidthSafe_(sheet, 23, 210);
  setColWidthSafe_(sheet, 25, 120);
  setColWidthSafe_(sheet, 29, 120);
  setColWidthSafe_(sheet, 30, 260);
  setColWidthSafe_(sheet, 31, 100);
  setColWidthSafe_(sheet, 36, 180);
  setColWidthSafe_(sheet, 37, 220);

  // Lignes 3..N : Données pures triées (aucune ligne TOTAL parasite en bas)
  if (rows.length > 0) {
    // Assurer que les colonnes texte préservent les zéros initiaux
    var textCols = [0, 1, 2, 6, 7, 10, 24, 25, 28, 31, 32, 33, 34, 36, 37];
    for (var tc = 0; tc < textCols.length; tc++) {
      sheet.getRange(3, textCols[tc] + 1, rows.length, 1).setNumberFormat('@');
    }

    var dataRange = sheet.getRange(3, 1, rows.length, width);
    dataRange.setValues(rows).setVerticalAlignment('middle');

    var bgs = [];
    var fgs = [];
    var fws = [];
    var fls = [];
    for (var r = 0; r < rows.length; r++) {
      var st = computeVoucherRowStyle_(rows[r], r + 3, width, canonicalLayout);
      bgs.push(st.bgs);
      fgs.push(st.fgs);
      fws.push(st.fws);
      fls.push(st.fls);
    }
    dataRange.setBackgrounds(bgs).setFontColors(fgs).setFontWeights(fws).setFontLines(fls);

    var moneyCols = [14, 15, 16, 29];
    for (var mc = 0; mc < moneyCols.length; mc++) {
      sheet.getRange(3, moneyCols[mc] + 1, rows.length, 1).setNumberFormat('#,##0.00" €"');
    }
    sheet.getRange(3, 13, rows.length, 1).setNumberFormat('0');
    sheet.getRange(3, 14, rows.length, 1).setNumberFormat('0.0');
  }

  try {
    applyBonsConditionalFormatting_(sheet, width, canonicalLayout, 3);
  } catch (ignoredCountryCfFull) {}

  try {
    sheet.getRange(2, 1, Math.max(rows.length + 1, 2), width).createFilter();
  } catch (ignoredFilter) {}
}

// ---------- Tableau de bord & PARAMETRES (100% formules en direct) ----------

function rebuildParametersDashboard() {
  var ss = getSpreadsheet_();
  var res = rebuildParametersDashboard_(ss);
  Logger.log(JSON.stringify(res));
  return res;
}

function rebuildParametersDashboard_(ss) {
  var dash = ss.getSheetByName(SHEET_PARAMETRES);
  if (!dash) {
    dash = ss.insertSheet(SHEET_PARAMETRES);
  }
  try {
    var oldFilter = dash.getFilter();
    if (oldFilter) oldFilter.remove();
  } catch (ignoredF) {}

  safeBreakApartSheet_(dash);
  dash.clear();
  try { dash.setTabColor('#0F766E'); } catch (ignoredTc) {}

  var colCount = 8;
  ensureSheetDimensions_(dash, 150, colCount);
  var widths = [250, 145, 145, 145, 110, 110, 130, 135];
  for (var w = 0; w < widths.length; w++) {
    dash.setColumnWidth(w + 1, widths[w]);
  }

  // Références dynamiques exactes aux colonnes de BONS_MAROC / BONS_FRANCE (ligne 3+)
  var MA = "'" + SHEET_BONS_MAROC + "'";
  var FR = "'" + SHEET_BONS_FRANCE + "'";
  var ALL = "'" + SHEET_BONS + "'";
  var USR = "'" + SHEET_USERS + "'";
  var HST = "'" + SHEET_HISTORY + "'";

  var cTrack = colIndexToLetter_(getHeaderIndex_(BONS_HEADERS, 'N° Suivi'));
  var cDest = colIndexToLetter_(getHeaderIndex_(BONS_HEADERS, 'Ville Arrivée'));
  var cColis = colIndexToLetter_(getHeaderIndex_(BONS_HEADERS, 'Nombre Colis'));
  var cWeight = colIndexToLetter_(getHeaderIndex_(BONS_HEADERS, 'Poids Total (kg)'));
  var cPrice = colIndexToLetter_(getHeaderIndex_(BONS_HEADERS, 'Prix Total (€)'));
  var cAdv = colIndexToLetter_(getHeaderIndex_(BONS_HEADERS, 'Avance Versée (€)'));
  var cRem = colIndexToLetter_(getHeaderIndex_(BONS_HEADERS, 'Reste à Payer (€)'));
  var cCurr = colIndexToLetter_(getHeaderIndex_(BONS_HEADERS, 'Devise'));
  var cPaySt = colIndexToLetter_(getHeaderIndex_(BONS_HEADERS, 'Statut Paiement'));
  var cPayM = colIndexToLetter_(getHeaderIndex_(BONS_HEADERS, 'Mode Règlement'));
  var cStat = colIndexToLetter_(getHeaderIndex_(BONS_HEADERS, 'Statut Acheminement'));
  var cVal = colIndexToLetter_(getHeaderIndex_(BONS_HEADERS, 'Validé Direction'));
  var cRemark = colIndexToLetter_(getHeaderIndex_(BONS_HEADERS, 'Remarque / Consigne'));
  var cCode = colIndexToLetter_(getHeaderIndex_(BONS_HEADERS, 'Code Retrait'));
  var cCin = colIndexToLetter_(getHeaderIndex_(BONS_HEADERS, 'CIN Retrait'));
  var cExt = colIndexToLetter_(getHeaderIndex_(BONS_HEADERS, 'Transport Externe'));
  var cExtCost = colIndexToLetter_(getHeaderIndex_(BONS_HEADERS, 'Coût Sous-Traitance (€)'));
  var cUser = colIndexToLetter_(getHeaderIndex_(BONS_HEADERS, 'User ID'));

  var curRow = 1;

  function sectionBanner(title, bg) {
    ensureSheetDimensions_(dash, curRow + 5, colCount);
    dash.getRange(curRow, 1, 1, colCount).merge()
      .setValue(title)
      .setBackground(bg || '#1E293B')
      .setFontColor('#FFFFFF')
      .setFontWeight('bold')
      .setFontSize(11)
      .setHorizontalAlignment('left')
      .setVerticalAlignment('middle');
    dash.setRowHeight(curRow, 28);
    curRow++;
  }

  function tableHeader(labels, bg) {
    ensureSheetDimensions_(dash, curRow + 5, colCount);
    var r = dash.getRange(curRow, 1, 1, labels.length);
    r.setValues([labels])
      .setBackground(bg || '#334155')
      .setFontColor('#FFFFFF')
      .setFontWeight('bold')
      .setFontSize(9.5)
      .setHorizontalAlignment('center')
      .setVerticalAlignment('middle')
      .setWrap(true);
    dash.getRange(curRow, 1).setHorizontalAlignment('left');
    dash.setRowHeight(curRow, 26);
    curRow++;
  }

  function styleEuro(rowIdx, startCol, count) {
    dash.getRange(rowIdx, startCol, 1, count).setNumberFormat('#,##0.00" €"').setHorizontalAlignment('right');
  }
  function stylePct(rowIdx, startCol, count) {
    dash.getRange(rowIdx, startCol, 1, count).setNumberFormat('0.0%').setHorizontalAlignment('right');
  }
  function styleInt(rowIdx, startCol, count) {
    dash.getRange(rowIdx, startCol, 1, count).setNumberFormat('#,##0').setHorizontalAlignment('right');
  }
  function styleDec(rowIdx, startCol, count) {
    dash.getRange(rowIdx, startCol, 1, count).setNumberFormat('#,##0.0').setHorizontalAlignment('right');
  }

  function setF(r, c, formula) {
    return setFormulaLocale_(dash.getRange(r, c), formula, ss);
  }

  // En-tête principal
  dash.getRange(curRow, 1, 1, colCount).merge()
    .setValue('LOYALIS TRANS — TABLEAU DE BORD & PARAMÈTRES GÉNÉRAUX (100% EURO €)')
    .setBackground('#0F172A')
    .setFontColor('#FFFFFF')
    .setFontWeight('bold')
    .setFontSize(14)
    .setHorizontalAlignment('center')
    .setVerticalAlignment('middle');
  dash.setRowHeight(curRow, 38);
  curRow++;

  dash.getRange(curRow, 1, 1, colCount).merge()
    .setValue('Calculs automatiques en direct (FR/EN) • Devise unique : EUR (€) • PIN 4 chiffres visible dans UTILISATEURS (col. M) • Maj : ' + formatIsoNow_())
    .setBackground('#EA580C')
    .setFontColor('#FFFFFF')
    .setFontWeight('bold')
    .setFontSize(9.5)
    .setHorizontalAlignment('center')
    .setVerticalAlignment('middle');
  dash.setRowHeight(curRow, 24);
  dash.setFrozenRows(2);
  curRow += 2;

  // 1. INFORMATIONS GÉNÉRALES & ORGANISATION DU CLASSEUR
  sectionBanner('1. PARAMÈTRES GÉNÉRAUX & ONGLETS DU CLASSEUR', '#0F766E');
  var infoRows = [
    ['Nom de l\'agence', 'Loyalis Trans', 'Onglet maître (Sync App)', SHEET_BONS],
    ['Devise officielle', 'EUR (€) — 100% Euro', 'Onglet Maroc (actifs)', SHEET_BONS_MAROC],
    ['Sécurité connexion', 'Code PIN à 4 chiffres (col. M UTILISATEURS)', 'Onglet France (actifs)', SHEET_BONS_FRANCE],
    ['Identifiants comptes', 'prenom.nom (propre, ex: karim.benali)', 'Onglet Comptes', SHEET_USERS],
    ['Total comptes enregistrés', '=COUNTA(' + USR + '!A2:A)', 'Onglet Journal d\'audit', SHEET_HISTORY],
    ['Comptes actifs / attente / suspendus', '=COUNTIF(' + USR + '!I2:I,"ACTIF")&" actifs / "&COUNTIF(' + USR + '!I2:I,"EN_ATTENTE")&" en attente / "&COUNTIF(' + USR + '!I2:I,"SUSPENDU")&" suspendus"', 'Opérations journalisées', '=COUNTA(' + HST + '!A2:A)']
  ];
  for (var ir = 0; ir < infoRows.length; ir++) {
    var rowBg = (ir % 2 === 0) ? '#FFFFFF' : '#F8FAFC';
    dash.getRange(curRow, 1).setValue(infoRows[ir][0]).setFontWeight('bold').setBackground('#F1F5F9');
    var v1 = infoRows[ir][1];
    dash.getRange(curRow, 2, 1, 3).merge().setBackground(rowBg);
    if (String(v1).indexOf('=') === 0) setF(curRow, 2, v1);
    else dash.getRange(curRow, 2).setValue(v1);

    dash.getRange(curRow, 5, 1, 2).merge().setValue(infoRows[ir][2]).setFontWeight('bold').setBackground('#F1F5F9');
    var v2 = infoRows[ir][3];
    dash.getRange(curRow, 7, 1, 2).merge().setBackground(rowBg);
    if (String(v2).indexOf('=') === 0) setF(curRow, 7, v2);
    else dash.getRange(curRow, 7).setValue(v2);
    dash.setRowHeight(curRow, 22);
    curRow++;
  }
  curRow++;

  // 2. COMPARATIF GLOBAL MAROC vs FRANCE
  sectionBanner('2. SYNTHÈSE FINANCIÈRE & OPÉRATIONNELLE : 🇲🇦 MAROC vs 🇫🇷 FRANCE', '#1E3A8A');
  tableHeader(['Indicateur clé', '🇲🇦 MAROC', '🇫🇷 FRANCE', '🌍 TOTAL GLOBAL', '% Maroc', '% France', 'Remarque', 'État'], '#1E40AF');

  var kpiStart = curRow;
  var kpis = [
    ['Nombre de bons (actifs)', '=COUNTA(' + MA + '!' + cTrack + '3:' + cTrack + ')', '=COUNTA(' + FR + '!' + cTrack + '3:' + cTrack + ')', 'int', 'Hors lignes supprimées'],
    ['Bons en cours (actifs)', '=COUNTIFS(' + MA + '!' + cTrack + '3:' + cTrack + ',"<>",' + MA + '!' + cStat + '3:' + cStat + ',"<>LIVRE",' + MA + '!' + cStat + '3:' + cStat + ',"<>ANNULE")', '=COUNTIFS(' + FR + '!' + cTrack + '3:' + cTrack + ',"<>",' + FR + '!' + cStat + '3:' + cStat + ',"<>LIVRE",' + FR + '!' + cStat + '3:' + cStat + ',"<>ANNULE")', 'int', 'En attente / Transit / Arrivé'],
    ['Bons livrés (archives)', '=COUNTIF(' + MA + '!' + cStat + '3:' + cStat + ',"LIVRE")', '=COUNTIF(' + FR + '!' + cStat + '3:' + cStat + ',"LIVRE")', 'int', 'Clôturés & livrés'],
    ['Bons annulés', '=COUNTIF(' + MA + '!' + cStat + '3:' + cStat + ',"ANNULE")', '=COUNTIF(' + FR + '!' + cStat + '3:' + cStat + ',"ANNULE")', 'int', 'À vérifier'],
    ['Total colis expédiés', '=SUM(' + MA + '!' + cColis + '3:' + cColis + ')', '=SUM(' + FR + '!' + cColis + '3:' + cColis + ')', 'int', 'Quantité réelle totale'],
    ['Poids total (kg)', '=SUM(' + MA + '!' + cWeight + '3:' + cWeight + ')', '=SUM(' + FR + '!' + cWeight + '3:' + cWeight + ')', 'dec', 'Somme des poids'],
    ['Chiffre d\'affaires (€)', '=SUM(' + MA + '!' + cPrice + '3:' + cPrice + ')', '=SUM(' + FR + '!' + cPrice + '3:' + cPrice + ')', 'eur', 'Prix total facturé'],
    ['Encaissé / Avances (€)', '=SUM(' + MA + '!' + cAdv + '3:' + cAdv + ')', '=SUM(' + FR + '!' + cAdv + '3:' + cAdv + ')', 'eur', 'Montants reçus'],
    ['Reste à payer (€)', '=SUM(' + MA + '!' + cRem + '3:' + cRem + ')', '=SUM(' + FR + '!' + cRem + '3:' + cRem + ')', 'eur', 'À recouvrer'],
    ['Coût sous-traitance (€)', '=SUM(' + MA + '!' + cExtCost + '3:' + cExtCost + ')', '=SUM(' + FR + '!' + cExtCost + '3:' + cExtCost + ')', 'eur', 'Transport externe'],
    ['Marge nette estimée (€)', '=B' + (kpiStart + 6) + '-B' + (kpiStart + 9), '=C' + (kpiStart + 6) + '-C' + (kpiStart + 9), 'eur', 'CA − Sous-traitance']
  ];

  for (var ki = 0; ki < kpis.length; ki++) {
    var rIdx = curRow;
    var k = kpis[ki];
    var isHighlight = (ki === 6 || ki === 8 || ki === 10);
    var bgK = ki === 10 ? '#ECFDF5' : (ki === 8 ? '#FEF2F2' : (ki === 6 ? '#EFF6FF' : ((ki % 2 === 0) ? '#FFFFFF' : '#F8FAFC')));
    dash.getRange(rIdx, 1, 1, colCount).setBackground(bgK);
    dash.getRange(rIdx, 1).setValue(k[0]).setFontWeight(isHighlight ? 'bold' : 'normal');
    setF(rIdx, 2, k[1]).setFontWeight(isHighlight ? 'bold' : 'normal');
    setF(rIdx, 3, k[2]).setFontWeight(isHighlight ? 'bold' : 'normal');
    setF(rIdx, 4, '=B' + rIdx + '+C' + rIdx).setFontWeight('bold');
    setF(rIdx, 5, '=IFERROR(B' + rIdx + '/D' + rIdx + ',0)');
    setF(rIdx, 6, '=IFERROR(C' + rIdx + '/D' + rIdx + ',0)');
    dash.getRange(rIdx, 7).setValue(k[4]).setFontColor('#475569').setFontSize(9);
    dash.getRange(rIdx, 8).setValue('OK').setHorizontalAlignment('center').setFontColor('#166534').setFontWeight('bold');
    if (k[3] === 'eur') styleEuro(rIdx, 2, 3);
    else if (k[3] === 'dec') styleDec(rIdx, 2, 3);
    else styleInt(rIdx, 2, 3);
    stylePct(rIdx, 5, 2);
    dash.setRowHeight(rIdx, isHighlight ? 25 : 22);
    curRow++;
  }

  // Ratios dérivés (Taux d'encaissement + Panier moyen)
  var caRow = kpiStart + 6;
  var advRow = kpiStart + 7;
  var nbRow = kpiStart;
  var ratios = [
    ['Taux d\'encaissement (%)', '=IFERROR(B' + advRow + '/B' + caRow + ',0)', '=IFERROR(C' + advRow + '/C' + caRow + ',0)', '=IFERROR(D' + advRow + '/D' + caRow + ',0)', 'pct', 'Encaissé / CA'],
    ['Panier moyen par bon (€)', '=IFERROR(B' + caRow + '/B' + nbRow + ',0)', '=IFERROR(C' + caRow + '/C' + nbRow + ',0)', '=IFERROR(D' + caRow + '/D' + nbRow + ',0)', 'eur', 'CA / Nombre de bons']
  ];
  for (var ri = 0; ri < ratios.length; ri++) {
    var rr = curRow;
    dash.getRange(rr, 1, 1, colCount).setBackground('#F1F5F9');
    dash.getRange(rr, 1).setValue(ratios[ri][0]).setFontWeight('bold');
    setF(rr, 2, ratios[ri][1]).setFontWeight('bold');
    setF(rr, 3, ratios[ri][2]).setFontWeight('bold');
    setF(rr, 4, ratios[ri][3]).setFontWeight('bold');
    dash.getRange(rr, 5, 1, 2).merge().setValue('—').setHorizontalAlignment('center').setFontColor('#64748B');
    dash.getRange(rr, 7).setValue(ratios[ri][5]).setFontColor('#475569').setFontSize(9);
    dash.getRange(rr, 8).setValue('LIVE').setHorizontalAlignment('center').setFontColor('#0369A1').setFontWeight('bold');
    if (ratios[ri][4] === 'pct') stylePct(rr, 2, 3);
    else styleEuro(rr, 2, 3);
    dash.setRowHeight(rr, 23);
    curRow++;
  }
  curRow++;

  // 3. RÉPARTITION PAR STATUT D'ACHEMINEMENT
  sectionBanner('3. SUIVI DES STATUTS D\'ACHEMINEMENT', '#4338CA');
  tableHeader(['Statut', '🇲🇦 Maroc', '🇫🇷 France', 'Total Bons', '% du Total', 'Total Colis', 'CA (€)', 'Reste (€)'], '#4F46E5');
  var statusDefs = [
    ['EN_ATTENTE', 'En attente'],
    ['EN_TRANSIT', 'En transit'],
    ['ARRIVE_AGENCE', 'Arrivé agence'],
    ['LIVRE', 'Livré'],
    ['ANNULE', 'Annulé']
  ];
  var stStart = curRow;
  for (var si = 0; si < statusDefs.length; si++) {
    var code = statusDefs[si][0];
    var sr = curRow;
    dash.getRange(sr, 1, 1, colCount).setBackground((si % 2 === 0) ? '#FFFFFF' : '#F8FAFC');
    dash.getRange(sr, 1).setValue(statusDefs[si][1] + ' (' + code + ')').setFontWeight('bold');
    setF(sr, 2, '=COUNTIF(' + MA + '!' + cStat + '3:' + cStat + ',"' + code + '")');
    setF(sr, 3, '=COUNTIF(' + FR + '!' + cStat + '3:' + cStat + ',"' + code + '")');
    setF(sr, 4, '=B' + sr + '+C' + sr).setFontWeight('bold');
    setF(sr, 5, '=IFERROR(D' + sr + '/$D$' + (stStart + statusDefs.length) + ',0)');
    setF(sr, 6, '=SUMIF(' + MA + '!' + cStat + '3:' + cStat + ',"' + code + '",' + MA + '!' + cColis + '3:' + cColis + ')+SUMIF(' + FR + '!' + cStat + '3:' + cStat + ',"' + code + '",' + FR + '!' + cColis + '3:' + cColis + ')');
    setF(sr, 7, '=SUMIF(' + MA + '!' + cStat + '3:' + cStat + ',"' + code + '",' + MA + '!' + cPrice + '3:' + cPrice + ')+SUMIF(' + FR + '!' + cStat + '3:' + cStat + ',"' + code + '",' + FR + '!' + cPrice + '3:' + cPrice + ')');
    setF(sr, 8, '=SUMIF(' + MA + '!' + cStat + '3:' + cStat + ',"' + code + '",' + MA + '!' + cRem + '3:' + cRem + ')+SUMIF(' + FR + '!' + cStat + '3:' + cStat + ',"' + code + '",' + FR + '!' + cRem + '3:' + cRem + ')');
    styleInt(sr, 2, 3);
    stylePct(sr, 5, 1);
    styleInt(sr, 6, 1);
    styleEuro(sr, 7, 2);
    dash.setRowHeight(sr, 22);
    curRow++;
  }
  var stEnd = curRow - 1;
  dash.getRange(curRow, 1, 1, colCount).setBackground('#E2E8F0').setFontWeight('bold');
  dash.getRange(curRow, 1).setValue('TOTAL STATUTS');
  setF(curRow, 2, '=SUM(B' + stStart + ':B' + stEnd + ')');
  setF(curRow, 3, '=SUM(C' + stStart + ':C' + stEnd + ')');
  setF(curRow, 4, '=SUM(D' + stStart + ':D' + stEnd + ')');
  setF(curRow, 5, '=SUM(E' + stStart + ':E' + stEnd + ')');
  setF(curRow, 6, '=SUM(F' + stStart + ':F' + stEnd + ')');
  setF(curRow, 7, '=SUM(G' + stStart + ':G' + stEnd + ')');
  setF(curRow, 8, '=SUM(H' + stStart + ':H' + stEnd + ')');
  styleInt(curRow, 2, 3);
  stylePct(curRow, 5, 1);
  styleInt(curRow, 6, 1);
  styleEuro(curRow, 7, 2);
  dash.setRowHeight(curRow, 24);
  curRow += 2;

  // 4. PAIEMENTS & MODES DE RÈGLEMENT
  sectionBanner('4. SITUATION DES PAIEMENTS & MODES DE RÈGLEMENT', '#15803D');
  tableHeader(['Statut Paiement', '🇲🇦 Maroc', '🇫🇷 France', 'Total Bons', '% du Total', 'CA (€)', 'Encaissé (€)', 'Reste (€)'], '#166534');
  var payDefs = [
    ['PAYE', 'Payé'],
    ['AVANCE', 'Avance versée'],
    ['NON_PAYE', 'Non payé']
  ];
  var pStart = curRow;
  for (var pi = 0; pi < payDefs.length; pi++) {
    var pCode = payDefs[pi][0];
    var pr = curRow;
    dash.getRange(pr, 1, 1, colCount).setBackground((pi % 2 === 0) ? '#FFFFFF' : '#F8FAFC');
    dash.getRange(pr, 1).setValue(payDefs[pi][1] + ' (' + pCode + ')').setFontWeight('bold');
    setF(pr, 2, '=COUNTIF(' + MA + '!' + cPaySt + '3:' + cPaySt + ',"' + pCode + '")');
    setF(pr, 3, '=COUNTIF(' + FR + '!' + cPaySt + '3:' + cPaySt + ',"' + pCode + '")');
    setF(pr, 4, '=B' + pr + '+C' + pr).setFontWeight('bold');
    setF(pr, 5, '=IFERROR(D' + pr + '/$D$' + (pStart + payDefs.length) + ',0)');
    setF(pr, 6, '=SUMIF(' + MA + '!' + cPaySt + '3:' + cPaySt + ',"' + pCode + '",' + MA + '!' + cPrice + '3:' + cPrice + ')+SUMIF(' + FR + '!' + cPaySt + '3:' + cPaySt + ',"' + pCode + '",' + FR + '!' + cPrice + '3:' + cPrice + ')');
    setF(pr, 7, '=SUMIF(' + MA + '!' + cPaySt + '3:' + cPaySt + ',"' + pCode + '",' + MA + '!' + cAdv + '3:' + cAdv + ')+SUMIF(' + FR + '!' + cPaySt + '3:' + cPaySt + ',"' + pCode + '",' + FR + '!' + cAdv + '3:' + cAdv + ')');
    setF(pr, 8, '=SUMIF(' + MA + '!' + cPaySt + '3:' + cPaySt + ',"' + pCode + '",' + MA + '!' + cRem + '3:' + cRem + ')+SUMIF(' + FR + '!' + cPaySt + '3:' + cPaySt + ',"' + pCode + '",' + FR + '!' + cRem + '3:' + cRem + ')');
    styleInt(pr, 2, 3);
    stylePct(pr, 5, 1);
    styleEuro(pr, 6, 3);
    dash.setRowHeight(pr, 22);
    curRow++;
  }
  var pEnd = curRow - 1;
  dash.getRange(curRow, 1, 1, colCount).setBackground('#E2E8F0').setFontWeight('bold');
  dash.getRange(curRow, 1).setValue('TOTAL PAIEMENTS');
  setF(curRow, 2, '=SUM(B' + pStart + ':B' + pEnd + ')');
  setF(curRow, 3, '=SUM(C' + pStart + ':C' + pEnd + ')');
  setF(curRow, 4, '=SUM(D' + pStart + ':D' + pEnd + ')');
  setF(curRow, 5, '=SUM(E' + pStart + ':E' + pEnd + ')');
  setF(curRow, 6, '=SUM(F' + pStart + ':F' + pEnd + ')');
  setF(curRow, 7, '=SUM(G' + pStart + ':G' + pEnd + ')');
  setF(curRow, 8, '=SUM(H' + pStart + ':H' + pEnd + ')');
  styleInt(curRow, 2, 3);
  stylePct(curRow, 5, 1);
  styleEuro(curRow, 6, 3);
  dash.setRowHeight(curRow, 24);
  curRow++;

  tableHeader(['Mode de Règlement', '🇲🇦 Maroc', '🇫🇷 France', 'Total Bons', '% du Total', 'CA (€)', 'Encaissé (€)', 'Reste (€)'], '#047857');
  var mDefs = [
    ['ESPECES', 'Espèces'],
    ['VIREMENT', 'Virement'],
    ['CHEQUE', 'Chèque'],
    ['A_LA_LIVRAISON', 'À la livraison']
  ];
  var mStart = curRow;
  for (var mi = 0; mi < mDefs.length; mi++) {
    var mCode = mDefs[mi][0];
    var mr = curRow;
    dash.getRange(mr, 1, 1, colCount).setBackground((mi % 2 === 0) ? '#FFFFFF' : '#F8FAFC');
    dash.getRange(mr, 1).setValue(mDefs[mi][1] + ' (' + mCode + ')').setFontWeight('bold');
    setF(mr, 2, '=COUNTIF(' + MA + '!' + cPayM + '3:' + cPayM + ',"' + mCode + '")');
    setF(mr, 3, '=COUNTIF(' + FR + '!' + cPayM + '3:' + cPayM + ',"' + mCode + '")');
    setF(mr, 4, '=B' + mr + '+C' + mr).setFontWeight('bold');
    setF(mr, 5, '=IFERROR(D' + mr + '/$D$' + (mStart + mDefs.length) + ',0)');
    setF(mr, 6, '=SUMIF(' + MA + '!' + cPayM + '3:' + cPayM + ',"' + mCode + '",' + MA + '!' + cPrice + '3:' + cPrice + ')+SUMIF(' + FR + '!' + cPayM + '3:' + cPayM + ',"' + mCode + '",' + FR + '!' + cPrice + '3:' + cPrice + ')');
    setF(mr, 7, '=SUMIF(' + MA + '!' + cPayM + '3:' + cPayM + ',"' + mCode + '",' + MA + '!' + cAdv + '3:' + cAdv + ')+SUMIF(' + FR + '!' + cPayM + '3:' + cPayM + ',"' + mCode + '",' + FR + '!' + cAdv + '3:' + cAdv + ')');
    setF(mr, 8, '=SUMIF(' + MA + '!' + cPayM + '3:' + cPayM + ',"' + mCode + '",' + MA + '!' + cRem + '3:' + cRem + ')+SUMIF(' + FR + '!' + cPayM + '3:' + cPayM + ',"' + mCode + '",' + FR + '!' + cRem + '3:' + cRem + ')');
    styleInt(mr, 2, 3);
    stylePct(mr, 5, 1);
    styleEuro(mr, 6, 3);
    dash.setRowHeight(mr, 22);
    curRow++;
  }
  var mEnd = curRow - 1;
  dash.getRange(curRow, 1, 1, colCount).setBackground('#E2E8F0').setFontWeight('bold');
  dash.getRange(curRow, 1).setValue('TOTAL MODES');
  setF(curRow, 2, '=SUM(B' + mStart + ':B' + mEnd + ')');
  setF(curRow, 3, '=SUM(C' + mStart + ':C' + mEnd + ')');
  setF(curRow, 4, '=SUM(D' + mStart + ':D' + mEnd + ')');
  setF(curRow, 5, '=SUM(E' + mStart + ':E' + mEnd + ')');
  setF(curRow, 6, '=SUM(F' + mStart + ':F' + mEnd + ')');
  setF(curRow, 7, '=SUM(G' + mStart + ':G' + mEnd + ')');
  setF(curRow, 8, '=SUM(H' + mStart + ':H' + mEnd + ')');
  styleInt(curRow, 2, 3);
  stylePct(curRow, 5, 1);
  styleEuro(curRow, 6, 3);
  dash.setRowHeight(curRow, 24);
  curRow += 2;

  var bonsSheet = ensureSheetWithHeaders_(ss, SHEET_BONS, BONS_HEADERS);
  var bLayout = getBonsLayout_(bonsSheet);
  var cRemarkAll = bLayout.remarks >= 0 ? colIndexToLetter_(bLayout.remarks) : cRemark;

  // 5. CONTRÔLE QUALITÉ & CONFORMITÉ
  sectionBanner('5. CONTRÔLE QUALITÉ & CONFORMITÉ (DOIT ÊTRE SANS ERREUR)', '#B45309');
  tableHeader(['Contrôle', '🇲🇦 Maroc', '🇫🇷 France', 'Total', 'Attendu', 'Statut', 'Explication', '—'], '#92400E');
  var checks = [
    ['Bons validés Direction (OUI)', '=COUNTIF(' + MA + '!' + cVal + '3:' + cVal + ',"OUI")', '=COUNTIF(' + FR + '!' + cVal + '3:' + cVal + ',"OUI")', '=B%R%+C%R%', '—', 'Info', 'Contrôle validé'],
    ['Bons non validés (NON)', '=COUNTIF(' + MA + '!' + cVal + '3:' + cVal + ',"NON")', '=COUNTIF(' + FR + '!' + cVal + '3:' + cVal + ',"NON")', '=B%R%+C%R%', '—', 'Info', 'En attente de validation'],
    ['Transport externe (sous-traitance)', '=COUNTIF(' + MA + '!' + cExt + '3:' + cExt + ',"OUI")', '=COUNTIF(' + FR + '!' + cExt + '3:' + cExt + ',"OUI")', '=B%R%+C%R%', '—', 'Info', 'Confiés à un partenaire'],
    ['Bons avec remarque / consigne', '=COUNTIF(' + MA + '!' + cRemark + '3:' + cRemark + ',"<>")', '=COUNTIF(' + FR + '!' + cRemark + '3:' + cRemark + ',"<>")', '=B%R%+C%R%', '—', 'Info', 'Consigne visible'],
    ['Bons avec CIN Retrait renseigné', '=COUNTIF(' + MA + '!' + cCin + '3:' + cCin + ',"<>")', '=COUNTIF(' + FR + '!' + cCin + '3:' + cCin + ',"<>")', '=B%R%+C%R%', '—', 'Info', 'Preuve de retrait'],
    ['Bons avec Code Retrait', '=COUNTIF(' + MA + '!' + cCode + '3:' + cCode + ',"<>")', '=COUNTIF(' + FR + '!' + cCode + '3:' + cCode + ',"<>")', '=B%R%+C%R%', '—', 'Info', 'Code sécurisé'],
    ['Lignes supprimées (dans BONS)', '—', '—', '=COUNTIF(' + ALL + '!' + cRemarkAll + '2:' + cRemarkAll + ',"[SUPPRIM*")', '—', 'Audit', 'Exclues de Maroc/France'],
    ['Bons avec devise ≠ EUR', '=COUNTIFS(' + MA + '!' + cCurr + '3:' + cCurr + ',"<>",' + MA + '!' + cCurr + '3:' + cCurr + ',"<>EUR")', '=COUNTIFS(' + FR + '!' + cCurr + '3:' + cCurr + ',"<>",' + FR + '!' + cCurr + '3:' + cCurr + ',"<>EUR")', '=B%R%+C%R%', '0', '=IF(D%R%=0,"OK ✓","ALERTE")', '100% Euro obligatoire']
  ];
  for (var ci = 0; ci < checks.length; ci++) {
    var cr = curRow;
    var ch = checks[ci];
    var isDevCheck = (ci === checks.length - 1);
    dash.getRange(cr, 1, 1, colCount).setBackground(isDevCheck ? '#ECFDF5' : ((ci % 2 === 0) ? '#FFFFFF' : '#F8FAFC'));
    dash.getRange(cr, 1).setValue(ch[0]).setFontWeight(isDevCheck ? 'bold' : 'normal');
    if (String(ch[1]).indexOf('=') === 0) { setF(cr, 2, ch[1]); styleInt(cr, 2, 1); }
    else dash.getRange(cr, 2).setValue(ch[1]).setHorizontalAlignment('center');
    if (String(ch[2]).indexOf('=') === 0) { setF(cr, 3, ch[2]); styleInt(cr, 3, 1); }
    else dash.getRange(cr, 3).setValue(ch[2]).setHorizontalAlignment('center');
    setF(cr, 4, ch[3].replace(/%R%/g, String(cr))).setFontWeight('bold');
    styleInt(cr, 4, 1);
    dash.getRange(cr, 5).setValue(ch[4]).setHorizontalAlignment('center');
    if (String(ch[5]).indexOf('=') === 0) {
      setF(cr, 6, ch[5].replace(/%R%/g, String(cr))).setHorizontalAlignment('center').setFontWeight('bold').setFontColor('#166534');
    } else {
      dash.getRange(cr, 6).setValue(ch[5]).setHorizontalAlignment('center').setFontColor('#475569');
    }
    dash.getRange(cr, 7, 1, 2).merge().setValue(ch[6]).setFontSize(9).setFontColor('#475569');
    dash.setRowHeight(cr, 22);
    curRow++;
  }
  curRow++;

  // 6. TOP VILLES DE DESTINATION (collectées depuis BONS actifs, calculées en direct par formules)
  var bVals = bonsSheet.getDataRange().getValues();
  var cityAgg = {};
  for (var bi = 1; bi < bVals.length; bi++) {
    var br = bVals[bi];
    if (!String(bLayout.tracking >= 0 ? (br[bLayout.tracking] || '') : '').trim()) continue;
    if (isVoucherRowDeleted_(br, bLayout)) continue;
    var dest = String(bLayout.destinationCity >= 0 ? (br[bLayout.destinationCity] || '') : '').trim();
    if (!dest) dest = 'Non précisée';
    var colisN = Math.max(1, Number(bLayout.totalColis >= 0 ? (br[bLayout.totalColis] || 1) : 1));
    if (!cityAgg[dest]) cityAgg[dest] = { name: dest, colis: 0 };
    cityAgg[dest].colis += colisN;
  }
  var sortedCities = [];
  for (var ck in cityAgg) {
    if (Object.prototype.hasOwnProperty.call(cityAgg, ck)) sortedCities.push(cityAgg[ck]);
  }
  sortedCities.sort(function (a, b) { return b.colis - a.colis; });
  var topCities = sortedCities.slice(0, 15);

  ensureSheetDimensions_(dash, curRow + topCities.length + 10, colCount);
  sectionBanner('6. TOP VILLES DE DESTINATION (BONS + COLIS RÉELS + CA €)', '#334155');
  tableHeader(['Ville d\'Arrivée', '🇲🇦 Bons MA', '🇫🇷 Bons FR', 'Total Bons', 'Total Colis', 'Poids (kg)', 'CA (€)', 'Reste (€)'], '#475569');
  if (topCities.length === 0) {
    dash.getRange(curRow, 1, 1, colCount).merge().setValue('Aucun bon actif pour le moment.').setHorizontalAlignment('center').setFontColor('#64748B');
    curRow += 2;
  } else {
    var cStart = curRow;
    for (var ci2 = 0; ci2 < topCities.length; ci2++) {
      var cityName = topCities[ci2].name;
      var safeCity = cityName.replace(/"/g, '""');
      var rowC = curRow;
      dash.getRange(rowC, 1, 1, colCount).setBackground((ci2 % 2 === 0) ? '#FFFFFF' : '#F8FAFC');
      dash.getRange(rowC, 1).setValue(cityName).setFontWeight('bold');
      setF(rowC, 2, '=COUNTIF(' + MA + '!' + cDest + '3:' + cDest + ',"' + safeCity + '")');
      setF(rowC, 3, '=COUNTIF(' + FR + '!' + cDest + '3:' + cDest + ',"' + safeCity + '")');
      setF(rowC, 4, '=B' + rowC + '+C' + rowC).setFontWeight('bold');
      setF(rowC, 5, '=SUMIF(' + MA + '!' + cDest + '3:' + cDest + ',"' + safeCity + '",' + MA + '!' + cColis + '3:' + cColis + ')+SUMIF(' + FR + '!' + cDest + '3:' + cDest + ',"' + safeCity + '",' + FR + '!' + cColis + '3:' + cColis + ')');
      setF(rowC, 6, '=SUMIF(' + MA + '!' + cDest + '3:' + cDest + ',"' + safeCity + '",' + MA + '!' + cWeight + '3:' + cWeight + ')+SUMIF(' + FR + '!' + cDest + '3:' + cDest + ',"' + safeCity + '",' + FR + '!' + cWeight + '3:' + cWeight + ')');
      setF(rowC, 7, '=SUMIF(' + MA + '!' + cDest + '3:' + cDest + ',"' + safeCity + '",' + MA + '!' + cPrice + '3:' + cPrice + ')+SUMIF(' + FR + '!' + cDest + '3:' + cDest + ',"' + safeCity + '",' + FR + '!' + cPrice + '3:' + cPrice + ')');
      setF(rowC, 8, '=SUMIF(' + MA + '!' + cDest + '3:' + cDest + ',"' + safeCity + '",' + MA + '!' + cRem + '3:' + cRem + ')+SUMIF(' + FR + '!' + cDest + '3:' + cDest + ',"' + safeCity + '",' + FR + '!' + cRem + '3:' + cRem + ')');
      styleInt(rowC, 2, 4);
      styleDec(rowC, 6, 1);
      styleEuro(rowC, 7, 2);
      dash.setRowHeight(rowC, 22);
      curRow++;
    }
    var cEnd = curRow - 1;
    dash.getRange(curRow, 1, 1, colCount).setBackground('#E2E8F0').setFontWeight('bold');
    dash.getRange(curRow, 1).setValue('TOTAL (Top ' + topCities.length + ' villes)');
    setF(curRow, 2, '=SUM(B' + cStart + ':B' + cEnd + ')');
    setF(curRow, 3, '=SUM(C' + cStart + ':C' + cEnd + ')');
    setF(curRow, 4, '=SUM(D' + cStart + ':D' + cEnd + ')');
    setF(curRow, 5, '=SUM(E' + cStart + ':E' + cEnd + ')');
    setF(curRow, 6, '=SUM(F' + cStart + ':F' + cEnd + ')');
    setF(curRow, 7, '=SUM(G' + cStart + ':G' + cEnd + ')');
    setF(curRow, 8, '=SUM(H' + cStart + ':H' + cEnd + ')');
    styleInt(curRow, 2, 4);
    styleDec(curRow, 6, 1);
    styleEuro(curRow, 7, 2);
    dash.setRowHeight(curRow, 24);
    curRow += 2;
  }

  // 7. PERFORMANCE PAR AGENT / UTILISATEUR (IDs propres ADMIN-01, USR-001...)
  var usersSheet = ensureSheetWithHeaders_(ss, SHEET_USERS, USERS_HEADERS);
  var uVals = usersSheet.getDataRange().getValues();
  ensureSheetDimensions_(dash, curRow + uVals.length + 10, colCount);
  sectionBanner('7. PERFORMANCE PAR UTILISATEUR / AGENT (IDENTIFIANTS PROPRES)', '#5B21B6');
  tableHeader(['Agent / Nom', 'User ID', 'Rôle', 'Ville Agence', 'Statut', 'Bons MA', 'Bons FR', 'CA (€)'], '#6D28D9');
  var userCount = 0;
  var uStart = curRow;
  for (var ui = 1; ui < uVals.length; ui++) {
    var ur = uVals[ui];
    var uId = String(ur[0] || '').trim();
    var uName = String(ur[2] || ur[1] || '').trim();
    if (!uId && !uName) continue;
    var safeUid = uId.replace(/"/g, '""');
    var rowU = curRow;
    dash.getRange(rowU, 1, 1, colCount).setBackground((userCount % 2 === 0) ? '#FFFFFF' : '#F8FAFC');
    dash.getRange(rowU, 1).setValue(uName || uId).setFontWeight('bold');
    dash.getRange(rowU, 2).setValue(uId).setHorizontalAlignment('center');
    dash.getRange(rowU, 3).setValue(normalizeUserRole_(ur[4])).setHorizontalAlignment('center');
    dash.getRange(rowU, 4).setValue(String(ur[5] || '')).setHorizontalAlignment('center');
    var uStatus = parseUserStatus_(ur[8]);
    var uStatusColor = uStatus === 'ACTIF' ? '#166534' : (uStatus === 'EN_ATTENTE' ? '#92400E' : '#991B1B');
    dash.getRange(rowU, 5).setValue(uStatus).setHorizontalAlignment('center').setFontColor(uStatusColor).setFontWeight('bold');
    setF(rowU, 6, '=COUNTIF(' + MA + '!' + cUser + '3:' + cUser + ',"' + safeUid + '")');
    setF(rowU, 7, '=COUNTIF(' + FR + '!' + cUser + '3:' + cUser + ',"' + safeUid + '")');
    setF(rowU, 8, '=SUMIF(' + MA + '!' + cUser + '3:' + cUser + ',"' + safeUid + '",' + MA + '!' + cPrice + '3:' + cPrice + ')+SUMIF(' + FR + '!' + cUser + '3:' + cUser + ',"' + safeUid + '",' + FR + '!' + cPrice + '3:' + cPrice + ')');
    styleInt(rowU, 6, 2);
    styleEuro(rowU, 8, 1);
    dash.setRowHeight(rowU, 22);
    curRow++;
    userCount++;
  }
  if (userCount > 0) {
    var uEnd = curRow - 1;
    dash.getRange(curRow, 1, 1, colCount).setBackground('#E2E8F0').setFontWeight('bold');
    dash.getRange(curRow, 1, 1, 5).merge().setValue('TOTAL AGENTS (' + userCount + ')');
    setF(curRow, 6, '=SUM(F' + uStart + ':F' + uEnd + ')');
    setF(curRow, 7, '=SUM(G' + uStart + ':G' + uEnd + ')');
    setF(curRow, 8, '=SUM(H' + uStart + ':H' + uEnd + ')');
    styleInt(curRow, 6, 2);
    styleEuro(curRow, 8, 1);
    dash.setRowHeight(curRow, 24);
  } else {
    dash.getRange(curRow, 1, 1, colCount).merge().setValue('Aucun utilisateur enregistré.').setHorizontalAlignment('center').setFontColor('#64748B');
  }

  return { rebuilt: true, rows: curRow, topCities: topCities.length, users: userCount, formulaSeparator: getFormulaSeparator_(ss) };
}

// ============================================================================
// v2.9.8 — GROUPES PARTAGÉS (GROUPES), DÉPARTS (DEPARTS), TRANSPORTEURS
//          ET NETTOYAGE AUTOMATIQUE DES PHOTOS (7j LIVRÉ / 40j AUTRES)
// ============================================================================

var GROUPES_HEADERS = [
  'Group ID',
  'Nom du Groupe',
  'Propriétaire (User ID)',
  'Envoyé Par',
  'Envoyé À (User ID)',
  'Envoyé À (Nom)',
  'N° Suivis (JSON)',
  'IDs Bons (JSON)',
  'Créé Le',
  'Modifié Le',
  'Supprimé'
];

var DEPARTS_HEADERS = [
  'Départ',                   // 0  (A)
  'Pays',                     // 1  (B)
  'Date Début',               // 2  (C)
  'Date Fin',                 // 3  (D)
  'Statut',                   // 4  (E)
  'Nb Bons',                  // 5  (F)
  'Nb Colis',                 // 6  (G)
  'Poids (kg)',               // 7  (H)
  'Bons (N° Suivi)',          // 8  (I)
  'CA (€)',                   // 9  (J)
  'Encaissé (€)',             // 10 (K)
  'Reste Clients (€)',        // 11 (L)
  'Transporteur',             // 12 (M)
  'Coût Sous-traitance (€)',  // 13 (N)
  'Payé Sous-traitance (€)',  // 14 (O)
  'Reste Sous-traitance (€)', // 15 (P)
  'Marge Nette (€)',          // 16 (Q)
  'ID',                       // 17 (R)
  'Maj Le',                   // 18 (S)
  'Stats Manuelles'           // 19 (T)
];

var TRANSPORTEURS_HEADERS = [
  'Nom Transporteur',
  'Téléphone',
  'Nb Bons',
  'Nb Colis',
  'Poids Total (kg)',
  'CA Bons (€)',
  'Coût Sous-Traitance (€)',
  'Marge Nette (€)',
  'Ajouté Le',
  'Modifié Le'
];

function applyZebraAndAlignment_(sheet, numCols, centeredColIndexes) {
  var lastRow = sheet.getLastRow();
  if (lastRow < 2) return;
  var numDataRows = lastRow - 1;
  var dataRange = sheet.getRange(2, 1, numDataRows, numCols);
  var bgs = [];
  var aligns = [];
  var centerMap = {};
  if (centeredColIndexes) {
    for (var k = 0; k < centeredColIndexes.length; k++) {
      centerMap[centeredColIndexes[k]] = true;
    }
  }
  for (var r = 0; r < numDataRows; r++) {
    var rowBg = (r % 2 === 0) ? '#FFFFFF' : '#F8FAFC';
    var bgRow = [];
    var alignRow = [];
    for (var c = 0; c < numCols; c++) {
      bgRow.push(rowBg);
      alignRow.push(centerMap[c] ? 'center' : 'left');
    }
    bgs.push(bgRow);
    aligns.push(alignRow);
  }
  dataRange
    .setBackgrounds(bgs)
    .setFontColor('#0F172A')
    .setFontSize(10)
    .setVerticalAlignment('middle')
    .setHorizontalAlignments(aligns);
}

function applyFamilyHeader_(sheet, headers, colors, tabColor) {
  var width = headers.length;
  ensureSheetDimensions_(sheet, Math.max(sheet.getMaxRows(), 2), width);
  sheet.getRange(1, 1, 1, width).setValues([headers]);
  var fgs = [];
  for (var i = 0; i < width; i++) fgs.push('#FFFFFF');
  sheet.getRange(1, 1, 1, width)
    .setBackgrounds([colors])
    .setFontColors([fgs])
    .setFontWeight('bold')
    .setFontSize(10)
    .setHorizontalAlignment('center')
    .setVerticalAlignment('middle')
    .setWrap(true);
  sheet.setRowHeight(1, 38);
  sheet.setFrozenRows(1);
  try {
    if (!sheet.getFilter()) {
      sheet.getRange(1, 1, Math.max(sheet.getLastRow(), 1), width).createFilter();
    }
  } catch (ignoredFilter) {}
  if (tabColor) {
    try { sheet.setTabColor(tabColor); } catch (ignoredTab) {}
  }
}

function deduplicateSharedGroups_(ss) {
  var sheet = ensureSheetWithHeaders_(ss, SHEET_GROUPES, GROUPES_HEADERS);
  var lastRow = sheet.getLastRow();
  if (lastRow < 2) return 0;
  var values = sheet.getDataRange().getValues();
  var rowIndexById = {};
  for (var i = 1; i < values.length; i++) {
    var gid = String(values[i][0] || '').trim();
    if (gid) rowIndexById[gid] = i;
  }

  var rowsToDelete = [];
  for (var r = 1; r < values.length; r++) {
    var curId = String(values[r][0] || '').trim();
    var marker = curId.indexOf('_to_');
    if (marker <= 0) continue;
    var baseId = curId.substring(0, marker);
    var targetId = curId.substring(marker + 4);
    if (rowIndexById[baseId] !== undefined) {
      var baseIdx = rowIndexById[baseId];
      var baseRow = values[baseIdx];
      var dupRow = values[r];
      var baseSheetRow = baseIdx + 1;
      var updatedSentBy = String(baseRow[3] || '').trim() || String(dupRow[3] || '').trim();
      var updatedSharedToId = String(baseRow[4] || '').trim() || String(dupRow[2] || '').trim() || targetId;
      var updatedSharedToName = String(baseRow[5] || '').trim();
      var updatedMs = Math.max(parseTimestampMillis_(baseRow[9], 0), parseTimestampMillis_(dupRow[9], 0)) || Date.now();
      var createdDisplay = formatTimestampDateTime_(baseRow[8]) || formatTimestampDateTime_(dupRow[8]) || formatTimestampDateTime_(updatedMs);
      var updatedDisplay = formatTimestampDateTime_(updatedMs);
      sheet.getRange(baseSheetRow, 4, 1, 3).setValues([[updatedSentBy, updatedSharedToId, updatedSharedToName]]);
      sheet.getRange(baseSheetRow, 9, 1, 2).setNumberFormat('@').setValues([[createdDisplay, updatedDisplay]]);
      rowsToDelete.push(r + 1);
    } else {
      // S'il n'existe plus de ligne principale, convertir proprement cette ligne vers l'ID de base
      sheet.getRange(r + 1, 1).setValue(baseId);
    }
  }
  rowsToDelete.sort(function(a, b) { return b - a; });
  for (var d = 0; d < rowsToDelete.length; d++) {
    sheet.deleteRow(rowsToDelete[d]);
  }
  // Convertir automatiquement les anciens timestamps numériques en dates lisibles
  var postLastRow = sheet.getLastRow();
  if (postLastRow >= 2) {
    var tsRange = sheet.getRange(2, 9, postLastRow - 1, 2);
    var tsVals = tsRange.getValues();
    var tsChanged = false;
    var fallbackNow = formatIsoNow_();
    for (var ti = 0; ti < tsVals.length; ti++) {
      var cStr = formatTimestampDateTime_(tsVals[ti][0]) || fallbackNow;
      var uStr = formatTimestampDateTime_(tsVals[ti][1]) || cStr;
      if (String(tsVals[ti][0]) !== cStr || String(tsVals[ti][1]) !== uStr) {
        tsVals[ti][0] = cStr;
        tsVals[ti][1] = uStr;
        tsChanged = true;
      }
    }
    if (tsChanged) {
      tsRange.setNumberFormat('@').setValues(tsVals);
    }
  }
  return rowsToDelete.length;
}

function styleGroupesSheet_(ss) {
  deduplicateSharedGroups_(ss);
  var sheet = ensureSheetWithHeaders_(ss, SHEET_GROUPES, GROUPES_HEADERS);
  var colors = [
    '#1E3A8A', '#1D4ED8',             // ID / Nom
    '#0F766E', '#0F766E', '#0F766E', '#0F766E', // Propriétaire & partage
    '#334155', '#334155',             // JSON suivis / IDs
    '#475569', '#475569', '#991B1B'   // Dates / Supprimé
  ];
  applyFamilyHeader_(sheet, GROUPES_HEADERS, colors, '#1D4ED8');
  var widths = [175, 195, 128, 132, 128, 145, 240, 220, 158, 158, 96];
  for (var w = 0; w < widths.length; w++) setColWidthSafe_(sheet, w, widths[w]);

  applyZebraAndAlignment_(sheet, GROUPES_HEADERS.length, [2, 4, 8, 9, 10]);
  var gMaxFmt = Math.max(sheet.getMaxRows() - 1, 1);
  try { sheet.getRange(2, 9, gMaxFmt, 2).setNumberFormat('@'); } catch (ignoredGfmt) {}

  var maxRows = Math.max(sheet.getMaxRows() - 1, 1);
  var yesNoRule = SpreadsheetApp.newDataValidation().requireValueInList(['OUI', 'NON'], true).setAllowInvalid(false).build();
  try { sheet.getRange(2, 11, maxRows, 1).setDataValidation(yesNoRule).setHorizontalAlignment('center'); } catch (ignoredDv) {}

  var sep = getFormulaSeparator_(ss);
  var rules = [
    SpreadsheetApp.newConditionalFormatRule()
      .whenFormulaSatisfied(localizeFormula_('=UPPER(TRIM($K2))="OUI"', sep))
      .setBackground('#FEE2E2')
      .setFontColor('#991B1B')
      .setBold(true)
      .setRanges([sheet.getRange(2, 1, maxRows, GROUPES_HEADERS.length)])
      .build(),
    SpreadsheetApp.newConditionalFormatRule()
      .whenTextEqualTo('NON')
      .setBackground('#DCFCE7')
      .setFontColor('#166534')
      .setBold(true)
      .setRanges([sheet.getRange(2, 11, maxRows, 1)])
      .build(),
    SpreadsheetApp.newConditionalFormatRule()
      .whenFormulaSatisfied(localizeFormula_('=LEN(TRIM($D2))>0', sep))
      .setBackground('#E0F2FE')
      .setFontColor('#0369A1')
      .setBold(true)
      .setRanges([sheet.getRange(2, 4, maxRows, 1)])
      .build(),
    SpreadsheetApp.newConditionalFormatRule()
      .whenFormulaSatisfied(localizeFormula_('=LEN(TRIM($F2))>0', sep))
      .setBackground('#EDE9FE')
      .setFontColor('#5B21B6')
      .setBold(true)
      .setRanges([sheet.getRange(2, 6, maxRows, 1)])
      .build()
  ];
  try { sheet.setConditionalFormatRules(rules); } catch (ignoredCf) {}
}

function resolveEffectiveDepartureStatus_(rawStatus, stats) {
  var clean = normalizeForMatch_(rawStatus || 'OUVERT');
  if (!clean || clean === 'ouvert' || clean === 'open') return 'OUVERT';
  if (clean === 'annule' || clean === 'annulee' || clean === 'cancelled') return 'ANNULE';
  if (clean === 'livre' || clean === 'livree' || clean === 'delivered') return 'LIVRE';
  if (stats && stats.allDelivered) return 'LIVRE';
  if (clean === 'arrive agence' || clean === 'arrive' || clean === 'arrive en agence') return 'ARRIVE_AGENCE';
  return 'EN_TRANSIT';
}

function parseTrackingListCell_(rawCell) {
  var s = String(rawCell || '').trim();
  if (!s || s === '[]') return [];
  var items = [];
  if (s.charAt(0) === '[') {
    try {
      var parsed = JSON.parse(s);
      if (Array.isArray(parsed)) items = parsed;
    } catch (eJson) {
      items = s.replace(/^\[|\]$/g, '').split(/[,\s;|]+/);
    }
  } else {
    items = s.split(/[,\n;|]+/);
  }
  var seen = {};
  var out = [];
  for (var i = 0; i < items.length; i++) {
    var token = String(items[i] || '').replace(/^["'\s]+|["'\s]+$/g, '');
    if (!token) continue;
    var clean = normalizeTrackingNumber_(token);
    if (!clean) continue;
    var key = trackingMatchKey_(clean);
    if (!key || seen[key]) continue;
    seen[key] = true;
    out.push(clean);
  }
  out.sort(function(a, b) { return a < b ? -1 : (a > b ? 1 : 0); });
  return out;
}

function formatTrackingListCell_(rawCell) {
  return parseTrackingListCell_(rawCell).join(', ');
}

function isOldDepartsLayout_(headerRow, lastCol) {
  if (!headerRow || !headerRow.length) return false;
  var h0 = normalizeForMatch_(headerRow[0] || '');
  var h17 = headerRow.length > 17 ? normalizeForMatch_(headerRow[17] || '') : '';
  if (h0.indexOf('departure') >= 0) return true;
  if (lastCol > DEPARTS_HEADERS.length) return true;
  if (h0 === 'depart' && h17 === 'id') return false;
  return true;
}

function normalizeDepartureStatus_(raw) {
  var s = normalizeForMatch_(raw || 'OUVERT');
  if (!s || s === 'ouvert' || s === 'open') return 'OUVERT';
  if (s === 'livre' || s === 'livree' || s === 'delivered') return 'LIVRE';
  if (s === 'annule' || s === 'annulee' || s === 'cancelled') return 'ANNULE';
  if (s === 'arrive agence' || s === 'arrive' || s === 'arrive en agence') {
    return 'ARRIVE_AGENCE';
  }
  return 'EN_TRANSIT';
}

function departureStatusSortRank_(status) {
  var s = normalizeDepartureStatus_(status);
  if (s === 'OUVERT') return 0;
  if (s === 'EN_TRANSIT') return 1;
  if (s === 'ARRIVE_AGENCE') return 2;
  if (s === 'LIVRE') return 3;
  return 4;
}

function deduplicateDepartsRows_(rows) {
  var byKey = {};
  var order = [];
  for (var i = 0; i < rows.length; i++) {
    var r = rows[i];
    if (!r || r.length < DEPARTS_HEADERS.length) continue;
    var id = String(r[17] || '').trim();
    var origin = String(r[1] || 'MAROC').trim().toUpperCase();
    var startIso = formatSheetDateIso_(r[2]);
    var status = normalizeDepartureStatus_(r[4]);
    var endIso = (status === 'OUVERT') ? '' : formatSheetDateIso_(r[3]);
    if (!id && !startIso) continue;
    var key = id ? ('ID:' + id) : ('WIN:' + origin + '|' + startIso + '|' + endIso + '|' + status);
    if (!byKey[key]) {
      var copy = r.slice(0, DEPARTS_HEADERS.length);
      copy[8] = formatTrackingListCell_(copy[8]);
      byKey[key] = copy;
      order.push(key);
    } else {
      var ex = byKey[key];
      var mergedTracks = parseTrackingListCell_(String(ex[8] || '') + ', ' + String(r[8] || ''));
      ex[8] = mergedTracks.join(', ');
      if (!ex[12] && r[12]) ex[12] = r[12];
      var exCost = Math.max(0, parseMoneySafe_(ex[13]));
      var newCost = Math.max(0, parseMoneySafe_(r[13]));
      if (newCost > exCost) ex[13] = newCost;
      var exPaid = Math.max(0, parseMoneySafe_(ex[14]));
      var newPaid = Math.max(0, parseMoneySafe_(r[14]));
      if (newPaid > exPaid) ex[14] = newPaid;
      ex[15] = computeSubcontractRemaining_(ex[13], ex[14]);
      if (parseTimestampMillis_(r[18], 0) > parseTimestampMillis_(ex[18], 0)) {
        ex[18] = r[18];
      }
      if (String(r[19] || '').trim().toUpperCase() === 'OUI') ex[19] = 'OUI';
      if (departureStatusSortRank_(status) > departureStatusSortRank_(ex[4])) {
        ex[4] = status;
        if (status !== 'OUVERT' && endIso) ex[3] = endIso;
      }
    }
  }
  var result = [];
  for (var j = 0; j < order.length; j++) result.push(byKey[order[j]]);
  return result;
}

function migrateDepartsSheetIfNeeded_(sheet) {
  if (!sheet || sheet.getLastRow() < 1) return false;
  var lastCol = Math.max(sheet.getLastColumn(), 1);
  var headerRow = sheet.getRange(1, 1, 1, lastCol).getValues()[0];
  if (!isOldDepartsLayout_(headerRow, lastCol)) {
    return false;
  }

  var normHeaders = [];
  for (var nh = 0; nh < headerRow.length; nh++) {
    normHeaders.push(normalizeForMatch_(headerRow[nh] || ''));
  }
  function findCol(candidates, fallback) {
    for (var ci = 0; ci < candidates.length; ci++) {
      var target = normalizeForMatch_(candidates[ci]);
      for (var hi = 0; hi < normHeaders.length; hi++) {
        if (normHeaders[hi] === target) return hi;
      }
    }
    for (var ci2 = 0; ci2 < candidates.length; ci2++) {
      var sub = normalizeForMatch_(candidates[ci2]);
      if (!sub || sub.length < 4 || sub === 'bons') continue;
      for (var hi2 = 0; hi2 < normHeaders.length; hi2++) {
        if (normHeaders[hi2].indexOf(sub) >= 0) return hi2;
      }
    }
    return (fallback >= 0 && fallback < lastCol) ? fallback : -1;
  }

  var isLegacyClassic = normHeaders[0].indexOf('departure') >= 0;
  var colIdx = {
    id: findCol(['Departure ID', 'ID'], isLegacyClassic ? 0 : 17),
    origin: findCol(['Pays Départ', 'Pays'], isLegacyClassic ? 2 : 1),
    start: findCol(['Date Début', 'Date Debut'], isLegacyClassic ? 3 : 2),
    end: findCol(['Date Fin'], isLegacyClassic ? 4 : 3),
    status: findCol(['Statut'], isLegacyClassic ? 5 : 4),
    count: findCol(['Nb Bons'], isLegacyClassic ? 6 : 5),
    colis: findCol(['Nb Colis'], isLegacyClassic ? 7 : 6),
    weight: findCol(['Poids Total (kg)', 'Poids (kg)', 'Poids'], isLegacyClassic ? 8 : 7),
    tracks: findCol(['N° Suivis (JSON)', 'Bons (N° Suivi)', 'Bons', 'Suivis'], isLegacyClassic ? 14 : 8),
    ca: findCol(['CA (€)', 'CA'], isLegacyClassic ? 9 : 9),
    collected: findCol(['Encaissé (€)', 'Encaisse'], isLegacyClassic ? 10 : 10),
    remaining: findCol(['Reste Clients (€)', 'Reste (€)', 'Reste Clients'], isLegacyClassic ? 11 : 11),
    extCost: findCol(['Coût Sous-traitance (€)', 'Cout Sous-traitance'], isLegacyClassic ? 12 : 13),
    margin: findCol(['Marge Nette (€)', 'Marge'], isLegacyClassic ? 13 : 16),
    updated: findCol(['Modifié Le', 'Maj Le', 'Créé Le'], isLegacyClassic ? 18 : 18),
    carrier: findCol(['Transporteur'], isLegacyClassic ? 20 : 12),
    carrierTotal: findCol(['Coût Transporteur (€)', 'Cout Transporteur'], isLegacyClassic ? 21 : -1),
    carrierPaid: findCol(['Payé Sous-traitance (€)', 'Payé Transporteur (€)', 'Paye'], isLegacyClassic ? 22 : 14),
    manual: findCol(['Stats Manuelles'], isLegacyClassic ? 24 : 19)
  };
  function cellAt(row, idx) {
    return (idx >= 0 && idx < row.length) ? row[idx] : '';
  }

  var lastRow = sheet.getLastRow();
  var converted = [];
  if (lastRow >= 2) {
    var oldRows = sheet.getRange(2, 1, lastRow - 1, lastCol).getValues();
    for (var i = 0; i < oldRows.length; i++) {
      var o = oldRows[i];
      var hasAnyContent = false;
      for (var hc = 0; hc < o.length; hc++) {
        if (String(o[hc] === null || o[hc] === undefined ? '' : o[hc]).trim() !== '') {
          hasAnyContent = true;
          break;
        }
      }
      if (!hasAnyContent) continue;

      var id = String(cellAt(o, colIdx.id) || '').trim();
      var rawOrigin = String(cellAt(o, colIdx.origin) || 'MAROC').trim().toUpperCase();
      var origin = rawOrigin.indexOf('F') === 0 ? 'FRANCE' : 'MAROC';
      var startIso = formatSheetDateIso_(cellAt(o, colIdx.start));
      var status = normalizeDepartureStatus_(cellAt(o, colIdx.status));
      var isOpen = (status === 'OUVERT');
      var endIso = isOpen ? '' : formatSheetDateIso_(cellAt(o, colIdx.end));
      if (!id && !startIso) {
        startIso = formatSheetDateIso_(new Date());
      }
      if (!id) id = 'DEP-' + (origin === 'FRANCE' ? 'FR' : 'MA') + '-' + (startIso ? startIso.replace(/-/g, '') : String(Date.now() + i));
      var name = buildDepartureName_(origin, startIso, endIso, isOpen);
      var count = Math.max(0, Math.round(Number(cellAt(o, colIdx.count)) || 0));
      var colis = Math.max(0, Math.round(Number(cellAt(o, colIdx.colis)) || 0));
      var weight = Math.round(Math.max(0, parseMoneySafe_(cellAt(o, colIdx.weight))) * 100) / 100;
      var ca = roundCurrency_(parseMoneySafe_(cellAt(o, colIdx.ca)));
      var collected = roundCurrency_(parseMoneySafe_(cellAt(o, colIdx.collected)));
      var remaining = roundCurrency_(parseMoneySafe_(cellAt(o, colIdx.remaining)));
      var oldExtCost = roundCurrency_(Math.max(0, parseMoneySafe_(cellAt(o, colIdx.extCost))));
      var oldMargin = roundCurrency_(parseMoneySafe_(cellAt(o, colIdx.margin)));
      var tracks = formatTrackingListCell_(cellAt(o, colIdx.tracks));
      var updatedStr = formatTimestampDateTime_(cellAt(o, colIdx.updated)) || formatIsoNow_();
      var carrierName = String(cellAt(o, colIdx.carrier) || '').trim();
      var oldCarrierTotal = roundCurrency_(Math.max(0, parseMoneySafe_(cellAt(o, colIdx.carrierTotal))));
      var carrierPaid = roundCurrency_(Math.max(0, parseMoneySafe_(cellAt(o, colIdx.carrierPaid))));
      var isManual = (String(cellAt(o, colIdx.manual) || '').trim().toUpperCase() === 'OUI');

      var unifiedCost = isManual
        ? oldExtCost
        : (oldExtCost > 0 ? oldExtCost : oldCarrierTotal);
      var subRemaining = computeSubcontractRemaining_(unifiedCost, carrierPaid);
      var margin = isManual ? oldMargin : roundCurrency_(ca - unifiedCost);

      converted.push([
        name,
        origin,
        startIso,
        endIso,
        status,
        count,
        colis,
        weight,
        tracks,
        ca,
        collected,
        remaining,
        carrierName,
        unifiedCost,
        carrierPaid,
        subRemaining,
        margin,
        id,
        updatedStr,
        isManual ? 'OUI' : ''
      ]);
    }

    // Sécurité absolue : ne jamais effacer des lignes existantes si la conversion produit 0 ligne
    if (converted.length === 0) {
      Logger.log('migrateDepartsSheetIfNeeded_ annulé : aucune ligne convertible détectée, données conservées.');
      return false;
    }
  }

  converted = deduplicateDepartsRows_(converted);

  resetDepartsSheetSurface_(sheet, Math.max(converted.length + 1, 2));
  sheet.getRange(1, 1, 1, DEPARTS_HEADERS.length).setValues([DEPARTS_HEADERS]);
  if (converted.length > 0) {
    sheet.getRange(2, 3, converted.length, 2).setNumberFormat('@');
    sheet.getRange(2, 9, converted.length, 1).setNumberFormat('@');
    sheet.getRange(2, 18, converted.length, 2).setNumberFormat('@');
    safeSetValuesWithValidationRecovery_(sheet, sheet.getRange(2, 1, converted.length, DEPARTS_HEADERS.length), converted);
  }
  applyDepartsDataValidations_(sheet);
  SpreadsheetApp.flush();
  return true;
}

function clearAllDepartsDataValidations_(sheet) {
  if (!sheet) return;
  try {
    var maxRows = Math.max(sheet.getMaxRows(), 2);
    var maxCols = Math.max(sheet.getMaxColumns(), DEPARTS_HEADERS.length);
    sheet.getRange(1, 1, maxRows, maxCols).clearDataValidations();
  } catch (ignoredClrDv1) {}
}

function resetDepartsSheetSurface_(sheet, minRows) {
  if (!sheet) return;
  try {
    var existingFilter = sheet.getFilter();
    if (existingFilter) existingFilter.remove();
  } catch (ignoredF) {}
  try { sheet.clearConditionalFormatRules(); } catch (ignoredCf) {}
  try {
    var mr = Math.max(sheet.getMaxRows(), 2);
    var mc = Math.max(sheet.getMaxColumns(), DEPARTS_HEADERS.length);
    sheet.getRange(1, 1, mr, mc).breakApart();
  } catch (ignoredUnmerge) {}
  clearAllDepartsDataValidations_(sheet);
  try {
    sheet.clear();
  } catch (ignoredClrAll) {
    try { sheet.clearContents(); } catch (ignoredClrCnt) {}
  }
  ensureSheetDimensions_(sheet, Math.max(minRows || 2, 2), DEPARTS_HEADERS.length);
  var curMaxCols = sheet.getMaxColumns();
  if (curMaxCols > DEPARTS_HEADERS.length) {
    try { sheet.deleteColumns(DEPARTS_HEADERS.length + 1, curMaxCols - DEPARTS_HEADERS.length); } catch (ignoredDelC) {}
  }
  sheet.setFrozenRows(1);
}

function applyDepartsDataValidations_(sheet) {
  if (!sheet) return;
  clearAllDepartsDataValidations_(sheet);
  var maxRows = Math.max(sheet.getMaxRows() - 1, 1);
  try {
    var originRule = SpreadsheetApp.newDataValidation()
      .requireValueInList(['MAROC', 'FRANCE'], true)
      .setAllowInvalid(false)
      .build();
    sheet.getRange(2, 2, maxRows, 1).setDataValidation(originRule);
  } catch (ignoredDv1) {}
  try {
    var statusRule = SpreadsheetApp.newDataValidation()
      .requireValueInList(['OUVERT', 'EN_TRANSIT', 'ARRIVE_AGENCE', 'LIVRE', 'ANNULE'], true)
      .setAllowInvalid(false)
      .build();
    sheet.getRange(2, 5, maxRows, 1).setDataValidation(statusRule);
  } catch (ignoredDv2) {}
  try {
    var manualRule = SpreadsheetApp.newDataValidation()
      .requireValueInList(['OUI'], true)
      .setAllowInvalid(true)
      .build();
    sheet.getRange(2, 20, maxRows, 1).setDataValidation(manualRule);
  } catch (ignoredDv3) {}
  SpreadsheetApp.flush();
}

function isDataValidationError_(err) {
  var msg = String(err && err.message ? err.message : err || '');
  return /validation|données que vous avez saisies|ne respectent pas/i.test(msg);
}

function safeSetValuesWithValidationRecovery_(sheet, range, values) {
  try {
    range.setValues(values);
  } catch (err) {
    if (!isDataValidationError_(err)) throw err;
    Logger.log('Validation obsolète détectée sur DEPARTS — nettoyage et nouvelle écriture.');
    clearAllDepartsDataValidations_(sheet);
    SpreadsheetApp.flush();
    range.setValues(values);
    applyDepartsDataValidations_(sheet);
  }
}

function safeAppendRowWithValidationRecovery_(sheet, rowVals) {
  try {
    sheet.appendRow(rowVals);
  } catch (err) {
    if (!isDataValidationError_(err)) throw err;
    Logger.log('Validation obsolète détectée sur appendRow DEPARTS — nettoyage et nouvelle écriture.');
    clearAllDepartsDataValidations_(sheet);
    SpreadsheetApp.flush();
    sheet.appendRow(rowVals);
    applyDepartsDataValidations_(sheet);
  }
}

function sortDepartsRowsChronologically_(sheet) {
  var lastRow = sheet.getLastRow();
  if (lastRow < 3) return;
  var numRows = lastRow - 1;
  var range = sheet.getRange(2, 1, numRows, DEPARTS_HEADERS.length);
  var rows = range.getValues();
  rows.sort(function(a, b) {
    var rA = departureStatusSortRank_(a[4]);
    var rB = departureStatusSortRank_(b[4]);
    if (rA !== rB) return rA - rB;
    var sA = formatSheetDateIso_(a[2]) || '0000-00-00';
    var sB = formatSheetDateIso_(b[2]) || '0000-00-00';
    if (sA !== sB) return sA > sB ? -1 : 1; // Plus récent en haut
    var eA = formatSheetDateIso_(a[3]) || '0000-00-00';
    var eB = formatSheetDateIso_(b[3]) || '0000-00-00';
    if (eA !== eB) return eA > eB ? -1 : 1;
    var pA = String(a[1] || '');
    var pB = String(b[1] || '');
    return pA < pB ? -1 : (pA > pB ? 1 : 0);
  });
  sheet.getRange(2, 3, numRows, 2).setNumberFormat('@');
  sheet.getRange(2, 9, numRows, 1).setNumberFormat('@');
  sheet.getRange(2, 18, numRows, 2).setNumberFormat('@');
  safeSetValuesWithValidationRecovery_(sheet, range, rows);
}

function ensureDepartsStatusValidation_(sheet) {
  applyDepartsDataValidations_(sheet);
}

function loadPreloadedBonsData_(ss) {
  var bonsSheet = ss.getSheetByName(SHEET_BONS);
  if (!bonsSheet || bonsSheet.getLastRow() < 2) {
    return { sheet: bonsSheet, layout: null, values: [] };
  }
  return {
    sheet: bonsSheet,
    layout: getBonsLayout_(bonsSheet),
    values: bonsSheet.getDataRange().getValues()
  };
}

function computeSubcontractRemaining_(extCostEur, carrierPaidEur) {
  var ext = Math.max(0, parseMoneySafe_(extCostEur));
  var paid = Math.max(0, parseMoneySafe_(carrierPaidEur));
  return Math.round(Math.max(0, ext - paid) * 100) / 100;
}

function refreshDepartsStatsAndStatuses_(ss, preloadedBons) {
  var existingSheet = ss.getSheetByName(SHEET_DEPARTS);
  if (!existingSheet || existingSheet.getLastRow() < 2) return 0;
  var sheet = ensureSheetWithHeaders_(ss, SHEET_DEPARTS, DEPARTS_HEADERS);
  var numRows = sheet.getLastRow() - 1;
  var range = sheet.getRange(2, 1, numRows, DEPARTS_HEADERS.length);
  var rawRows = range.getValues();
  var rows = deduplicateDepartsRows_(rawRows);
  var rowCountChanged = (rows.length !== rawRows.length);
  var bonsData = preloadedBons || loadPreloadedBonsData_(ss);
  var updated = 0;
  var anyChanged = rowCountChanged;

  var fallbackNowIso = formatIsoNow_();
  for (var i = 0; i < rows.length; i++) {
    var r = rows[i];
    if (!String(r[17] || '').trim()) continue;
    var origin = String(r[1] || 'MAROC').trim().toUpperCase();
    var startIso = formatSheetDateIso_(r[2]);
    var rawStatus = normalizeDepartureStatus_(r[4]);
    var cleanTracks = formatTrackingListCell_(r[8]);
    var stats = computeDepartureStatsFromBons_(ss, cleanTracks, bonsData);
    var effStatus = resolveEffectiveDepartureStatus_(rawStatus, stats);
    var isOpen = (effStatus === 'OUVERT');
    var endIso = isOpen ? '' : formatSheetDateIso_(r[3]);
    var name = buildDepartureName_(origin, startIso, endIso, isOpen);

    var isManualStats = (String(r[19] || '').trim().toUpperCase() === 'OUI');
    var existingCost = roundCurrency_(Math.max(0, parseMoneySafe_(r[13])));
    var cCarrier = String(r[12] || '').trim();
    var cPaid = roundCurrency_(Math.max(0, parseMoneySafe_(r[14])));

    var targetCount = isManualStats ? Math.max(0, Math.round(Number(r[5]) || 0)) : stats.count;
    var targetColis = isManualStats ? Math.max(0, Math.round(Number(r[6]) || 0)) : stats.colis;
    var targetWeight = isManualStats ? Math.round(Math.max(0, parseMoneySafe_(r[7])) * 100) / 100 : stats.weight;
    var targetCa = isManualStats ? roundCurrency_(parseMoneySafe_(r[9])) : stats.ca;
    var targetCollected = isManualStats ? roundCurrency_(parseMoneySafe_(r[10])) : stats.collected;
    var targetRemaining = isManualStats ? roundCurrency_(parseMoneySafe_(r[11])) : stats.remaining;
    var targetExtCost = isManualStats
      ? existingCost
      : (stats.extCost > 0 ? stats.extCost : existingCost);
    var targetSubcontractRem = computeSubcontractRemaining_(targetExtCost, cPaid);
    var targetMargin = isManualStats
      ? roundCurrency_(parseMoneySafe_(r[16]))
      : roundCurrency_(targetCa - targetExtCost);
    var cUpdated = formatTimestampDateTime_(r[18]) || fallbackNowIso;
    var targetManualFlag = isManualStats ? 'OUI' : '';

    var nextVals = [
      name, origin, startIso, endIso, effStatus,
      targetCount, targetColis, targetWeight, cleanTracks,
      targetCa, targetCollected, targetRemaining,
      cCarrier, targetExtCost, cPaid, targetSubcontractRem, targetMargin,
      String(r[17] || '').trim(), cUpdated, targetManualFlag
    ];
    for (var k = 0; k < nextVals.length; k++) {
      if (String(nextVals[k]) !== String(r[k])) {
        anyChanged = true;
        break;
      }
    }
    rows[i] = nextVals;
    updated++;
  }
  if (anyChanged) {
    if (rowCountChanged) {
      sheet.getRange(2, 1, numRows, DEPARTS_HEADERS.length).clearContent();
    }
    if (rows.length > 0) {
      sheet.getRange(2, 3, rows.length, 2).setNumberFormat('@');
      sheet.getRange(2, 9, rows.length, 1).setNumberFormat('@');
      sheet.getRange(2, 18, rows.length, 2).setNumberFormat('@');
      sheet.getRange(2, 10, rows.length, 3).setNumberFormat('#,##0.00" €"');
      sheet.getRange(2, 14, rows.length, 4).setNumberFormat('#,##0.00" €"');
      safeSetValuesWithValidationRecovery_(sheet, sheet.getRange(2, 1, rows.length, DEPARTS_HEADERS.length), rows);
    }
  }
  return updated;
}

function styleDepartsSheet_(ss) {
  var sheet = ensureSheetWithHeaders_(ss, SHEET_DEPARTS, DEPARTS_HEADERS);
  // Nettoyer immédiatement toute règle de validation héritée d'un ancien ordre de colonnes
  clearAllDepartsDataValidations_(sheet);
  refreshDepartsStatsAndStatuses_(ss);
  sortDepartsRowsChronologically_(sheet);

  var colors = [
    '#EA580C', '#EA580C', '#EA580C', '#EA580C', // Départ, Pays, Date Début, Date Fin
    '#4338CA',                                   // Statut
    '#B45309', '#B45309', '#B45309', '#B45309', // Nb Bons, Nb Colis, Poids, Bons (N° Suivi)
    '#15803D', '#15803D',                        // CA, Encaissé
    '#991B1B',                                   // Reste Clients
    '#0D9488', '#0D9488',                        // Transporteur, Coût Sous-traitance
    '#15803D',                                   // Payé Sous-traitance
    '#B91C1C',                                   // Reste Sous-traitance
    '#0F766E',                                   // Marge Nette
    '#475569', '#475569',                        // ID, Maj Le
    '#7C3AED'                                    // Stats Manuelles
  ];
  applyFamilyHeader_(sheet, DEPARTS_HEADERS, colors, '#0F766E');
  var widths = [255, 96, 106, 106, 124, 82, 82, 98, 240, 112, 112, 128, 185, 148, 148, 152, 120, 156, 152, 118];
  for (var w = 0; w < widths.length; w++) setColWidthSafe_(sheet, w, widths[w]);

  applyZebraAndAlignment_(sheet, DEPARTS_HEADERS.length, [1, 2, 3, 4, 5, 6, 7, 9, 10, 11, 13, 14, 15, 16, 17, 18, 19]);

  var lastRow = sheet.getLastRow();
  if (lastRow >= 2) {
    var numDataRows = lastRow - 1;
    var statuses = sheet.getRange(2, 5, numDataRows, 1).getValues();
    var rowBgs = [];
    for (var sr = 0; sr < numDataRows; sr++) {
      var st = String(statuses[sr][0] || '').trim().toUpperCase();
      var bg = (st === 'OUVERT') ? '#FFFBEB' : ((sr % 2 === 0) ? '#FFFFFF' : '#F8FAFC');
      var bgLine = [];
      for (var sc = 0; sc < DEPARTS_HEADERS.length; sc++) bgLine.push(bg);
      rowBgs.push(bgLine);
    }
    sheet.getRange(2, 1, numDataRows, DEPARTS_HEADERS.length).setBackgrounds(rowBgs);
    sheet.getRange(2, 3, numDataRows, 2).setNumberFormat('@');
    sheet.getRange(2, 6, numDataRows, 2).setNumberFormat('0');
    sheet.getRange(2, 8, numDataRows, 1).setNumberFormat('0.0');
    sheet.getRange(2, 9, numDataRows, 1).setNumberFormat('@').setWrap(true);
    sheet.getRange(2, 10, numDataRows, 3).setNumberFormat('#,##0.00" €"');
    sheet.getRange(2, 14, numDataRows, 4).setNumberFormat('#,##0.00" €"');
    sheet.getRange(2, 18, numDataRows, 2).setNumberFormat('@');
    try {
      var curFilter = sheet.getFilter();
      if (curFilter) curFilter.remove();
      sheet.getRange(1, 1, lastRow, DEPARTS_HEADERS.length).createFilter();
    } catch (ignoredFlt) {}
  } else {
    var maxFmt = Math.max(sheet.getMaxRows() - 1, 1);
    sheet.getRange(2, 3, maxFmt, 2).setNumberFormat('@');
    sheet.getRange(2, 6, maxFmt, 2).setNumberFormat('0');
    sheet.getRange(2, 8, maxFmt, 1).setNumberFormat('0.0');
    sheet.getRange(2, 9, maxFmt, 1).setNumberFormat('@').setWrap(true);
    sheet.getRange(2, 10, maxFmt, 3).setNumberFormat('#,##0.00" €"');
    sheet.getRange(2, 14, maxFmt, 4).setNumberFormat('#,##0.00" €"');
    sheet.getRange(2, 18, maxFmt, 2).setNumberFormat('@');
  }

  var maxCols = sheet.getMaxColumns();
  if (maxCols > DEPARTS_HEADERS.length) {
    try { sheet.deleteColumns(DEPARTS_HEADERS.length + 1, maxCols - DEPARTS_HEADERS.length); } catch (ignoredDelTail) {}
  }

  var maxRows = Math.max(sheet.getMaxRows() - 1, 1);
  applyDepartsDataValidations_(sheet);

  var sep = getFormulaSeparator_(ss);
  var rules = [
    SpreadsheetApp.newConditionalFormatRule()
      .whenFormulaSatisfied(localizeFormula_('=UPPER(TRIM($B2))="MAROC"', sep))
      .setBackground('#D1FAE5')
      .setFontColor('#065F46')
      .setBold(true)
      .setRanges([sheet.getRange(2, 2, maxRows, 1)])
      .build(),
    SpreadsheetApp.newConditionalFormatRule()
      .whenFormulaSatisfied(localizeFormula_('=UPPER(TRIM($B2))="FRANCE"', sep))
      .setBackground('#DBEAFE')
      .setFontColor('#1E40AF')
      .setBold(true)
      .setRanges([sheet.getRange(2, 2, maxRows, 1)])
      .build(),
    // Palette UNIQUE pour les statuts d'acheminement (identique à BONS / BONS_MAROC / BONS_FRANCE)
    SpreadsheetApp.newConditionalFormatRule()
      .whenFormulaSatisfied(localizeFormula_('=UPPER(TRIM($E2))="OUVERT"', sep))
      .setBackground(UNIFIED_STATUS_COLORS_.OUVERT.bg)
      .setFontColor(UNIFIED_STATUS_COLORS_.OUVERT.fg)
      .setBold(true)
      .setRanges([sheet.getRange(2, 5, maxRows, 1)])
      .build(),
    SpreadsheetApp.newConditionalFormatRule()
      .whenFormulaSatisfied(localizeFormula_('=OR(UPPER(TRIM($E2))="EN_TRANSIT",UPPER(TRIM($E2))="EN TRANSIT")', sep))
      .setBackground(UNIFIED_STATUS_COLORS_.EN_TRANSIT.bg)
      .setFontColor(UNIFIED_STATUS_COLORS_.EN_TRANSIT.fg)
      .setBold(true)
      .setRanges([sheet.getRange(2, 5, maxRows, 1)])
      .build(),
    SpreadsheetApp.newConditionalFormatRule()
      .whenFormulaSatisfied(localizeFormula_('=OR(UPPER(TRIM($E2))="ARRIVE_AGENCE",UPPER(TRIM($E2))="ARRIVE EN AGENCE",UPPER(TRIM($E2))="ARRIVÉ EN AGENCE",UPPER(TRIM($E2))="ARRIVE",UPPER(TRIM($E2))="ARRIVÉ")', sep))
      .setBackground(UNIFIED_STATUS_COLORS_.ARRIVE_AGENCE.bg)
      .setFontColor(UNIFIED_STATUS_COLORS_.ARRIVE_AGENCE.fg)
      .setBold(true)
      .setRanges([sheet.getRange(2, 5, maxRows, 1)])
      .build(),
    SpreadsheetApp.newConditionalFormatRule()
      .whenFormulaSatisfied(localizeFormula_('=OR(UPPER(TRIM($E2))="LIVRE",UPPER(TRIM($E2))="LIVRÉ")', sep))
      .setBackground(UNIFIED_STATUS_COLORS_.LIVRE.bg)
      .setFontColor(UNIFIED_STATUS_COLORS_.LIVRE.fg)
      .setBold(true)
      .setRanges([sheet.getRange(2, 5, maxRows, 1)])
      .build(),
    SpreadsheetApp.newConditionalFormatRule()
      .whenFormulaSatisfied(localizeFormula_('=OR(UPPER(TRIM($E2))="ANNULE",UPPER(TRIM($E2))="ANNULÉ")', sep))
      .setBackground(UNIFIED_STATUS_COLORS_.ANNULE.bg)
      .setFontColor(UNIFIED_STATUS_COLORS_.ANNULE.fg)
      .setBold(true)
      .setRanges([sheet.getRange(2, 5, maxRows, 1)])
      .build(),
    SpreadsheetApp.newConditionalFormatRule()
      .whenFormulaSatisfied(localizeFormula_('=UPPER(TRIM($E2))="OUVERT"', sep))
      .setBackground('#FFFBEB')
      .setRanges([sheet.getRange(2, 1, maxRows, DEPARTS_HEADERS.length)])
      .build(),
    SpreadsheetApp.newConditionalFormatRule()
      .whenFormulaSatisfied(localizeFormula_('=AND(ISNUMBER($L2),ROUND($L2,2)>0)', sep))
      .setBackground('#FEE2E2')
      .setFontColor('#991B1B')
      .setBold(true)
      .setRanges([sheet.getRange(2, 12, maxRows, 1)])
      .build(),
    SpreadsheetApp.newConditionalFormatRule()
      .whenFormulaSatisfied(localizeFormula_('=AND(ISNUMBER($L2),ROUND($L2,2)<=0)', sep))
      .setBackground('#DCFCE7')
      .setFontColor('#166534')
      .setBold(true)
      .setRanges([sheet.getRange(2, 12, maxRows, 1)])
      .build(),
    SpreadsheetApp.newConditionalFormatRule()
      .whenFormulaSatisfied(localizeFormula_('=AND(ISNUMBER($P2),ROUND($P2,2)>0)', sep))
      .setBackground('#FEE2E2')
      .setFontColor('#991B1B')
      .setBold(true)
      .setRanges([sheet.getRange(2, 16, maxRows, 1)])
      .build(),
    SpreadsheetApp.newConditionalFormatRule()
      .whenFormulaSatisfied(localizeFormula_('=AND(ISNUMBER($P2),ROUND($P2,2)<=0)', sep))
      .setBackground('#DCFCE7')
      .setFontColor('#166534')
      .setBold(true)
      .setRanges([sheet.getRange(2, 16, maxRows, 1)])
      .build(),
    SpreadsheetApp.newConditionalFormatRule()
      .whenFormulaSatisfied(localizeFormula_('=AND(ISNUMBER($Q2),ROUND($Q2,2)>=0)', sep))
      .setBackground('#DCFCE7')
      .setFontColor('#166534')
      .setBold(true)
      .setRanges([sheet.getRange(2, 17, maxRows, 1)])
      .build(),
    SpreadsheetApp.newConditionalFormatRule()
      .whenFormulaSatisfied(localizeFormula_('=AND(ISNUMBER($Q2),ROUND($Q2,2)<0)', sep))
      .setBackground('#FEE2E2')
      .setFontColor('#991B1B')
      .setBold(true)
      .setRanges([sheet.getRange(2, 17, maxRows, 1)])
      .build()
  ];
  try { sheet.clearConditionalFormatRules(); } catch (ignoredDepClear) {}
  try { sheet.setConditionalFormatRules(rules); } catch (ignoredCf) {}
}

function rebuildDepartsFromBons_(ss) {
  var bonsData = loadPreloadedBonsData_(ss);
  var sheet = ensureSheetWithHeaders_(ss, SHEET_DEPARTS, DEPARTS_HEADERS);
  // Sauvegarder les éventuels transporteurs/paiements déjà renseignés avant de nettoyer la feuille
  var preservedById = {};
  try {
    if (sheet.getLastRow() >= 2) {
      var prevVals = sheet.getRange(2, 1, sheet.getLastRow() - 1, Math.min(DEPARTS_HEADERS.length, sheet.getLastColumn())).getValues();
      for (var pi = 0; pi < prevVals.length; pi++) {
        var pr = prevVals[pi];
        var pid = String(pr[17] || '').trim();
        if (!pid) continue;
        preservedById[pid] = {
          carrierName: String(pr[12] || '').trim(),
          carrierPaid: roundCurrency_(Math.max(0, parseMoneySafe_(pr[14])))
        };
      }
    }
  } catch (ignoredPreserve) {}
  var schedule = [
    { id: 'DEP-FR-20261119', origin: 'FRANCE', start: '2026-11-19', end: '2026-11-26', status: 'EN_TRANSIT' },
    { id: 'DEP-FR-20261216', origin: 'FRANCE', start: '2026-12-16', end: '2026-12-18', status: 'EN_TRANSIT' },
    { id: 'DEP-FR-20261221', origin: 'FRANCE', start: '2026-12-21', end: '2026-12-22', status: 'EN_TRANSIT' },
    { id: 'DEP-FR-20261225', origin: 'FRANCE', start: '2026-12-25', end: '', status: 'OUVERT' },
    { id: 'DEP-MA-20261221', origin: 'MAROC', start: '2026-12-21', end: '2026-12-24', status: 'EN_TRANSIT' }
  ];
  var buckets = {};
  var carrierFreqByDep = {};
  var dynamicSpecs = {};
  for (var s = 0; s < schedule.length; s++) {
    buckets[schedule[s].id] = [];
    carrierFreqByDep[schedule[s].id] = {};
  }

  var mappedVouchers = 0;
  var skippedNoDate = 0;
  if (bonsData && bonsData.layout && bonsData.values && bonsData.values.length >= 2) {
    var layout = bonsData.layout;
    var bValues = bonsData.values;
    for (var i = 1; i < bValues.length; i++) {
      var br = bValues[i];
      if (isVoucherRowDeleted_(br, layout)) continue;
      var trk = layout.tracking >= 0 ? normalizeTrackingNumber_(br[layout.tracking]) : '';
      if (!trk) continue;
      var vDate = layout.date >= 0 ? formatSheetDateIso_(br[layout.date]) : '';
      if (!vDate) {
        skippedNoDate++;
        continue;
      }
      var depCity = layout.departureCity >= 0 ? String(br[layout.departureCity] || '') : '';
      var dstCity = layout.destinationCity >= 0 ? String(br[layout.destinationCity] || '') : '';
      var sPhone = layout.senderPhone >= 0 ? String(br[layout.senderPhone] || '') : '';
      var sAddr = layout.senderAddress >= 0 ? String(br[layout.senderAddress] || '') : '';
      var origin = resolveOriginCountry_(depCity, sPhone, sAddr, dstCity);

      var matched = null;
      for (var k = 0; k < schedule.length; k++) {
        var sp = schedule[k];
        if (sp.origin !== origin) continue;
        if (sp.status === 'OUVERT' || !sp.end) {
          if (vDate >= sp.start) { matched = sp; break; }
        } else if (vDate >= sp.start && vDate <= sp.end) {
          matched = sp;
          break;
        }
      }
      if (!matched) {
        // Rattacher tout bon actif hors fenêtre à un départ ouvert/chronologique dédié
        var fallbackId = (origin === 'FRANCE') ? 'DEP-FR-OTHER' : 'DEP-MA-20261225';
        if (origin === 'MAROC' && vDate < '2026-12-21') {
          fallbackId = 'DEP-MA-PRE';
        }
        if (!dynamicSpecs[fallbackId]) {
          dynamicSpecs[fallbackId] = {
            id: fallbackId,
            origin: origin,
            start: vDate,
            end: (fallbackId === 'DEP-MA-20261225') ? '' : vDate,
            status: (fallbackId === 'DEP-MA-20261225') ? 'OUVERT' : 'EN_TRANSIT'
          };
          schedule.push(dynamicSpecs[fallbackId]);
          buckets[fallbackId] = [];
          carrierFreqByDep[fallbackId] = {};
        } else {
          if (vDate < dynamicSpecs[fallbackId].start) dynamicSpecs[fallbackId].start = vDate;
          if (dynamicSpecs[fallbackId].status !== 'OUVERT' && vDate > dynamicSpecs[fallbackId].end) {
            dynamicSpecs[fallbackId].end = vDate;
          }
        }
        matched = dynamicSpecs[fallbackId];
      }

      buckets[matched.id].push(trk);
      mappedVouchers++;
      var car = layout.externalCarrierName >= 0 ? String(br[layout.externalCarrierName] || '').trim() : '';
      if (car) {
        carrierFreqByDep[matched.id][car] = (carrierFreqByDep[matched.id][car] || 0) + 1;
      }
    }
  }

  var nowStr = formatIsoNow_();
  var rebuiltRows = [];
  for (var j = 0; j < schedule.length; j++) {
    var spec = schedule[j];
    var cleanTracks = formatTrackingListCell_(buckets[spec.id].join(', '));
    var isOpen = (spec.status === 'OUVERT');
    var stats = computeDepartureStatsFromBons_(ss, cleanTracks, bonsData);
    var effStatus = resolveEffectiveDepartureStatus_(spec.status, stats);
    var freq = carrierFreqByDep[spec.id] || {};
    var bestCarrier = '';
    var bestFreq = 0;
    for (var cname in freq) {
      if (Object.prototype.hasOwnProperty.call(freq, cname) && freq[cname] > bestFreq) {
        bestCarrier = cname;
        bestFreq = freq[cname];
      }
    }
    var finalId = spec.id;
    if (finalId === 'DEP-FR-OTHER') finalId = 'DEP-FR-' + spec.start.replace(/-/g, '');
    if (finalId === 'DEP-MA-PRE') finalId = 'DEP-MA-' + spec.start.replace(/-/g, '');
    var prev = preservedById[finalId] || null;
    if (!bestCarrier && prev && prev.carrierName) bestCarrier = prev.carrierName;
    if (!bestCarrier && spec.origin === 'FRANCE') bestCarrier = 'Ali Oubaha Transport';
    var extCost = stats.extCost;
    var carrierPaid = prev ? prev.carrierPaid : 0;
    var subRem = computeSubcontractRemaining_(extCost, carrierPaid);
    rebuiltRows.push([
      buildDepartureName_(spec.origin, spec.start, isOpen ? '' : spec.end, isOpen),
      spec.origin,
      spec.start,
      isOpen ? '' : spec.end,
      effStatus,
      stats.count,
      stats.colis,
      stats.weight,
      cleanTracks,
      stats.ca,
      stats.collected,
      stats.remaining,
      bestCarrier,
      extCost,
      carrierPaid,
      subRem,
      roundCurrency_(stats.ca - extCost),
      finalId,
      nowStr,
      ''
    ]);
  }

  rebuiltRows = deduplicateDepartsRows_(rebuiltRows);
  resetDepartsSheetSurface_(sheet, Math.max(rebuiltRows.length + 1, 2));
  sheet.getRange(1, 1, 1, DEPARTS_HEADERS.length).setValues([DEPARTS_HEADERS]);
  if (rebuiltRows.length > 0) {
    sheet.getRange(2, 3, rebuiltRows.length, 2).setNumberFormat('@');
    sheet.getRange(2, 9, rebuiltRows.length, 1).setNumberFormat('@');
    sheet.getRange(2, 18, rebuiltRows.length, 2).setNumberFormat('@');
    safeSetValuesWithValidationRecovery_(sheet, sheet.getRange(2, 1, rebuiltRows.length, DEPARTS_HEADERS.length), rebuiltRows);
  }
  applyDepartsDataValidations_(sheet);
  SpreadsheetApp.flush();
  return { createdDeps: rebuiltRows.length, mappedVouchers: mappedVouchers, skippedNoDate: skippedNoDate };
}

/**
 * Reconstruit et restaure la feuille DEPARTS à partir de tous les bons existants dans BONS.
 */
function restoreDepartsFromBons() {
  var ss = getSpreadsheet_();
  var res = rebuildDepartsFromBons_(ss);
  styleDepartsSheet_(ss);
  Logger.log('DEPARTS restauré depuis BONS : ' + JSON.stringify(res));
  return res;
}

/**
 * Reforme entièrement la feuille DEPARTS (20 colonnes propres sans doublons),
 * migre/déduplique les lignes et bons (ou restaure depuis BONS si la feuille est vide),
 * recalcule tout et applique le tri et le style.
 */
function reformeDepartsSheet() {
  var ss = getSpreadsheet_();
  var sheet = ensureSheetWithHeaders_(ss, SHEET_DEPARTS, DEPARTS_HEADERS);
  clearAllDepartsDataValidations_(sheet);
  migrateDepartsSheetIfNeeded_(sheet);
  if (sheet.getLastRow() < 2) {
    rebuildDepartsFromBons_(ss);
  }
  try { reconcileDepartsVouchersByDateWindow_(ss); } catch (ignoredRec) {}
  var updated = refreshDepartsStatsAndStatuses_(ss);
  styleDepartsSheet_(ss);
  Logger.log('DEPARTS reformé : ' + updated + ' ligne(s) traitée(s).');
  return { updatedRows: updated, columns: DEPARTS_HEADERS.length };
}

function recalculateDepartsSubcontracting() {
  return reformeDepartsSheet();
}

function migrateTransporteursSheetIfNeeded_(sheet) {
  var lastCol = Math.max(sheet.getLastColumn(), 1);
  var curHeaders = sheet.getRange(1, 1, 1, lastCol).getValues()[0];
  var h3 = normalizeForMatch_(curHeaders[2] || '');
  // Ancien format 4 colonnes : Nom, Téléphone, Ajouté Le, Modifié Le
  if (lastCol <= 6 && (h3.indexOf('ajout') >= 0 || h3 === '')) {
    var lastRow = sheet.getLastRow();
    var oldData = [];
    if (lastRow >= 2) {
      var raw = sheet.getRange(2, 1, lastRow - 1, Math.min(lastCol, 4)).getValues();
      for (var i = 0; i < raw.length; i++) {
        var name = String(raw[i][0] || '').trim();
        if (!name) continue;
        oldData.push([
          name,
          String(raw[i][1] || '').trim(),
          0, 0, 0, 0, 0, 0,
          raw[i][2] || '',
          raw[i][3] || ''
        ]);
      }
    }
    sheet.clearContents();
    sheet.getRange(1, 1, 1, TRANSPORTEURS_HEADERS.length).setValues([TRANSPORTEURS_HEADERS]);
    if (oldData.length > 0) {
      sheet.getRange(2, 1, oldData.length, TRANSPORTEURS_HEADERS.length).setValues(oldData);
    }
  }
}

function refreshTransporteursStats_(ss, preloadedBons) {
  var sheet = ensureSheetWithHeaders_(ss, SHEET_TRANSPORTEURS, TRANSPORTEURS_HEADERS);
  migrateTransporteursSheetIfNeeded_(sheet);

  // Calcul des stats par transporteur externe depuis BONS (réutilise preloadedBons si fourni)
  var statsByKey = {};
  var bonsData = preloadedBons || loadPreloadedBonsData_(ss);
  if (bonsData && bonsData.layout && bonsData.values && bonsData.values.length >= 2) {
    var layout = bonsData.layout;
    var bValues = bonsData.values;
    for (var r = 1; r < bValues.length; r++) {
      var row = bValues[r];
      if (isVoucherRowDeleted_(row, layout)) continue;
      if (layout.isExternalTransport >= 0 && !toBool_(row[layout.isExternalTransport])) continue;
      var cName = layout.externalCarrierName >= 0
        ? String(row[layout.externalCarrierName] || '').trim().replace(/\s+/g, ' ')
        : '';
      if (!cName) continue;
      var key = normalizeForMatch_(cName);
      if (!statsByKey[key]) {
        statsByKey[key] = { name: cName, count: 0, colis: 0, weight: 0, ca: 0, extCost: 0 };
      }
      var st = statsByKey[key];
      st.count++;
      st.colis += Number(layout.totalColis >= 0 ? row[layout.totalColis] : 0) || 0;
      st.weight += parseMoneySafe_(layout.totalWeightKg >= 0 ? row[layout.totalWeightKg] : 0);
      st.ca += parseMoneySafe_(layout.totalPrice >= 0 ? row[layout.totalPrice] : 0);
      st.extCost += parseMoneySafe_(layout.externalCost >= 0 ? row[layout.externalCost] : 0);
    }
  }

  var values = sheet.getDataRange().getValues();
  var nowIso = formatIsoNow_();
  var seen = {};
  var outRows = [];

  for (var i = 1; i < values.length; i++) {
    var name = String(values[i][0] || '').trim().replace(/\s+/g, ' ');
    if (!name) continue;
    var k = normalizeForMatch_(name);
    if (seen[k]) continue;
    seen[k] = true;
    var phone = String(values[i][1] || '').trim();
    var addedAt = formatTimestampDateTime_(values[i][8]) || nowIso;
    var modAt = formatTimestampDateTime_(values[i][9]) || addedAt;
    var s = statsByKey[k] || { count: 0, colis: 0, weight: 0, ca: 0, extCost: 0 };
    var wRound = Math.round(s.weight * 100) / 100;
    var caRound = Math.round(s.ca * 100) / 100;
    var extRound = Math.round(s.extCost * 100) / 100;
    var marginRound = Math.round((caRound - extRound) * 100) / 100;
    outRows.push([name, phone, s.count, s.colis, wRound, caRound, extRound, marginRound, addedAt, modAt]);
  }

  // Ajouter les transporteurs présents dans BONS mais absents de TRANSPORTEURS
  var keys = Object.keys(statsByKey);
  for (var j = 0; j < keys.length; j++) {
    var mk = keys[j];
    if (seen[mk]) continue;
    seen[mk] = true;
    var ms = statsByKey[mk];
    var mw = Math.round(ms.weight * 100) / 100;
    var mca = Math.round(ms.ca * 100) / 100;
    var mext = Math.round(ms.extCost * 100) / 100;
    var mmargin = Math.round((mca - mext) * 100) / 100;
    outRows.push([ms.name, '', ms.count, ms.colis, mw, mca, mext, mmargin, nowIso, nowIso]);
  }

  // Garantir Ali Oubaha Transport
  var frKey = normalizeForMatch_('Ali Oubaha Transport');
  if (!seen[frKey]) {
    outRows.push(['Ali Oubaha Transport', '', 0, 0, 0, 0, 0, 0, nowIso, nowIso]);
  }

  // Trier par CA décroissant puis nom
  outRows.sort(function(a, b) {
    if ((b[5] || 0) !== (a[5] || 0)) return (b[5] || 0) - (a[5] || 0);
    return String(a[0]).localeCompare(String(b[0]));
  });

  if (sheet.getLastRow() >= 2) {
    sheet.getRange(2, 1, sheet.getLastRow() - 1, TRANSPORTEURS_HEADERS.length).clearContent();
  }
  if (outRows.length > 0) {
    sheet.getRange(2, 1, outRows.length, TRANSPORTEURS_HEADERS.length).setValues(outRows);
  }
  return outRows.length;
}

function styleTransporteursSheet_(ss) {
  var sheet = ensureSheetWithHeaders_(ss, SHEET_TRANSPORTEURS, TRANSPORTEURS_HEADERS);
  migrateTransporteursSheetIfNeeded_(sheet);
  refreshTransporteursStats_(ss);

  var colors = [
    '#0F766E', '#1E3A8A', // Nom, Téléphone
    '#B45309', '#B45309', '#B45309', // Nb Bons, Nb Colis, Poids
    '#15803D', '#B91C1C', '#0F766E', // CA Bons, Coût ST, Marge
    '#475569', '#475569'  // Ajouté Le, Modifié Le
  ];
  applyFamilyHeader_(sheet, TRANSPORTEURS_HEADERS, colors, '#0D9488');
  var widths = [235, 145, 90, 90, 120, 120, 150, 120, 158, 158];
  for (var w = 0; w < widths.length; w++) setColWidthSafe_(sheet, w, widths[w]);
  applyZebraAndAlignment_(sheet, TRANSPORTEURS_HEADERS.length, [1, 2, 3, 4, 5, 6, 7, 8, 9]);

  var maxRows = Math.max(sheet.getMaxRows() - 1, 1);
  try {
    sheet.getRange(2, 2, maxRows, 1).setNumberFormat('@');
    sheet.getRange(2, 3, maxRows, 2).setNumberFormat('0');
    sheet.getRange(2, 5, maxRows, 1).setNumberFormat('0.0');
    sheet.getRange(2, 6, maxRows, 3).setNumberFormat('#,##0.00" €"');
    sheet.getRange(2, 9, maxRows, 2).setNumberFormat('@');
  } catch (ignoredFmt) {}

  var rules = [
    SpreadsheetApp.newConditionalFormatRule()
      .whenNumberGreaterThanOrEqualTo(0)
      .setBackground('#DCFCE7')
      .setFontColor('#166534')
      .setBold(true)
      .setRanges([sheet.getRange(2, 8, maxRows, 1)])
      .build(),
    SpreadsheetApp.newConditionalFormatRule()
      .whenNumberLessThan(0)
      .setBackground('#FEE2E2')
      .setFontColor('#991B1B')
      .setBold(true)
      .setRanges([sheet.getRange(2, 8, maxRows, 1)])
      .build()
  ];
  try { sheet.setConditionalFormatRules(rules); } catch (ignoredCf) {}
}

function ensureCarrierSaved_(ss, rawName, rawPhone) {
  var name = String(rawName || '').trim().replace(/\s+/g, ' ');
  if (!name) return null;
  var phone = String(rawPhone || '').trim();
  var sheet = ensureSheetWithHeaders_(ss, SHEET_TRANSPORTEURS, TRANSPORTEURS_HEADERS);
  migrateTransporteursSheetIfNeeded_(sheet);
  var values = sheet.getDataRange().getValues();
  var targetNorm = normalizeForMatch_(name);
  var nowIso = formatIsoNow_();

  for (var i = 1; i < values.length; i++) {
    if (normalizeForMatch_(values[i][0]) === targetNorm) {
      var updatedPhone = phone || String(values[i][1] || '').trim();
      sheet.getRange(i + 1, 2).setValue(updatedPhone);
      sheet.getRange(i + 1, 10).setValue(nowIso);
      styleTransporteursSheet_(ss);
      return { name: String(values[i][0] || name).trim(), phone: updatedPhone, updatedAt: nowIso };
    }
  }

  sheet.appendRow([name, phone, 0, 0, 0, 0, 0, 0, nowIso, nowIso]);
  styleTransporteursSheet_(ss);
  return { name: name, phone: phone, updatedAt: nowIso };
}

function syncCarriersFromBons_(ss) {
  return refreshTransporteursStats_(ss);
}

function handleListCarriers_() {
  var ss = getSpreadsheet_();
  var sheet = ensureSheetWithHeaders_(ss, SHEET_TRANSPORTEURS, TRANSPORTEURS_HEADERS);
  var values = sheet.getDataRange().getValues();
  var byKey = {};
  var list = [];

  for (var i = 1; i < values.length; i++) {
    var name = String(values[i][0] || '').trim();
    if (!name) continue;
    var key = normalizeForMatch_(name);
    if (byKey[key]) continue;
    byKey[key] = true;
    list.push({
      name: name,
      phone: String(values[i][1] || '').trim(),
      updatedAt: String(values[i][9] || values[i][8] || '')
    });
  }

  return jsonResponse_({ success: true, carriers: list });
}

function handleSaveCarrier_(user, body) {
  var name = String(body.name || '').trim().replace(/\s+/g, ' ');
  var phone = String(body.phone || '').trim();
  if (!name) {
    return jsonResponse_({ success: false, code: 'VALIDATION_ERROR', message: 'Nom du transporteur requis.' });
  }
  var ss = getSpreadsheet_();
  var saved = ensureCarrierSaved_(ss, name, phone);
  return jsonResponse_({ success: true, carrier: saved, message: 'Transporteur enregistré.' });
}

function handleListGroupEligibleAccounts_(actor) {
  var ss = getSpreadsheet_();
  var sheet = ensureSheetWithHeaders_(ss, SHEET_USERS, USERS_HEADERS);
  var values = sheet.getDataRange().getValues();
  var headers = values.length > 0 ? values[0] : USERS_HEADERS;
  var accounts = [];

  for (var i = 1; i < values.length; i++) {
    var u = rowToUser_(values[i], headers);
    if (!u.userId && !u.name) continue;
    if (u.status !== 'ACTIF') continue;
    if (String(u.userId).toLowerCase() === String(actor.userId).toLowerCase()) continue;
    accounts.push({
      userId: u.userId,
      fullName: u.name || u.username || u.userId,
      agencyCity: u.agencyCity || '',
      status: u.status
    });
  }

  return jsonResponse_({ success: true, accounts: accounts });
}

function rowToGroupObj_(r) {
  return {
    id: String(r[0] || '').trim(),
    name: String(r[1] || '').trim(),
    ownerUserId: String(r[2] || '').trim(),
    sentByName: String(r[3] || '').trim(),
    sharedToUserId: String(r[4] || '').trim(),
    sharedToName: String(r[5] || '').trim(),
    trackingNumbersJson: normalizeTrackingListJson_(r[6]),
    voucherIdsJson: String(r[7] || '[]'),
    createdAt: parseTimestampMillis_(r[8], Date.now()),
    updatedAt: parseTimestampMillis_(r[9], Date.now()),
    deleted: toBool_(r[10])
  };
}

function handleListDeliveryGroups_(user) {
  var ss = getSpreadsheet_();
  deduplicateSharedGroups_(ss);
  var sheet = ensureSheetWithHeaders_(ss, SHEET_GROUPES, GROUPES_HEADERS);
  var values = sheet.getDataRange().getValues();
  var actorId = String(user.userId || '').trim().toLowerCase();
  var groups = [];

  for (var i = 1; i < values.length; i++) {
    var g = rowToGroupObj_(values[i]);
    if (!g.id || g.deleted) continue;
    if (g.ownerUserId.toLowerCase() === actorId || g.sharedToUserId.toLowerCase() === actorId) {
      groups.push(g);
    }
  }

  return jsonResponse_({ success: true, groups: groups });
}

function upsertGroupRow_(sheet, groupObj) {
  var values = sheet.getDataRange().getValues();
  var targetRow = -1;
  for (var i = 1; i < values.length; i++) {
    if (String(values[i][0] || '').trim() === groupObj.id) {
      targetRow = i + 1;
      break;
    }
  }
  var nowStr = formatIsoNow_();
  var createdStr = formatTimestampDateTime_(groupObj.createdAt) || nowStr;
  var updatedStr = formatTimestampDateTime_(groupObj.updatedAt) || createdStr;
  var rowVals = [
    groupObj.id,
    groupObj.name,
    groupObj.ownerUserId,
    groupObj.sentByName || '',
    groupObj.sharedToUserId || '',
    groupObj.sharedToName || '',
    groupObj.trackingNumbersJson || '[]',
    groupObj.voucherIdsJson || '[]',
    createdStr,
    updatedStr,
    groupObj.deleted ? 'OUI' : 'NON'
  ];
  if (targetRow > 0) {
    sheet.getRange(targetRow, 9, 1, 2).setNumberFormat('@');
    sheet.getRange(targetRow, 1, 1, GROUPES_HEADERS.length).setValues([rowVals]);
  } else {
    sheet.appendRow(rowVals);
    sheet.getRange(sheet.getLastRow(), 9, 1, 2).setNumberFormat('@');
  }
}

function handleUpsertDeliveryGroup_(user, body) {
  var raw = body.group || {};
  var id = String(raw.id || '').trim();
  if (!id) {
    return jsonResponse_({ success: false, code: 'VALIDATION_ERROR', message: 'ID du groupe requis.' });
  }
  var ss = getSpreadsheet_();
  var sheet = ss.getSheetByName(SHEET_GROUPES);
  var isNewSheet = !sheet;
  if (!sheet) {
    sheet = ensureSheetWithHeaders_(ss, SHEET_GROUPES, GROUPES_HEADERS);
  }
  var values = sheet.getDataRange().getValues();
  var existing = null;
  var targetRow = -1;
  for (var i = 1; i < values.length; i++) {
    if (String(values[i][0] || '').trim() === id) {
      existing = rowToGroupObj_(values[i]);
      targetRow = i + 1;
      break;
    }
  }
  var actorId = String(user.userId || '').trim().toLowerCase();
  var isRecipient = existing && existing.sharedToUserId.toLowerCase() === actorId;
  var isOwner = existing && existing.ownerUserId.toLowerCase() === actorId;
  if (!existing && !user.canCreateGroup && user.role !== 'ADMIN' && user.role !== 'SUPER_USER') {
    return jsonResponse_({ success: false, code: 'FORBIDDEN', message: 'Création de groupe non activée pour ce compte.' });
  }
  if (existing && !isOwner && !isRecipient && user.role !== 'ADMIN') {
    return jsonResponse_({ success: false, code: 'FORBIDDEN', message: 'Accès refusé à ce groupe.' });
  }
  var nowMs = Date.now();
  var obj = {
    id: id,
    name: String(raw.name || (existing ? existing.name : 'Groupe')).trim(),
    ownerUserId: existing ? existing.ownerUserId : String(user.userId || ''),
    sentByName: existing ? (existing.sentByName || String(raw.sentByName || '')) : String(raw.sentByName || ''),
    sharedToUserId: existing ? (existing.sharedToUserId || String(raw.sharedToUserId || '')) : String(raw.sharedToUserId || ''),
    sharedToName: existing ? (existing.sharedToName || String(raw.sharedToName || '')) : String(raw.sharedToName || ''),
    trackingNumbersJson: normalizeTrackingListJson_(raw.trackingNumbersJson),
    voucherIdsJson: String(raw.voucherIdsJson || '[]'),
    createdAt: existing ? (existing.createdAt || nowMs) : parseTimestampMillis_(raw.createdAt, nowMs),
    updatedAt: parseTimestampMillis_(raw.updatedAt, nowMs),
    deleted: false
  };
  var rowVals = [
    obj.id, obj.name, obj.ownerUserId, obj.sentByName || '', obj.sharedToUserId || '', obj.sharedToName || '',
    obj.trackingNumbersJson || '[]', obj.voucherIdsJson || '[]',
    formatTimestampDateTime_(obj.createdAt), formatTimestampDateTime_(obj.updatedAt), 'NON'
  ];
  if (targetRow > 0) {
    sheet.getRange(targetRow, 9, 1, 2).setNumberFormat('@');
    sheet.getRange(targetRow, 1, 1, GROUPES_HEADERS.length).setValues([rowVals]);
  } else {
    sheet.appendRow(rowVals);
    sheet.getRange(sheet.getLastRow(), 9, 1, 2).setNumberFormat('@');
  }
  if (isNewSheet) {
    styleGroupesSheet_(ss);
  }
  return jsonResponse_({ success: true, group: obj, message: 'Groupe synchronisé.' });
}

function handleSendDeliveryGroup_(user, body) {
  if (!user.canCreateGroup && user.role !== 'ADMIN' && user.role !== 'SUPER_USER') {
    return jsonResponse_({
      success: false,
      code: 'FORBIDDEN',
      message: 'Activez la création de groupe sur votre compte pour envoyer un groupe.'
    });
  }
  var raw = body.group || {};
  var targetUserId = String(body.targetUserId || '').trim();
  if (!targetUserId) {
    return jsonResponse_({ success: false, code: 'VALIDATION_ERROR', message: 'Veuillez choisir le compte destinataire.' });
  }

  var ss = getSpreadsheet_();
  var usersSheet = ss.getSheetByName(SHEET_USERS) || ensureSheetWithHeaders_(ss, SHEET_USERS, USERS_HEADERS);
  var uValues = usersSheet.getDataRange().getValues();
  var headers = uValues.length > 0 ? uValues[0] : USERS_HEADERS;
  var targetUser = null;
  var targetNorm = targetUserId.toLowerCase();
  for (var i = 1; i < uValues.length; i++) {
    var candidate = rowToUser_(uValues[i], headers);
    if (candidate.userId.toLowerCase() === targetNorm) {
      targetUser = candidate;
      break;
    }
  }
  if (!targetUser || targetUser.status !== 'ACTIF') {
    return jsonResponse_({ success: false, code: 'NOT_FOUND', message: 'Compte destinataire introuvable ou inactif.' });
  }

  var groupesSheet = ss.getSheetByName(SHEET_GROUPES);
  var isNewSheet = !groupesSheet;
  if (!groupesSheet) {
    groupesSheet = ensureSheetWithHeaders_(ss, SHEET_GROUPES, GROUPES_HEADERS);
  }
  var nowMs = Date.now();
  var targetName = targetUser.name || targetUser.username || targetUser.userId;
  var senderName = String(user.name || user.username || user.userId);
  var groupId = String(raw.id || Utilities.getUuid()).trim();

  // UNE SEULE LIGNE pour les deux comptes (lecture unique + écriture directe rapide)
  var singleGroup = {
    id: groupId,
    name: String(raw.name || 'Groupe').trim(),
    ownerUserId: String(raw.ownerUserId || user.userId),
    sentByName: String(raw.sentByName || senderName),
    sharedToUserId: targetUser.userId,
    sharedToName: targetName,
    trackingNumbersJson: normalizeTrackingListJson_(raw.trackingNumbersJson),
    voucherIdsJson: String(raw.voucherIdsJson || '[]'),
    createdAt: parseTimestampMillis_(raw.createdAt, nowMs),
    updatedAt: nowMs,
    deleted: false
  };
  var rowVals = [
    singleGroup.id, singleGroup.name, singleGroup.ownerUserId, singleGroup.sentByName,
    singleGroup.sharedToUserId, singleGroup.sharedToName,
    singleGroup.trackingNumbersJson, singleGroup.voucherIdsJson,
    formatTimestampDateTime_(singleGroup.createdAt), formatTimestampDateTime_(nowMs), 'NON'
  ];

  var gValues = groupesSheet.getDataRange().getValues();
  var targetRow = -1;
  var dupRows = [];
  var dupPrefix = groupId + '_to_';
  for (var gi = 1; gi < gValues.length; gi++) {
    var curGid = String(gValues[gi][0] || '').trim();
    if (curGid === groupId && targetRow === -1) {
      targetRow = gi + 1;
    } else if (curGid.indexOf(dupPrefix) === 0) {
      dupRows.push(gi + 1);
    }
  }
  if (targetRow > 0) {
    groupesSheet.getRange(targetRow, 9, 1, 2).setNumberFormat('@');
    groupesSheet.getRange(targetRow, 1, 1, GROUPES_HEADERS.length).setValues([rowVals]);
  } else {
    groupesSheet.appendRow(rowVals);
    groupesSheet.getRange(groupesSheet.getLastRow(), 9, 1, 2).setNumberFormat('@');
  }
  if (dupRows.length > 0) {
    dupRows.sort(function(a, b) { return b - a; });
    for (var dr = 0; dr < dupRows.length; dr++) {
      groupesSheet.deleteRow(dupRows[dr]);
    }
  }
  if (isNewSheet) {
    styleGroupesSheet_(ss);
  }

  return jsonResponse_({
    success: true,
    targetName: targetName,
    targetUserId: targetUser.userId,
    group: singleGroup,
    message: 'Groupe « ' + singleGroup.name + ' » envoyé à ' + targetName + '.'
  });
}

function handleDeleteDeliveryGroup_(user, body) {
  var groupId = String(body.groupId || '').trim();
  if (!groupId) {
    return jsonResponse_({ success: false, code: 'VALIDATION_ERROR', message: 'ID du groupe requis.' });
  }
  var ss = getSpreadsheet_();
  var sheet = ensureSheetWithHeaders_(ss, SHEET_GROUPES, GROUPES_HEADERS);
  var values = sheet.getDataRange().getValues();
  for (var i = 1; i < values.length; i++) {
    if (String(values[i][0] || '').trim() === groupId) {
      var owner = String(values[i][2] || '').trim().toLowerCase();
      if (user.role !== 'ADMIN' && owner !== String(user.userId || '').trim().toLowerCase()) {
        return jsonResponse_({ success: false, code: 'FORBIDDEN', message: 'Suppression refusée.' });
      }
      sheet.getRange(i + 1, 10).setNumberFormat('@').setValue(formatIsoNow_());
      sheet.getRange(i + 1, 11).setValue('OUI');
      break;
    }
  }
  return jsonResponse_({ success: true, message: 'Groupe supprimé.' });
}

function rowToDepartureObj_(r) {
  var origin = String(r[1] || 'MAROC').trim().toUpperCase();
  if (origin !== 'FRANCE' && origin !== 'MAROC') origin = 'MAROC';
  var status = normalizeDepartureStatus_(r[4]);
  var isOpen = (status === 'OUVERT');
  var startDate = formatSheetDateIso_(r[2]);
  var endDate = isOpen ? '' : formatSheetDateIso_(r[3]);
  var name = buildDepartureName_(origin, startDate, endDate, isOpen);
  var tracksArr = parseTrackingListCell_(r[8]);
  var unifiedCostEur = roundCurrency_(Math.max(0, parseMoneySafe_(r[13])));
  var carrierPaidEur = roundCurrency_(Math.max(0, parseMoneySafe_(r[14])));
  var subcontractRemainingEur = computeSubcontractRemaining_(unifiedCostEur, carrierPaidEur);
  var hasStatsOverride = (String(r[19] || '').trim().toUpperCase() === 'OUI');
  var updatedMs = parseTimestampMillis_(r[18], parseTimestampMillis_(startDate, Date.now()));
  var closedMs = isOpen ? 0 : parseTimestampMillis_(endDate || r[18], 0);
  return {
    id: String(r[17] || '').trim(),
    name: name,
    originCountry: origin,
    startDate: startDate,
    endDate: endDate,
    status: status,
    trackingNumbersJson: JSON.stringify(tracksArr),
    voucherIdsJson: '[]',
    createdBy: '',
    createdAt: parseTimestampMillis_(startDate, updatedMs),
    updatedAt: updatedMs,
    closedAt: closedMs,
    carrierName: String(r[12] || '').trim(),
    carrierTotalEur: unifiedCostEur,
    carrierPaidEur: carrierPaidEur,
    carrierRemainingEur: subcontractRemainingEur,
    subcontractRemainingEur: subcontractRemainingEur,
    hasStatsOverride: hasStatsOverride,
    overrideVoucherCount: hasStatsOverride ? Math.max(0, Math.round(Number(r[5]) || 0)) : 0,
    overrideTotalPackages: hasStatsOverride ? Math.max(0, Math.round(Number(r[6]) || 0)) : 0,
    overrideTotalWeightKg: hasStatsOverride ? Math.max(0, parseMoneySafe_(r[7])) : 0,
    overrideRevenueEur: hasStatsOverride ? roundCurrency_(parseMoneySafe_(r[9])) : 0,
    overrideCollectedEur: hasStatsOverride ? roundCurrency_(parseMoneySafe_(r[10])) : 0,
    overrideRemainingEur: hasStatsOverride ? roundCurrency_(parseMoneySafe_(r[11])) : 0,
    overrideExternalCostEur: hasStatsOverride ? unifiedCostEur : 0,
    overrideNetMarginEur: hasStatsOverride ? roundCurrency_(parseMoneySafe_(r[16])) : 0
  };
}

function handleListDepartures_(user) {
  var ss = getSpreadsheet_();
  var sheet = ensureSheetWithHeaders_(ss, SHEET_DEPARTS, DEPARTS_HEADERS);
  var values = sheet.getDataRange().getValues();
  var departures = [];
  for (var i = 1; i < values.length; i++) {
    var d = rowToDepartureObj_(values[i]);
    if (!d.id) continue;
    departures.push(d);
  }
  return jsonResponse_({ success: true, departures: departures });
}

function computeDepartureStatsFromBons_(ss, trackingNumbersCell, preloadedBonsData) {
  var tracks = parseTrackingListCell_(trackingNumbersCell);
  var trackSet = {};
  for (var t = 0; t < tracks.length; t++) {
    var k = trackingMatchKey_(tracks[t]);
    if (k) trackSet[k] = true;
  }
  var count = 0, nonCancelledCount = 0, deliveredCount = 0, colis = 0, weight = 0, ca = 0, collected = 0, remaining = 0, extCost = 0;
  var bonsData = preloadedBonsData || loadPreloadedBonsData_(ss);
  if (bonsData && bonsData.layout && bonsData.values.length >= 2) {
    var layout = bonsData.layout;
    var values = bonsData.values;
    for (var i = 1; i < values.length; i++) {
      var r = values[i];
      if (isVoucherRowDeleted_(r, layout)) continue;
      var trk = layout.tracking >= 0 ? trackingMatchKey_(r[layout.tracking]) : '';
      if (!trk || !trackSet[trk]) continue;
      count++;
      var st = layout.status >= 0 ? normalizeVoucherStatus_(r[layout.status]) : 'EN_ATTENTE';
      if (st === 'ANNULE') continue;
      nonCancelledCount++;
      if (st === 'LIVRE') deliveredCount++;
      colis += Number(layout.totalColis >= 0 ? r[layout.totalColis] : 0) || 0;
      weight += parseMoneySafe_(layout.totalWeightKg >= 0 ? r[layout.totalWeightKg] : 0);
      var price = parseMoneySafe_(layout.totalPrice >= 0 ? r[layout.totalPrice] : 0);
      var adv = parseMoneySafe_(layout.advanceAmount >= 0 ? r[layout.advanceAmount] : 0);
      var rem = parseMoneySafe_(layout.remainingAmount >= 0 ? r[layout.remainingAmount] : 0);
      var payStatus = normalizePaymentStatus_(layout.paymentStatus >= 0 ? r[layout.paymentStatus] : 'NON_PAYE');
      var finRow = reconcileVoucherFinancials_(price, adv, payStatus, rem, false);
      var ext = parseMoneySafe_(layout.externalCost >= 0 ? r[layout.externalCost] : 0);
      ca += finRow.totalPrice;
      collected += (finRow.paymentStatus === 'PAYE') ? finRow.totalPrice : ((finRow.paymentStatus === 'AVANCE') ? finRow.advanceAmount : 0);
      remaining += finRow.remainingAmount;
      extCost += ext;
    }
  }
  return {
    count: nonCancelledCount,
    totalCount: count,
    nonCancelledCount: nonCancelledCount,
    deliveredCount: deliveredCount,
    allDelivered: (nonCancelledCount > 0 && deliveredCount === nonCancelledCount),
    colis: colis,
    weight: Math.round(weight * 100) / 100,
    ca: Math.round(ca * 100) / 100,
    collected: Math.round(collected * 100) / 100,
    remaining: Math.round(remaining * 100) / 100,
    extCost: Math.round(extCost * 100) / 100,
    margin: Math.round((ca - extCost) * 100) / 100
  };
}

function applyDepartureCarrierToBonsBatch_(ss, trackingNumbersCell, carrierName, carrierTotalEur, user, departureLabel) {
  var tracks = parseTrackingListCell_(trackingNumbersCell);
  var trackSet = {};
  for (var t = 0; t < tracks.length; t++) {
    var k = trackingMatchKey_(tracks[t]);
    if (k) trackSet[k] = true;
  }
  var bonsSheet = ss.getSheetByName(SHEET_BONS);
  if (!bonsSheet || bonsSheet.getLastRow() < 2) return { updatedCount: 0, bonsData: null };
  var layout = getBonsLayout_(bonsSheet);
  var range = bonsSheet.getDataRange();
  var values = range.getValues();
  var eligibleIndexes = [];
  var totalWeight = 0;

  for (var i = 1; i < values.length; i++) {
    var r = values[i];
    if (isVoucherRowDeleted_(r, layout)) continue;
    var trk = layout.tracking >= 0 ? trackingMatchKey_(r[layout.tracking]) : '';
    if (!trk || !trackSet[trk]) continue;
    var st = layout.status >= 0 ? normalizeVoucherStatus_(r[layout.status]) : 'EN_ATTENTE';
    if (st === 'ANNULE') continue;
    eligibleIndexes.push(i);
    totalWeight += Math.max(0, parseMoneySafe_(layout.totalWeightKg >= 0 ? r[layout.totalWeightKg] : 0));
  }

  if (eligibleIndexes.length === 0) {
    return { updatedCount: 0, bonsData: { sheet: bonsSheet, layout: layout, values: values } };
  }

  var safeTotal = Math.round(Math.max(0, Number(carrierTotalEur) || 0) * 100) / 100;
  var allocated = 0;
  var nowIso = formatIsoNow_();
  var updatedCount = 0;
  var anyRowChanged = false;
  var modifiedRowIndices = [];
  var cleanCarrier = String(carrierName || '').trim().replace(/\s+/g, ' ');

  for (var ei = 0; ei < eligibleIndexes.length; ei++) {
    var rowIdx = eligibleIndexes[ei];
    var row = values[rowIdx];
    var rowChanged = false;

    if (layout.status >= 0) {
      var curSt = normalizeVoucherStatus_(row[layout.status]);
      if (curSt !== 'LIVRE' && curSt !== 'ANNULE' && curSt !== 'EN_TRANSIT') {
        row[layout.status] = 'EN_TRANSIT';
        rowChanged = true;
      }
    }

    if (cleanCarrier) {
      if (layout.isExternalTransport >= 0) {
        var curExt = String(row[layout.isExternalTransport] || '').trim().toUpperCase();
        if (curExt !== 'OUI') {
          row[layout.isExternalTransport] = 'OUI';
          rowChanged = true;
        }
      }
      if (layout.externalCarrierName >= 0) {
        var curCar = String(row[layout.externalCarrierName] || '').trim();
        if (curCar.toLowerCase() !== cleanCarrier.toLowerCase()) {
          row[layout.externalCarrierName] = cleanCarrier;
          rowChanged = true;
        }
      }
      if (safeTotal > 0 && layout.externalCost >= 0) {
        var share = 0;
        if (ei === eligibleIndexes.length - 1) {
          share = Math.round(Math.max(0, safeTotal - allocated) * 100) / 100;
        } else {
          var w = Math.max(0, parseMoneySafe_(layout.totalWeightKg >= 0 ? row[layout.totalWeightKg] : 0));
          var ratio = (totalWeight > 0) ? (w / totalWeight) : (1 / eligibleIndexes.length);
          share = Math.round(safeTotal * ratio * 100) / 100;
        }
        allocated = Math.round((allocated + share) * 100) / 100;
        var prevCost = Math.round(parseMoneySafe_(row[layout.externalCost]) * 100) / 100;
        if (Math.abs(share - prevCost) > 0.009) {
          row[layout.externalCost] = share;
          rowChanged = true;
        }
      }
    }

    if (rowChanged) {
      if (layout.updatedAt >= 0) row[layout.updatedAt] = nowIso;
      if (layout.updatedByUserId >= 0 && user) row[layout.updatedByUserId] = user.userId || user.name || '';
      if (layout.version >= 0) row[layout.version] = Math.max(1, (Number(row[layout.version]) || 1) + 1);
      anyRowChanged = true;
      updatedCount++;
      modifiedRowIndices.push(rowIdx);
    }
  }

  if (anyRowChanged) {
    range.setValues(values);
    for (var mi = 0; mi < modifiedRowIndices.length; mi++) {
      var mIdx = modifiedRowIndices[mi];
      try { styleVoucherRow_(bonsSheet, mIdx + 1, values[mIdx], layout); } catch (ignoredCarStyle) {}
    }
    if (cleanCarrier) {
      try { ensureCarrierSaved_(ss, cleanCarrier, ''); } catch (ignoredCar) {}
    }
    try {
      appendHistory_(ss, {
        action: 'DEPART_TRANSIT',
        trackingNumber: departureLabel || '',
        user: {
          userId: (user && user.userId) || '',
          name: (user && user.name) || '',
          role: (user && user.role) || ''
        },
        oldVersion: 0,
        newVersion: 0,
        changedFields: cleanCarrier ? ('Transporteur externe -> ' + cleanCarrier) : 'Statut -> EN_TRANSIT',
        details: updatedCount + ' bon(s) mis à jour par lot',
        requestId: ''
      });
    } catch (ignoredHist) {}
  }

  return {
    updatedCount: updatedCount,
    bonsData: { sheet: bonsSheet, layout: layout, values: values }
  };
}

function applyDepartureStatusToBonsBatch_(ss, trackingNumbersCell, targetDepStatus, user, departureLabel, existingBonsData) {
  var depSt = normalizeDepartureStatus_(targetDepStatus);
  var targetVoucherStatus = '';
  if (depSt === 'EN_TRANSIT') targetVoucherStatus = 'EN_TRANSIT';
  else if (depSt === 'ARRIVE_AGENCE') targetVoucherStatus = 'ARRIVE_AGENCE';
  else if (depSt === 'LIVRE') targetVoucherStatus = 'LIVRE';
  else if (depSt === 'ANNULE') targetVoucherStatus = 'ANNULE';
  if (!targetVoucherStatus) {
    return { updatedCount: 0, bonsData: existingBonsData || null };
  }

  var tracks = parseTrackingListCell_(trackingNumbersCell);
  var trackSet = {};
  for (var t = 0; t < tracks.length; t++) {
    var k = trackingMatchKey_(tracks[t]);
    if (k) trackSet[k] = true;
  }

  var bonsSheet = (existingBonsData && existingBonsData.sheet) || ss.getSheetByName(SHEET_BONS);
  if (!bonsSheet || bonsSheet.getLastRow() < 2) return { updatedCount: 0, bonsData: existingBonsData || null };
  var layout = (existingBonsData && existingBonsData.layout) || getBonsLayout_(bonsSheet);
  if (layout.status < 0) return { updatedCount: 0, bonsData: existingBonsData || null };
  var range = bonsSheet.getDataRange();
  var values = (existingBonsData && existingBonsData.values) || range.getValues();

  var nowIso = formatIsoNow_();
  var updatedCount = 0;
  var anyRowChanged = false;
  var modifiedStatusRows = [];

  for (var i = 1; i < values.length; i++) {
    var row = values[i];
    if (isVoucherRowDeleted_(row, layout)) continue;
    var trk = layout.tracking >= 0 ? trackingMatchKey_(row[layout.tracking]) : '';
    if (!trk || !trackSet[trk]) continue;
    var curSt = normalizeVoucherStatus_(row[layout.status]);
    if (targetVoucherStatus !== 'ANNULE' && curSt === 'ANNULE') continue;
    if (curSt === targetVoucherStatus && String(row[layout.status] || '') === targetVoucherStatus) continue;

    row[layout.status] = targetVoucherStatus;
    if (layout.updatedAt >= 0) row[layout.updatedAt] = nowIso;
    if (layout.updatedByUserId >= 0 && user) row[layout.updatedByUserId] = user.userId || user.name || '';
    if (layout.version >= 0) row[layout.version] = Math.max(1, (Number(row[layout.version]) || 1) + 1);
    anyRowChanged = true;
    updatedCount++;
    modifiedStatusRows.push(i);
  }

  if (anyRowChanged) {
    range.setValues(values);
    for (var si = 0; si < modifiedStatusRows.length; si++) {
      var sIdx = modifiedStatusRows[si];
      try { styleVoucherRow_(bonsSheet, sIdx + 1, values[sIdx], layout); } catch (ignoredStStyle) {}
    }
    try {
      appendHistory_(ss, {
        action: 'DEPART_STATUT_UPDATE',
        trackingNumber: departureLabel || '',
        user: {
          userId: (user && user.userId) || '',
          name: (user && user.name) || '',
          role: (user && user.role) || ''
        },
        oldVersion: 0,
        newVersion: 0,
        changedFields: 'Statut forcé -> ' + targetVoucherStatus,
        details: updatedCount + ' bon(s) mis à jour depuis le groupe départ',
        requestId: ''
      });
    } catch (ignoredStHist) {}
  }

  return {
    updatedCount: updatedCount,
    bonsData: { sheet: bonsSheet, layout: layout, values: values }
  };
}

function handleUpsertDeparture_(user, body) {
  var raw = body.departure || {};
  var id = String(raw.id || '').trim();
  if (!id) {
    return jsonResponse_({ success: false, code: 'VALIDATION_ERROR', message: 'ID du départ requis.' });
  }
  var ss = getSpreadsheet_();
  var sheet = ensureSheetWithHeaders_(ss, SHEET_DEPARTS, DEPARTS_HEADERS);
  ensureDepartsStatusValidation_(sheet);

  var origin = String(raw.originCountry || 'MAROC').trim().toUpperCase();
  if (origin !== 'FRANCE' && origin !== 'MAROC') origin = 'MAROC';
  var rawStatus = normalizeDepartureStatus_(raw.status);
  var isOpen = (rawStatus === 'OUVERT');
  var startIso = formatSheetDateIso_(raw.startDate);
  var endIso = isOpen ? '' : formatSheetDateIso_(raw.endDate);
  var computedName = buildDepartureName_(origin, startIso, endIso, isOpen);

  var cleanTracksCell = formatTrackingListCell_(raw.trackingNumbersJson);
  var nowMs = Date.now();
  var values = sheet.getDataRange().getValues();
  var targetRow = -1;
  var existingCarrier = '';
  var existingCost = 0;
  var existingCarrierPaid = 0;
  var existingRow = null;
  for (var i = 1; i < values.length; i++) {
    if (String(values[i][17] || '').trim() === id) {
      targetRow = i + 1;
      existingRow = values[i];
      existingCarrier = String(values[i][12] || '').trim();
      existingCost = Math.max(0, parseMoneySafe_(values[i][13]));
      existingCarrierPaid = Math.max(0, parseMoneySafe_(values[i][14]));
      break;
    }
  }
  var hasCarrierKey = Object.prototype.hasOwnProperty.call(raw, 'carrierName');
  var carrierName = hasCarrierKey ? String(raw.carrierName || '').trim().replace(/\s+/g, ' ') : existingCarrier;
  var hasTotalKey = Object.prototype.hasOwnProperty.call(raw, 'carrierTotalEur');
  var carrierTotalEur = hasTotalKey ? roundCurrency_(Math.max(0, parseMoneySafe_(raw.carrierTotalEur))) : existingCost;
  var hasPaidKey = Object.prototype.hasOwnProperty.call(raw, 'carrierPaidEur');
  var carrierPaidEur = hasPaidKey ? roundCurrency_(Math.max(0, parseMoneySafe_(raw.carrierPaidEur))) : existingCarrierPaid;

  var isAdmin = user && String(user.role || '').trim().toUpperCase() === 'ADMIN';
  var existingStatus = existingRow ? normalizeDepartureStatus_(existingRow[4]) : '';
  if (existingRow && existingStatus !== 'OUVERT' && !isAdmin) {
    return jsonResponse_({
      success: false,
      code: 'FORBIDDEN',
      message: 'Ce départ est clôturé et verrouillé. Seul l\'administrateur peut le modifier.'
    });
  }
  var wantsStatsUpdate = (body.updateStatsOverride === true);
  if (wantsStatsUpdate && !isAdmin) {
    return jsonResponse_({
      success: false,
      code: 'FORBIDDEN',
      message: 'Modification des chiffres de départ réservée à l\'administrateur.'
    });
  }

  var applyResult = { updatedCount: 0, bonsData: null };
  var statusApplyResult = { updatedCount: 0, bonsData: null };
  if (body.applyCarrierToVouchers === true && !isOpen) {
    applyResult = applyDepartureCarrierToBonsBatch_(ss, cleanTracksCell, carrierName, carrierTotalEur, user, computedName);
  }
  var shouldApplyStatus = (body.applyStatusToVouchers === true && !isOpen);
  if (shouldApplyStatus) {
    statusApplyResult = applyDepartureStatusToBonsBatch_(ss, cleanTracksCell, rawStatus, user, computedName, applyResult.bonsData);
  }
  var preloadedBons = statusApplyResult.bonsData || applyResult.bonsData || loadPreloadedBonsData_(ss);
  var totalUpdatedVouchers = applyResult.updatedCount + statusApplyResult.updatedCount;
  var stats = computeDepartureStatsFromBons_(ss, cleanTracksCell, preloadedBons);
  var effectiveStatus = resolveEffectiveDepartureStatus_(rawStatus, stats);

  var existingManualFlag = existingRow ? (String(existingRow[19] || '').trim().toUpperCase() === 'OUI') : false;
  var useManualStats = existingManualFlag;
  var finalCount = existingManualFlag ? Math.max(0, Math.round(Number(existingRow[5]) || 0)) : stats.count;
  var finalColis = existingManualFlag ? Math.max(0, Math.round(Number(existingRow[6]) || 0)) : stats.colis;
  var finalWeight = existingManualFlag ? Math.round(Math.max(0, parseMoneySafe_(existingRow[7])) * 100) / 100 : stats.weight;
  var finalCa = existingManualFlag ? roundCurrency_(parseMoneySafe_(existingRow[9])) : stats.ca;
  var finalCollected = existingManualFlag ? roundCurrency_(parseMoneySafe_(existingRow[10])) : stats.collected;
  var finalRemaining = existingManualFlag ? roundCurrency_(parseMoneySafe_(existingRow[11])) : stats.remaining;
  var finalExtCost = existingManualFlag
    ? existingCost
    : (carrierTotalEur > 0 ? carrierTotalEur : stats.extCost);
  var finalMargin = existingManualFlag
    ? roundCurrency_(parseMoneySafe_(existingRow[16]))
    : roundCurrency_(finalCa - finalExtCost);

  if (isAdmin && wantsStatsUpdate) {
    if (raw.hasStatsOverride === true) {
      useManualStats = true;
      finalCount = Math.max(0, Math.round(Number(raw.overrideVoucherCount) || 0));
      finalColis = Math.max(0, Math.round(Number(raw.overrideTotalPackages) || 0));
      finalWeight = Math.round(Math.max(0, parseMoneySafe_(raw.overrideTotalWeightKg)) * 100) / 100;
      finalCa = roundCurrency_(parseMoneySafe_(raw.overrideRevenueEur));
      finalCollected = roundCurrency_(parseMoneySafe_(raw.overrideCollectedEur));
      finalRemaining = roundCurrency_(parseMoneySafe_(raw.overrideRemainingEur));
      finalExtCost = roundCurrency_(Math.max(0, parseMoneySafe_(raw.overrideExternalCostEur)));
      finalMargin = roundCurrency_(parseMoneySafe_(raw.overrideNetMarginEur));
    } else {
      useManualStats = false;
      finalCount = stats.count;
      finalColis = stats.colis;
      finalWeight = stats.weight;
      finalCa = stats.ca;
      finalCollected = stats.collected;
      finalRemaining = stats.remaining;
      finalExtCost = carrierTotalEur > 0 ? carrierTotalEur : stats.extCost;
      finalMargin = roundCurrency_(finalCa - finalExtCost);
    }
  }

  var updatedMs = parseTimestampMillis_(raw.updatedAt, nowMs);
  var subcontractRemainingEur = computeSubcontractRemaining_(finalExtCost, carrierPaidEur);
  var rowVals = [
    computedName,
    origin,
    startIso,
    endIso,
    effectiveStatus,
    finalCount,
    finalColis,
    finalWeight,
    cleanTracksCell,
    finalCa,
    finalCollected,
    finalRemaining,
    carrierName,
    finalExtCost,
    carrierPaidEur,
    subcontractRemainingEur,
    finalMargin,
    id,
    formatTimestampDateTime_(updatedMs),
    useManualStats ? 'OUI' : ''
  ];

  if (targetRow > 0) {
    sheet.getRange(targetRow, 3, 1, 2).setNumberFormat('@');
    sheet.getRange(targetRow, 9, 1, 1).setNumberFormat('@').setWrap(true);
    sheet.getRange(targetRow, 10, 1, 3).setNumberFormat('#,##0.00" €"');
    sheet.getRange(targetRow, 14, 1, 4).setNumberFormat('#,##0.00" €"');
    sheet.getRange(targetRow, 18, 1, 2).setNumberFormat('@');
    safeSetValuesWithValidationRecovery_(sheet, sheet.getRange(targetRow, 1, 1, DEPARTS_HEADERS.length), [rowVals]);
  } else {
    safeAppendRowWithValidationRecovery_(sheet, rowVals);
    var appRow = sheet.getLastRow();
    sheet.getRange(appRow, 3, 1, 2).setNumberFormat('@');
    sheet.getRange(appRow, 9, 1, 1).setNumberFormat('@').setWrap(true);
    sheet.getRange(appRow, 10, 1, 3).setNumberFormat('#,##0.00" €"');
    sheet.getRange(appRow, 14, 1, 4).setNumberFormat('#,##0.00" €"');
    sheet.getRange(appRow, 18, 1, 2).setNumberFormat('@');
  }
  if (isAdmin && wantsStatsUpdate) {
    try {
      appendHistory_(ss, {
        action: useManualStats ? 'DEPART_STATS_ADMIN' : 'DEPART_STATS_AUTO',
        trackingNumber: computedName,
        user: {
          userId: user.userId || '',
          name: user.name || '',
          role: user.role || ''
        },
        oldVersion: 0,
        newVersion: 0,
        changedFields: useManualStats
          ? ('Stats manuelles Admin : CA=' + finalCa + '€, Encaissé=' + finalCollected + '€, Reste=' + finalRemaining + '€, ST=' + finalExtCost + '€, Marge=' + finalMargin + '€')
          : 'Réinitialisation des stats en calcul automatique',
        details: id,
        requestId: ''
      });
    } catch (ignoredAdminHist) {}
  }
  var autoOpenedObj = null;
  if (effectiveStatus === 'EN_TRANSIT' || (existingRow && existingStatus === 'OUVERT' && !isOpen)) {
    try {
      autoOpenedObj = ensureOpenDepartureForOrigin_(ss, origin, formatSheetDateIso_(new Date()), id);
    } catch (ignoredAutoOpenUp) {}
  }

  if (totalUpdatedVouchers > 0) {
    safeRefreshDerivedSheets_(ss, preloadedBons);
  } else {
    try { reconcileDepartsVouchersByDateWindow_(ss, preloadedBons); } catch (ignoredRecUp) {}
    refreshDepartsStatsAndStatuses_(ss, preloadedBons);
  }

  return jsonResponse_({
    success: true,
    departure: rowToDepartureObj_(rowVals),
    autoOpenedDeparture: (autoOpenedObj && autoOpenedObj.created) ? rowToDepartureObj_(autoOpenedObj.rowVals) : null,
    stats: stats,
    statusAppliedToVouchers: shouldApplyStatus,
    updatedVouchersCount: totalUpdatedVouchers,
    message: (isAdmin && wantsStatsUpdate)
      ? (useManualStats ? 'Chiffres modifiés (Admin) et enregistrés sur Google Sheets.' : 'Chiffres recalculés automatiquement sur Google Sheets.')
      : 'Départ synchronisé sur Google Sheets.'
  });
}

/**
 * À exécuter UNE SEULE FOIS dans Apps Script (ou appelé automatiquement la première fois) :
 * - Crée les 5 départs configurés (4 France + 1 Maroc)
 * - Affecte les bons existants selon leur pays d'origine et leur date
 * - Passe les bons des départs France en Transport Externe "Ali Oubaha Transport" (1 kg = 1 €)
 * - Remplit automatiquement l'onglet TRANSPORTEURS avec tous les transporteurs externes de BONS
 */
function setupInitialDeparturesAndCarriers() {
  var ss = getSpreadsheet_();
  var result = ensureConfiguredScheduleAndFranceTransport_(ss, true);
  styleGroupesSheet_(ss);
  styleDepartsSheet_(ss);
  styleTransporteursSheet_(ss);
  safeRefreshDerivedSheets_(ss);
  Logger.log(JSON.stringify(result));
  return result;
}

function ensureConfiguredScheduleAndFranceTransport_(ss, forceRun) {
  var props = PropertiesService.getScriptProperties();
  if (!forceRun && props.getProperty('SCHEDULE_2026_V1_APPLIED') === '1') {
    return { skipped: true };
  }

  var bonsSheet = ensureSheetWithHeaders_(ss, SHEET_BONS, BONS_HEADERS);
  var layout = getBonsLayout_(bonsSheet);
  var bValues = bonsSheet.getDataRange().getValues();

  var schedule = [
    { id: 'DEP-FR-20261119', origin: 'FRANCE', start: '2026-11-19', end: '2026-11-26', status: 'EN_TRANSIT' },
    { id: 'DEP-FR-20261216', origin: 'FRANCE', start: '2026-12-16', end: '2026-12-18', status: 'EN_TRANSIT' },
    { id: 'DEP-FR-20261221', origin: 'FRANCE', start: '2026-12-21', end: '2026-12-22', status: 'EN_TRANSIT' },
    { id: 'DEP-FR-20261225', origin: 'FRANCE', start: '2026-12-25', end: '', status: 'OUVERT' },
    { id: 'DEP-MA-20261221', origin: 'MAROC', start: '2026-12-21', end: '2026-12-24', status: 'EN_TRANSIT' }
  ];

  var buckets = {};
  for (var s = 0; s < schedule.length; s++) {
    buckets[schedule[s].id] = [];
  }

  var franceUpdated = 0;
  var nowIso = formatIsoNow_();

  for (var i = 1; i < bValues.length; i++) {
    var row = bValues[i];
    if (isVoucherRowDeleted_(row, layout)) continue;
    var trk = layout.tracking >= 0 ? String(row[layout.tracking] || '').trim() : '';
    if (!trk) continue;

    var depCity = layout.departureCity >= 0 ? String(row[layout.departureCity] || '') : '';
    var destCity = layout.destinationCity >= 0 ? String(row[layout.destinationCity] || '') : '';
    var sPhone = layout.senderPhone >= 0 ? String(row[layout.senderPhone] || '') : '';
    var sAddr = layout.senderAddress >= 0 ? String(row[layout.senderAddress] || '') : '';
    var origin = resolveOriginCountry_(depCity, sPhone, sAddr, destCity);
    var vDate = layout.date >= 0 ? formatSheetDateIso_(row[layout.date]) : '';
    if (!vDate) continue;

    var matchedDep = null;
    for (var k = 0; k < schedule.length; k++) {
      var spec = schedule[k];
      if (spec.origin !== origin) continue;
      if (spec.status === 'OUVERT' || !spec.end) {
        if (vDate >= spec.start) { matchedDep = spec; break; }
      } else if (vDate >= spec.start && vDate <= spec.end) {
        matchedDep = spec;
        break;
      }
    }

    if (matchedDep) {
      buckets[matchedDep.id].push(trk);

      // Tous les départs de France : Transport externe Ali Oubaha Transport, 1 kg = 1 €
      if (origin === 'FRANCE') {
        var existingCarrier = layout.externalCarrierName >= 0 ? String(row[layout.externalCarrierName] || '').trim() : '';
        var existingExtCost = layout.externalCost >= 0 ? parseMoneySafe_(row[layout.externalCost]) : 0;
        var weightKg = layout.totalWeightKg >= 0 ? parseMoneySafe_(row[layout.totalWeightKg]) : 0;
        var changedRow = false;

        if (!existingCarrier || normalizeForMatch_(existingCarrier) === normalizeForMatch_('Ali Oubaha Transport')) {
          if (layout.isExternalTransport >= 0 && !toBool_(row[layout.isExternalTransport])) {
            bonsSheet.getRange(i + 1, layout.isExternalTransport + 1).setValue('OUI');
            changedRow = true;
          }
          if (layout.externalCarrierName >= 0 && !existingCarrier) {
            bonsSheet.getRange(i + 1, layout.externalCarrierName + 1).setValue('Ali Oubaha Transport');
            changedRow = true;
          }
          if (layout.externalCost >= 0 && existingExtCost <= 0 && weightKg > 0) {
            var computedCost = Math.round(weightKg * 100) / 100;
            bonsSheet.getRange(i + 1, layout.externalCost + 1).setValue(computedCost);
            changedRow = true;
          }
          if (changedRow) {
            if (layout.updatedAt >= 0) bonsSheet.getRange(i + 1, layout.updatedAt + 1).setValue(nowIso);
            if (layout.version >= 0) {
              var oldV = Number(row[layout.version]) || 1;
              bonsSheet.getRange(i + 1, layout.version + 1).setValue(oldV + 1);
            }
            franceUpdated++;
          }
        }
      }
    }
  }

  SpreadsheetApp.flush();

  // Upsert des 5 départs dans DEPARTS
  var depSheet = ensureSheetWithHeaders_(ss, SHEET_DEPARTS, DEPARTS_HEADERS);
  ensureDepartsStatusValidation_(depSheet);
  var depValues = depSheet.getDataRange().getValues();
  var existingDepRowById = {};
  for (var di = 1; di < depValues.length; di++) {
    var dId = String(depValues[di][17] || '').trim();
    if (dId) existingDepRowById[dId] = di + 1;
  }

  var nowMs = Date.now();
  var createdDeps = 0;
  for (var j = 0; j < schedule.length; j++) {
    var sp = schedule[j];
    var isOpen = (sp.status === 'OUVERT');
    var trkList = buckets[sp.id] || [];
    var cleanTracks = formatTrackingListCell_(trkList.join(', '));
    var stats = computeDepartureStatsFromBons_(ss, cleanTracks);
    var effectiveStatus = resolveEffectiveDepartureStatus_(sp.status, stats);
    var depRowVals = [
      buildDepartureName_(sp.origin, sp.start, sp.end, isOpen),
      sp.origin,
      sp.start,
      isOpen ? '' : sp.end,
      effectiveStatus,
      stats.count,
      stats.colis,
      stats.weight,
      cleanTracks,
      stats.ca,
      stats.collected,
      stats.remaining,
      (sp.origin === 'FRANCE') ? 'Ali Oubaha Transport' : '',
      stats.extCost,
      0,
      computeSubcontractRemaining_(stats.extCost, 0),
      stats.margin,
      sp.id,
      formatTimestampDateTime_(nowMs),
      ''
    ];
    if (existingDepRowById[sp.id]) {
      if (forceRun) {
        depSheet.getRange(existingDepRowById[sp.id], 3, 1, 2).setNumberFormat('@');
        depSheet.getRange(existingDepRowById[sp.id], 9, 1, 1).setNumberFormat('@');
        depSheet.getRange(existingDepRowById[sp.id], 18, 1, 2).setNumberFormat('@');
        safeSetValuesWithValidationRecovery_(depSheet, depSheet.getRange(existingDepRowById[sp.id], 1, 1, DEPARTS_HEADERS.length), [depRowVals]);
      }
    } else {
      safeAppendRowWithValidationRecovery_(depSheet, depRowVals);
      createdDeps++;
    }
  }

  var carriersAdded = syncCarriersFromBons_(ss);
  props.setProperty('SCHEDULE_2026_V1_APPLIED', '1');

  return {
    createdDeps: createdDeps,
    franceVouchersUpdated: franceUpdated,
    carriersAdded: carriersAdded,
    buckets: {
      frNov19: buckets['DEP-FR-20261119'].length,
      frDec16: buckets['DEP-FR-20261216'].length,
      frDec21: buckets['DEP-FR-20261221'].length,
      frDec25: buckets['DEP-FR-20261225'].length,
      maDec21: buckets['DEP-MA-20261221'].length
    }
  };
}

function handleDeleteDeparture_(user, body) {
  if (user.role !== 'ADMIN' && user.role !== 'SUPER_USER') {
    return jsonResponse_({ success: false, code: 'FORBIDDEN', message: 'Suppression de départ réservée à Admin / Super User.' });
  }
  var id = String(body.departureId || '').trim();
  if (!id) {
    return jsonResponse_({ success: false, code: 'VALIDATION_ERROR', message: 'ID du départ requis.' });
  }
  var ss = getSpreadsheet_();
  var sheet = ensureSheetWithHeaders_(ss, SHEET_DEPARTS, DEPARTS_HEADERS);
  var isAdmin = user && String(user.role || '').trim().toUpperCase() === 'ADMIN';
  var values = sheet.getDataRange().getValues();
  for (var i = 1; i < values.length; i++) {
    if (String(values[i][17] || '').trim() === id) {
      var existingStatus = normalizeDepartureStatus_(values[i][4]);
      if (existingStatus !== 'OUVERT' && !isAdmin) {
        return jsonResponse_({
          success: false,
          code: 'FORBIDDEN',
          message: 'Ce départ est clôturé et verrouillé. Seul l\'administrateur peut le supprimer.'
        });
      }
      sheet.deleteRow(i + 1);
      break;
    }
  }
  return jsonResponse_({ success: true, message: 'Départ supprimé.' });
}

/**
 * Supprime automatiquement les liens/fichiers Drive des images de bons expirées :
 * - Bon LIVRÉ : après 7 jours (depuis la dernière mise à jour/livraison).
 * - Bon EN ATTENTE / EN TRANSIT / autre : après 40 jours (depuis la création).
 */
function cleanupExpiredVoucherPhotos_(ss) {
  var bonsSheet = ss.getSheetByName(SHEET_BONS);
  if (!bonsSheet || bonsSheet.getLastRow() < 2) return { cleanedVouchers: 0, trashedFiles: 0 };
  var layout = getBonsLayout_(bonsSheet);
  if (layout.bonReelPhotoUri < 0 && layout.casePhotosJson < 0) {
    return { cleanedVouchers: 0, trashedFiles: 0 };
  }
  var values = bonsSheet.getDataRange().getValues();
  var nowMs = Date.now();
  var DAY_MS = 24 * 60 * 60 * 1000;
  var cleaned = 0;
  var trashed = 0;

  function trashDriveUrl_(url) {
    var m = String(url || '').match(/[?&]id=([a-zA-Z0-9_-]{10,})|\/d\/([a-zA-Z0-9_-]{10,})/);
    var fileId = m ? (m[1] || m[2]) : '';
    if (!fileId) return false;
    try {
      DriveApp.getFileById(fileId).setTrashed(true);
      return true;
    } catch (e) {
      return false;
    }
  }

  for (var i = 1; i < values.length; i++) {
    var r = values[i];
    var status = String(layout.status >= 0 ? r[layout.status] : '').trim().toUpperCase();
    var isDelivered = status === 'LIVRE' || status === 'LIVRÉ';
    var refDateRaw = isDelivered
      ? (layout.updatedAt >= 0 ? r[layout.updatedAt] : r[layout.date])
      : (layout.date >= 0 ? r[layout.date] : r[layout.createdAt]);
    var refMs = refDateRaw instanceof Date ? refDateRaw.getTime() : Date.parse(String(refDateRaw || ''));
    if (!isFinite(refMs) || refMs <= 0) continue;

    var maxAgeMs = (isDelivered ? 7 : 40) * DAY_MS;
    if ((nowMs - refMs) < maxAgeMs) continue;

    var rowChanged = false;
    if (layout.bonReelPhotoUri >= 0) {
      var bonUrl = String(r[layout.bonReelPhotoUri] || '').trim();
      if (bonUrl) {
        if (trashDriveUrl_(bonUrl)) trashed++;
        bonsSheet.getRange(i + 1, layout.bonReelPhotoUri + 1).setValue('');
        rowChanged = true;
      }
    }
    if (layout.casePhotosJson >= 0) {
      var rawPhotos = String(r[layout.casePhotosJson] || '').trim();
      if (rawPhotos && rawPhotos !== '[]') {
        try {
          var arr = JSON.parse(rawPhotos);
          if (Array.isArray(arr)) {
            for (var p = 0; p < arr.length; p++) {
              if (trashDriveUrl_(arr[p])) trashed++;
            }
          }
        } catch (ignoredArr) {}
        bonsSheet.getRange(i + 1, layout.casePhotosJson + 1).setValue('[]');
        rowChanged = true;
      }
    }
    if (rowChanged) cleaned++;
  }

  return { cleanedVouchers: cleaned, trashedFiles: trashed };
}

/* ============================================================================
 *  v2.12.12 — ONGLET TRANSFERTS (2ÈME TRANSPORT EXTERNE NATIONAL)
 *  Même identité visuelle Loyalis Trans : en-tête foncé/couleur par famille,
 *  Safety Orange (#EA580C), lignes zébrées, menus déroulants, formats € et @.
 * ============================================================================ */

var TRANSFERTS_HEADERS = [
  'Transfert ID',
  'Code Transfert',
  'Date Transfert',
  'Statut',
  'Transporteur National',
  'Destination',
  'Nb Bons',
  'Total Colis',
  'Poids Total (kg)',
  'Coût Total (€)',
  'Bons (N° Suivi)',
  'Voucher IDs JSON',
  'Notes / Remarque',
  'Créé Par (User ID)',
  'Créé Par (Nom)',
  'Créé Le',
  'Modifié Le',
  'Validé Le'
];

function normalizeTransferStatus_(raw) {
  var st = String(raw || '').trim().toUpperCase();
  if (st === 'VALIDE' || st === 'VALIDÉ' || st === 'VALIDATED' || st === 'CONFIRME' || st === 'CONFIRMÉ') return 'VALIDE';
  if (st === 'ARCHIVE' || st === 'ARCHIVÉ' || st === 'ARCHIVED' || st === 'CLOTURE' || st === 'CLÔTURÉ') return 'ARCHIVE';
  return 'BROUILLON';
}

function formatTransferCode_(seq) {
  var n = Math.max(1, parseInt(seq, 10) || 1);
  var s = String(n);
  while (s.length < 6) s = '0' + s;
  return 'TRF-' + s;
}

function generateNextTransferCode_(sheet) {
  var maxSeq = 0;
  if (sheet && sheet.getLastRow() >= 2) {
    var col = sheet.getRange(2, 2, sheet.getLastRow() - 1, 1).getValues();
    for (var i = 0; i < col.length; i++) {
      var m = String(col[i][0] || '').trim().toUpperCase().match(/^TRF-(\d+)$/);
      if (m) {
        var n = parseInt(m[1], 10);
        if (isFinite(n) && n > maxSeq) maxSeq = n;
      }
    }
  }
  return formatTransferCode_(maxSeq + 1);
}

function ensureTransfertsStatusValidation_(sheet) {
  if (!sheet) return;
  try {
    var maxRows = Math.max(sheet.getMaxRows() - 1, 1);
    var rule = SpreadsheetApp.newDataValidation()
      .requireValueInList(['BROUILLON', 'VALIDE', 'ARCHIVE'], true)
      .setAllowInvalid(false)
      .build();
    sheet.getRange(2, 4, maxRows, 1).setDataValidation(rule);
  } catch (ignoredTrfDv) {}
}

function styleTransfertsSheet_(ss) {
  var sheet = ensureSheetWithHeaders_(ss, SHEET_TRANSFERTS, TRANSFERTS_HEADERS);
  var colors = [
    '#0F172A', '#EA580C', '#1E293B', // ID, Code Transfert (Orange), Date
    '#4338CA',                       // Statut
    '#7C3AED', '#0F766E',            // Transporteur National (Violet), Destination
    '#B45309', '#B45309', '#B45309', // Nb Bons, Total Colis, Poids
    '#991B1B',                       // Coût Total (€)
    '#334155', '#334155',            // JSON Suivis / IDs
    '#C2410C',                       // Notes
    '#475569', '#475569', '#475569', '#475569', '#475569' // Auteur / timestamps
  ];
  applyFamilyHeader_(sheet, TRANSFERTS_HEADERS, colors, '#7C3AED');
  var widths = [175, 132, 114, 118, 185, 155, 86, 94, 116, 128, 240, 210, 220, 120, 150, 156, 156, 156];
  for (var w = 0; w < widths.length; w++) setColWidthSafe_(sheet, w, widths[w]);

  applyZebraAndAlignment_(sheet, TRANSFERTS_HEADERS.length, [1, 2, 3, 6, 7, 8, 9, 13, 15, 16, 17]);

  var maxFmt = Math.max(sheet.getMaxRows() - 1, 1);
  sheet.getRange(2, 1, maxFmt, 3).setNumberFormat('@');
  sheet.getRange(2, 7, maxFmt, 2).setNumberFormat('0');
  sheet.getRange(2, 9, maxFmt, 1).setNumberFormat('0.0');
  sheet.getRange(2, 10, maxFmt, 1).setNumberFormat('#,##0.00" €"');
  sheet.getRange(2, 11, maxFmt, 2).setNumberFormat('@');
  sheet.getRange(2, 16, maxFmt, 3).setNumberFormat('@');

  ensureTransfertsStatusValidation_(sheet);

  try {
    var rules = [
      SpreadsheetApp.newConditionalFormatRule()
        .whenTextEqualTo('BROUILLON')
        .setBackground('#FEF3C7')
        .setFontColor('#92400E')
        .setBold(true)
        .setRanges([sheet.getRange(2, 4, maxFmt, 1)])
        .build(),
      SpreadsheetApp.newConditionalFormatRule()
        .whenTextEqualTo('VALIDE')
        .setBackground('#DCFCE7')
        .setFontColor('#166534')
        .setBold(true)
        .setRanges([sheet.getRange(2, 4, maxFmt, 1)])
        .build(),
      SpreadsheetApp.newConditionalFormatRule()
        .whenTextEqualTo('ARCHIVE')
        .setBackground('#E2E8F0')
        .setFontColor('#334155')
        .setBold(true)
        .setRanges([sheet.getRange(2, 4, maxFmt, 1)])
        .build()
    ];
    sheet.setConditionalFormatRules(rules);
  } catch (ignoredTrfCf) {}

  try {
    if (!sheet.getFilter()) {
      sheet.getRange(1, 1, Math.max(sheet.getLastRow(), 1), TRANSFERTS_HEADERS.length).createFilter();
    }
  } catch (ignoredTrfFilter) {}
  return { formatted: true, columns: TRANSFERTS_HEADERS.length };
}

function rowToTransferObj_(r) {
  function g(idx) { return (r && idx < r.length) ? r[idx] : ''; }
  return {
    id: String(g(0) || '').trim(),
    transferCode: String(g(1) || '').trim().toUpperCase(),
    transferDate: formatSheetDateIso_(g(2)),
    status: normalizeTransferStatus_(g(3)),
    carrierName: String(g(4) || '').trim(),
    destinationCity: String(g(5) || '').trim(),
    voucherCount: Math.max(0, Number(g(6) || 0)),
    totalColis: Math.max(0, Number(g(7) || 0)),
    totalWeightKg: Math.max(0, Number(g(8) || 0)),
    totalCostEur: roundCurrency_(Math.max(0, parseMoneySafe_(g(9)))),
    trackingNumbersJson: normalizeTrackingListJson_(String(g(10) || '[]')),
    voucherIdsJson: String(g(11) || '[]').trim() || '[]',
    notes: String(g(12) || '').trim(),
    createdByUserId: String(g(13) || '').trim(),
    createdByName: String(g(14) || '').trim(),
    createdAt: formatCellString_(g(15)),
    updatedAt: formatCellString_(g(16)),
    validatedAt: formatCellString_(g(17))
  };
}

function transferObjToRow_(t) {
  return [
    String(t.id || ''),
    String(t.transferCode || ''),
    String(t.transferDate || ''),
    normalizeTransferStatus_(t.status),
    String(t.carrierName || ''),
    String(t.destinationCity || ''),
    Math.max(0, Number(t.voucherCount || 0)),
    Math.max(0, Number(t.totalColis || 0)),
    Math.round(Math.max(0, Number(t.totalWeightKg || 0)) * 100) / 100,
    roundCurrency_(Math.max(0, Number(t.totalCostEur || 0))),
    normalizeTrackingListJson_(String(t.trackingNumbersJson || '[]')),
    String(t.voucherIdsJson || '[]'),
    String(t.notes || ''),
    String(t.createdByUserId || ''),
    String(t.createdByName || ''),
    String(t.createdAt || ''),
    String(t.updatedAt || ''),
    String(t.validatedAt || '')
  ];
}

function distributeTransferCost_(vouchersList, totalCostEur) {
  var map = {};
  if (!vouchersList || !vouchersList.length) return map;
  var safeTotal = roundCurrency_(Math.max(0, Number(totalCostEur || 0)));
  if (safeTotal <= 0) {
    for (var z = 0; z < vouchersList.length; z++) map[vouchersList[z].key] = 0;
    return map;
  }
  var totalWeight = 0;
  for (var i = 0; i < vouchersList.length; i++) {
    totalWeight += Math.max(0, Number(vouchersList[i].weightKg || 0));
  }
  var useWeight = totalWeight > 0;
  var allocated = 0;
  for (var j = 0; j < vouchersList.length; j++) {
    var share;
    if (j === vouchersList.length - 1) {
      share = roundCurrency_(Math.max(0, safeTotal - allocated));
    } else {
      var ratio = useWeight
        ? (Math.max(0, Number(vouchersList[j].weightKg || 0)) / totalWeight)
        : (1 / vouchersList.length);
      share = roundCurrency_(safeTotal * ratio);
      allocated = roundCurrency_(allocated + share);
    }
    map[vouchersList[j].key] = share;
  }
  return map;
}

function propagateTransferToBons_(ss, transferObj) {
  var bonsSheet = ss.getSheetByName(SHEET_BONS);
  if (!bonsSheet || bonsSheet.getLastRow() < 2) return 0;
  var layout = getBonsLayout_(bonsSheet);
  if (layout.nationalTransferId < 0 || layout.nationalCarrierName < 0) return 0;

  var rawTracks = [];
  try { rawTracks = JSON.parse(String(transferObj.trackingNumbersJson || '[]')); } catch (ignoredT) {}
  var trackKeySet = {};
  for (var k = 0; k < rawTracks.length; k++) {
    var mk = trackingMatchKey_(rawTracks[k]);
    if (mk) trackKeySet[mk] = true;
  }
  var values = bonsSheet.getDataRange().getValues();
  var matched = [];
  for (var i = 1; i < values.length; i++) {
    var r = values[i];
    if (isVoucherRowDeleted_(r, layout)) continue;
    var trk = layout.tracking >= 0 ? String(r[layout.tracking] || '') : '';
    var key = trackingMatchKey_(trk);
    if (!key || !trackKeySet[key]) continue;
    matched.push({
      rowIndex: i + 1,
      key: key,
      weightKg: layout.totalWeightKg >= 0 ? parseMoneySafe_(r[layout.totalWeightKg]) : 0,
      version: layout.version >= 0 ? (Number(r[layout.version]) || 1) : 1
    });
  }
  if (!matched.length) return 0;

  var shares = distributeTransferCost_(matched, transferObj.totalCostEur);
  var nowIso = formatIsoNow_();
  for (var m = 0; m < matched.length; m++) {
    var item = matched[m];
    var share = shares[item.key] || 0;
    bonsSheet.getRange(item.rowIndex, layout.nationalTransferId + 1).setNumberFormat('@').setValue(transferObj.transferCode || '');
    bonsSheet.getRange(item.rowIndex, layout.nationalCarrierName + 1).setValue(transferObj.carrierName || '');
    if (layout.nationalTransferCost >= 0) {
      bonsSheet.getRange(item.rowIndex, layout.nationalTransferCost + 1).setNumberFormat('#,##0.00" €"').setValue(share);
    }
    if (layout.nationalDestinationCity >= 0) {
      bonsSheet.getRange(item.rowIndex, layout.nationalDestinationCity + 1).setValue(transferObj.destinationCity || '');
    }
    if (layout.updatedAt >= 0) {
      bonsSheet.getRange(item.rowIndex, layout.updatedAt + 1).setValue(nowIso);
    }
    if (layout.version >= 0) {
      bonsSheet.getRange(item.rowIndex, layout.version + 1).setValue(item.version + 1);
    }
  }
  return matched.length;
}

function handleListTransfers_(user) {
  var ss = getSpreadsheet_();
  var sheet = ensureSheetWithHeaders_(ss, SHEET_TRANSFERTS, TRANSFERTS_HEADERS);
  var list = [];
  if (sheet.getLastRow() >= 2) {
    var values = sheet.getDataRange().getValues();
    for (var i = 1; i < values.length; i++) {
      var obj = rowToTransferObj_(values[i]);
      if (!obj.id) continue;
      list.push(obj);
    }
  }
  return jsonResponse_({ success: true, transfers: list });
}

function handleUpsertTransfer_(user, body) {
  var input = body.transfer || {};
  var id = String(input.id || '').trim();
  if (!id) {
    return jsonResponse_({ success: false, code: 'VALIDATION_ERROR', message: 'ID du transfert requis.' });
  }
  var ss = getSpreadsheet_();
  var sheet = ensureSheetWithHeaders_(ss, SHEET_TRANSFERTS, TRANSFERTS_HEADERS);
  var isAdmin = String((user && user.role) || '').trim().toUpperCase() === 'ADMIN';
  var values = sheet.getDataRange().getValues();
  var foundRow = -1;
  var existingObj = null;
  for (var i = 1; i < values.length; i++) {
    if (String(values[i][0] || '').trim() === id) {
      foundRow = i + 1;
      existingObj = rowToTransferObj_(values[i]);
      break;
    }
  }

  if (existingObj && existingObj.status !== 'BROUILLON' && !isAdmin) {
    return jsonResponse_({
      success: false,
      code: 'FORBIDDEN',
      message: 'Ce transfert est validé et verrouillé. Seul l\'administrateur peut le modifier.'
    });
  }

  var targetStatus = normalizeTransferStatus_(input.status || (existingObj ? existingObj.status : 'BROUILLON'));
  var nowIso = formatIsoNow_();
  var transferCode = String(existingObj ? existingObj.transferCode : (input.transferCode || '')).trim().toUpperCase();
  if ((targetStatus === 'VALIDE' || targetStatus === 'ARCHIVE') && !transferCode) {
    transferCode = generateNextTransferCode_(sheet);
  }
  var carrierName = String(input.carrierName || '').trim();
  var destinationCity = String(input.destinationCity || '').trim();
  var totalCostEur = roundCurrency_(Math.max(0, parseMoneySafe_(input.totalCostEur || 0)));
  var trfObj = {
    id: id,
    transferCode: transferCode,
    transferDate: formatSheetDateIso_(input.transferDate || '') || (existingObj ? existingObj.transferDate : formatIsoNow_().substring(0, 10)),
    status: targetStatus,
    carrierName: carrierName,
    destinationCity: destinationCity,
    voucherCount: Math.max(0, Number(input.voucherCount || 0)),
    totalColis: Math.max(0, Number(input.totalColis || 0)),
    totalWeightKg: Math.max(0, Number(input.totalWeightKg || 0)),
    totalCostEur: totalCostEur,
    trackingNumbersJson: normalizeTrackingListJson_(String(input.trackingNumbersJson || '[]')),
    voucherIdsJson: String(input.voucherIdsJson || '[]').trim() || '[]',
    notes: String(input.notes || '').trim(),
    createdByUserId: existingObj ? existingObj.createdByUserId : String((user && user.userId) || ''),
    createdByName: existingObj ? existingObj.createdByName : String((user && user.name) || (user && user.username) || ''),
    createdAt: existingObj && existingObj.createdAt ? existingObj.createdAt : nowIso,
    updatedAt: nowIso,
    validatedAt: (targetStatus === 'VALIDE' || targetStatus === 'ARCHIVE')
      ? ((existingObj && existingObj.validatedAt) ? existingObj.validatedAt : nowIso)
      : ''
  };

  var rowVals = transferObjToRow_(trfObj);
  if (foundRow > 0) {
    sheet.getRange(foundRow, 1, 1, TRANSFERTS_HEADERS.length).setValues([rowVals]);
    sheet.getRange(foundRow, 1, 1, 3).setNumberFormat('@');
    sheet.getRange(foundRow, 10, 1, 1).setNumberFormat('#,##0.00" €"');
    sheet.getRange(foundRow, 11, 1, 2).setNumberFormat('@');
  } else {
    sheet.appendRow(rowVals);
    var lastR = sheet.getLastRow();
    sheet.getRange(lastR, 1, 1, 3).setNumberFormat('@');
    sheet.getRange(lastR, 10, 1, 1).setNumberFormat('#,##0.00" €"');
    sheet.getRange(lastR, 11, 1, 2).setNumberFormat('@');
  }

  if (carrierName) {
    try { ensureCarrierSaved_(ss, carrierName, ''); } catch (ignoredTrfCarrier) {}
  }

  var updatedBons = 0;
  if ((targetStatus === 'VALIDE' || targetStatus === 'ARCHIVE') && body.propagateToVouchers !== false) {
    updatedBons = propagateTransferToBons_(ss, trfObj);
    if (updatedBons > 0) {
      safeRefreshDerivedSheets_(ss);
    }
  }

  return jsonResponse_({
    success: true,
    transfer: trfObj,
    updatedVouchersCount: updatedBons,
    message: transferCode ? ('Transfert ' + transferCode + ' enregistré.') : 'Brouillon de transfert enregistré.'
  });
}

function handleDeleteTransfer_(user, body) {
  var id = String(body.transferId || '').trim();
  if (!id) {
    return jsonResponse_({ success: false, code: 'VALIDATION_ERROR', message: 'ID du transfert requis.' });
  }
  var ss = getSpreadsheet_();
  var sheet = ensureSheetWithHeaders_(ss, SHEET_TRANSFERTS, TRANSFERTS_HEADERS);
  var isAdmin = String((user && user.role) || '').trim().toUpperCase() === 'ADMIN';
  var values = sheet.getDataRange().getValues();
  var deletedTransferCode = '';
  for (var i = 1; i < values.length; i++) {
    if (String(values[i][0] || '').trim() === id) {
      var st = normalizeTransferStatus_(values[i][3]);
      if (st !== 'BROUILLON' && !isAdmin) {
        return jsonResponse_({
          success: false,
          code: 'FORBIDDEN',
          message: 'Ce transfert est validé et verrouillé. Seul l\'administrateur peut le supprimer.'
        });
      }
      deletedTransferCode = String(values[i][1] || '').trim().toUpperCase();
      sheet.deleteRow(i + 1);
      break;
    }
  }
  if (deletedTransferCode) {
    var bonsSheet = ensureSheetWithHeaders_(ss, SHEET_BONS, BONS_HEADERS);
    var layout = getBonsLayout_(bonsSheet);
    if (layout.nationalTransferId >= 0) {
      var bonsValues = bonsSheet.getDataRange().getValues();
      var nowIso = formatIsoNow_();
      for (var bi = 1; bi < bonsValues.length; bi++) {
        var rowCode = String(bonsValues[bi][layout.nationalTransferId] || '').trim().toUpperCase();
        if (rowCode === deletedTransferCode) {
          var rowIdx = bi + 1;
          bonsSheet.getRange(rowIdx, layout.nationalTransferId + 1).setValue('');
          if (layout.nationalCarrierName >= 0) {
            bonsSheet.getRange(rowIdx, layout.nationalCarrierName + 1).setValue('');
          }
          if (layout.nationalTransferCost >= 0) {
            bonsSheet.getRange(rowIdx, layout.nationalTransferCost + 1).setValue(0);
          }
          if (layout.nationalDestinationCity >= 0) {
            bonsSheet.getRange(rowIdx, layout.nationalDestinationCity + 1).setValue('');
          }
          if (layout.updatedAt >= 0) {
            bonsSheet.getRange(rowIdx, layout.updatedAt + 1).setValue(nowIso);
          }
          if (layout.updatedByUserId >= 0 && user && user.userId) {
            bonsSheet.getRange(rowIdx, layout.updatedByUserId + 1).setValue(user.userId);
          }
          if (layout.version >= 0) {
            var nextVer = (Number(bonsValues[bi][layout.version]) || 1) + 1;
            bonsSheet.getRange(rowIdx, layout.version + 1).setValue(nextVer);
          }
        }
      }
    }
  }
  return jsonResponse_({ success: true, message: 'Transfert supprimé.' });
}

function handleAssignNationalTransferToVoucher_(user, body) {
  var tracking = normalizeTrackingNumber_(body.trackingNumber);
  var carrierName = String(body.carrierName || '').trim();
  var destinationCity = String(body.destinationCity || '').trim();
  var transferCostEur = roundCurrency_(Math.max(0, parseMoneySafe_(body.transferCostEur || 0)));
  var transferDate = formatSheetDateIso_(body.transferDate || '') || formatIsoNow_().substring(0, 10);
  var notes = String(body.notes || '').trim();
  if (!tracking) {
    return jsonResponse_({ success: false, code: 'VALIDATION_ERROR', message: 'N° Suivi requis.' });
  }
  if (!carrierName) {
    return jsonResponse_({ success: false, code: 'VALIDATION_ERROR', message: 'Nom du transporteur national requis.' });
  }

  var ss = getSpreadsheet_();
  var bonsSheet = ensureSheetWithHeaders_(ss, SHEET_BONS, BONS_HEADERS);
  var layout = getBonsLayout_(bonsSheet);
  var found = findVoucherRowByTracking_(bonsSheet, tracking, layout);
  if (!found) {
    return jsonResponse_({ success: false, code: 'NOT_FOUND', message: 'Bon #' + tracking + ' introuvable.' });
  }
  var existing = found.voucher;
  var isAdmin = String((user && user.role) || '').trim().toUpperCase() === 'ADMIN';
  if (existing.nationalTransferId && !isAdmin) {
    return jsonResponse_({
      success: false,
      code: 'FORBIDDEN',
      message: 'Ce bon possède déjà un transfert national validé (' + existing.nationalTransferId + '). Seul l\'administrateur peut le modifier.'
    });
  }

  var trfSheet = ensureSheetWithHeaders_(ss, SHEET_TRANSFERTS, TRANSFERTS_HEADERS);
  var transferCode = existing.nationalTransferId || generateNextTransferCode_(trfSheet);
  var trfId = String(body.transferId || '').trim() || ('TRF-ROW-' + Utilities.getUuid().substring(0, 8));
  var nowIso = formatIsoNow_();

  var trfObj = {
    id: trfId,
    transferCode: transferCode,
    transferDate: transferDate,
    status: 'VALIDE',
    carrierName: carrierName,
    destinationCity: destinationCity || existing.destinationCity,
    voucherCount: 1,
    totalColis: existing.totalColis,
    totalWeightKg: existing.totalWeightKg,
    totalCostEur: transferCostEur,
    trackingNumbersJson: JSON.stringify([existing.trackingNumber]),
    voucherIdsJson: '[]',
    notes: notes,
    createdByUserId: String((user && user.userId) || ''),
    createdByName: String((user && user.name) || (user && user.username) || ''),
    createdAt: nowIso,
    updatedAt: nowIso,
    validatedAt: nowIso
  };
  var trfValues = trfSheet.getDataRange().getValues();
  var foundTrfRow = -1;
  for (var ti = 1; ti < trfValues.length; ti++) {
    if (String(trfValues[ti][1] || '').trim().toUpperCase() === transferCode) {
      foundTrfRow = ti + 1;
      trfObj.id = String(trfValues[ti][0] || trfId);
      break;
    }
  }
  var rowVals = transferObjToRow_(trfObj);
  if (foundTrfRow > 0) {
    trfSheet.getRange(foundTrfRow, 1, 1, TRANSFERTS_HEADERS.length).setValues([rowVals]);
  } else {
    trfSheet.appendRow(rowVals);
    foundTrfRow = trfSheet.getLastRow();
  }
  trfSheet.getRange(foundTrfRow, 1, 1, 3).setNumberFormat('@');
  trfSheet.getRange(foundTrfRow, 10, 1, 1).setNumberFormat('#,##0.00" €"');
  trfSheet.getRange(foundTrfRow, 11, 1, 2).setNumberFormat('@');

  // Mettre à jour UNIQUEMENT les 4 colonnes Étape 2 sur BONS (Étape 1 intacte)
  bonsSheet.getRange(found.rowIndex, layout.nationalTransferId + 1).setNumberFormat('@').setValue(transferCode);
  bonsSheet.getRange(found.rowIndex, layout.nationalCarrierName + 1).setValue(carrierName);
  if (layout.nationalTransferCost >= 0) {
    bonsSheet.getRange(found.rowIndex, layout.nationalTransferCost + 1).setNumberFormat('#,##0.00" €"').setValue(transferCostEur);
  }
  if (layout.nationalDestinationCity >= 0) {
    bonsSheet.getRange(found.rowIndex, layout.nationalDestinationCity + 1).setValue(destinationCity || existing.destinationCity);
  }
  if (layout.updatedAt >= 0) bonsSheet.getRange(found.rowIndex, layout.updatedAt + 1).setValue(nowIso);
  if (layout.version >= 0) bonsSheet.getRange(found.rowIndex, layout.version + 1).setValue(Number(existing.version || 1) + 1);

  try { ensureCarrierSaved_(ss, carrierName, ''); } catch (ignoredC) {}
  appendHistory_(ss, {
    action: 'TRANSFERT_NATIONAL',
    trackingNumber: existing.trackingNumber,
    user: user,
    oldVersion: Number(existing.version || 1),
    newVersion: Number(existing.version || 1) + 1,
    changedFields: 'Transport National',
    details: 'Transfert ' + transferCode + ' | ' + carrierName + ' → ' + (destinationCity || existing.destinationCity) + ' | ' + transferCostEur + ' €',
    requestId: ''
  });
  safeRefreshDerivedSheets_(ss);

  var updatedVoucher = findVoucherRowByTracking_(bonsSheet, existing.trackingNumber, layout);
  return jsonResponse_({
    success: true,
    voucher: updatedVoucher ? applyVoucherMaskingIfNeeded_(user, updatedVoucher.voucher) : null,
    transfer: trfObj,
    message: 'Transport externe national enregistré (' + transferCode + ').'
  });
}



