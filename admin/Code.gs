/**
 * BSIPTV — administration des accès
 * Bouquets (celui de l'appli, liens M3U, comptes Xtream, chaînes seules), codes d'accès et durées.
 * Par BSINALY · 0779687995
 *
 * Installation : voir INSTALLATION.md
 * Les données sont dans la feuille Google « BSIPTV - Accès », créée toute seule au premier lancement.
 */

var TABLES = {
  Codes: ['code', 'client', 'telephone', 'duree', 'unite', 'appareilsMax', 'bouquets', 'statut', 'creeLe', 'activeLe', 'expireLe', 'vuLe', 'note'],
  Appareils: ['code', 'appareil', 'modele', 'version', 'premierLe', 'dernierLe'],
  Bouquets: ['id', 'nom', 'type', 'url', 'utilisateur', 'motdepasse', 'categories', 'actif', 'ordre'],
  Journal: ['le', 'evenement', 'code', 'detail']
};
var DATES = { creeLe: 1, activeLe: 1, expireLe: 1, vuLe: 1, premierLe: 1, dernierLe: 1, le: 1 };
var REGLAGES = { contact: '0779687995', message: '', horsLigneH: 72, perso: false };
var UNITES = { heure: 3600000, jour: 86400000, mois: 0, illimite: 0 };

/** À lancer une fois depuis l'éditeur : demande les autorisations et crée la feuille. */
function installer() {
  var ss = classeur_();
  Logger.log('Feuille prête : ' + ss.getUrl());
  Logger.log('Étape suivante : Déployer > Nouveau déploiement > Application Web.');
}

/** À lancer depuis l'éditeur si tu as oublié ton mot de passe : la page te demandera d'en choisir un nouveau. */
function reinitialiserMotDePasse() {
  PropertiesService.getScriptProperties().deleteProperty('mdp');
  Logger.log('Mot de passe effacé. Ouvre la page d\'administration pour en choisir un nouveau.');
}

// ---------- Entrée web ----------

function doGet(e) {
  var p = (e && e.parameter) || {};
  if (p.api) {
    var r;
    try { r = api_(p); } catch (err) { r = { ok: false, erreur: 'serveur', texte: 'Le serveur a eu un problème. Réessaie dans un instant.', detail: String(err) }; }
    return ContentService.createTextOutput(JSON.stringify(r)).setMimeType(ContentService.MimeType.JSON);
  }
  return HtmlService.createHtmlOutputFromFile('Admin').setTitle('BSIPTV Admin')
    .addMetaTag('viewport', 'width=device-width, initial-scale=1');
}

// ---------- Appels de l'application ----------

