<p align="center">
  <img src="/assets/newestpipe_icon.png" width="132" alt="NewestPipe logo">
</p>

<h1 align="center">NewestPipe</h1>

<p align="center"><b>Fork indépendant de NewPipe</b> — moteur <b>yt-dlp</b> embarqué, file de téléchargement <b>anti-ban</b> et <b>bibliothèque hors ligne</b> moderne.</p>

<p align="center">
  <a href="https://github.com/Antonio-Faure/newestpipe/actions/workflows/ci.yml"><img src="https://github.com/Antonio-Faure/newestpipe/actions/workflows/ci.yml/badge.svg?branch=dev&event=push" alt="CI"></a>
  <a href="https://github.com/Antonio-Faure/newestpipe/releases"><img src="https://img.shields.io/badge/release-v0.1.37--newestpipe.1-0E7490" alt="Dernière release"></a>
  <a href="https://www.gnu.org/licenses/gpl-3.0"><img src="https://img.shields.io/badge/licence-GPL--3.0--or--later-4338CA.svg" alt="Licence GPLv3"></a>
  <img src="https://img.shields.io/badge/Android-7.0%2B%20(API%2024)-3B82F6.svg" alt="Android 7.0+">
  <img src="https://img.shields.io/badge/fork%20de-TeamNewPipe%2FNewPipe-FBBF24.svg" alt="Fork de NewPipe">
</p>

<p align="center">
  <img src="/assets/newestpipe_tv_banner.png" width="420" alt="NewestPipe banner">
</p>

