# Gestion de classe — application Android

Application Android (vue web plein écran) du site **https://gestionprimaire.web.app/**
(gestion des classes du primaire : notes au clavier, à la voix ou par scan, moyennes, classements, bulletins).

Ce que l'application ajoute par rapport au navigateur :

- saisie vocale des notes (reconnaissance vocale d'Android, en français) ;
- caméra pour le scan (photo ou flux vidéo) ;
- impression et enregistrement en PDF des bulletins et fiches (bouton Imprimer d'Android) ;
- sauvegardes et fichiers exportés enregistrés dans « Téléchargements » ;
- fonctionnement hors connexion avec le cache du site, page « Réessayer » sinon ;
- session et données gardées d'un lancement à l'autre.

L'APK est compilé par GitHub Actions à chaque envoi sur la branche `gestion-primaire`
et publié dans les Releases (`GESTION_DE_CLASSE.apk`).

BSINALY — 0779687995