function api_(p) {
  if (p.api === 'ping') return { ok: true, service: 'BSIPTV' };
  if (p.api !== 'acces') return non_('demande', 'Demande inconnue.');
  var code = String(p.code || '').replace(/\D/g, ''), app = net_(p.appareil, 40);
  if (code.length !== 10 || app.length < 8) return non_('inconnu', 'Ce code n\'est pas valide.');
  var cache = CacheService.getScriptCache(), cle = 'essais_' + app, rates = Number(cache.get(cle) || 0);
  if (rates >= 10) return non_('attente', 'Trop d\'essais. Attends 10 minutes avant de recommencer.');
  return verrou_(function () {
    var c = trouver_('Codes', 'code', code);
    if (!c) {
      cache.put(cle, String(rates + 1), 600);
      return non_('inconnu', 'Ce code n\'existe pas. Vérifie les chiffres.');
    }
    var now = Date.now();
    if (c.statut === 'suspendu') return non_('suspendu', 'Ton accès est suspendu.');
    if (c.expireLe && c.expireLe <= now) return non_('expire', 'Ton accès est terminé.');
    // Un code = un appareil : le premier qui l'active en devient le seul propriétaire
    var liste = lire_('Appareils').filter(function (a) { return a.code === code; })
      .sort(function (x, y) { return x.premierLe - y.premierLe; });
    var moi = liste[0] && liste[0].appareil === app ? liste[0] : null;
    if (!moi && liste.length) {
      var refus = 'refus_' + code + '_' + app;
      if (!cache.get(refus)) { cache.put(refus, '1', 3600); journal_('Autre appareil refusé', code, net_(p.modele, 60)); }
      return non_('appareils', 'Ce code est déjà lié à un autre appareil.');
    }
    var infos = { modele: net_(p.modele, 60), version: net_(p.version, 12), dernierLe: now };
    if (moi) modifier_('Appareils', moi._l, infos);
    else ajouter_('Appareils', [{ code: code, appareil: app, modele: infos.modele, version: infos.version, premierLe: now, dernierLe: now }]);
    // La durée démarre à la première utilisation du code
    var maj = { vuLe: now };
    if (!c.activeLe) {
      maj.activeLe = now;
      c.expireLe = maj.expireLe = ajoute_(now, Number(c.duree), c.unite);
      journal_('Activation', code, infos.modele);
    } else if (!moi) journal_('Nouvel appareil', code, infos.modele);
    modifier_('Codes', c._l, maj);
    var ids = String(c.bouquets || '').split(',');
    var b = lire_('Bouquets').filter(function (x) { return x.actif && ids.indexOf(x.id) >= 0; })
      .sort(function (x, y) { return x.ordre - y.ordre; })
      .map(function (x) { return { id: x.id, nom: x.nom, type: x.type === 'xtream' ? 'm3u' : x.type, url: lien_(x), categories: x.categories ? String(x.categories).split(',') : [] }; });
    var g = reglages_();
    return { ok: true, code: code, client: c.client, expire: c.expireLe || 0, maintenant: now, bouquets: b,
      message: g.message, contact: g.contact, horsLigneH: Number(g.horsLigneH), perso: !!g.perso };
  });
}

function non_(e, t) { return { ok: false, erreur: e, texte: t, contact: reglages_().contact }; }

/** Adresse réellement ouverte par l'appli. */
function lien_(b) {
  if (b.type === 'integre') return '';
  if (b.type !== 'xtream') return b.url;
  return String(b.url).replace(/\/+$/, '') + '/get.php?username=' + encodeURIComponent(b.utilisateur)
    + '&password=' + encodeURIComponent(b.motdepasse) + '&type=m3u_plus&output=ts';
}

function ajoute_(depuis, n, unite) {
  if (unite === 'illimite') return '';
  if (unite === 'mois') {
    var d = new Date(depuis), j = d.getDate();
    d.setDate(1); d.setMonth(d.getMonth() + n);
    d.setDate(Math.min(j, new Date(d.getFullYear(), d.getMonth() + 1, 0).getDate())); // 31 janvier + 1 mois = fin février
    return d.getTime();
  }
  return depuis + n * UNITES[unite];
}

// ---------- Connexion de l'administrateur ----------

function etat() { return { configure: !!PropertiesService.getScriptProperties().getProperty('mdp') }; }

function connexion(mdp) {
  mdp = String(mdp || '');
  var props = PropertiesService.getScriptProperties(), cache = CacheService.getScriptCache(), garde = props.getProperty('mdp');
  var rates = Number(cache.get('admin_rates') || 0);
  if (rates >= 6) throw new Error('Trop d\'essais. Attends 10 minutes.');
  if (!garde) {
    if (mdp.length < 8) throw new Error('Choisis un mot de passe d\'au moins 8 caractères.');
    var sel = Utilities.getUuid();
    props.setProperty('mdp', sel + '|' + empreinte_(sel, mdp));
    classeur_();
  } else {
    var p = garde.split('|');
    if (empreinte_(p[0], mdp) !== p[1]) {
      cache.put('admin_rates', String(rates + 1), 600);
      throw new Error('Mot de passe incorrect.');
    }
  }
  var jeton = Utilities.getUuid() + Utilities.getUuid();
  cache.put('session_' + jeton, '1', 21600);
  return jeton;
}

