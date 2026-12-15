/* Pont Gestion de classe : relie le site aux fonctions du téléphone (voix, impression, téléchargements). */
(function () {
  if (window.__gpPont) return;
  var A = window.AndroidApp;
  if (!A) return;
  window.__gpPont = true;

  /* ---------- Impression (bulletins, fiches) ---------- */
  try { window.print = function () { try { A.imprimer(document.title || 'Gestion de classe'); } catch (e) {} }; } catch (e) {}

  /* ---------- Téléchargements blob: / data: ---------- */
  try {
    var revoquer = URL.revokeObjectURL.bind(URL);
    URL.revokeObjectURL = function (u) { setTimeout(function () { revoquer(u); }, 120000); };
  } catch (e) {}

  var EXT = { 'application/pdf': '.pdf', 'application/json': '.json', 'text/csv': '.csv', 'text/plain': '.txt',
    'text/html': '.html', 'image/png': '.png', 'image/jpeg': '.jpg',
    'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet': '.xlsx',
    'application/vnd.ms-excel': '.xls',
    'application/vnd.openxmlformats-officedocument.wordprocessingml.document': '.docx' };

  function enregistrerBlob(b, nom) {
    var type = (b.type || 'application/octet-stream').split(';')[0];
    if (!nom) nom = 'gestion-classe-' + new Date().toISOString().slice(0, 10) + (EXT[type] || '');
    var r = new FileReader();
    r.onload = function () {
      var s = String(r.result), i = s.indexOf(',');
      A.enregistrer(s.slice(i + 1), nom, type);
    };
    r.readAsDataURL(b);
  }
  window.__gpTelecharger = function (url, nom) {
    fetch(url).then(function (r) { return r.blob(); })
      .then(function (b) { enregistrerBlob(b, nom || ''); })
      .catch(function () { A.message('Téléchargement impossible.'); });
  };
  function lien(a) {
    var h = a && a.href ? String(a.href) : '';
    if (!/^(blob:|data:)/i.test(h)) return false;
    window.__gpTelecharger(h, a.getAttribute('download') || '');
    return true;
  }
  document.addEventListener('click', function (e) {
    var a = e.target && e.target.closest ? e.target.closest('a[href]') : null;
    if (a && lien(a)) { e.preventDefault(); e.stopImmediatePropagation(); }
  }, true);
  try {
    var clicOrigine = HTMLAnchorElement.prototype.click;
    HTMLAnchorElement.prototype.click = function () {
      if (lien(this)) return;
      return clicOrigine.apply(this, arguments);
    };
  } catch (e) {}
  /* Partage Web (navigator.share avec fichiers) -> enregistrement */
  try {
    if (!navigator.share) {
      navigator.share = function (d) {
        if (d && d.files && d.files.length) { for (var i = 0; i < d.files.length; i++) enregistrerBlob(d.files[i], d.files[i].name); return Promise.resolve(); }
        if (d && (d.url || d.text)) { A.partagerTexte(String((d.title ? d.title + '\n' : '') + (d.text || '') + (d.url ? '\n' + d.url : ''))); return Promise.resolve(); }
        return Promise.reject(new Error('Rien à partager'));
      };
      navigator.canShare = function () { return true; };
    }
  } catch (e) {}

  /* ---------- Reconnaissance vocale (saisie des notes à la voix) ---------- */
  var courant = null;
  function liste(arr) { arr.item = function (i) { return this[i]; }; return arr; }
  function SR() {
    this.lang = 'fr-FR'; this.continuous = false; this.interimResults = false; this.maxAlternatives = 1;
    this.grammars = null; this._l = {}; this._finals = [];
  }
  SR.prototype.addEventListener = function (t, f) { (this._l[t] = this._l[t] || []).push(f); };
  SR.prototype.removeEventListener = function (t, f) { var a = this._l[t] || [], i = a.indexOf(f); if (i >= 0) a.splice(i, 1); };
  SR.prototype._emit = function (t, ev) {
    ev = ev || {}; ev.type = t; ev.target = this; ev.currentTarget = this;
    var h = this['on' + t], self = this;
    try { if (typeof h === 'function') h.call(this, ev); } catch (e) { console.error(e); }
    (this._l[t] || []).slice().forEach(function (f) { try { f.call(self, ev); } catch (e) { console.error(e); } });
  };
  SR.prototype.start = function () {
    if (courant && courant !== this) { try { A.vocalAnnuler(); } catch (e) {} }
    courant = this; this._finals = [];
    A.vocalDemarrer(String(this.lang || document.documentElement.lang || 'fr-FR'), !!this.interimResults, !!this.continuous, Number(this.maxAlternatives) || 1);
  };
  SR.prototype.stop = function () { A.vocalArreter(); };
  SR.prototype.abort = function () { A.vocalAnnuler(); };
  try {
    Object.defineProperty(window, 'SpeechRecognition', { value: SR, configurable: true, writable: true });
    Object.defineProperty(window, 'webkitSpeechRecognition', { value: SR, configurable: true, writable: true });
    if (!window.SpeechGrammarList) window.SpeechGrammarList = function () { this.length = 0; this.addFromString = function () {}; this.addFromURI = function () {}; };
    if (!window.webkitSpeechGrammarList) window.webkitSpeechGrammarList = window.SpeechGrammarList;
  } catch (e) { window.SpeechRecognition = window.webkitSpeechRecognition = SR; }

  /* Appelé par l'application : type = start | result | error | end */
  window.__gpVocal = function (type, textes, final, code) {
    var r = courant; if (!r) return;
    if (type === 'start') { r._emit('start'); r._emit('audiostart'); r._emit('soundstart'); r._emit('speechstart'); return; }
    if (type === 'result') {
      var alts = (textes || []).map(function (t, i) { return { transcript: t, confidence: i === 0 ? 0.9 : 0.5 }; });
      if (!alts.length) alts = [{ transcript: '', confidence: 0 }];
      var res = liste(alts); res.isFinal = !!final;
      var tous = r._finals.slice(), idx = tous.length;
      tous.push(res);
      if (final) r._finals.push(res);
      r._emit('result', { results: liste(tous), resultIndex: idx });
      return;
    }
    if (type === 'error') { r._emit('error', { error: code || 'aborted', message: (textes && textes[0]) || '' }); return; }
    if (type === 'end') { r._emit('speechend'); r._emit('soundend'); r._emit('audioend'); r._emit('end'); if (courant === r) courant = null; }
  };
})();
