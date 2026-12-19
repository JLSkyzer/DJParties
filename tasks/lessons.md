# Leçons : DJParties

Format : [date] | ce qui a mal tourné | cause | règle

- [2026-12-18] | Plantage aléatoire de la JVM (`jemalloc.dll`) pendant le décodage Ogg | `STBVorbis.stb_vorbis_decode_memory` rend un tampon alloué par le malloc de stb, libéré ensuite par `MemoryUtil.memFree` (jemalloc) | Décoder par `stb_vorbis_open_memory` + `get_samples_short_interleaved` + `close` ; ne jamais libérer avec `memFree` ce qu'une bibliothèque native a alloué.
- [2026-12-18] | Une vérification client lisait `null` pour l'entité de bloc du serveur | `Level.getBlockEntity` rend `null` depuis un autre fil que celui du serveur | Lire l'état serveur par `server.submit(...).join()`.
- [2026-12-18] | Fond bleu clair sous un bloc modélisé à la main | Bloc sans `noOcclusion()` : le bloc dessous cache sa face du haut | `noOcclusion()` sur tout bloc dont le modèle n'est pas un cube plein.
- [2026-12-18] | Une platine en étoile à 16 pointes au lieu d'un disque | L'union de carrés tournés d'un même demi-côté est une étoile (l'intersection est un polygone) | Disque = pile de bandes de largeurs décroissantes.
- [2026-12-18] | Texte du dessus lu à l'envers sur le bloc | UV du dessus : u vers +X, v vers +Z ; un joueur qui regarde le sud voit l'image tournée de 180° | Dessiner le plan tel que vu par le joueur, puis le tourner de 180°.
- [2026-12-18] | Essai chronométré qui échoue en mode rapide | Les pauses de l'essai sont raccourcies hors film, mais le son joue en temps réel | `realWait` (jamais raccourcie) pour tout ce qui dépend du temps réel.
- [2026-12-18] | Anciens blocs dans la scène de l'essai | `createFreshLevel("demo")` réutilise le dossier `saves/demo` existant | Supprimer le dossier du monde avant chaque passage.
- [2026-12-18] | `makeMockServerPlayerInLevel` fait planter une diffusion `PacketDistributor.NEAR` | Joueur factice sans canal réseau | Séparer la logique d'état (testable) de la diffusion ; tester avec des UUID.
- [2026-12-18] | La commande `-Commande` du lanceur n'accepte pas `$env:X=...` | Elle passe par cmd | Écrire `set "X=1" && .\gradlew.bat ...`.
- [2026-12-19] | `HTTP Error 403: Forbidden` au telechargement YouTube dans le relais Docker, alors que l'IP etait residentielle et que les infos passaient | yt-dlp installe par `pip install yt-dlp` seul : ni `yt-dlp-ejs` ni moteur JavaScript pour resoudre les defis de YouTube | Installer `yt-dlp[default]` et `deno` ; ne pas conclure « IP bloquee » avant d'avoir teste depuis la meme IP avec la meme installation.
