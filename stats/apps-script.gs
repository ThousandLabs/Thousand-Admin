/* =====================================================================
   THOUSAND LABS — Statistiques des applis (Google Apps Script)
   • Reçoit les signaux anonymes des applis (visite du jour, essai, activation)
     et les range dans la feuille « Evenements » de ce Google Sheets.
   • Renvoie les chiffres à Thousand Admin, seulement avec votre clé de lecture.
   • Aucune donnée personnelle : un identifiant d'appareil tiré au hasard, l'appli et l'événement.
   Fonctionne aussi bien créé depuis script.google.com (la feuille est alors créée toute seule)
   que depuis Google Sheets › Extensions › Apps Script.
   Mise en place : voir Thousand Admin › Statistiques › Mise en place.
   ===================================================================== */

var APPS = ['scoreup', 'grandline', 'budgetflow', 'nexustrack', 'powerlog', 'tonedial'];
var EVENEMENTS = ['visite', 'essai', 'activation'];
var FEUILLE = 'Evenements';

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
    f.appendRow(['Date', 'Jour', 'Appli', 'Evenement', 'Appareil']);
    f.setFrozenRows(1);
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
      var date = new Date(t);
      lignes.push([new Date(maintenant), "'" + jour_(date), a, v, d]); // apostrophe : gardé en texte
    });
    if (lignes.length) {
      var verrou = LockService.getScriptLock();
      verrou.waitLock(10000);
      try {
        var f = feuille_();
        f.getRange(f.getLastRow() + 1, 1, lignes.length, 5).setValues(lignes);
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
  var lignes = n > 0 ? f.getRange(2, 2, n, 4).getValues() : [];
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
  var sortie = { ok: true, maj: new Date().toISOString(), jours: jours, total: {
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
