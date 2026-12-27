# Dépannage — NewestPipe

## « Sign in to confirm you're not a bot » / blocage d'IP YouTube

YouTube limite les requêtes anonymes depuis certaines IP. NewestPipe réduit fortement les
déclencheurs (yt-dlp à jour, file contrôlée, backoff exponentiel, profil Furtif, PoToken WebView,
cookies) mais une IP déjà marquée doit d'abord se « refroidir ».

1. Vérifiez dans *Paramètres → yt-dlp* (menu latéral → **yt-dlp** ou ⚙ dans *Bibliothèque hors
   ligne*) que yt-dlp est à jour (mise à jour automatique quotidienne vérifiée SHA-256) et que le
   profil est **Furtif**.
2. Espacez les téléchargements : délai 5–10 s, pause anti-ban initiale 60 s, max 1800 s, 3 essais.
3. Activez **Télécharger avant de visionner** : la vidéo est téléchargée une fois puis lue en
   local, sans nouvelle résolution de flux à chaque lecture.
4. Si l'écran vidéo ne charge plus du tout : *Bibliothèque hors ligne → +*, collez l'URL et
   choisissez un format ; le téléchargement passe directement par yt-dlp.
5. Changez de réseau (Wi-Fi ↔ 4G/5G) pour obtenir une autre IP, puis attendez quelques heures.
   Évitez de lancer NewPipe officiel en parallèle : il consomme le même quota de requêtes.
6. Après un blocage, la file met toute la file en pause (backoff exponentiel) et invalide le
   PoToken WebView avant de réessayer avec un autre client.
7. Un cookie de session valide (import `cookies.txt` ou cookies NewPipe) peut aider ; les cookies
   sont stockés hors sauvegardes cloud.
8. Si la lecture en ligne échoue avec **HTTP 403** (URL de flux rejetée par YouTube) : NewestPipe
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