function empreinte_(sel, mdp) {
  var x = sel + mdp;
  for (var i = 0; i < 150; i++) x = Utilities.base64Encode(Utilities.computeDigest(Utilities.DigestAlgorithm.SHA_256, sel + x, Utilities.Charset.UTF_8));
  return x;
}

function garde_(jeton) {
  var c = CacheService.getScriptCache();
  if (!jeton || !c.get('session_' + jeton)) throw new Error('SESSION');
  c.put('session_' + jeton, '1', 21600);
}

// ---------- Actions de la page d'administration ----------

function deconnexion(jeton) { CacheService.getScriptCache().remove('session_' + jeton); }

function tout(jeton) {
  garde_(jeton);
  var app = {};
  lire_('Appareils').sort(function (x, y) { return x.premierLe - y.premierLe; }).forEach(function (a) { (app[a.code] = app[a.code] || []).push({ appareil: a.appareil.slice(0, 8), modele: a.modele, dernierLe: a.dernierLe, version: a.version }); });
  return {
    codes: lire_('Codes').map(function (c) { c.appareils = app[c.code] || []; delete c._l; return c; }).reverse(),
    bouquets: lire_('Bouquets').sort(function (a, b) { return a.ordre - b.ordre; }).map(function (b) { delete b._l; return b; }),
    journal: lire_('Journal').slice(-60).reverse().map(function (j) { delete j._l; return j; }),
    reglages: reglages_(), maintenant: Date.now(), feuille: classeur_().getUrl(), adresse: ScriptApp.getService().getUrl()
  };
}

function creerCodes(jeton, o) {
  garde_(jeton);
  var n = Math.max(1, Math.min(100, Math.floor(Number(o.quantite) || 1)));
  var champs = verifCode_(o);
  return verrou_(function () {
    var pris = {}, neufs = [];
    lire_('Codes').forEach(function (c) { pris[c.code] = 1; });
    while (neufs.length < n) {
      var c = nouveau_();
      if (pris[c]) continue;
      pris[c] = 1;
      var l = { code: c, statut: 'actif', creeLe: Date.now(), activeLe: '', expireLe: '', vuLe: '' };
      for (var k in champs) l[k] = champs[k];
      neufs.push(l);
    }
    ajouter_('Codes', neufs);
    journal_('Création', neufs[0].code, n + (n > 1 ? ' codes' : ' code'));
    return neufs.map(function (x) { return x.code; });
  });
}

/** 10 chiffres tirés d'un hasard sûr, faciles à taper avec une télécommande. */
function nouveau_() {
  var h = Utilities.computeDigest(Utilities.DigestAlgorithm.SHA_256, Utilities.getUuid() + Utilities.getUuid(), Utilities.Charset.UTF_8), s = '';
  for (var i = 0; s.length < 10 && i < h.length; i++) {
    var v = h[i] & 255;
    if (v >= 250) continue;
    v = v % 10;
    if (!s && v === 0) continue;
    s += v;
  }
  return s.length === 10 ? s : nouveau_();
}

function verifCode_(o) {
  var u = String(o.unite), d = Math.floor(Number(o.duree));
  if (!UNITES.hasOwnProperty(u)) throw new Error('Durée inconnue.');
  if (u !== 'illimite' && !(d >= 1 && d <= 1000)) throw new Error('Indique une durée entre 1 et 1000.');
  var ids = lire_('Bouquets').map(function (b) { return b.id; });
  var b = (o.bouquets || []).filter(function (x) { return ids.indexOf(x) >= 0; });
  if (!b.length) throw new Error('Choisis au moins un bouquet.');
  return { client: net_(o.client, 60), telephone: net_(o.telephone, 30), note: net_(o.note, 200), duree: u === 'illimite' ? '' : d, unite: u, appareilsMax: 1, bouquets: b.join(',') };
}

