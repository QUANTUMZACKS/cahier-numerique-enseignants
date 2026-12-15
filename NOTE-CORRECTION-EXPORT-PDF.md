# Correction du système d'exportation PDF

## Modifications
- Les exports du tableau synoptique, du tableau des résultats, du PAI, du tableau synoptique pédagogique et des propositions de fin d'année utilisent maintenant le pont Android `NativePrint.savePdf(...)`.
- Android prépare le document dans une WebView dédiée, puis ouvre le sélecteur système « Enregistrer sous » pour choisir le dossier et le nom du PDF.
- Le document est généré par `PrintDocumentAdapter` en A4 paysage ou portrait selon le module. L'export ne dépend plus de l'ouverture d'une fenêtre WebView secondaire ni de `window.print()` dans l'APK.
- Dans un navigateur ordinaire, une solution de repli conserve l'impression du navigateur.
- Le JavaScript intégré a été contrôlé avec `node --check` après extraction des scripts.

## Signature de l'APK
Le workflow ne génère plus une nouvelle clé de signature à chaque exécution. Il exige les secrets GitHub décrits dans le README et s'arrête si ceux-ci sont absents. Il faut impérativement renseigner la clé qui a signé l'APK déjà distribué, sinon Android refusera la mise à jour de l'application installée.

## Vérification restante
La compilation Android finale et le test réel sur téléphone doivent être effectués avec GitHub Actions et sur un appareil Android. Le présent environnement ne dispose pas de l'Android SDK configuré pour produire et valider un APK final.

## Sauvegarde / restauration ajoutée
- Ajout d'un accès « Sécurité et sauvegarde » au menu principal.
- Export de toutes les entrées localStorage dans un fichier JSON par le sélecteur Android.
- Restauration depuis le sélecteur Android, avec validation du format et confirmation avant remplacement des données locales.
- Les données sauvegardées peuvent contenir des informations personnelles : conserver le fichier en lieu sûr.
