# BS LIVE : mettre les licences en ligne

Compte 10 minutes, de préférence sur un ordinateur. À faire une seule fois.

## 1. Créer le projet

1. Ouvre https://script.new avec ton compte Google.
2. Renomme le projet : **BS LIVE Licences**.
3. Dans `Code.gs`, efface tout et colle le contenu de **Code.gs**.
4. Touche **+**, puis **HTML**. Nomme le fichier exactement `Admin`, sans .html. Efface tout et colle le contenu de **Admin.html**.
5. Enregistre.

Garde ce projet séparé de celui de BSIPTV : les codes ne se mélangent pas.

## 2. Autoriser

1. En haut, choisis la fonction **installer**, puis **Exécuter**.
2. Autorise avec ton compte. Google affiche un avertissement parce que le script est le tien et n'est pas validé par lui : **Paramètres avancés**, puis **Accéder à BS LIVE Licences**.

La feuille « BS LIVE - Licences » apparaît dans ton Drive. Ne supprime pas ses onglets.

## 3. Mettre en ligne

1. **Déployer**, puis **Nouveau déploiement**, roue dentée, **Application Web**.
2. Exécuter en tant que : **Moi**.
3. Qui a accès : **Tout le monde**. Pas « disposant d'un compte Google », sinon les téléphones ne pourront pas vérifier leur code.
4. **Déployer**, puis copie l'adresse. Elle finit par `/exec`.

## 4. Choisir ton mot de passe tout de suite

Ouvre cette adresse. La première personne qui l'ouvre choisit le mot de passe. Prends-en un long.

Oublié ? Dans Apps Script, exécute `reinitialiserMotDePasse`, puis rouvre la page.

## 5. Relier l'application

Crée d'abord un code illimité pour ton propre téléphone. Envoie ensuite l'adresse à Claude, qui l'inscrit dans `serveur.txt` (branche `bs-live`).

À partir de là, **toutes les applis BS LIVE installées demandent un code**, sans nouvel APK. Tant que l'adresse n'est pas inscrite, l'appli s'ouvre sans code.

## Au quotidien

- **Créer un code** : nom, durée (heures, jours, mois, années, illimité), puis envoi par WhatsApp. La durée commence à la première utilisation.
- **Un code = un téléphone.** « Détacher du téléphone » sert si un client change d'appareil.
- **Prolonger, suspendre, supprimer** : dans la fiche du code.
- Les téléphones qui servent de caméra ou de télécommande n'ont pas besoin de licence.
- Un direct en cours n'est jamais coupé par une licence qui se termine : l'appli bloque au direct suivant.

## Modifier le script plus tard

**Déployer**, **Gérer les déploiements**, crayon, **Nouvelle version**, **Déployer**. L'adresse reste la même.
