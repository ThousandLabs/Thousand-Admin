/* =====================================================================
   THOUSAND LABS — Statistiques des applis (Google Apps Script), version 3
   • Reçoit les signaux anonymes des applis et les range dans la feuille « Evenements ».
   • Renvoie les lignes à Thousand Admin, seulement avec la clé de lecture.
   • Version 3, « universelle » : le script ne fait que ranger et renvoyer. Aucune liste d'applis,
     d'événements ou de statuts n'est inscrite ici : une nouvelle appli, un nouveau jeu ou un nouveau
     statut est accepté sans modifier ce script. Tous les calculs sont faits dans Thousand Admin.
   • Données reçues : identifiant d'appareil tiré au hasard, appli, événement, modèle du téléphone,
     statut et identifiant d'activation. Aucun nom, aucun numéro.
   ===================================================================== */

var FEUILLE = 'Evenements';
var VERSION = 3;
var COLS = ['Date', 'Jour', 'Appli', 'Evenement', 'Appareil', 'Modele', 'Statut', 'Identifiant', 'Detail'];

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
    f.setFrozenRows(1);
  }
  if (f.getLastColumn() < COLS.length) f.getRange(1, 1, 1, COLS.length).setValues([COLS]);
  return f;
}

function jour_(d) { return Utilities.formatDate(d, 'GMT', 'yyyy-MM-dd'); }
/** Texte sans danger pour la feuille : caractères simples, longueur limitée, jamais de formule. */
function propre_(v, n) { return String(v == null ? '' : v).replace(/[^\wÀ-ÿ .,()+\-\/:]/g, '').replace(/^[=+\-@\s]+/, '').slice(0, n); }

/** Signaux envoyés par les applis : {e:[{a:'scoreup', v:'visite', d:'appareil', t:1734140000000, x:{n,s,i,k}}, …]} */
function doPost(e) {
  try {
    var corps = JSON.parse((e && e.postData && e.postData.contents) || '{}');
    var liste = (corps.e || []).slice(0, 50);
    var maintenant = Date.now(), lignes = [];
    liste.forEach(function (x) {
      var a = String(x.a || ''), v = String(x.v || ''), d = String(x.d || '');
      if (!/^[a-z0-9]{2,20}$/.test(a) || !/^[a-z0-9]{2,20}$/.test(v) || !/^[a-z0-9]{6,32}$/.test(d)) return;
      var t = Number(x.t) || maintenant;
      if (t > maintenant || t < maintenant - 30 * 86400000) t = maintenant; // horloge du téléphone peu fiable
      var date = new Date(t), xi = x.x || {};
      var st = /^[a-z0-9]{1,16}$/.test(String(xi.s || '')) ? String(xi.s) : '';
      var id = /^[A-Za-z0-9\-]{4,40}$/.test(String(xi.i || '')) ? "'" + String(xi.i) : '';
      lignes.push([date, "'" + jour_(date), a, v, "'" + d, propre_(xi.n, 40), st, id, propre_(xi.k, 60)]);
    });
    if (lignes.length) {
      var verrou = LockService.getScriptLock();
      verrou.waitLock(10000);
      try {
        var f = feuille_();
        f.getRange(f.getLastRow() + 1, 1, lignes.length, COLS.length).setValues(lignes);
      } finally { verrou.releaseLock(); }
    }
  } catch (err) {}
  return ContentService.createTextOutput('ok');
}

/**
 * Lignes pour Thousand Admin : ?cle=VOTRE_CLE
 *   &ligne=N  seulement les lignes après la N-ième (actualisation rapide)
 *   &jours=N  seulement les N derniers jours (notifications)
 */
function doGet(e) {
  var cle = PropertiesService.getScriptProperties().getProperty('CLE');
  var q = (e && e.parameter) || {};
  if (!cle || q.cle !== cle) return json_({ ok: false, erreur: 'cle' });
  var f = feuille_();
  var n = Math.max(0, f.getLastRow() - 1);
  var debut = Math.max(0, Math.floor(Number(q.ligne) || 0));
  if (debut > n) debut = 0; // feuille raccourcie : tout renvoyer
  var nb = n - debut;
  var tout = nb > 0 ? f.getRange(2 + debut, 1, nb, COLS.length).getValues() : [];
  var limite = Number(q.jours) > 0 ? jour_(new Date(Date.now() - Number(q.jours) * 86400000)) : '';
  var txt = function (v) { return String(v == null ? '' : v).replace(/^'/, ''); };
  var brut = [];
  tout.forEach(function (l) {
    var jour = l[1] instanceof Date ? jour_(l[1]) : txt(l[1]);
    if (limite && jour < limite) return;
    var h = l[0] instanceof Date ? Utilities.formatDate(l[0], 'GMT', 'HH:mm') : '';
    brut.push([jour, h, txt(l[2]), txt(l[3]), txt(l[4]), txt(l[5]), txt(l[6]), txt(l[7]), txt(l[8])]);
  });
  return json_({ ok: true, ver: VERSION, debut: debut, n: n, brut: brut, maj: new Date().toISOString() });
}

function json_(o) {
  return ContentService.createTextOutput(JSON.stringify(o)).setMimeType(ContentService.MimeType.JSON);
}
