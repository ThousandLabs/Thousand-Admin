/* =====================================================================
   THOUSAND LABS — Statistiques des applis (Google Apps Script)
   • Reçoit les signaux anonymes des applis (visite du jour, essai, activation)
     et les range dans la feuille « Evenements » de ce Google Sheets.
   • Renvoie les chiffres à Thousand Admin, seulement avec votre clé de lecture.
   • Données reçues : un identifiant d'appareil tiré au hasard, l'appli, l'événement, et (version 2)
     le modèle du téléphone, le statut dans l'appli et l'identifiant d'activation. Aucun nom ni numéro.
   • Version 2 : renvoie aussi le détail ligne par ligne, pour que Thousand Admin fasse tous les filtres
     lui-même. Ce script n'aura plus besoin d'être modifié pour les prochaines améliorations.
   Fonctionne aussi bien créé depuis script.google.com (la feuille est alors créée toute seule)
   que depuis Google Sheets › Extensions › Apps Script.
   Mise en place : voir Thousand Admin › Statistiques › Mise en place.
   ===================================================================== */

var APPS = ['scoreup', 'grandline', 'budgetflow', 'nexustrack', 'powerlog', 'tonedial'];
var EVENEMENTS = ['visite', 'essai', 'activation'];
var FEUILLE = 'Evenements';
var VERSION = 2;
var STATUTS = ['essai', 'examens', 'vie', 'acces2h', 'expire', 'transfere', 'inconnu'];

/** À lancer une seule fois : crée la feuille et la clé de lecture (affichée dans le journal d'exécution). */
function installer() {
  feuille_();
  var p = PropertiesService.getScriptProperties();
  var cle = p.getProperty('CLE');
  if (!cle) {
    cle = Utilities.getUuid().replace(/-/g, '').slice(0, 24);
    p.setProperty('CLE', cle);
  }
  Logger.log('Votre clé de lecture : ' + cle);
  Logger.log('Votre feuille : ' + classeur_().getUrl());
  return cle;
}

/** La feuille Google : celle du script (si créé depuis Sheets), sinon créée automatiquement par installer(). */
function classeur_() {
  var ss = null;
  try { ss = SpreadsheetApp.getActiveSpreadsheet(); } catch (e) {}
  if (ss) return ss;
  var p = PropertiesService.getScriptProperties();
  var id = p.getProperty('FEUILLE_ID');
  if (id) return SpreadsheetApp.openById(id);
  ss = SpreadsheetApp.create('Statistiques Thousand Labs');
  p.setProperty('FEUILLE_ID', ss.getId());
  return ss;
}

function feuille_() {
  var ss = classeur_();
  var f = ss.getSheetByName(FEUILLE);
  if (!f) {
    f = ss.insertSheet(FEUILLE);
    f.appendRow(['Date', 'Jour', 'Appli', 'Evenement', 'Appareil', 'Modele', 'Statut', 'Identifiant']);
    f.setFrozenRows(1);
  } else if (f.getLastColumn() < 8) {
    f.getRange(1, 6, 1, 3).setValues([['Modele', 'Statut', 'Identifiant']]);
  }
  return f;
}

function jour_(d) { return Utilities.formatDate(d, 'GMT', 'yyyy-MM-dd'); }

/** Signaux envoyés par les applis : {e:[{a:'scoreup', v:'visite', d:'appareil', t:1734140000000}, …]} */
function doPost(e) {
  try {
    var corps = JSON.parse((e && e.postData && e.postData.contents) || '{}');
    var liste = (corps.e || []).slice(0, 50);
    var maintenant = Date.now(), lignes = [];
    liste.forEach(function (x) {
      var a = String(x.a || ''), v = String(x.v || ''), d = String(x.d || '');
      if (APPS.indexOf(a) < 0 || EVENEMENTS.indexOf(v) < 0 || !/^[a-z0-9]{6,32}$/.test(d)) return;
      var t = Number(x.t) || maintenant;
      if (t > maintenant || t < maintenant - 30 * 86400000) t = maintenant; // horloge du téléphone peu fiable
      var date = new Date(t), xi = x.x || {};
      var nom = String(xi.n || '').replace(/[^\w .,()+\-\/]/g, '').slice(0, 40);
      var st = STATUTS.indexOf(String(xi.s || '')) >= 0 ? String(xi.s) : '';
      var id = /^[0-9a-f]{24}$/.test(String(xi.i || '')) ? String(xi.i) : '';
      lignes.push([new Date(t), "'" + jour_(date), a, v, d, nom, st, id]); // apostrophe : gardé en texte
    });
    if (lignes.length) {
      var verrou = LockService.getScriptLock();
      verrou.waitLock(10000);
      try {
        var f = feuille_();
        f.getRange(f.getLastRow() + 1, 1, lignes.length, 8).setValues(lignes);
      } finally { verrou.releaseLock(); }
    }
  } catch (err) {}
  return ContentService.createTextOutput('ok');
}

