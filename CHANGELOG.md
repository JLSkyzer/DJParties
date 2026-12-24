# Changelog DJParties

## 0.2.4 — 2026-12-24

- AutoDJ LIVE : gestes pendant les morceaux, et non uniquement à leur fin. Planification par phrases musicales, énergie analysée et repli rythmique si analyse absente.
- Boucles réelles, beat jumps, replay de cue calculé, roll, EQ break, gate, filtre, comb, flanger, echo, reverb et teaser sur la voie suivante lorsqu’elle est compatible. Retour aux réglages neutres entre les gestes et à l’arrêt manuel.
- Niveau des voies Pro ajusté, trim borné et limiteur existant ; master toujours réglable par l’opérateur. Les effets traitent le mix existant, sans séparation automatique de la voix.
- Aucun changement de format réseau (protocole 5) ; même JAR conseillé partout.
- Validation 0.2.4 : 88 JUnit réussis, 4 ignorés, zéro échec ; 24/24 GameTests ; set intégral de 13 min 40 s, cinq morceaux, 74 gestes réels observés (13 à 16 par piste), 12 types, sept boucles intra-morceau et deux de transition, quatre transitions. Deux vrais joueurs et MIDI matériel restent non validés.

## 0.2.3 — 2026-12-24

- AutoDJ Pro : sélection de piste par tempo, tonalité et énergie analysée ; préchargement et planification sur les temps.
- Fondu EQ, filtre, boucles bornées, echo out et effets selon la compatibilité des morceaux ; retour au contrôle manuel via SET STOP.
- Mode classique toujours disponible ; phase et prochaine piste affichées ; contrôle partagé et régie conservés.
- Protocole réseau 5 : installer le même JAR serveur et clients.
- Validation 0.2.3 : 85 JUnit réussis, 4 ignorés, zéro échec ; 24/24 GameTests ; set intégral de 12 min 24 s dans Minecraft, cinq morceaux, quatre transitions, deux boucles relâchées. Le MIDI matériel et deux vrais clients simultanés restent non vérifiés.

## 0.2.2 — 2026-12-24

- Platine collaborative : huit DJ autorisés, commandes synchronisées en direct, fusion par champ, acquittement des gestes et compteur de DJ.
- Fermeture du menu, accès via la régie et limitation de débit par opérateur ; casque individuel.
- Correction du double drop lors de la casse de la platine à deux blocs, y compris avec USB insérée.
- Protocole réseau 4 : même JAR 0.2.2 côté serveur et clients.
- Validation du 24 décembre : 77 JUnit réussis, 4 ignorés, zéro échec ; 23/23 GameTests Forge, dont les quatre cas de casse et la fusion de commandes. Démo client 0.2.2 réussie : réception d’une commande d’un second DJ simulé ; deux vrais clients simultanés restent à vérifier.

## 0.2.1 — 2026-12-23

- Nouvelle présentation de la platine : grands jogs, pads 4 × 2, contrôles et flux audio inchangés, deux voies mieux séparées.
- Régie : groupes de lumière avec couleur, intensité et état, boutons d'effets et scènes améliorés, repères et curseur de la timeline.
- Projection adaptable testée sur huit résolutions/échelles ; gestion de la fenêtre minimisée.
- Scénarios de démonstration isolables et coordonnées adaptées à l'interface.
- Wiki : nouvelle navigation, recherche hors ligne, sommaires, zoom, guide d'installation et nouvelles captures de platine/régie.
- Validation : 73 JUnit réussis, 4 E2E ignorés, 18/18 GameTests, deux démonstrations clients réelles. Deux vrais clients simultanés et MIDI physique non vérifiés.

## 0.2.0

Voir la section « DJParties Pro 0.2.0 » du README (fonctions audio, bibliothèque, sonorisation et show).
