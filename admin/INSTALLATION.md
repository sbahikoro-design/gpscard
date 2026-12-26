# BSIPTV : installer l'administration (Google Apps Script)

À faire une seule fois, de préférence sur un ordinateur. Compte 10 minutes.

## 1. Créer le projet

1. Ouvre https://script.new avec ton compte Google.
2. En haut, renomme le projet : **BSIPTV Admin**.
3. Dans le fichier `Code.gs`, efface tout et colle le contenu de **Code.gs**.
4. À gauche, touche **+** puis **HTML**. Nomme le fichier exactement `Admin` (sans .html). Efface tout et colle le contenu de **Admin.html**.
5. Enregistre (Ctrl + S).

## 2. Préparer la feuille Google

1. En haut, choisis la fonction **installer**, puis **Exécuter**.
2. Google demande une autorisation : **Examiner les autorisations**, ton compte, **Paramètres avancés**, **Accéder à BSIPTV Admin**, **Autoriser**.
   Cet avertissement est normal : c'est ton propre script, non validé par Google.
3. La feuille « BSIPTV - Accès » apparaît dans ton Drive. Ne supprime pas ses onglets.

## 3. Mettre en ligne

1. **Déployer**, puis **Nouveau déploiement**.
2. Roue dentée, puis **Application Web**.
3. Exécuter en tant que : **Moi**.
4. Qui a accès : **Tout le monde**. Pas « Tout utilisateur disposant d'un compte Google » : la box ne pourrait pas se connecter.
5. **Déployer**, puis copie l'**URL de l'application Web**. Elle finit par `/exec`.

## 4. Choisir ton mot de passe tout de suite

Ouvre cette adresse dans ton navigateur. La première personne qui l'ouvre choisit le mot de passe : fais-le avant de donner l'adresse à qui que ce soit.

Mot de passe oublié : dans Apps Script, exécute `reinitialiserMotDePasse`, puis rouvre la page.

## 5. Relier l'appli (une seule fois)

Dans la page d'administration, ouvre **Réglages**, puis **Liaison avec l'appli**. Si l'appli n'est pas encore reliée :

1. **Copier l'adresse**.
2. **Relier l'appli** ouvre le fichier `serveur.txt` sur GitHub. Colle l'adresse seule sur la dernière ligne, puis **Commit changes**.
3. Attends 5 minutes et rouvre Réglages : la page doit dire « L'appli est reliée ».

Toutes les applis installées trouvent alors le serveur seules. Tes utilisateurs ne tapent que leur code et ne voient jamais tes liens.

## Au quotidien

- **Bouquets** : ajoute un lien M3U, un compte Xtream ou une chaîne seule. « Tester » dit combien de chaînes ont été trouvées. Le bouquet de l'appli peut être limité à certaines catégories.
- **Codes** : nom du client, durée, bouquets, puis « Créer ». Envoie le code par WhatsApp. Le premier appareil qui l'active en devient le seul propriétaire, et la durée commence à ce moment.
- **Prolonger, suspendre** : dans la fiche du code. L'appli s'en aperçoit à l'ouverture, et au plus tard environ 30 minutes après si elle est déjà ouverte.
- **Détacher de l'appareil** : seulement si une box est perdue, remplacée ou remise à zéro. Toi seul peux le faire. Sans cela, le code refuse tout autre appareil.

## Modifier le script plus tard

**Déployer**, **Gérer les déploiements**, crayon, Version : **Nouvelle version**, **Déployer**. L'adresse reste la même. Un « Nouveau déploiement » donnerait une autre adresse.