> [!warning]
> **NewestPipe est un fork personnel et non officiel** de [TeamNewPipe/NewPipe](https://github.com/TeamNewPipe/NewPipe).
> Il n'est ni affilié à NewPipe e.V. ni approuvé par l'équipe NewPipe. « NewPipe » est une marque déposée soumise à
> [sa politique d'utilisation](https://newpipe-ev.de/policy/trademark/). NewestPipe utilise son propre identifiant
> d'application (`dev.newestpipe`), son propre logo et sa propre palette pour éviter toute confusion, et s'installe
> à côté de NewPipe officiel.

## Pourquoi ce fork ?

NewPipe se heurte régulièrement aux protections anti-bot de YouTube (`Sign in to confirm you're not a bot`,
HTTP 403 sur les flux, blocages d'IP temporaires) et son extraction dépend fortement du rythme de maintenance
amont. NewestPipe garde l'application NewPipe comme base tout en ajoutant :

- un **moteur yt-dlp embarqué** (Python 3.12 + QuickJS via `youtubedl-android`) qui contourne les blocages
  d'extraction et se met à jour tout seul ;
- deux services : **YouTube** et **PeerTube** (SoundCloud, Bandcamp et media.ccc.de retirés de l'interface) ;
- une **file de téléchargement contrôlée** qui respecte YouTube au lieu de le marteler ;
- une **bibliothèque hors ligne** dédiée (Compose Multiplatform) avec lecteur intégré ;
- un mode **« télécharger avant de visionner »** activable dans les réglages ;
- une **couche de furtivité** inspirée de PipePipe et de yt-dlp 2026 (profils de clients, PoToken WebView,
  cookies, cache, pacing).

## Identité visuelle

NewestPipe reprend le **logo classique de NewPipe** (cercle et triangle play blanc) dans la **couleur bleue
du fork** (`#0E7490`) à la place du rouge NewPipe :

- icône : cercle bleu `#0E7490` avec le triangle play blanc d'origine, en icône adaptative Android
  (fond bleu uni, foreground classique, icône monochrome pour les notifications) ;
- splash screen : fond bleu uni (`#0E7490` en clair, `#155E75` en sombre) avec le triangle blanc ;
- wordmark « NewestPipe » blanc sur la bannière Android TV et le README ;
- thème de l'application en **teal/bleu** (`#0E7490` clair, `#155E75` sombre) à la place du rouge NewPipe.

Sources : `assets/newestpipe_logo.svg`, `assets/newestpipe_icon.png`, `assets/newestpipe_tv_banner.png`.
Les PNG (icônes, foreground adaptatif, marque monochrome, bannière TV, icône fastlane) sont générés de façon
reproductible par [`scripts/generate_branding.py`](scripts/generate_branding.py).

## Nouveautés par rapport à NewPipe

| Domaine | NewestPipe |
| --- | --- |
| Extraction / téléchargement YouTube | yt-dlp embarqué, **auto-mis à jour** (stable/nightly) avec vérification **SHA-256** contre `SHA2-256SUMS` avant installation |
| Anti-ban | File persistante à **un seul worker**, délai mini configurable, **backoff exponentiel avec jitter** sur bot check / HTTP 429 (pause de toute la file), backoff réseau plus court par tâche, plafond de tentatives, reprise après crash |
| Furtivité | Profil **Furtif** : chaîne combinée `tv_samsung,web_safari,mweb,android_vr,web_embedded,ios_producer`, puis rotation de clients à chaque tentative ; `mweb` seulement avec **GVS PoToken** généré par la WebView BotGuard de NewPipe (`visitor_data` + `mweb.gvs` + `mweb.player`, `fetch_pot=never`) et invalidé après un rejet ; cookies NewPipe + `cookies.txt` importable ; cache yt-dlp persistant ; `--sleep-requests` ; retries internes yt-dlp à 1 |
| Métadonnées originales | Les requêtes d'extraction YouTube utilisent une locale neutre (`fil`) pour empêcher l'auto-traduction des titres et descriptions par YouTube : le flux « Nouveautés », les chaînes/recherches, la fiche vidéo et l'onglet Description affichent tous le titre et la description d'origine (français pour les créateurs français, anglais pour les anglophones) ; les dates et compteurs de vues restent correctement parsés |
| Bibliothèque hors ligne | Écran dédié (menu latéral) : recherche, filtres Vidéo/Audio, vignettes locales, stockage utilisé, file d'attente avec **miniature, titre et chaîne** (progression, compte à rebours anti-ban, réessayer/annuler/retirer), ajout par URL + format, suppression confirmée, **lecture dans le lecteur principal identique au streaming** (mêmes contrôles, plein écran, vitesse, arrière-plan, popup, onglet description) ; les métadonnées déjà extraites (titre, chaîne, miniature, durée) sont réutilisées à la mise en file |
| Statut et actions de téléchargement | **Un seul système** : yt-dlp + bibliothèque hors ligne, accessible par le bouton unique des cartes/fiche, les menus contextuels, la file de lecture et le partage « Télécharger » ; **téléchargement rouge** si non téléchargée (relance/retry en cas d'échec), **spinner** en file/téléchargement (appui = annuler), **corbeille verte** si téléchargée (appui = supprimer, appui long sur la fiche/carte = lire hors ligne) ; le lecteur affiche la barre de progression au bleu NewestPipe et sans icônes de téléchargement/poubelle sur la vidéo |
| Métadonnées et dossier | Titre, **description complète**, nombre de **vues**, nombre de **likes** (sans dislikes), URL de chaîne, abonné(e)s et **logo de la chaîne** enregistrés avec chaque téléchargement (`--write-info-json`, `--write-description`, index + sidecar + onglet Description hors ligne), avec enrichissement rétroactif des téléchargements existants ; téléchargements vidéo jusqu'à **720p** (fusion vidéo+audio via ffmpeg embarqué) ; les vidéos téléchargées s'ouvrent directement en local depuis le flux, une chaîne, une recherche ou la fiche vidéo, même sans réseau ; un clic sur la notification de fin de téléchargement ouvre la fiche sans lancer la lecture (bouton dédié pour lire) ; fichiers finaux déplacés dans le dossier dédié **`Download/NewestPipe`** sur Android 10+ (MediaStore, sans permission de stockage) |
| PeerTube | Conservé à côté de YouTube avec le même pipeline : lecture/extraction, contrôles de téléchargement sur les cartes et la fiche, téléchargement via yt-dlp (y compris le repli anti-403) et lecture hors ligne dans le lecteur principal |
| Fiabilité / intégrité | Validation du fichier après téléchargement (MediaExtractor : conteneur lisible + piste audio/vidéo), suppression et nouvelle tentative automatique si corrompu/tronqué ; en cas d'échec de lecture hors ligne, dialogue « Supprimer et retélécharger » ; index avec sauvegarde `.bak` + sidecar `.meta.json` par média pour reconstruire la bibliothèque ; réconciliation au démarrage (fichiers disparus, orphelins, `.part` périmés > 7 j) et purge des `.part` au Réessayer manuel ; base de données recréée proprement si une sauvegarde provient d'un schéma plus récent/étranger au lieu de planter |
| Télécharger avant de visionner | Option dans *Paramètres → yt-dlp* : play/télécharger télécharge d'abord via yt-dlp puis lit le fichier local ; lecture immédiate si déjà hors ligne |
| Sécurité | Releases signées (keystore dédié, certificat publié), cookies hors backups cloud (`noBackupFilesDir` + règles d'exclusion), receiver de fin de téléchargement non exporté + validation par index, chemins confinés au dossier de bibliothèque, validation stricte des URL http(s), actions GitHub épinglées par SHA, Dependabot security updates, audit red-team documenté dans [`docs/security.md`](docs/security.md) |
| Stabilité lecture | Démarrage du `PlayerService` protégé contre `ForegroundServiceStartNotAllowedException` (Android 12+) : la lecture automatique est différée au retour au premier plan si l'extraction se termine app en arrière-plan, au lieu de planter |
| Identité | Nom, icône, splash, bannière TV, palette et nom de package `dev.newestpipe` propres au fork ; l'entrée **Soutenir NewPipe** (menu latéral et À propos) précise explicitement que NewestPipe est un fork non officiel et que les dons vont à l'équipe NewPipe |
| Nettoyage | Code historique NewPipe retiré : téléchargeur GigaGet/DownloadDialog/DownloadActivity, réglages et chaînes associés, suppressions des kiosques/Tendances et des résidus SoundCloud/Bandcamp/media.ccc.de, ressources et drawables inutilisés supprimés |
| Veille upstream | Report sélectif des mises à jour NewPipe : extracteur v0.27.2+ (commit 61aec463), correctif d'orientation TV en sortie de plein écran, Gradle 9.9.4 / AGP 9.5.3 et ktlint sur le module `shared` |
| Dev / CI | CI (build, ktlint, checkstyle, tests, APK), release signée sur tag `v*`, labeler de PR, triage d'issues, veille upstream hebdomadaire, Dependabot, formulaires d'issue, modèles de PR |

### Réglages ajoutés (*Paramètres → yt-dlp*)

Accès : **Paramètres → yt-dlp** (ou icône ⚙ dans la barre supérieure de la bibliothèque hors ligne).

- activer/désactiver yt-dlp et « Télécharger avant de visionner » ;
- afficher le **dossier de téléchargement** (`Download/NewestPipe`, copier le chemin d'un appui) ;
- mettre à jour yt-dlp (stable/nightly) + auto-update quotidienne vérifiée ;
- **profil d'extraction** : Furtif (défaut), Auto (défauts yt-dlp), MWEB (SABR), Web Safari, Android VR, iOS Producer, TV ;
- délai entre requêtes yt-dlp, pause anti-ban initiale/maximale, nombre de tentatives ;
- cookies (activer, importer un `cookies.txt`, supprimer), partage du PoToken WebView, cache yt-dlp.

## Installation

1. Télécharge l'APK de la dernière release : [`v0.1.37-newestpipe.1`](https://github.com/Antonio-Faure/newestpipe/releases/tag/v0.1.37-newestpipe.1)
   (`NewestPipe-0.1.37-newestpipe.1-release.apk`, SHA-256 et empreinte du certificat joints).
2. Vérifie la signature (certificat de release, SHA-256) :
   ```
   F5:5E:12:64:4A:DC:F3:68:5C:52:EE:3C:99:64:1C:AF:1B:EA:FC:92:E1:C4:B4:CC:31:4A:D6:75:A3:AA:E1:8B
   ```
3. Installe l'APK : le package `dev.newestpipe` cohabite avec NewPipe officiel (`org.schabi.newpipe`).

> Les builds `debug`/`continuous` utilisent la clé debug et ne doivent pas être diffusés comme releases.
> Le keystore de release est conservé hors dépôt ; sans lui, les mises à jour d'APK ne sont plus possibles.

## Limites connues

- Téléchargements vidéo **limités au 720p maximum** (fusion vidéo+audio via ffmpeg embarqué ; pas de 1080p ni d'extraction MP3) ; l'APK release est désormais **arm64-v8a uniquement** pour limiter sa taille ;
- un seul système de téléchargement : tous les nouveaux téléchargements passent par **yt-dlp** et la **bibliothèque hors ligne** (le menu « Téléchargements », le dialogue de téléchargement NewPipe et ses réglages ne sont plus accessibles ; les anciens fichiers téléchargés avec NewPipe restent sur le stockage) ;
- pas de playlists/tri/export dans la bibliothèque (issue #6) ;
- le téléchargement automatique des abonnements (issue #8) et les pauses anti-ban longues via WorkManager (issue #10) restent à faire ;
- sur Android 9 et antérieur, les fichiers restent dans le dossier privé de l'application (pas de MediaStore.Downloads) ;
- le PoToken WebView est généré dans le contexte `web` ; si YouTube généralise la liaison du token GVS à la vidéo, `mweb.gvs` peut être rejeté et la file bascule sur d'autres clients ;
- la mise à jour yt-dlp vérifie le SHA-256 via le même canal GitHub que le binaire (protection contre corruption/MITM, pas contre une compromission du compte de release yt-dlp).

Roadmap et issues : https://github.com/Antonio-Faure/newestpipe/issues

## Développement

Prérequis : JDK 21, Android SDK platform `android-37.0` + build-tools `37.0.0`, appareil Android 7.0+ (API 24,
requis par la runtime Python embarquée).

```bash
# APK debug (applicationId dev.newestpipe.debug)
./gradlew :app:assembleDebug -DskipFormatKtlint

# Tests unitaires (yt-dlp core + shared)
./gradlew :ytdlp:testDebugUnitTest :shared:jvmTest

# Analyse statique / formatage
./gradlew :app:runCheckstyle :app:runKtlint :app:checkDependenciesOrder :app:formatKtlint

# Build release signé (variables NEWESTPIPE_RELEASE_* ou secrets GitHub)
./gradlew :app:assembleRelease -DskipFormatKtlint
```

| Chemin | Contenu |
| --- | --- |
| `ytdlp/` | Bibliothèque Android : moteur yt-dlp, mise à jour vérifiée SHA-256, file contrôlée, profils furtifs, PoToken/cookies, bibliothèque hors ligne, service foreground, validation des chemins/URL — tests JVM dans `ytdlp/src/test` |
| `app/` | Application Android : écran de réglages yt-dlp, intégration « télécharger avant de visionner », hôte Compose de la bibliothèque, lecture hors ligne via le lecteur principal (StreamInfo local), icône/splash/thèmes |
| `shared/` | UI Compose Multiplatform : écran Bibliothèque hors ligne, réglages, thème Material 3 (palette NewestPipe), actions plateforme |
| `desktopApp/`, `iosApp/` | Cibles multiplateformes amont conservées pour la synchronisation upstream |
| `docs/architecture/yt-dlp.md` | Architecture, flux de données, stratégie anti-ban et furtivité |
| `docs/security.md` | Audit red-team, correctifs, signature des releases et risques résiduels |
| `docs/reliability.md` | Validation des téléchargements, réparation à la lecture, résilience de l'index et réconciliation |
| `docs/troubleshooting.md` | Anti-ban YouTube, fichiers corrompus, prérequis Android |
| `docs/privacy.md` | Données stockées localement, connexions réseau, suppression |
| `assets/` | Logo (SVG/PNG), bannière TV et ressources de marque |

### Workflow GitHub

- **CI** : push/PR → build debug, ktlint/checkstyle, tests, APK en artefact.
- **Release** : tag `v*` → APK release signé + `.sha256` + `.cert.txt` sur la GitHub Release.
- **PR labeler** (`area:*`), **triage** d'issues (`needs-triage`), **Dependabot** (Gradle + Actions, security updates).
- **Upstream watch** : vérification hebdomadaire de `TeamNewPipe/NewPipe@dev` par rapport à `.upstream-base`.
- **Branche `dev` protégée** : PR + check CI requis ; toutes les actions GitHub sont épinglées par SHA.

Contribution : voir [`.github/CONTRIBUTING.md`](.github/CONTRIBUTING.md).

## Licence et crédits

NewestPipe hérite de la licence **GNU GPL v3.0 ou ultérieure** de NewPipe (`LICENSE`). yt-dlp est sous
Unlicense ; youtubedl-android est sous GPL-3.0. Les avis de copyright et crédits amont sont conservés dans
chaque fichier modifié. Merci à l'équipe NewPipe et aux contributeurs de NewPipeExtractor, ainsi qu'aux
projets PipePipe et yt-dlp pour leurs travaux sur l'extraction YouTube.

Ressources amont : [newpipe.net](https://newpipe.net) · [blog](https://newpipe.net/blog/) · [FAQ](https://newpipe.net/FAQ/)
