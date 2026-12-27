# Dépannage — NewestPipe

## « Sign in to confirm you're not a bot » / blocage d'IP YouTube

YouTube limite les requêtes anonymes depuis certaines IP. NewestPipe réduit fortement les
déclencheurs (yt-dlp à jour, file contrôlée, backoff exponentiel, profil Furtif, PoToken WebView,
cookies) mais une IP déjà marquée doit d'abord se « refroidir ».

1. Installe la dernière version de NewestPipe (les versions ≤ v0.1.10 pouvaient casser yt-dlp à
   cause de R8/commons-compress). Puis dans *Paramètres → yt-dlp* (menu latéral → **yt-dlp** ou ⚙
   dans *Bibliothèque hors ligne*), tape **Mettre à jour le moteur yt-dlp** : la version intégrée
   (2025.11.12) est trop ancienne pour l'anti-bot YouTube actuel ; vérifie que la version affichée
   passe bien à la dernière release (ex. 2026.12.x) et garde le profil **Furtif**.
2. **Désactive le VPN** pour tester (ou change de sortie VPN) : YouTube bloque massivement les IP
   de VPN/proxy partagées. Bascule Wi-Fi ↔ 4G/5G ou active/désactive le mode avion pour obtenir
   une autre IP, puis laisse l'IP se « refroidir » (quelques heures à 24 h) sans marteler.
3. Espacez les téléchargements : délai 5–10 s, pause anti-ban initiale 60 s, max 1800 s, 3 essais
   (valeurs par défaut depuis v0.1.12). Évite de lancer NewPipe officiel ou un autre client en
   parallèle sur la même IP.
4. **Importe un `cookies.txt`** exporté d'un navigateur connecté à YouTube (*Paramètres → yt-dlp →
   Importer un cookies.txt*). Les cookies sont désormais partagés entre yt-dlp et l'extraction
   NewestPipe, ce qui réduit fortement les 403.
5. Active **Télécharger avant de visionner** : la vidéo est téléchargée une fois puis lue en
   local, sans nouvelle résolution de flux à chaque lecture.
6. Si l'écran vidéo ne charge plus du tout : *Bibliothèque hors ligne → +*, collez l'URL et
   choisissez un format ; le téléchargement passe directement par yt-dlp.
7. Après un blocage, toute la file est mise en pause (backoff exponentiel) et le PoToken WebView
   est invalidé avant de réessayer avec un autre client (VisionOS → TV Samsung → TV → Web avec
   PoToken → MWEB avec PoToken → iOS Producer).
8. Les cookies et jetons restent stockés hors sauvegardes cloud (`noBackupFilesDir`).
9. Si la lecture en ligne échoue avec **HTTP 403** (URL de flux rejetée par YouTube) : NewestPipe
   retente une fois avec un flux et un PoToken WebView neufs, puis bascule automatiquement sur
   yt-dlp (téléchargement dans la file contrôlée, lecture hors ligne dès la fin). Le message
   « YouTube a bloqué ce flux (HTTP 403) » confirme ce basculement.

## Coupures réseau pendant la lecture

Si la connexion à un serveur `googlevideo.com` échoue (Wi-Fi instable, IPv6 momentanément
injoignable, nœud CDN indisponible), NewestPipe garde le lecteur visible et réessaie
automatiquement avec un délai progressif (1,5 s à 8 s). À chaque essai, les URLs de flux en cache
sont invalidées pour récupérer un nouveau nœud CDN. Une notification n'est affichée qu'une seule
fois si les premiers essais échouent ; la lecture reprend dès que le réseau revient.

## Fichier « corrompu » ou lecture impossible

Chaque téléchargement est validé après coup (conteneur lisible + piste audio/vidéo). En cas
d'échec, le fichier est supprimé et retéléchargé automatiquement avec backoff. Si un fichier
devient illisible plus tard, le lecteur propose **Supprimer et retélécharger** (ou supprimer).

L'index de la bibliothèque est sauvegardé (`.bak`) et chaque média possède un sidecar
`.meta.json` ; la bibliothèque est réconciliée au démarrage du service (fichiers disparus,
orphelins, `.part` périmés > 7 jours).

## Android 7.0+ requis

NewestPipe requiert Android 7.0 (API 24) à cause de la runtime Python embarquée pour yt-dlp.
