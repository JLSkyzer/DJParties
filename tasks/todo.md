# DJParties : suivi

Forge 1.20.1 (47.4.23), java fr.killian.djparties. Usage privé. Audio : chaque client mixe localement (OpenAL), le serveur envoie les .ogg.
Build/tests : toujours par le lanceur (`-Build`, `-Machine minipc`), voir skill lancer-minecraft.

- [x] 1. Squelette Forge : clé USB, blocs, recettes, onglet créatif, GameTests
- [x] 2. Stockage serveur des clés et des balises (UsbLibrary, CueStore, tests unitaires)
- [x] 3. Téléchargement yt-dlp + ffmpeg (Ogg, 5 min max, forme d'onde, BPM), essai réel OK
- [x] 4. Ordinateur : menu, réseau, GUI 1920x1080 (police TTF), ajout par lien, renommer/supprimer/ordre, balises
- [x] 5. Modèles 3D : platine à deux demi-blocs, ordinateur (+ clé enfichée), textures générées par script
- [x] 6. Moteur audio : DSP testé (EQ, filtre, écho, réverb, flanger, boucle, scratch, frein), sessions OpenAL, synchro serveur, auditeurs
- [x] 7. GUI de la platine 1920x1080
- [x] 8. SYNC (tempo), AUTO-MIX, tests autonomes (client piloté), 3 films

## Lot du 19/12
- [x] Config serveur (sons par clé, durée max) ; barre de progression réelle ; relais de téléchargement (Docker, Caddy)
- [x] Régie validée par Killian : 7 modèles, liaison sans fil (télécommande, rack, portée), console 1920x1080 temps réel multi-opérateurs, effets, 8 groupes de lumières, tempo de la platine, 4 scènes, arrêt d'urgence, droits
- [x] Simply Light (MIT) intégré : 40 blocs, 76 recettes ; stroboscope, projecteur, boule à facettes, sol lumineux
- [x] Pré-écoute au casque
- [ ] Non fait / à décider : essai à plusieurs vrais joueurs ; sons propres aux machines ; recalage du tempo sur le premier temps ; synchro de phase du SYNC

## Reste à faire / à valider par Killian
- [ ] Valider les films (`C:\Users\killi\Videos\DJParties`) : ergonomie, look, son
- [ ] Essai à deux joueurs réels (dédié + 2 clients) : seul le cas « un client » est automatisé
- [ ] Écoute sur un vrai périphérique audio (le mini PC n'en a pas : le mixeur y tourne en mode silencieux, le son des films est refait hors ligne par le même mixeur)
- [ ] Configuration serveur (limites, liste de sites, désactivation du téléchargement)
- [ ] Phase des temps (beat grid) pour un SYNC complet
- [ ] Remote git : aucun, rien n'est poussé
