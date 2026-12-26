# BSIPTV
Lecteur de chaînes TV en direct (IPTV) pour téléphone et Android TV — 5 736 chaînes gratuites, plus les bouquets M3U / Xtream ouverts par code.

## v16.2
- **Rien que le code à taper** : l'appli trouve seule le serveur de l'administrateur (`serveur.txt`, une copie de secours, puis la dernière adresse connue). Aucune adresse ni aucun lien n'est demandé ou montré à l'utilisateur.
- Administration : l'onglet Réglages dit si l'appli est bien reliée.

## v16.1
- **Un code = un appareil**, sans exception : le premier qui l'active en devient le seul propriétaire. L'accès ne suit ni une sauvegarde Android ni une copie des données ; seul l'administrateur peut détacher un code.

## v16.0
- **Accès par code** : l'appli s'ouvre sur un pavé de chiffres (doigt, télécommande ou clavier). Le code à 10 chiffres donné par l'administrateur ouvre les bouquets qu'il a choisis, pour la durée et le nombre d'appareils qu'il a fixés.
- **Administration Google Apps Script** (`admin/`, voir `admin/INSTALLATION.md`) : bouquets M3U, Xtream, chaîne seule ou bouquet de l'appli filtré par catégories ; création, envoi WhatsApp, prolongation et suspension des codes ; journal.
- Chaque bouquet a sa rangée sur l'accueil et ses groupes dans « Chaînes ». Accès revérifié au démarrage et toutes les 30 minutes ; une panne du serveur ne coupe pas un accès valable.
- `serveur.txt` : adresse du serveur lue par toutes les applis installées.

## v15.0
- **Nouveau design** aux couleurs du logo (bleu nuit, orange), icônes et police propres à l'appli, téléphone (droit ou couché) et Android TV.
- **Accueil par rangées** : Reprendre, favoris, Côte d'Ivoire, Afrique, Sport, Infos, Films… Sur la télé, la chaîne choisie s'affiche en grand avec un **aperçu en direct** (sans le son, jamais sur un forfait limité).
- **Recherche instantanée**, « Surprends-moi », réglages (qualité / économie de données, démarrage, masquer les chaînes hors ligne).
- **Lecteur** : zapping entre toutes les catégories sans quitter, numéros de chaîne, dernière chaîne, minuterie, qualité, image dans l'image, balayage pour zapper.
- **Robustesse** : reconnexion automatique, reprise au retour d'Internet, liens de secours regroupés par chaîne, mémoire des chaînes en panne (3 jours), mémoire plafonnée pour les petites box, certificats à jour pour les vieux Android (7+), rapport affiché après un plantage.
- **Essais automatiques** à chaque compilation (`tools/essai.py`) : téléphone Android 14, téléphone Android 7 et Android TV 13 virtuels, parcours complet puis 4 500 actions au hasard ; pas de publication si l'appli plante.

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
| Télécommande | Téléphone | Action |
|---|---|---|
| OK / Gauche | Appui long | Liste des chaînes (Gauche / Droite : autre catégorie) |
| Haut / Bas, CH | Balayer de côté | Chaîne précédente / suivante |
| Droite / Info | Un appui | Commandes |
| 0 à 9 | | Aller au numéro |
| Menu | Bouton cœur | Favori |
| Retour rapide / Avance | Double appui à gauche / droite | −/+ 30 s (10 s au toucher) |

APK : onglet **Releases** (tag `bsiptv-v15.0.N`).

© BSINALY – 0779687995
