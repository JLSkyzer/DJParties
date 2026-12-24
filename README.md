# DJParties

Mod Forge 1.20.1 (47.4.x) : clé USB, ordinateur (téléchargement et gestion des sons) et platine de DJ à deux pistes.
Usage privé (serveur d'amis) : le téléchargement depuis YouTube et consorts n'est pas conforme à leurs conditions d'utilisation.

## Ce que fait le mod

| Objet | Rôle |
|---|---|
| **Clé USB** | Reçoit un identifiant unique au premier usage. Son contenu (30 sons, 5 min chacun) vit **côté serveur**, dans `<monde>/djparties/usb/<id>/`. |
| **Ordinateur** | Clic droit avec la clé pour l'insérer, clic droit pour ouvrir. Ajout par lien (yt-dlp + ffmpeg, **sans clé API**), renommer, supprimer, réordonner, forme d'onde, **8 repères par son** sauvegardés pour le joueur dans `<monde>/djparties/cues/<uuid>/`. |
| **Platine** | Deux demi-blocs. Même principe d'insertion. Interface 1920 x 1080 : deux plateaux (scratch à la souris), tempo ±16 %, 8 pads, boucles 1/2/4/8/16/32 temps, SYNC de phase, table de mixage (graves/médiums/aigus, filtre, écho, réverbération, flanger, faders, crossfader), AUTO-MIX et AutoSet autonome, bibliothèque de la clé (glisser-déposer), portée du son réglable (4 à 64 blocs). |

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
* **16 scènes** mémorisables (état des 8 groupes et des 5 effets), **arrêt d'urgence** (coupe et verrouille tous les effets).
* **Plusieurs opérateurs** en même temps : le serveur décide de tout et envoie l'état à chaque console ouverte (au plus 10 fois par seconde, et au moins une fois par seconde) ;
  le journal nomme celui qui a fait chaque changement. Droits : le propriétaire (ou un opérateur du serveur) gère ; il peut inviter des joueurs ou ouvrir à tous.
* **Sécurité** : les machines n'envoient que des particules et des sons ; elles ne posent, ne cassent et n'enflamment aucun bloc. Le lance-feu ne blesse les créatures que si
  `flameHurts = true` dans la config. Les effets repartent éteints après un redémarrage.
* **Limites connues** : le tempo vient du BPM, du pitch et de la grille de la piste dominante ;
  les machines ont leurs propres sons originaux ; validation dédiée à plusieurs vrais joueurs sur un serveur hébergé à compléter.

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
Le volume dépend de la distance du joueur aux enceintes liées (ou de la platine à défaut) et de la portée configurée. Jusqu’à huit DJ autorisés peuvent contrôler simultanément la même platine. Le casque reste propre à chaque DJ.

```
DJ ──MixUpdate──► serveur (valide : droits, delta par champ, pistes, bornes, cadence) ──MixSync──► DJ et auditeurs à portée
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
.\gradlew.bat runGameTestServer           # 18 GameTests (blocs, platine, régie, sonorisation et permissions)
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

* Les limites et quotas serveur sont configurables ; les transferts et les sessions audio restent bornés.
* SYNC aligne tempo et phase à partir du beatgrid estimé ; les morceaux irréguliers demandent une correction du premier temps et du BPM.
* Le tempo détecté est une estimation (autocorrélation) ; sur de la musique non électronique il peut se tromper d'un octave.
* Le scratch est une approximation (vitesse suivie à la main, lissée) ; le son d'un scratch rapide dépend du débit de messages.
* Le mixage côté auditeurs n'a été essayé qu'avec un seul client (le client de démonstration) ; l'essai à deux joueurs reste à faire.

## Wiki

[Consulter le wiki DJParties Pro](https://jlskyzer.github.io/DJParties/wiki/), ou ouvrir `wiki/index.html` hors ligne. Les onze pages comprennent un guide d'installation Forge/JAR, la recherche locale, les sommaires, le zoom des captures, et trois parcours débutants : premier mix, sonorisation et show. Les commandes et la compatibilité sont documentées pour 0.2.4 ; les captures antérieures de la platine, régie et ordinateur restent datées. Régénérer avec `python -B tools/gen_wiki.py` ; les images versionnées restent disponibles sans captures temporaires.

## DJParties Pro 0.2.4 - AutoDJ LIVE

- Le mode PRO anime les morceaux en cours toutes les quelques phrases : boucles 2 temps, beat jumps, cue replay, roll, gate, filtre, EQ, comb / phaser, flanger, espace et echo. Quand le prochain titre est compatible, le moteur peut le teaser par l’autre voie avant de revenir au morceau courant.
- Les événements s’appuient sur les véritables bandes analysées, la grille rythmique et un repli musical ; ils ne sont plus conditionnés seulement à un changement d’énergie exceptionnel. Les séquences bouclées sont bornées et les effets relâchés entre les gestes. Les traitements s’appliquent à l’audio du titre, pas à une piste de voix isolée.
- MODE AUTO garde le comportement classique ; MODE PRO + AUTO DJ PRO démarre le set LIVE. SET STOP rend la main. Le master reste sous contrôle de l’opérateur ; niveau de voie et trim Pro sont mieux équilibrés dans les limites du mixeur.
- Validation 0.2.4 : 88 JUnit réussis, 4 ignorés, zéro échec ; 24/24 GameTests ; set intégral de 13 min 40 s, cinq morceaux, 74 gestes réels observés (13 à 16 par piste), 12 types, sept boucles intra-morceau et deux de transition, quatre transitions. Deux vrais joueurs et MIDI matériel restent non validés.

## DJParties Pro 0.2.3 - AutoDJ Pro

- Choisir une playlist ou ALL TRACKS, cliquer MODE AUTO pour basculer en MODE PRO, puis AUTO DJ PRO. Le mode classique et MIX restent disponibles.
- Le serveur sélectionne une piste suivante compatible, analyse l’énergie et les repères rythmiques enregistrés, prépare le tempo et la phase, utilise EQ, trim, filtres, boucles et effets adaptés au passage. La régie reste sous le contrôle des opérateurs.
- SET STOP rend la main. Le choix reste heuristique : les grilles, BPM et tonalités estimés ne sont pas infaillibles. Les morceaux incompatibles privilégient une transition courte à l’écho plutôt qu’un SYNC forcé.
- **Protocole 5 :** même JAR 0.2.3 client/serveur.
- Validation 0.2.3 : 85 JUnit réussis, 4 ignorés, zéro échec ; 24/24 GameTests ; set intégral de 12 min 24 s dans Minecraft, cinq morceaux, quatre transitions, deux boucles relâchées. Le MIDI matériel et deux vrais clients simultanés restent non vérifiés.

## DJParties Pro 0.2.2 - platine collaborative

- Jusqu’à huit DJ autorisés sur la même platine, nombre de DJ affiché, commandes et lecture synchronisées par le serveur ; pré-écoute personnelle. Les gestes sur les réglages indépendants se combinent ; sur un même réglage, la dernière modification acceptée prévaut.
- Casser une des deux moitiés de la platine ne duplique plus l’objet ; la clé USB insérée est éjectée une seule fois. La casse créative et les outils inadaptés ne donnent pas de platine.
- **Protocole 4 :** installer le même JAR 0.2.2 sur le serveur et tous les clients.
- Validation du 24 décembre : 77 JUnit réussis, 4 ignorés, zéro échec ; 23/23 GameTests Forge, dont les quatre cas de casse et la fusion de commandes. Démo client 0.2.2 réussie : réception d’une commande d’un second DJ simulé ; deux vrais clients simultanés restent à vérifier.

## DJParties Pro 0.2.1 - consoles repensées

- Platine : deux plateaux dégagés, transport et pads agrandis en 4 × 2, état et temps au centre des jogs, mixeur plus lisible, bibliothèque et formes d'onde réorganisées.
- Régie : panneaux cohérents, 8 groupes avec voyant et état connecté/allumé, couleur, intensité en pourcentage, vitesse, 16 scènes et timeline graphique avec curseur et points de repère.
- Grille logique Full HD 1920 × 1080 conservant ses proportions selon la fenêtre ; aucun changement de protocole réseau ni de traitement audio.
- Validation du 23 décembre 2026 : 73 tests unitaires réussis, 4 tests E2E ignorés, 18/18 GameTests ; deux scénarios clients Forge réels, platine et régie (56 appareils dont 4 enceintes). Les tests à deux vrais clients simultanés et MIDI physique restent à effectuer.

## DJParties Pro 0.2.0 — nouvelle génération

- Synchronisation de phase (beatgrid estimé, ajustable depuis l’ordinateur), quantification, Key Lock WSOLA, 8 repères rétrocompatibles, pads Jump/Roll/Sampler et Slip, mode CDJ, gain TRIM pré-fader, casque indépendant, quatre FX supplémentaires. Les samples sont synthétisés, pas de clips tiers inclus.
- Bibliothèque : recherche et tri, playlists personnelles par USB, favoris (playlist Favorites), métadonnées éditables, tonalité estimée, RMS dBFS (pas LUFS), waveform trois bandes. Les anciens fichiers restent lisibles ; réimporter une piste pour produire les bandes et analyser la tonalité. Import local opérateur : déposer un fichier dans `<jeu>/djparties/imports/`, saisir `local:nom.mp3` dans l’ordinateur. MP3, WAV, FLAC, OGG, M4A, AAC. Aucun chemin arbitraire.
- AutoSet autonome : sélectionner une playlist ou tous les morceaux, `SET AUTO`, durée 4/8/16 s. Le serveur précharge l’autre voie et enchaîne le mix jusqu’à la fin, même écran fermé. `SET STOP` rend le contrôle manuel. `MIX` garde le fondu ponctuel.
- Sono : lier la platine et les blocs enceinte, subwoofer, retour DJ et line array à la même régie au moyen de la télécommande. Le premier DJ lié est la source. Clic main vide : volume ; Maj-clic : portée. Atténuation, direction, panoramique et filtrage basses calculés côté auditeur. Sans enceinte, comportement historique. Les enceintes doivent être chargées dans le monde.
- Régie : 16 scènes avec pages, noms et styles ; mode SHOW pour poser des cues de rappel d’une scène sur le morceau courant, temps en secondes ou position présente. ARM déclenche les cues ; arrêt d’urgence désarme immédiatement. Couleur, intensité, vitesse de projecteur et modes LOW/MID/HI réagissant aux bandes analysées ; laser et panneau LED (visualiseur de niveau). Le show ne se réarme jamais au redémarrage.
- MIDI optionnel : bouton MIDI dans la bibliothèque de platine ; cliquer pour choisir une entrée, jusqu’à OFF. Mapping configurable dans `djparties-midi.properties` (canaux 1/2 = A/B), jamais activé automatiquement. La validation matérielle reste à faire.
- Serveur : quota par clé, téléchargement autorisable ou réservé aux opérateurs, droits de la régie appliqués à la platine reliée, transferts audio bornés globalement, lecture disque asynchrone, tampon audio 1024 frames et corrections progressives d’horloge. Les nouveaux paquets (protocole 3) nécessitent la même version du mod chez serveur et clients.
- Démo club (privée uniquement) : `runClient -Pdemo=dj -Pfilm -Pclub` ou `-Pdemo=stage -Pfilm -Pclub` avec fichiers musicaux de test dans `build/demo-tracks`. Aucun morceau incorporé au JAR. Sources des extraits : [Sweet On Me – kontraamusic (CC0)](https://freesound.org/people/kontraamusic/sounds/788784/) ; [Colors – kontraamusic (CC BY-NC 4.0)](https://freesound.org/people/kontraamusic/sounds/802410/). Extraits publics convertis en OGG et répétés pour les tests, puis mixés dans le jeu. Licence : https://creativecommons.org/licenses/by-nc/4.0/.
- Zones audio : dans la liste des appareils de régie, assigner les platines et enceintes au même numéro ZONE (1–8). Une zone choisit la première platine joignable. L'acoustique locale tient compte des murs et estime la réverbération de la pièce ; `djparties-client.toml` permet de limiter le volume local et les effets animés. Le serveur peut couper les stroboscopes rapides. L'historique des pistes est exporté en CSV dans `<monde>/djparties/history.csv`. Les cinq effets de scène utilisent des sons originaux générés par `tools/gen_stage_fx.py`. Le mode LOOP FX expose IN/OUT, demi/double, sortie/décalage, timing FX et écho.

- Raccourcis DJ reconfigurables par `djparties-keybindings.properties` (codes GLFW) : espace lecture active, Q/E lecture A/B, A/D SYNC A/B, U/I CUE A/B, B frein, 1–8 pads et Maj pour B. Vue waveforms superposées, frein réglable et transitions AutoSet sur la phrase musicale.
