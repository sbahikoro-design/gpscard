# BSIPTV
Lecteur de chaînes TV en direct (IPTV) pour téléphone et Android TV — 5 736 chaînes gratuites + vos listes M3U / Xtream.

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
| OK / Gauche / appui écran | Liste de zapping |
| Haut / Bas, CH+ / CH− | Chaîne précédente / suivante |
| Droite / Info | Nom et programme |
| Menu | Ajouter / retirer des favoris |
| Audio | Piste audio suivante |

APK : onglet **Releases** (tag `bsiptv-v14.0.N`).

© BSINALY – 0779687995
