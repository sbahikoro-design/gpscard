// Vérifie les règles d'accès : node tools/test_admin.js
const assert = require('assert'), creer = require('./serveur_test.js');
const J = 86400000, s = creer(), A = s.appel, k = (n, f) => { f(); console.log('  ✓', n); };
const err = (f, r) => assert.throws(f, e => r.test(e.message));
let t, base = { client: 'Awa', telephone: '0700000000', duree: 30, unite: 'jour', appareilsMax: 1, bouquets: ['bbase'] };
const acces = (code, a = 'appareil-A', x = {}) => s.api({ api: 'acces', code, appareil: a, modele: 'Box X', version: '16.0', ...x });
k('mot de passe : création, erreur, blocage', () => {
  assert(!A('etat').configure); err(() => A('connexion', 'court'), /8 caractères/); t = A('connexion', 'motdepasse1'); assert(A('etat').configure);
  err(() => A('connexion', 'faux-faux'), /incorrect/); err(() => A('tout', 'nimporte'), /SESSION/); err(() => A('creerCodes', '', base), /SESSION/);
  for (let i = 0; i < 5; i++) err(() => A('connexion', 'faux-faux'), /incorrect/); err(() => A('connexion', 'motdepasse1'), /Trop/); s.avancer(601000); A('connexion', 'motdepasse1'); });
let c;
k('création de codes : 10 chiffres, uniques', () => { const l = A('creerCodes', t, { ...base, quantite: 100 }); assert.equal(new Set(l).size, 100); assert(l.every(x => /^[1-9]\d{9}$/.test(x))); c = A('creerCodes', t, base)[0]; assert.equal(A('tout', t).codes[0].code, c); });
k('la durée démarre à la première utilisation', () => { s.avancer(5 * J); const r = acces(c); assert(r.ok); assert.equal(r.expire - r.maintenant, 30 * J); assert.equal(r.bouquets[0].type, 'integre'); s.avancer(J); assert.equal(acces(c).expire, r.expire); err(() => A('tout', t), /SESSION/); t = A('connexion', 'motdepasse1'); });
k('un seul appareil, puis libération', () => { assert.equal(acces(c, 'appareil-B').erreur, 'appareils'); A('agir', t, c, 'liberer'); assert(acces(c, 'appareil-B').ok); assert.equal(acces(c).erreur, 'appareils'); });
k('jamais deux appareils, même si on le demande', () => {
  const q = A('creerCodes', t, { ...base, appareilsMax: 5 })[0]; assert(acces(q, 'premier-1').ok); assert.equal(acces(q, 'second-22').erreur, 'appareils'); assert.equal(acces(q, 'troisieme-3').erreur, 'appareils'); assert(acces(q, 'premier-1').ok);
  A('modifierCode', t, q, { ...base, appareilsMax: 9 }); assert.equal(acces(q, 'second-22').erreur, 'appareils'); assert.equal(A('tout', t).codes.filter(x => x.code === q)[0].appareils.length, 1);
});
k('liaison avec l\'appli', () => {
  const f = 'https://raw.githubusercontent.com/sbahikoro-design/gpscard/bsiptv/serveur.txt', e = () => A('liaison', t).etat;
  assert.equal(e(), 'inconnu'); s.fetchs[f] = [200, '# rien\n']; assert.equal(e(), 'vide'); s.fetchs[f] = [200, '# x\nhttps://autre/exec']; assert.equal(e(), 'autre');
  s.fetchs[f] = [200, '# x\nhttps://script.google.com/macros/s/EXEMPLE/exec\n']; assert.equal(e(), 'ok');
});
k('suspension et réactivation', () => { A('agir', t, c, 'suspendre'); assert.equal(acces(c, 'appareil-B').erreur, 'suspendu'); A('agir', t, c, 'reactiver'); assert(acces(c, 'appareil-B').ok); });
k('expiration puis prolongation', () => { s.avancer(29 * J + 1000); t = A('connexion', 'motdepasse1'); assert.equal(acces(c, 'appareil-B').erreur, 'expire'); A('agir', t, c, 'prolonger', 2, 'heure'); const r = acces(c, 'appareil-B'); assert(r.ok); assert(Math.abs(r.expire - r.maintenant - 7200000) < 2000); });
k('mois, illimité', () => { const m = A('creerCodes', t, { ...base, duree: 1, unite: 'mois' })[0], r = acces(m); const d = (r.expire - r.maintenant) / J; assert(d >= 28 && d <= 31); assert.equal(new Date(s.ctx.ajoute_(Date.UTC(2027, 0, 31, 12), 1, 'mois')).getUTCDate(), 28); const i = A('creerCodes', t, { ...base, unite: 'illimite', duree: '' })[0]; assert.equal(acces(i).expire, 0); });
k('bouquets M3U, Xtream, chaîne, désactivation', () => {
  err(() => A('enregistrerBouquet', t, { nom: 'x', type: 'm3u', url: 'javascript:1' }), /http/);
  A('enregistrerBouquet', t, { nom: 'Mon M3U', type: 'm3u', url: 'https://ex.ci/a.m3u' }); A('enregistrerBouquet', t, { nom: 'Abo', type: 'xtream', url: 'http://srv:8080/', utilisateur: 'a b', motdepasse: 'p&1' });
  const b = A('tout', t).bouquets; assert.equal(b.length, 3); const z = A('creerCodes', t, { ...base, bouquets: b.map(x => x.id) })[0]; let r = acces(z); assert.equal(r.bouquets.length, 3);
  assert.equal(r.bouquets[2].url, 'http://srv:8080/get.php?username=a%20b&password=p%261&type=m3u_plus&output=ts'); assert.equal(r.bouquets[2].type, 'm3u');
  A('enregistrerBouquet', t, { ...b[1], actif: false }); assert.equal(acces(z).bouquets.length, 2); err(() => A('supprimerBouquet', t, b[1].id), /1 code/);
  s.fetchs['https://ex.ci/a.m3u'] = [200, '#EXTM3U\n#EXTINF:-1,A\nhttp://a\n#EXTINF:-1,B\nhttp://b']; assert.equal(A('testerBouquet', t, b[1]).texte, '2 chaînes trouvées.'); assert(!A('testerBouquet', t, b[2]).ok); });
k('10 mauvais codes bloquent l\'appareil', () => { for (let i = 0; i < 10; i++) assert.equal(acces('1234567890', 'curieux-1').erreur, 'inconnu'); assert.equal(acces(c, 'curieux-1').erreur, 'attente'); });
k('pas de formule dans la feuille', () => { const q = A('creerCodes', t, { ...base, client: '=IMPORTXML("x")' })[0]; acces(q, 'appareil-Z', { modele: '=1+1' }); const x = A('tout', t).codes[0]; assert.equal(x.client[0], 'I'); assert.equal(x.appareils[0].modele, '1+1'); });
k('suppression', () => { A('agir', t, c, 'supprimer'); assert.equal(acces(c, 'appareil-B').erreur, 'inconnu'); });
k('changement de mot de passe', () => { err(() => A('changerMotDePasse', t, 'non', 'nouveau-mdp'), /ancien/); A('changerMotDePasse', t, 'motdepasse1', 'nouveau-mdp'); A('connexion', 'nouveau-mdp'); });
console.log('RÈGLES D\'ACCÈS OK');
