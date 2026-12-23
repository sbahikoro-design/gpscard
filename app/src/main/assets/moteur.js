/* Moteur local de BS Notes : comprend le français dicté, sans Internet. */
const iso=d=>d.getFullYear()+'-'+String(d.getMonth()+1).padStart(2,'0')+'-'+String(d.getDate()).padStart(2,'0');
const hm=d=>String(d.getHours()).padStart(2,'0')+':'+String(d.getMinutes()).padStart(2,'0');
const today=()=>iso(new Date()),plus=(n,b)=>{const d=b?new Date(b+'T12:00'):new Date();d.setDate(d.getDate()+n);return iso(d)};
const long=d=>new Date(d+'T12:00').toLocaleDateString('fr-FR',{weekday:'short',day:'numeric',month:'short'});
/* norm garde la même longueur que le texte NFC : les positions trouvées servent à couper l'original */
const nfc=s=>String(s||'').normalize('NFC').replace(/’/g,"'");
const norm=s=>nfc(s).replace(/[^\x00-\x7f]/g,c=>{const x=c.normalize('NFD')[0];return x.length===c.length?x:c}).toLowerCase();
const cap1=s=>s?s[0].toUpperCase()+s.slice(1):s;
const JS=['dimanche','lundi','mardi','mercredi','jeudi','vendredi','samedi'],MS=['janvier','fevrier','mars','avril','mai','juin','juillet','aout','septembre','octobre','novembre','decembre'];
const NB={un:1,une:1,deux:2,trois:3,quatre:4,cinq:5,six:6,sept:7,huit:8,neuf:9,dix:10,quinze:15,vingt:20,trente:30};
const num=x=>NB[x]||+x;
function mk(j,m,y){const n=new Date();const a=y?(+y<100?2000+ +y:+y):n.getFullYear(),v=new Date(a,m,j,12);if(v.getMonth()!==m||v.getDate()!==+j)return'';if(!y&&iso(v)<today())v.setFullYear(a+1);return iso(v)}
const day=i=>plus(((i-new Date().getDay()+7)%7)||7);
const PRE="(?:(?:pour|avant|d'ici|des|a partir de) )?(?:le |ce |la )?";
/** Trouve date, heure, répétition ; rest = le texte sans ces mots. */
function when(txt){
 txt=nfc(txt);let s=norm(txt),d='',h='',r='',part='',m;const cut=[];
 const hit=re=>{const x=s.match(re);if(!x)return null;cut.push([x.index,x.index+x[0].length]);s=s.slice(0,x.index)+' '.repeat(x[0].length)+s.slice(x.index+x[0].length);return x};
 const J=JS.join('|');
 if(m=hit(/\b(?:tous les jours|chaque jour|quotidiennement)\b/))r='j';
 else if(m=hit(new RegExp('\\b(?:tous les|chaque) ('+J+')s?\\b'))){r='s';const i=JS.indexOf(m[1]);d=new Date().getDay()===i?today():day(i)}
 else if(hit(/\b(?:toutes les semaines|chaque semaine)\b/))r='s';
 else if(hit(/\b(?:tous les mois|chaque mois)\b/))r='m';
 if(m=hit(/\bdans (\d+|une?|deux|trois|quatre|cinq|dix|quinze|vingt|trente) (minute|heure)s?\b/)){const t=new Date(Date.now()+num(m[1])*(m[2]==='heure'?36e5:6e4));d=iso(t);h=hm(t)}
 else if(hit(new RegExp('\\b'+PRE+'apres[- ]demain\\b')))d=plus(2);
 else if(hit(new RegExp('\\b'+PRE+'demain\\b')))d=plus(1);
 else if(hit(/\baujourd'?hui\b/))d=today();
 else if(m=hit(/\bdans (\d+|une?|deux|trois|quatre|cinq|six|sept|huit|dix|quinze) (jour|semaine|mois)s?\b/)){if(m[2]==='mois'){const t=new Date();t.setMonth(t.getMonth()+num(m[1]));d=iso(t)}else d=plus(num(m[1])*(m[2]==='semaine'?7:1))}
 else if(hit(new RegExp('\\b'+PRE+'semaine prochaine\\b')))d=day(1);
 else if(hit(new RegExp('\\b'+PRE+'mois prochain\\b'))){const t=new Date();d=iso(new Date(t.getFullYear(),t.getMonth()+1,1))}
 else if(hit(/(?<!de )\b(?:a la |en |avant la |d'ici la |pour la )?fin (?:du|de) mois\b/)){const t=new Date();d=iso(new Date(t.getFullYear(),t.getMonth()+1,0))}
 else if(m=hit(new RegExp('\\b'+PRE+'(?:(?:'+J+') )?(\\d{1,2})/(\\d{1,2})(?:/(\\d{4}|\\d{2}))?\\b')))d=mk(+m[1],m[2]-1,m[3]);
 else if(m=hit(new RegExp('\\b'+PRE+'(?:(?:'+J+') )?(\\d{1,2}|premier)(?:er)? ('+MS.join('|')+')(?: (\\d{4}))?\\b')))d=mk(m[1]==='premier'?1:+m[1],MS.indexOf(m[2]),m[3]);
 else if(m=hit(new RegExp('\\b'+PRE+'('+J+')(?: prochain)?\\b')))d=day(JS.indexOf(m[1]));
 if(m=hit(/\b(?:ce |cet |cette |dans |le |l'|au |du |en )?(?:la )?(matinee|matin|apres[- ]midi|soiree|soir|nuit)\b/))part=m[1][0]==='m'?'m':m[1][0]==='a'?'a':'s';
 if(!h){
  if(m=hit(/\b(?:(?:a|vers|des|pour) )?(\d{1,2}) ?(?:h|:) ?([0-5]\d)?\b/)||hit(/\b(?:a|vers|des) (\d{1,2}|une|deux|trois|quatre|cinq|six|sept|huit|neuf|dix) heures?(?: ([0-5]\d))?\b/)||hit(/\b(\d{1,2}) heures?(?: ([0-5]\d))?\b(?! de\b)/)){let x=num(m[1]);if(x<12&&(part==='s'&&x>3||part==='a'))x+=12;if(x<24)h=String(x).padStart(2,'0')+':'+(m[2]||'00')}
  else if(hit(/\b(?:a|vers) midi\b/))h='12:00';
  else if(part)h={m:'08:00',a:'15:00',s:'19:00'}[part]}
 if((h||r)&&!d)d=h&&h<=hm(new Date())&&!part?plus(1):today();
 let out='',p=0;cut.sort((a,b)=>a[0]-b[0]).forEach(([a,b])=>{if(a>=p){out+=txt.slice(p,a)+' ';p=b}});out+=txt.slice(p);
 return{d,h,r,rest:out.replace(/\s+/g,' ').replace(/\s+([,.;:])/g,'$1').replace(/^[\s,;:.-]+|[\s,;:-]+$/g,'').replace(/ (?:a|à|pour|le|et|avant|vers)$/i,'').trim(),front:!!cut.length&&!txt.slice(0,cut[0][0]).trim()}}

const VB='acheter|appeler|rappeler|envoyer|payer|faire|finir|terminer|preparer|verifier|rediger|imprimer|prendre|aller|voir|contacter|relancer|transmettre|deposer|chercher|recuperer|reserver|repondre|organiser|inviter|lire|ecrire|corriger|valider|signer|convoquer|livrer|commander|reparer|nettoyer|laver|visiter|rencontrer|planifier|programmer|installer|telecharger|mettre|regler|rembourser|demander|donner|remettre|partir|passer|revoir|completer|saisir|compiler|former|participer|assister|suivre|partager|publier|charger|recharger|retirer|vendre|arroser|sortir|ranger|renouveler|proposer|presenter|prevenir|informer|confirmer|annuler|cuisiner|reviser|etudier|apprendre|soumettre|classer|scanner|photographier';
const ORD="(?:il (?:me |nous )?faut|je dois|je vais|on doit|on va|nous devons|vous devez|n'oublie[rz]? pas (?:de |d')|ne pas oublier (?:de |d')|pense[rz]? a |rappelle[- ]moi (?:de |d')|il est urgent (?:de |d')|a faire ?: ?)";
const ACT=new RegExp('^(?:'+ORD+'\\s*(?:aussi |egalement )?(?=[a-z]{2,}(?:er|ir|re|oir)\\b)|(?=(?:'+VB+')\\b))');
const FILL=/^(?:euh|heu|alors|donc|bon|bah|voila|ok|okay|note[rz]? (?:que|qu')|ecris|et|puis|ensuite|aussi)[\s,:]+/;
const EV=/\b(reunion|rendez[- ]vous|rdv|visio(?:conference)?|atelier|ceremonie|mission|formation|conference|entretien|examen|consultation|anniversaire|mariage|bapteme|seminaire|codir|voyage|match|echeance|date limite)\b/;
const strip=s=>{let n;while(n=norm(s).match(FILL))s=s.slice(n[0].length);return s.trim()};
/** Découpe un texte dicté en morceaux, même sans ponctuation. */
function segments(txt){
 txt=nfc(txt).replace(/\s*\bpoint à la ligne\b\s*/gi,'.\n').replace(/\s*\b(?:à la ligne|nouvelle ligne)\b\s*/gi,'\n');
 const SPL=new RegExp("(?:\\s*,\\s*(?:et |puis |ensuite )?|\\s+(?:et(?: puis| ensuite| aussi)?|puis|ensuite|apres(?: ca| cela)?)\\s+)(?=(?:(?:demain|apres[- ]demain|"+JS.join('|')+")(?: matin| soir| apres[- ]midi)?(?: a \\d+ ?h(?:eures)? ?\\d*)? )?(?:"+ORD+"|(?:"+VB+")\\b))|(?<=\\d ?h ?(?:\\d\\d)?|heures?)\\s+(?=(?:"+ORD+"|(?:"+VB+")\\b))|\\s*,?\\s+(?:et|puis)\\s+(?=(?:j'ai|une? (?:idee|reunion|rendez))\\b)",'g');
 const out=[];
 txt.split(/\n+|(?<=[.;!?])(?<!\b(?:M|Mr|Dr|Pr|Me|cf|art)\.)\s+/).forEach((sen,si)=>{const n=norm(sen);let p=0,m;SPL.lastIndex=0;while(m=SPL.exec(n)){if(m.index>p)out.push([sen.slice(p,m.index),si]);p=m.index+m[0].length;if(!m[0].length)SPL.lastIndex++}out.push([sen.slice(p),si])});
 for(let i=0;i<out.length-1;i++)if(out[i][1]===out[i+1][1]&&out[i][0].trim()&&!when(out[i][0]).rest){out[i+1][0]=out[i][0]+' '+out[i+1][0];out[i][0]=''}
 return out.map(([t,si])=>[strip(t.replace(/^\s*[-*•]\s*(\[ ?\])?/,m=>m.trim()?'à faire : ':'')),si]).filter(x=>x[0].replace(/[\s.,;!?]/g,''))}
/** Un morceau -> tâche, événement ou information. */
function analyse(seg){
 const w=when(seg),clean=strip(w.rest||seg).replace(/[.;,]+$/,'').trim(),n=norm(clean),a=n.match(ACT);
 if(a){let t=clean.slice(a[0].length).trim();t=t.replace(/^(?:à |de |d')(?=[a-zé]+(?:er|ir|re)\b)/i,'');return{k:'tache',t:cap1(t),d:w.d,h:w.h,r:w.r,front:w.front}}
 const f=norm(seg).match(/^a faire ?: ?/);if(f)return{k:'tache',t:cap1(clean.replace(/^à faire ?: ?/i,'')),d:w.d,h:w.h,r:w.r};
 if(w.d&&(EV.test(n)||w.h||w.r)&&clean.length<140)return{k:'event',t:cap1(clean.replace(/^(?:j'ai|on a|nous avons|il y a) (?:une? )?/i,'')),d:w.d,h:w.h,r:w.r,front:w.front};
 return{k:'info',t:cap1(seg.trim()),d:w.d,h:w.h,front:w.front&&w.d}}
const items=t=>t.split(/\s*,\s*(?:et\s+)?|\s+et\s+(?=(?:du|de la|de l'|des|d'|une?|deux|trois|\d|le|la|les|l')[\s\d]?)/i).map(x=>cap1(x.trim().replace(/^(?:de l'|d'|du\s+|de la\s+|des\s+|de\s+)/i,''))).filter(Boolean);

const CATS=['Travail','Réunion','Idées','Personnel','Courses','Finances','Projet','Santé','Autre'];
const KEYS={Réunion:/\b(reunion|compte rendu|visio|codir|seance|ordre du jour)/g,Courses:/\b(acheter|courses|marche\b|supermarche|boutique|provision)/g,Finances:/\b(payer|paiement|facture|fcfa|francs?|budget|loyer|salaire|dette|banque|virement|wave|orange money)/g,Travail:/\b(rapport|mission|zone|directeur|bureau|dossier|agent|producteur|formation|atelier|courrier|mail|collegue|client|ptba|donnees|enquete)/g,Idées:/\b(idee|imaginer|et si on|concept)/g,Projet:/\b(projet|application|chantier|construire|lancer)/g,Santé:/\b(medecin|hopital|pharmacie|ordonnance|consultation|dentiste)/g,Personnel:/\b(famille|maman|papa|enfant|frere|soeur|anniversaire|maison|ami|voyage|mariage)/g};
const guess=t=>{const n=norm(t);let b='Autre',s=0;for(const k in KEYS){const c=(n.match(KEYS[k])||[]).length;if(c>s){s=c;b=k}}return b};
const hue=c=>{const i=CATS.findIndex(x=>norm(x)===norm(c));return i<0?5:i%6};
const STOP=new Set("avec dans pour plus sont cette nous vous leur mais tout tous toute elle etre avoir fait faire comme entre apres avant aussi bien note notes quel quelle quels quelles dois mes ses des les une sur que qui est pas par aux ont ete quoi quand combien cela liste tache taches moi dit deja".split(' '));
const stems=t=>[...new Set((norm(t).match(/[a-z0-9]{3,}/g)||[]).filter(w=>!STOP.has(w)).map(w=>w.length>5?w.replace(/(?:ements?|ations?|ees?|es|er|ez|s|e|x)$/,'').slice(0,7):w.replace(/s$/,'')))];
const overlap=(a,b)=>{if(!b.length)return 0;let n=0;b.forEach(x=>{if(a.some(y=>x===y||(x.length>3&&y.length>3&&(x.startsWith(y)||y.startsWith(x)))))n++});return n/b.length};
const sentences=b=>nfc(b).split(/\n+|(?<=[.!?])(?<!\b(?:M|Mr|Dr|Pr|Me|cf|art)\.)\s+/).map(x=>x.replace(/^\s*[-•*]\s*/,'').trim()).filter(x=>x.length>2);
const short=(s,n=56)=>{s=s.replace(/[.;,!]+$/,'');return s.length>n?s.slice(0,n-2).replace(/\s\S*$/,'')+'…':s};

/** Transforme un texte en vrac en actions, à partir des notes existantes. */
function understand(src,notes){
 const act=[],said=[];let rest=nfc(src).trim();
 const add=norm(rest).match(/^(?:ajoute[rz]?|mets?|rajoute[rz]?|note[rz]?)\s+(.+?)\s+(?:a|dans|sur|en)\s+(?:(?:ma|la|mon|le|mes|les) )?(?:(?:liste|note)s?(?: (?:de|des|du|d'|sur|la|le))*\s*)?([^,.;]+)[.!]?$/);
 if(add){const Q=stems(add[2]);let best=null,s=.59;notes.forEach(n=>{const v=Math.max(overlap(stems(n.t),Q),overlap(stems(n.c),Q));if(v>s){s=v;best=n}});
  if(best){const i=norm(rest).indexOf(add[1]),x=rest.slice(i,i+add[1].length),w=when(x),L=items(w.rest||x);const asT=best.k.length||best.c==='Courses'||!best.b;act.push({type:'append',id:best.id,b:asT?'':cap1(x),k:asT?L.map(t=>({t,d:w.d,h:w.h,r:w.r})):[]});return{act,msg:`Ajouté à « ${best.t} ».`}}}
 const T=[],I=[],B=[],D=[];let inh=null,last=-1;
 segments(rest).forEach(([seg,si])=>{
  if(si!==last){inh=null;last=si}
  const n=norm(seg);
  if(/^(?:j'ai (?!une? |des |du |rendez|besoin)|on a (?!une? )|c'est fait|coche[rz]? |termine )/.test(n)){const S=stems(n.replace(/^(?:j'ai|on a|c'est fait|coche[rz]?|termine) ?/,''));let b=null,s=.66;notes.forEach(o=>o.k.forEach(x=>{if(x.o)return;const v=overlap(S,stems(x.t));if(v>s){s=v;b=[o,x]}}));if(b){act.push({type:'check',id:b[0].id,task:b[1].i});said.push(`« ${b[1].t} » est fait`);return}}
  const a=analyse(seg);
  if(a.front&&a.d&&!inh)inh=a.d;else if(!a.d&&inh&&a.k==='tache')a.d=inh;
  if(/^idees? ?:?\b/.test(n)){D.push(cap1(seg.replace(/^id[ée]es?\s*:?\s*/i,'')));return}
  if(a.k==='info')I.push(a.t);
  else{const m=norm(a.t).match(/^acheter\s+/);if(m)items(a.t.slice(m[0].length)).forEach(t=>B.push({t,d:a.d,h:a.h,r:a.r}));else T.push(a)}});
 if(B.length){const o=notes.find(n=>n.c==='Courses'&&(!n.k.length||n.k.some(x=>!x.o)));if(o){act.push({type:'append',id:o.id,b:'',k:B});said.push(`${B.length} achat${B.length>1?'s':''} ajouté${B.length>1?'s':''} à « ${o.t} »`)}else{act.push({type:'create',t:'Courses',c:'Courses',b:'',k:B,g:[]});said.push('liste de courses créée')}}
 D.forEach(x=>{act.push({type:'create',t:short(x),c:'Idées',b:x,k:[],g:['idée']});said.push('idée notée')});
 if(T.length||I.length){const ev=T.find(x=>x.k==='event'),all=[...T.map(x=>x.t),...I].join('. ');
  const t=ev?short(ev.t):I.length?short(I[0]):T.length===1?short(T[0].t):'À faire, '+long(T.find(x=>x.d)?.d||today());
  const g=[...new Set((nfc(src).match(/#[\p{L}\d_-]+/gu)||[]).map(x=>x.slice(1)))];
  act.push({type:'create',t,c:guess(t)==='Autre'?guess(all):guess(t),b:I.length===1&&I[0].length<56&&!T.length?'':I.join('\n'),k:T.map(({t,d,h,r})=>({t,d,h,r})),g});
  said.push(T.length?`${T.length} tâche${T.length>1?'s':''} rangée${T.length>1?'s':''}`:'note rangée')}
 return{act,msg:cap1(said.join(', '))+'.'}}

/* Outils sans Internet */
const tidy=b=>nfc(b).split('\n').map(l=>cap1(l.replace(/\b(euh|heu)\b[ ,]*/gi,'').replace(/\b([\p{L}]+)( \1\b)+/giu,(m,x)=>/^(nous|vous)$/i.test(x)?m:x).replace(/\s+/g,' ').replace(/ ([,.])/g,'$1').replace(/([,;])(?=[^\s\d])/g,'$1 ').replace(/ ?([;:!?])(?=\s|$)/g,'\u00a0$1').trim()).replace(/([.!?]\s+)(\p{Ll})/gu,(m,a,c)=>a+c.toUpperCase())).map(l=>l&&!/[.!?:;,…]$/.test(l)&&!/^[-•]/.test(l)&&l.split(' ').length>4?l+'.':l).join('\n');
function digest(n,max=3){const S=sentences(n.b);if(S.length<=max)return S.map(s=>'- '+s).join('\n');const f={};S.forEach(s=>stems(s).forEach(w=>f[w]=(f[w]||0)+1));
 return S.map((s,i)=>{const w=stems(s);return[i,s,w.reduce((a,x)=>a+f[x],0)/Math.sqrt(w.length+3)+(/\d/.test(s)?1:0)+(/\b(decide|decision|important|urgent|objectif|conclusion|retenu)/.test(norm(s))?2:0)+(i?0:.8)]}).sort((a,b)=>b[2]-a[2]).slice(0,max).sort((a,b)=>a[0]-b[0]).map(x=>'- '+x[1]).join('\n')}
function sort(n){const G={"Décisions":[],"Actions à mener":[],"Dates et échéances":[],"Chiffres":[],"Points abordés":[]};
 sentences(n.b).forEach(s=>{const x=norm(s),a=analyse(s);G[/\b(decid|decision|valid|adopt|retenu|convenu|approuv)/.test(x)?'Décisions':a.k==='tache'?'Actions à mener':a.d?'Dates et échéances':/\d/.test(x)?'Chiffres':'Points abordés'].push(s)});
 n.k.forEach(x=>G['Actions à mener'].push(x.t+(x.d?` (${long(x.d)}${x.h?' '+x.h:''})`:'')+(x.o?' : fait':'')));return G}
const block=G=>Object.entries(G).filter(x=>x[1].length).map(([h,L])=>h+'\n'+[...new Set(L)].map(x=>'- '+x).join('\n')).join('\n\n');
const mailOf=n=>`Objet : ${n.t}\n\nBonjour,\n\nNous revenons vers vous au sujet de : ${n.t}.\n\n${tidy(n.b)}${n.k.some(x=>!x.o)?'\n\nLes actions attendues sont les suivantes :\n'+n.k.filter(x=>!x.o).map(x=>'- '+x.t+(x.d?', pour le '+long(x.d):'')).join('\n'):''}\n\nNous restons à votre disposition.\n\nCordialement`.replace(/\n{3,}/g,'\n\n');
/** Répond à une question avec les notes seules. Renvoie des lignes {t, id}. */
function reply(q,notes){const n=norm(q),t=today(),K=notes.flatMap(o=>o.k.filter(x=>!x.o).map(x=>({o,x}))),lab=o=>({t:`- ${o.x.t}${o.x.d?` (${long(o.x.d)}${o.x.h?' '+o.x.h:''})`:''}`,id:o.o.id}),by=(a,b)=>((a.x.d||'9')+a.x.h).localeCompare((b.x.d||'9')+b.x.h);
 const L=(h,A,no)=>A.length?[{t:h},...A.sort(by).slice(0,15).map(lab)]:[{t:no}];
 const w=when(q);
 if(/\b(priorit|urgent|par quoi|en retard)/.test(n)){const A=K.filter(o=>o.x.d&&o.x.d<=plus(1));return A.length?L('Voici vos priorités, de la plus pressante à la moins pressante :',A):L("Rien d'urgent. Les prochaines échéances :",K.filter(o=>o.x.d),'Aucune tâche datée dans vos notes.')}
 if(/\bsemaine\b/.test(n)){const e=plus(7);return L('Dans les 7 prochains jours :',K.filter(o=>o.x.d&&o.x.d<=e),'Rien de prévu dans les 7 prochains jours.')}
 if(w.d&&/\b(quoi|que|qu'|prevu|programme|faire|quel)/.test(n))return L(`Prévu ${long(w.d)} :`,K.filter(o=>o.x.d===w.d),`Rien de prévu ${long(w.d).replace(/\.$/,'')}.`);
 if(/\b(?:que|quoi|qu'est-ce que).*(faire|taches?)\b|\bmes taches\b|reste a faire/.test(n))return L('Il vous reste à faire :',K,'Vous êtes à jour : aucune tâche en attente.');
 if(/\bidees?\b/.test(n)){const A=notes.filter(o=>o.c==='Idées');if(A.length)return[{t:'Vos idées notées :'},...A.map(o=>({t:'- '+o.t,id:o.id}))]}
 const Q=stems(q),R=[];notes.forEach(o=>{const base=overlap(stems(o.t+' '+o.g.join(' ')),Q);[...sentences(o.b),...o.k.map(x=>x.t+(x.d?` (${long(x.d)}${x.h?' '+x.h:''})`:'')+(x.o?' : fait':''))].forEach(s=>{const v=overlap(stems(s),Q)+base*.6;if(v>=.34)R.push([v,s,o.id])});if(base>=.5&&!o.b&&!o.k.length)R.push([base,o.t,o.id])});
 return R.length?[{t:'Voici ce que disent vos notes :'},...R.sort((a,b)=>b[0]-a[0]).slice(0,6).map(x=>({t:'- '+x[1],id:x[2]}))]:[{t:"Je n'ai rien trouvé à ce sujet dans vos notes."}]}
if(typeof module!=='undefined')module.exports={when,segments,analyse,understand,tidy,digest,sort,block,reply,today,plus,iso,mailOf};