function modifierCode(jeton, code, o) {
  garde_(jeton);
  var champs = verifCode_(o);
  return verrou_(function () {
    var c = exige_(code);
    if (c.activeLe) { delete champs.duree; delete champs.unite; } // déjà commencé : on prolonge, on ne réécrit pas
    modifier_('Codes', c._l, champs);
    return true;
  });
}

/** action : suspendre, reactiver, prolonger, liberer, supprimer */
function agir(jeton, code, action, n, unite) {
  garde_(jeton);
  return verrou_(function () {
    var c = exige_(code), now = Date.now();
    if (action === 'suspendre') modifier_('Codes', c._l, { statut: 'suspendu' });
    else if (action === 'reactiver') modifier_('Codes', c._l, { statut: 'actif' });
    else if (action === 'prolonger') {
      if (!c.activeLe) throw new Error('Ce code n\'a pas encore servi : modifie plutôt sa durée.');
      if (!UNITES.hasOwnProperty(unite) || (unite !== 'illimite' && !(n >= 1 && n <= 1000))) throw new Error('Durée invalide.');
      if (!c.expireLe && unite !== 'illimite') throw new Error('Ce code est déjà illimité.');
      modifier_('Codes', c._l, { expireLe: ajoute_(Math.max(now, c.expireLe || 0), Number(n), unite) });
    } else if (action === 'liberer') enleve_('Appareils', function (a) { return a.code === c.code; });
    else if (action === 'supprimer') {
      enleve_('Appareils', function (a) { return a.code === c.code; });
      enleve_('Codes', function (x) { return x.code === c.code; });
    } else throw new Error('Action inconnue.');
    journal_({ suspendre: 'Suspension', reactiver: 'Réactivation', prolonger: 'Prolongation', liberer: 'Appareil détaché', supprimer: 'Suppression' }[action],
      c.code, action === 'prolonger' ? (unite === 'illimite' ? 'illimité' : n + ' ' + unite) : c.client);
    return true;
  });
}

function enregistrerBouquet(jeton, b) {
  garde_(jeton);
  var t = String(b.type), l = { nom: net_(b.nom, 60), type: t, url: '', utilisateur: '', motdepasse: '', categories: '', actif: b.actif !== false };
  if (!l.nom) throw new Error('Donne un nom au bouquet.');
  if (['integre', 'm3u', 'xtream', 'chaine'].indexOf(t) < 0) throw new Error('Type inconnu.');
  if (t === 'integre') l.categories = (b.categories || []).map(function (x) { return net_(x, 30).replace(/,/g, ' '); }).join(',');
  else {
    l.url = String(b.url || '').trim();
    if (!/^https?:\/\/[^\s]+$/i.test(l.url)) throw new Error('L\'adresse doit commencer par http:// ou https://');
    if (t === 'xtream') {
      l.utilisateur = String(b.utilisateur || '').trim(); l.motdepasse = String(b.motdepasse || '').trim();
      if (!l.utilisateur || !l.motdepasse) throw new Error('Remplis l\'identifiant et le mot de passe.');
    }
  }
  return verrou_(function () {
    var tous = lire_('Bouquets'), x = b.id && tous.filter(function (y) { return y.id === b.id; })[0];
    if (x) modifier_('Bouquets', x._l, l);
    else {
      l.id = 'b' + Utilities.getUuid().slice(0, 8);
      l.ordre = tous.reduce(function (m, y) { return Math.max(m, y.ordre); }, 0) + 1;
      ajouter_('Bouquets', [l]);
    }
    return true;
  });
}

function supprimerBouquet(jeton, id) {
  garde_(jeton);
  return verrou_(function () {
    var n = lire_('Codes').filter(function (c) { return String(c.bouquets).split(',').indexOf(id) >= 0; }).length;
    if (n) throw new Error(n + (n > 1 ? ' codes utilisent' : ' code utilise') + ' ce bouquet. Désactive-le, ou retire-le d\'abord de ces codes.');
    enleve_('Bouquets', function (b) { return b.id === id; });
    return true;
  });
}

