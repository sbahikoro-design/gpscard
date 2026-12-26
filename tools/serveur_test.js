// Fait tourner le vrai admin/Code.gs hors de Google (feuille en mémoire), pour les essais.
// node tools/serveur_test.js [port]   ou   require() pour les tests
const fs = require('fs'), vm = require('vm'), http = require('http'), crypto = require('crypto'), path = require('path');
const ADMIN = path.join(__dirname, '..', 'admin');
function creer() {
  const props = {}, cache = {}; let decal = 0, fetchs = {};
  class Feuille {
    constructor(n) { this.n = n; this.d = []; this.max = 1000; }
    getName() { return this.n; } getLastRow() { let i = this.d.length; while (i && !this.d[i - 1].some(v => v !== '' && v != null)) i--; return i; }
    getMaxRows() { return this.max; } setFrozenRows() {} insertRowsAfter(a, n) { this.max += n; }
    deleteRow(l) { this.deleteRows(l, 1); } deleteRows(l, n) { this.d.splice(l - 1, n); this.max -= n; }
    getRange(r, c, nr = 1, nc = 1) {
      if (r < 1 || c < 1 || r + nr - 1 > this.max) throw new Error('plage hors limites ' + [r, c, nr, nc, this.max]);
      const f = this, o = {
        getValues: () => Array.from({ length: nr }, (_, i) => Array.from({ length: nc }, (_, j) => { const v = (f.d[r - 1 + i] || [])[c - 1 + j]; return v == null ? '' : v; })),
        setValues(v) { if (v.length !== nr || v.some(l => l.length !== nc)) throw new Error('dimensions'); v.forEach((l, i) => { const k = r - 1 + i; while (f.d.length <= k) f.d.push([]); l.forEach((x, j) => { f.d[k][c - 1 + j] = x; }); }); return o; },
        setValue: v => o.setValues([[v]]), setFontWeight: () => o, setBackground: () => o, setFontColor: () => o, setNumberFormat: () => o };
      return o;
    }
  }
  const ss = { f: [new Feuille('Feuille 1')], getId: () => 'X', getUrl: () => 'https://docs.google.com/spreadsheets/d/X', getSheets() { return [...this.f]; }, getSheetByName(n) { return this.f.find(x => x.n === n) || null; }, insertSheet(n) { const x = new Feuille(n); this.f.push(x); return x; }, deleteSheet(x) { this.f = this.f.filter(y => y !== x); } };
  class D extends Date { constructor(...a) { a.length ? super(...a) : super(Date.now() + decal); } static now() { return Date.now() + decal; } }
  const ctx = {
    Date: D, JSON, Math, Number, String, Object, Array, Error, encodeURIComponent, Logger: { log: () => {} },
    PropertiesService: { getScriptProperties: () => ({ getProperty: k => k in props ? props[k] : null, setProperty: (k, v) => { props[k] = String(v); }, deleteProperty: k => { delete props[k]; } }) },
    CacheService: { getScriptCache: () => ({ get: k => cache[k] && cache[k].t > D.now() ? cache[k].v : null, put: (k, v, s) => { if (k.length > 250) throw new Error('clé'); cache[k] = { v: String(v), t: D.now() + s * 1000 }; }, remove: k => { delete cache[k]; } }) },
    LockService: { getScriptLock: () => ({ tryLock: () => true, releaseLock() {} }) },
    SpreadsheetApp: { create: () => ss, openById: () => ss, flush() {} }, ScriptApp: { getService: () => ({ getUrl: () => 'https://script.google.com/macros/s/EXEMPLE/exec' }) },
    Utilities: { getUuid: () => crypto.randomUUID(), computeDigest: (a, s) => [...crypto.createHash('sha256').update(s, 'utf8').digest()].map(b => b > 127 ? b - 256 : b), base64Encode: b => Buffer.from(b.map(x => x & 255)).toString('base64'), DigestAlgorithm: { SHA_256: 1 }, Charset: { UTF_8: 1 } },
    ContentService: { createTextOutput: t => ({ t, setMimeType() { return this; } }), MimeType: { JSON: 1 } },
    HtmlService: { createHtmlOutputFromFile: n => ({ t: fs.readFileSync(path.join(ADMIN, n + '.html'), 'utf8'), html: 1, setTitle() { return this; }, addMetaTag() { return this; } }) },
    UrlFetchApp: { fetch: u => { if (!(u in fetchs)) throw new Error('injoignable'); const [c, t] = fetchs[u]; return { getResponseCode: () => c, getContentText: () => t }; } },
  };
  vm.createContext(ctx); vm.runInContext(fs.readFileSync(path.join(ADMIN, 'Code.gs'), 'utf8'), ctx);
  // Comme sur Google : chaque appel repart d'une exécution neuve, et les arguments/retours passent en texte
  const appel = (f, ...a) => { ctx.classeurEnMemoire = null; const r = ctx[f](...a.map(x => x === undefined ? x : vm.runInContext('(' + JSON.stringify(x) + ')', ctx))); return r === undefined ? r : JSON.parse(JSON.stringify(r)); };
  return { ctx, appel, api: q => { ctx.classeurEnMemoire = null; return JSON.parse(ctx.doGet({ parameter: q }).t); }, avancer: ms => { decal += ms; }, fetchs, ss };
}
module.exports = creer;
if (require.main === module) {
  const s = creer(), port = +process.argv[2] || 8080, j = s.appel('connexion', 'essai-essai');
  const base = path.join(__dirname, '..');
  const reponse = (q, r) => {
    const u = new URL(q.url, 'http://x'), P = Object.fromEntries(u.searchParams), env = (t, x = 'application/json') => { r.writeHead(200, { 'Content-Type': x + '; charset=utf-8' }); r.end(t); };
    try {
      if (u.pathname === '/exec') {
        if (P.api) { // Google répond toujours par une redirection
          if (!P._r) { r.writeHead(302, { Location: 'http://' + q.headers.host + u.pathname + u.search + '&_r=1' }); return r.end(); }
          delete P._r; console.log('api', JSON.stringify(P)); return env(JSON.stringify(s.api(P)));
        }
        // Même montage que Google : la page vit dans un cadre isolé, sur une autre origine
        return env('<!DOCTYPE html><title>BSIPTV Admin</title><meta name="viewport" content="width=device-width, initial-scale=1"><style>html,body{margin:0;height:100%}body{display:flex;flex-direction:column}p{margin:0;padding:8px;background:#e8f0fe;font:12px sans-serif}iframe{border:0;flex:1}</style><p>Cette application a été créée par un utilisateur de Google Apps Script</p><iframe sandbox="allow-downloads allow-forms allow-modals allow-popups allow-popups-to-escape-sandbox allow-same-origin allow-scripts allow-top-navigation-by-user-activation" src="http://' + q.headers.host.replace(/\d+$/, port + 1) + '/cadre"></iframe>', 'text/html');
      }
      if (u.pathname === '/cadre') {
        const pont = "<script>window.google={script:{get run(){let ok=()=>{},no=()=>{};const p=new Proxy({},{get:(_,k)=>k==='withSuccessHandler'?f=>(ok=f,p):k==='withFailureHandler'?f=>(no=f,p):(...a)=>{const s=ok,n=no;fetch('/_appel?f='+k,{method:'POST',body:JSON.stringify(a)}).then(r=>r.json()).then(j=>'e'in j?n({message:'Error: '+j.e}):s(j.r),e=>n({message:String(e)}))}});return p}}}<\/script>";
        return env(s.ctx.doGet({ parameter: {} }).t.replace('<head>', '<head>' + pont), 'text/html');
      }
      if (u.pathname === '/serveur.txt') return env('# essai\nhttp://' + q.headers.host + '/exec\n', 'text/plain');
      if (u.pathname === '/liste.m3u') return env(fs.readFileSync(path.join(base, 'tools/liste_essai.m3u'), 'utf8'), 'text/plain');
      if (u.pathname === '/_appel') { let b = ''; q.on('data', d => b += d); q.on('end', () => { try { env(JSON.stringify({ r: s.appel(P.f, ...JSON.parse(b || '[]')) })); } catch (e) { env(JSON.stringify({ e: e.message })); } }); return; }
      if (u.pathname === '/_fin') { // le code finit dans s secondes
        s.ctx.classeurEnMemoire = null; const c = s.ctx.trouver_('Codes', 'code', P.code);
        s.ctx.modifier_('Codes', c._l, { expireLe: Date.now() + P.s * 1000 }); return env('{}');
      }
      if (u.pathname === '/_jeton') return env(j, 'text/plain');
      r.writeHead(404); r.end();
    } catch (e) { r.writeHead(500); r.end(String(e.stack)); }
  };
  [port, port + 1].forEach(p => http.createServer(reponse).listen(p, () => console.log('serveur ' + p)));
}