/** Chiffres pour Thousand Admin : ?cle=VOTRE_CLE */
function doGet(e) {
  var cle = PropertiesService.getScriptProperties().getProperty('CLE');
  if (!cle || !e || !e.parameter || e.parameter.cle !== cle) {
    return json_({ ok: false, erreur: 'cle' });
  }
  var f = feuille_();
  var n = f.getLastRow() - 1;
  var tout = n > 0 ? f.getRange(2, 1, n, 8).getValues() : [];
  var lignes = tout.map(function (l) { return l.slice(1, 5); });
  var aujourdhui = jour_(new Date());
  var jours = [];
  for (var i = 29; i >= 0; i--) jours.push(jour_(new Date(Date.now() - i * 86400000)));
  var depuis7 = jours[23], depuis30 = jours[0];
  var res = {};
  APPS.forEach(function (a) {
    res[a] = { appareils: {}, essais: {}, activations: {}, j: {}, s7: {}, s30: {}, auj: {} };
  });
  var tous = { appareils: {}, s7: {}, s30: {}, auj: {} };
  lignes.forEach(function (l) {
    var jour = l[0] instanceof Date ? jour_(l[0]) : String(l[0]).replace(/^'/, ''), a = l[1], v = l[2], d = l[3];
    var r = res[a]; if (!r) return;
    r.appareils[d] = 1; tous.appareils[d] = 1;
    if (v === 'essai') r.essais[d] = 1;
    if (v === 'activation') r.activations[d] = 1;
    if (v === 'visite') {
      (r.j[jour] = r.j[jour] || {})[d] = 1;
      if (jour >= depuis7) { r.s7[d] = 1; tous.s7[d] = 1; }
      if (jour >= depuis30) { r.s30[d] = 1; tous.s30[d] = 1; }
      if (jour === aujourdhui) { r.auj[d] = 1; tous.auj[d] = 1; }
    }
  });
  var nb = function (o) { return Object.keys(o).length; };
  var nbJours = Math.min(400, Math.max(1, Number(e.parameter.jours) || 120));
  var limite = jour_(new Date(Date.now() - nbJours * 86400000));
  var brut = [];
  tout.forEach(function (l) {
    var jour = l[1] instanceof Date ? jour_(l[1]) : String(l[1]).replace(/^'/, '');
    if (jour < limite) return;
    var h = l[0] instanceof Date ? Utilities.formatDate(l[0], 'GMT', 'HH:mm') : '';
    brut.push([jour, h, l[2], l[3], l[4], l[5] || '', l[6] || '', l[7] || '']);
  });
  var sortie = { ok: true, ver: VERSION, brut: brut, maj: new Date().toISOString(), jours: jours, total: {
    appareils: nb(tous.appareils), aujourdhui: nb(tous.auj), sept: nb(tous.s7), trente: nb(tous.s30) }, applis: {} };
  APPS.forEach(function (a) {
    var r = res[a];
    sortie.applis[a] = {
      appareils: nb(r.appareils), essais: nb(r.essais), activations: nb(r.activations),
      aujourdhui: nb(r.auj), sept: nb(r.s7), trente: nb(r.s30),
      parJour: jours.map(function (j) { return r.j[j] ? nb(r.j[j]) : 0; })
    };
  });
  return json_(sortie);
}

function json_(o) {
  return ContentService.createTextOutput(JSON.stringify(o)).setMimeType(ContentService.MimeType.JSON);
}
