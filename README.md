# BSIPTV
Lecteur de chaînes TV en direct (IPTV) pour téléphone et Android TV — 5 736 chaînes gratuites + vos listes M3U / Xtream.

## v14.3
- **Test de lecture réel** à chaque compilation (`tools/check_streams.py`, ffprobe) : seules les chaînes africaines qui envoient vraiment image ou son sont confirmées, rangées de la plus rapide à la plus lente ; celles qui refusent l'accès ou ne répondent pas depuis les USA (souvent réservées à l'Afrique) sont gardées après, marquées ⚠ ; les liens morts (404, domaine inexistant, données invalides) sont retirés.
- **🌍 Panafricaines** : Africa 24, Africanews, TV5Monde Africa, Trace Africa / Urban / Gospel, VOA Africa, Nolly Africa, AfroLand… ; Trace Ivoire en Côte d'Ivoire, Trace Naija au Nigeria.
- Liste africaine complète iptv-org (tous les fichiers pays) + Free-TV ; en-têtes exigés par certains serveurs conservés (agent, page d'origine).
- **Démarrage plus rapide** (lecture dès 1 à 2,5 s reçues), **lien de secours automatique** si une chaîne ne répond pas en 15 s, **reconnexion** automatique en cas de coupure.

## v14.2
- **Barre de commandes** dans le lecteur : barre de progression (avec tampon chargé), temps écoulé / durée, « ● DIRECT » pour revenir au direct, ⏪ 10 s / ⏯ / 10 s ⏩, volume − / + avec pourcentage, muet, format d'image (Ajusté, Remplir, Étiré, 16:9, 4:3 — mémorisé), piste audio, liste des chaînes, favori.
- **Téléphone** : un appui affiche les commandes ; double appui à gauche / à droite = −10 s / +10 s, au centre = pause ; glisser à droite = volume, à gauche = luminosité.
- **Télécommande** : Droite / Info = commandes ; touches Lecture/Pause, Avance/Retour rapides (30 s), Muet.

## v14.1
- **Chaînes africaines** : 295 chaînes ajoutées (iptv-org, Free-TV), soit 459 chaînes africaines dans 39 pays.
- **Classement par pays** sous « 🌍 Afrique » (catégorie remontée en tête) : Afrique de l'Ouest d'abord — Côte d'Ivoire, Sénégal, Mali, Burkina Faso, Guinée, Bénin, Togo, Niger, Ghana, Nigeria… — puis les autres pays.
- Les liens morts sont retirés automatiquement à chaque compilation (`tools/check_streams.py`).
- Les liens en double sont ignorés au chargement.

## v14.0
- **Liste de zapping pendant la lecture** : OK, Gauche ou un appui sur l'écran ouvre la liste des chaînes de la catégorie, avec le programme en cours ; OK pour regarder, Retour pour fermer.
- **Films classés par genre** : sous « 🎬 Films », Action & Aventure, Comédie, Horreur, Science-fiction, Romance, Thriller & Policier, Drame, Classiques, Animation & Famille, Africain & Nollywood, Bollywood & Asie, Western, Documentaires, Religieux, Autres films.
- **Son des films** : décodeur FFmpeg (AC3, E-AC3, DTS, TrueHD…) quand le téléphone ne sait pas décoder le son ; bouton « 🔊 Changer la piste audio » dans la liste de zapping (ou touche Audio de la télécommande).
- Lecture plus robuste : agent VLC, redirections http↔https, flux TS, recalage automatique sur le direct.

## Touches dans le lecteur
| Touche | Action |
|---|---|
| OK / Gauche | Liste de zapping |
| Appui écran / Droite / Info | Barre de commandes (progression, volume, format…) |
| Haut / Bas, CH+ / CH− | Chaîne précédente / suivante |
| Menu | Ajouter / retirer des favoris |
| Audio | Piste audio suivante |

APK : onglet **Releases** (tag `bsiptv-v14.0.N`).

© BSINALY – 0779687995
