# Confidentialité — NewestPipe

NewestPipe est un fork personnel de NewPipe. Comme NewPipe, l'application ne collecte aucune
donnée analytique, n'utilise aucun tracker et ne crée aucun compte.

## Données stockées sur l'appareil

- **Abonnements, historique, playlists, réglages** : base de données et préférences locales de
  l'application (sauvegarde/export uniquement à la demande).
- **Bibliothèque hors ligne** : fichiers médias et vignettes dans le dossier externe privé de
  l'application (`offline_library/`), index et file d'attente dans `filesDir/ytdlp/`.
- **Cookies** : cookies de session NewPipe (ReCaptcha / mode restreint) et éventuel `cookies.txt`
  importé, stockés dans `noBackupFilesDir/ytdlp/` et **exclus des sauvegardes cloud**.
- Les cookies et médias ne sont jamais envoyés à un serveur NewestPipe (il n'y en a pas).

## Connexions réseau

- **YouTube / services** : requêtes d'extraction et de lecture via NewPipeExtractor et/ou yt-dlp
  (yt-dlp télécharge les vidéos et miniatures directement depuis les services concernés).
- **GitHub** : recherche et téléchargement (vérifié par SHA-256) des mises à jour yt-dlp et
  consultation des releases NewestPipe.
- **Rapports de plantage (ACRA)** : envoyés uniquement lorsque vous choisissez explicitement de
  les envoyer (bouton de rapport d'erreur). Aucun envoi automatique.

## Suppression

Désinstaller l'application supprime ses données locales (base de données, réglages, index et
fichiers médias dans son dossier externe). Les sauvegardes exportées (`NewestPipeData-*.zip`,
cookies.txt) restent où vous les avez enregistrées.
