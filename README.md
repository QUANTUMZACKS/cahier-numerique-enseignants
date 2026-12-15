# Cahier de Bord Numérique – Android

Projet Android natif (conteneur WebView) basé sur le fichier HTML fourni. L'interface et les fonctionnalités métier du HTML sont conservées. L'icône de l'application reprend l'image fournie.

## Compatibilité
- Android 6.0 (API 23) minimum.
- Cible Android 15 (API 35).
- Le fonctionnement dépend aussi de la version du composant Android System WebView installé sur le téléphone.
- L'import de PDF utilise le sélecteur de fichiers Android. Les fonctions d'impression/PDF passent par le service d'impression Android.

Il n'existe pas d'APK unique garantissant le fonctionnement sur absolument toutes les versions Android. Cette configuration vise Android 6.0 et versions ultérieures.

## Construire depuis GitHub (recommandé)
1. Décompresser le ZIP.
2. Créer un dépôt GitHub et y téléverser tous les fichiers du dossier.
3. Ouvrir l'onglet **Actions**, puis lancer **Android Release** avec **Run workflow**.
4. Télécharger l'artefact `Cahier-de-Bord-Numerique-APK` à la fin de l'exécution.

Pour une publication installable et distribuable, configurez une clé de signature (voir ci-dessous). Sans clé, Gradle produit un APK release non signé, utile pour vérifier la compilation mais pas pour une distribution finale.

## Signature release GitHub — conserver la même clé pour les mises à jour

**Important :** l'APK installé sur les téléphones ne peut être mis à jour que si le nouvel APK est signé avec exactement la même clé privée. Ne créez pas une nouvelle clé à chaque compilation et ne désinstallez pas l'application pour contourner une erreur de signature (cela peut supprimer les données locales).

Dans GitHub : **Settings → Secrets and variables → Actions → New repository secret**, configurer les quatre secrets suivants avec la clé qui a signé l'APK actuellement distribué :
- `ANDROID_KEYSTORE_BASE64` : contenu Base64 du fichier `.jks` existant ;
- `ANDROID_KEYSTORE_PASSWORD` : mot de passe du keystore ;
- `ANDROID_KEY_ALIAS` : alias exact de la clé ;
- `ANDROID_KEY_PASSWORD` : mot de passe de la clé.

Le workflow vérifie la présence et l'alias du keystore puis signe l'APK avec cette clé. Il s'arrête volontairement si les secrets sont absents : il ne fabrique jamais une clé de remplacement. **Si la clé qui a signé l'APK installé est perdue, ne distribuez pas cette mise à jour avant d'avoir retrouvé la bonne clé.**

## Construire avec Termux
La construction Android complète sur téléphone nécessite Java 17, Gradle et un Android SDK correctement installé/configuré. Ce n'est pas toujours simple sur Termux. La méthode GitHub Actions ci-dessus est la méthode conseillée depuis Android.

Si un SDK Android est déjà configuré :
```bash
pkg update
pkg install openjdk-17 gradle
gradle :app:assembleRelease
```
Le fichier sera créé dans `app/build/outputs/apk/release/`.

## Ouvrir dans Android Studio
Ouvrir le dossier décompressé comme projet Gradle. Installer Android SDK Platform 35 et JDK 17, puis lancer **Build → Generate Signed Bundle / APK** ou `:app:assembleRelease`.

## Données et précautions
- Les données de l'application sont conservées dans le stockage local WebView du téléphone. Elles ne sont pas automatiquement synchronisées entre appareils.
- Désinstaller l'application ou effacer ses données peut supprimer les données locales. Faire des sauvegardes régulières depuis les fonctions disponibles dans l'application.
- Le PDF.js du HTML source est chargé depuis cdnjs : une connexion Internet est nécessaire pour cette fonction d'import PDF.
- L'identifiant Android est `bf.quantumzacks.cahierdebord`. Le nom affiché est « Cahier de Bord Numérique ».


## Sauvegarde et restauration des données
- Depuis le menu principal, ouvrir **Sécurité et sauvegarde**.
- Appuyer sur **Sauvegarder toutes mes données**, puis choisir l'emplacement du fichier `.json` dans le sélecteur Android.
- Pour récupérer des données, choisir le fichier de sauvegarde correspondant. La restauration remplace les données locales de l'appareil ; effectuer d'abord une sauvegarde de sécurité de l'appareil courant.
- Le fichier peut contenir des renseignements personnels sur les élèves et leurs familles : le conserver dans un emplacement privé et ne pas le publier.
- Refaire la sauvegarde régulièrement et avant toute désinstallation ou réinitialisation du téléphone.
