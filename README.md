# DJParties

Mod Forge 1.20.1 (47.4.x) : clé USB, ordinateur (téléchargement et gestion des sons) et platine de DJ à deux pistes.
Usage privé (serveur d'amis) : le téléchargement depuis YouTube et consorts n'est pas conforme à leurs conditions d'utilisation.

## Ce que fait le mod

| Objet | Rôle |
|---|---|
| **Clé USB** | Reçoit un identifiant unique au premier usage. Son contenu (30 sons, 5 min chacun) vit **côté serveur**, dans `<monde>/djparties/usb/<id>/`. |
| **Ordinateur** | Clic droit avec la clé pour l'insérer, clic droit pour ouvrir. Ajout par lien (yt-dlp + ffmpeg, **sans clé API**), renommer, supprimer, réordonner, forme d'onde, **4 repères par son** sauvegardés pour le joueur dans `<monde>/djparties/cues/<uuid>/`. |
| **Platine** | Deux demi-blocs. Même principe d'insertion. Interface 1920 x 1080 : deux plateaux (scratch à la souris), tempo ±16 %, 4 repères, boucles 1/2/4/8 temps, SYNC, table de mixage (graves/médiums/aigus, filtre, écho, réverbération, flanger, faders, crossfader), AUTO-MIX, bibliothèque de la clé (glisser-déposer), portée du son réglable (4 à 64 blocs). |

## Configuration

`config/djparties-common.toml` (créé au premier démarrage) : `maxTracksPerUsb` (30 par défaut, 1 à 1000) et `maxTrackMinutes` (5 par défaut, 1 à 10 :
chaque minute pèse ~10 Mo de mémoire chez chaque auditeur). Les valeurs du serveur sont envoyées aux clients (compteur « x / N » de l'ordinateur).

## Régie

**Console de régie** (2 blocs : écran + clavier à gauche, contrôleur à droite) : clic droit pour l'ouvrir. Elle pilote, sans fil, des appareils liés :
machines (fumée, spark, lance-eau, lance-feu, lance-confettis, toutes illimitées), lumières (celles de la section suivante, stroboscope, projecteur,
boule à facettes, sol lumineux) et la platine (qui donne le tempo). Un **rack de liaison** étend la portée.

* **Lier un appareil** : clic droit sur la console avec la **télécommande de liaison** (elle retient cette régie), puis clic droit sur chaque appareil ;
  un second clic le délie. Portée par défaut : 64 blocs de la console, 128 blocs d'un rack (lui-même à portée).
* **Effets** : OFF, ON, TEMPS (à chaque temps de la musique), MESURE (tous les 4 temps). Une machine en ON s'arrête seule après 120 s (réglable).
* **Lumières** : 8 groupes, modes OFF, ON, TEMPS (flash), ALTERNÉ (un temps sur deux), STROBO. Un sol lumineux en TEMPS reste allumé et change de motif à chaque temps.
* **4 scènes** mémorisables (état des 8 groupes et des 5 effets), **arrêt d'urgence** (coupe et verrouille tous les effets).
* **Plusieurs opérateurs** en même temps : le serveur décide de tout et envoie l'état à chaque console ouverte (au plus 10 fois par seconde, et au moins une fois par seconde) ;
  le journal nomme celui qui a fait chaque changement. Droits : le propriétaire (ou un opérateur du serveur) gère ; il peut inviter des joueurs ou ouvrir à tous.
* **Sécurité** : les machines n'envoient que des particules et des sons ; elles ne posent, ne cassent et n'enflamment aucun bloc. Le lance-feu ne blesse les créatures que si
  `flameHurts = true` dans la config. Les effets repartent éteints après un redémarrage.
* **Limites connues** : le tempo vient du BPM de la piste (grille comptée depuis le début de la piste, non recalée sur le premier temps réel) ;
  les machines n'ont pas de son propre (sons du jeu) ; non essayé à plusieurs vrais joueurs sur un serveur hébergé.

Les modèles 3D sont générés par `tools/gen_regie.py` ; les scénarios de captures : `runClient -Pdemo=regie`, `-Pdemo=lights`, `-Pdemo=stage` (régie pilotée à la souris, avec `-Pfilm` pour un film).

## Lumières (Simply Light, licence MIT)

40 blocs repris de [Simply Light](https://github.com/Flanks255/simplylight) (branche 1.20.1-forge, MIT : voir `licenses/SimplyLight-MIT.txt`) : blocs, dalles, panneaux, lampes murales, tiges,
ampoules, bandeaux, lampadaire, en 16 couleurs, réactifs à la redstone. Ils fonctionnent **sans aucune régie** (décoration fonctionnelle) ; liés à une régie, ils se pilotent par groupes.

## Pré-écoute (casque)

Bouton **CASQUE** en haut de chaque voie de la platine : tant qu'il est enfoncé, le DJ entend cette voie seule (après égaliseur et effets, sans crossfader ni atténuation de distance) ;
les auditeurs n'entendent rien de différent. Il se relâche à la fermeture de l'écran.

## Architecture audio

Le réseau n'envoie que des **réglages** (≈ 25 messages/s au plus) et, une fois, le fichier de chaque piste (morceaux de 30 Ko).
Chaque client **mixe lui-même** (décodage Ogg, tempo, EQ, filtre, effets, crossfader) dans un fil dédié et l'envoie à OpenAL.
Le volume dépend de la distance du joueur à la platine et de la portée choisie par le DJ. Un seul DJ à la fois par platine.

```
DJ ──MixUpdate──► serveur (valide : pistes de la clé, bornes, cadence) ──MixSync──► joueurs à portée
                       │                                                  (1/s + à chaque changement)
                       └── AudioChunk (30 Ko) ──► cache du client ──► MixerCore ──► OpenAL
```

## Outils externes (serveur)

* **yt-dlp** : trouvé dans `<jeu>/djparties/tools/` ou le PATH, sinon téléchargé automatiquement depuis les versions officielles de GitHub ; mis à jour s'il a plus de 7 jours ou après un échec.
* **ffmpeg** : dans `<jeu>/djparties/tools/` ou le PATH, sinon téléchargé automatiquement au premier ajout (binaire statique ~29 Mo, Windows/Linux/macOS, x64 et arm64). Un hébergeur sans accès à github.com : déposer `ffmpeg` (et `yt-dlp`) dans `djparties/tools/` par FTP.
* **YouTube refuse souvent les IP d'hébergeurs (HTTP 403).** Remèdes, dans `djparties/tools/` : `cookies.txt` (format Netscape, exporté d'un navigateur connecté ; utiliser un compte jetable) et/ou `proxy.txt` (une ligne, `http://utilisateur:mdp@hote:port`). Les autres sites (SoundCloud, Bandcamp…) ne sont pas concernés au même degré (non vérifié depuis un hébergeur).
* **Relais de téléchargement (recommandé sur un hébergeur)** : le dossier `relais/` est un petit service (Python + yt-dlp, Docker) à faire tourner chez soi. Le mod lui envoie l'adresse, il télécharge avec **l'IP de la maison** et rend l'audio ; la conversion (ffmpeg) reste sur le serveur Minecraft. Activation : `djparties/tools/relay.txt` sur le serveur, deux lignes : l'adresse du relais (`https://...`, `http` refusé hors localhost) puis le jeton. Sans ce fichier, le mod utilise yt-dlp en local. Le relais n'est pas un proxy : jeton Bearer, https uniquement, sites de la liste, 2 téléchargements en parallèle, 100 Mo au plus. Déploiement : voir `relais/docker-compose.yml` (jeton dans `.env` : `DJ_RELAY_TOKEN`, 24 caractères au moins). L'image doit contenir `yt-dlp[default]` et `deno` : un yt-dlp installé seul reçoit `HTTP Error 403` sur YouTube même depuis une IP résidentielle.
* Adresses acceptées : https uniquement, sites de la liste `UrlPolicy.ALLOWED_DOMAINS` (YouTube, SoundCloud, Bandcamp, Vimeo, Dailymotion, Twitch, Mixcloud, archive.org).

## Construire et tester

Sur le mini PC (par le lanceur à verrou, voir la skill `lancer-minecraft`) :

```
.\gradlew.bat build                       # compile + tests unitaires (DSP, stockage, paquets, analyse, adresses)
.\gradlew.bat runGameTestServer           # 8 GameTests (blocs, platine à deux moitiés, état serveur de la platine)
set DJ_E2E=1 && .\gradlew.bat test        # + essais réels yt-dlp / ffmpeg (réseau)
```

### Essais et films automatiques (client qui se pilote seul)

```
.\gradlew.bat runClient -Pdemo=computer [-Pfilm]   # bibliothèque, repères, renommer, ordre, suppression, ajout YouTube réel
.\gradlew.bat runClient -Pdemo=dj       [-Pfilm]   # platine : charge, lecture, SYNC, EQ, filtre, écho, boucle, repère, scratch, auto-mix
.\gradlew.bat runClient -Pdemo=world    [-Pfilm]   # un auditeur dans le monde : réseau, distance, portée, resynchronisation
.\gradlew.bat runClient -Pdemo=turntable           # plans 3D des blocs
```

Le client joue de vrais gestes (souris à vitesse humaine, glisser, touches), **vérifie** ce que dit le jeu (état client et serveur) et échoue à la première
vérification fausse. Avec `-Pfilm` il enregistre les images (`run/client/film`) et refait la bande son avec le même mixeur ;
`tools/assembler-film.ps1 -Nom <nom>` produit le MP4. Les morceaux de démonstration se fabriquent avec `tools/gen_demo_tracks.py`
(musique de synthèse). Ce code est dans le source set `devcontent` : il n'est **pas** dans le jar livré.

Modèles et textures : `tools/gen_turntable.py`, `tools/gen_computer.py` (Python + Pillow) regénèrent modèles JSON et PNG.

## Limites connues

* Pas de configuration serveur (limites fixes dans `Limits` : 30 sons/clé, 5 min, 16 Mo, 64 blocs).
* Pas de synchronisation de phase entre deux pistes : SYNC aligne le tempo (BPM), pas les temps.
* Le tempo détecté est une estimation (autocorrélation) ; sur de la musique non électronique il peut se tromper d'un octave.
* Le scratch est une approximation (vitesse suivie à la main, lissée) ; le son d'un scratch rapide dépend du débit de messages.
* Le mixage côté auditeurs n'a été essayé qu'avec un seul client (le client de démonstration) ; l'essai à deux joueurs reste à faire.

## Wiki

Le wiki (`wiki/index.html`, a ouvrir dans un navigateur, sans serveur) explique le mod page par page. Il est genere par `python tools/gen_wiki.py` a partir de vraies captures du jeu (`build/wiki-shots/<scenario>/`, produites par les scenarios `DemoClient`), des recettes du mod et des textes de `fr_fr.json`. Style repris du wiki Lost Island (maquette dans la BDC).
