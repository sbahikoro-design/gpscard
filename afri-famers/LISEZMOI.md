# AFRI FAMERS ERP — version PWA

Cette PWA enveloppe votre application Apps Script : icône sur l'écran d'accueil, plein écran sans barre d'adresse, écran de démarrage vert, message clair hors connexion, bouton « Installer l'application ».

## 1. Modifier Apps Script (2 minutes)
Ouvrez `A_AJOUTER_DANS_APPS_SCRIPT.gs` et ajoutez dans votre `doGet` la ligne :
```
.setXFrameOptionsMode(HtmlService.XFrameOptionsMode.ALLOWALL)
```
Puis redéployez sur le **même** déploiement (Gérer les déploiements → Nouvelle version), accès « Tout le monde ».
Sans cette ligne, Google refuse d'afficher l'application dans la PWA (page blanche).

## 2. Héberger les fichiers (HTTPS obligatoire)
**Option rapide — Netlify Drop :** allez sur app.netlify.com/drop et glissez le dossier `afri-famers-pwa`. Vous obtenez une adresse https immédiatement.

**Option GitHub Pages :** créez un dépôt public (ex. `afri-famers-erp`), envoyez-y le contenu du dossier, puis Settings → Pages → Branch `main` / `root`. Adresse : `https://<compte>.github.io/afri-famers-erp/`.

## 3. Installer sur le téléphone
- **Android (Chrome)** : ouvrez l'adresse → bouton « Installer l'application » ou menu ⋮ → « Installer l'application ».
- **iPhone (Safari)** : bouton Partager → « Sur l'écran d'accueil ».
- **PC (Chrome/Edge)** : icône d'installation dans la barre d'adresse.

## Si vous changez l'URL Apps Script
Modifiez `GAS_URL` dans `index.html`, et passez `afri-famers-v1` à `afri-famers-v2` dans `sw.js` pour forcer la mise à jour.

— BSINALY · 0779687995