/** L'appli lit l'adresse de cette page dans ce fichier : est-ce la bonne ? */
function liaison(jeton) {
  garde_(jeton);
  var moi = ScriptApp.getService().getUrl() || '', lu = '';
  try {
    var r = UrlFetchApp.fetch('https://raw.githubusercontent.com/sbahikoro-design/gpscard/bsiptv/serveur.txt', { muteHttpExceptions: true });
    if (r.getResponseCode() !== 200) return { etat: 'inconnu' };
    r.getContentText().split('\n').forEach(function (l) { if (!lu && /^http/.test(l.trim())) lu = l.trim(); });
  } catch (e) { return { etat: 'inconnu' }; }
  return { etat: lu && lu === moi ? 'ok' : lu ? 'autre' : 'vide' };
}

/** Ouvre le lien depuis Google et compte les chaînes. */
function testerBouquet(jeton, b) {
  garde_(jeton);
  var r;
  try { r = UrlFetchApp.fetch(lien_(b), { muteHttpExceptions: true, followRedirects: true, headers: { 'User-Agent': 'VLC/3.0.20 LibVLC/3.0.20' } }); }
  catch (e) { return { ok: false, texte: 'Google n\'arrive pas à ouvrir ce lien. Il peut quand même marcher sur les box : essaie avec un code.' }; }
  var c = r.getResponseCode();
  if (c === 401 || c === 403) return { ok: false, texte: 'Le serveur refuse l\'accès (erreur ' + c + '). Vérifie l\'identifiant, ou essaie avec un code sur une box.' };
  if (c >= 400) return { ok: false, texte: 'Le serveur répond « erreur ' + c + ' ».' };
  if (b.type === 'chaine') return { ok: true, texte: 'Le lien répond.' };
  var n = (r.getContentText().match(/#EXTINF/g) || []).length;
  return n ? { ok: true, texte: n + ' chaînes trouvées.' } : { ok: false, texte: 'Le lien s\'ouvre, mais ne contient pas de liste de chaînes.' };
}

function enregistrerReglages(jeton, o) {
  garde_(jeton);
  var h = Math.floor(Number(o.horsLigneH));
  if (!(h >= 1 && h <= 720)) throw new Error('Indique entre 1 et 720 heures.');
  PropertiesService.getScriptProperties().setProperty('reglages', JSON.stringify({ contact: net_(o.contact, 40), message: net_(o.message, 300), horsLigneH: h, perso: !!o.perso }));
  return true;
}

function changerMotDePasse(jeton, ancien, neuf) {
  garde_(jeton);
  var props = PropertiesService.getScriptProperties(), p = props.getProperty('mdp').split('|');
  if (empreinte_(p[0], String(ancien)) !== p[1]) throw new Error('L\'ancien mot de passe est incorrect.');
  if (String(neuf).length < 8) throw new Error('Choisis un mot de passe d\'au moins 8 caractères.');
  var sel = Utilities.getUuid();
  props.setProperty('mdp', sel + '|' + empreinte_(sel, String(neuf)));
  return true;
}

// ---------- Outils ----------

function reglages_() {
  var r = {}, s = JSON.parse(PropertiesService.getScriptProperties().getProperty('reglages') || '{}');
  for (var k in REGLAGES) r[k] = s.hasOwnProperty(k) ? s[k] : REGLAGES[k];
  return r;
}

/** Texte court, sans formule possible dans la feuille. */
function net_(v, max) { return String(v == null ? '' : v).replace(/[\u0000-\u001f]+/g, ' ').replace(/^[\s=+\-@]+/, '').slice(0, max).trim(); }

function verrou_(f) {
  var l = LockService.getScriptLock();
  if (!l.tryLock(20000)) throw new Error('Le serveur est occupé. Réessaie.');
  try { return f(); } finally { SpreadsheetApp.flush(); l.releaseLock(); }
}

function exige_(code) {
  var c = trouver_('Codes', 'code', String(code));
  if (!c) throw new Error('Ce code n\'existe plus. Actualise la page.');
  return c;
}

function journal_(evenement, code, detail) {
  var f = feuille_('Journal');
  ajouter_('Journal', [{ le: Date.now(), evenement: evenement, code: code, detail: detail || '' }]);
  if (f.getLastRow() > 1500) f.deleteRows(2, 500);
}

var classeurEnMemoire = null;
function classeur_() {
  if (classeurEnMemoire) return classeurEnMemoire;
  var props = PropertiesService.getScriptProperties(), id = props.getProperty('feuille'), ss = null;
  if (id) ss = SpreadsheetApp.openById(id);
  else {
    ss = SpreadsheetApp.create('BSIPTV - Accès');
    props.setProperty('feuille', ss.getId());
  }
  for (var n in TABLES) {
    if (ss.getSheetByName(n)) continue;
    var f = ss.insertSheet(n), t = TABLES[n];
    f.getRange(1, 1, 1, t.length).setValues([t]).setFontWeight('bold').setBackground('#111A2E').setFontColor('#FFFFFF');
    f.setFrozenRows(1);
    // Texte pour tout sauf les dates : un code ou un téléphone garde ses zéros
    t.forEach(function (c, i) { f.getRange(2, i + 1, f.getMaxRows() - 1, 1).setNumberFormat(DATES[c] ? 'dd/mm/yyyy hh:mm' : '@'); });
    if (n === 'Bouquets') f.getRange(2, 1, 1, t.length).setValues([['bbase', 'Bouquet BSIPTV', 'integre', '', '', '', '', 'oui', '1']]);
  }
  if (!id) ss.getSheets().forEach(function (f) { if (!TABLES[f.getName()]) ss.deleteSheet(f); });
  return classeurEnMemoire = ss;
}

function feuille_(n) { return classeur_().getSheetByName(n); }

function lire_(n) {
  var f = feuille_(n), t = TABLES[n], h = f.getLastRow();
  if (h < 2) return [];
  return f.getRange(2, 1, h - 1, t.length).getValues().map(function (l, i) {
    var o = { _l: i + 2 };
    t.forEach(function (c, j) {
      var v = l[j];
      if (DATES[c]) v = v instanceof Date ? v.getTime() : v === '' ? '' : Number(v) || '';
      else if (c === 'actif') v = String(v) === 'oui';
      else if (c === 'ordre') v = Number(v) || 0;
      else v = String(v);
      o[c] = v;
    });
    return o;
  }).filter(function (o) { return o[t[0]] !== ''; });
}

function cellule_(c, v) {
  if (v === '' || v == null) return '';
  if (DATES[c]) return new Date(v);
  if (c === 'actif') return v ? 'oui' : 'non';
  return String(v);
}

function trouver_(n, champ, v) { return lire_(n).filter(function (o) { return o[champ] === v; })[0]; }

function ajouter_(n, objets) {
  var f = feuille_(n), t = TABLES[n], h = f.getLastRow() + 1;
  if (h + objets.length > f.getMaxRows()) {
    var av = f.getMaxRows();
    f.insertRowsAfter(av, objets.length + 200); // garde le format des lignes précédentes
  }
  f.getRange(h, 1, objets.length, t.length).setValues(objets.map(function (o) { return t.map(function (c) { return cellule_(c, o[c]); }); }));
}

function modifier_(n, ligne, o) {
  var f = feuille_(n), t = TABLES[n];
  for (var c in o) f.getRange(ligne, t.indexOf(c) + 1).setValue(cellule_(c, o[c]));
}

function enleve_(n, test) {
  var f = feuille_(n);
  lire_(n).filter(test).map(function (o) { return o._l; }).sort(function (a, b) { return b - a; }).forEach(function (l) { f.deleteRow(l); });
}
