#!/usr/bin/env python3
"""Genere le wiki de DJParties (dossier wiki/) dans le style du wiki Lost Island (maquette validee, voir la BDC).

    python tools/gen_wiki.py

Entrees : build/wiki-shots/<scenario>/*.png (vraies captures du jeu, produites par `runClient -Pdemo=<scenario>`),
          src/main/resources/data/djparties/recipes/*.json (les recettes sont LUES, jamais recopiees),
          wiki/img/objets/*.png (icones vanilla, extraites du jar du jeu), wiki/style.css.
Sortie : wiki/*.html, wiki/img/*.jpg, index de recherche JS local. Aucun serveur requis.
Rien n'est invente : chaque image est une capture, chaque recette vient du code, les messages d'erreur viennent de fr_fr.json.
"""
import html
import json
import pathlib
import re
from PIL import Image
from wiki_layout import render_page, index_sections, save_search, icon

ROOT = pathlib.Path(__file__).resolve().parent.parent
SHOTS = ROOT / "build/wiki-shots"
WIKI = ROOT / "wiki"
IMG = WIKI / "img"
RECIPES = ROOT / "src/main/resources/data/djparties/recipes"
LANG = json.loads((ROOT / "src/main/resources/assets/djparties/lang/fr_fr.json").read_text(encoding="utf-8"))
IMG.mkdir(parents=True, exist_ok=True)
VERSION = re.search(r"^mod_version=(.+)$", (ROOT / "gradle.properties").read_text(encoding="utf-8"), re.M).group(1).strip()
# Keep historical photos labelled until a matching UI capture has actually been verified.
DJ_CAPTURE_VERSION = "0.2.2"
STAGE_CAPTURE_VERSION = "0.2.1"
CAPTURE_VERSION = "platine " + DJ_CAPTURE_VERSION + " ; régie " + STAGE_CAPTURE_VERSION + " ; ordinateur 0.2.0 (interface inchangée)"
DJ_CAPTURES = {"t-deck","d-platine","d-transition","d-boucle","d-mixeur","d-controls-a","d-fader-detail","d-loaded","d-automix","d-scratch","d-collab"}
STAGE_CAPTURES = {"t-console","g-vide","g-marche","g-urgence","g-liste","g-scenes","g-acces","g-show","s-scene","s-machines","s-sol","s-boule","g-scene-controls","g-timeline-detail","g-group-detail","g-effects-detail","s-console-front"}
COMPUTER_CAPTURES = {"c-biblio","c-reperes","c-ecoute"}

def capture_version(name):
    if name in DJ_CAPTURES: return DJ_CAPTURE_VERSION
    if name in STAGE_CAPTURES: return STAGE_CAPTURE_VERSION
    if name in COMPUTER_CAPTURES: return "0.2.0"
    return "historique, antérieure à 0.2.0"

def capture_meta(name):
    return f'<span class="capture-meta">Capture {e(capture_version(name))}</span>'
e = html.escape


def L(key, *args):
    """Texte exact du jeu (fr_fr.json)."""
    s = LANG[key]
    for a in args:
        s = s.replace("%s", str(a), 1)
    return s


# ---------------------------------------------------------------------------------------------- images
_images = {}


def shot(name, scenario, file, crop=None, width=1600, quality=86):
    """Convertit une capture en JPG dans wiki/img et memorise sa taille utile (apres recadrage)."""
    source = SHOTS / scenario / f"{file}.png"
    if not source.exists():
        # Checked-in actual game screenshots remain usable in a clean checkout.
        saved = IMG / f"{name}.jpg"
        if not saved.exists():
            raise FileNotFoundError(f"Missing capture {source} and fallback {saved}")
        _images[name] = crop or (0, 0, 1920, 1080)
        return name
    im = Image.open(source).convert("RGB")
    if crop:
        im = im.crop(crop)
    else:
        crop = (0, 0, im.width, im.height)
    if im.width > width:
        im = im.resize((width, round(im.height * width / im.width)), Image.LANCZOS)
    im.save(IMG / f"{name}.jpg", quality=quality, optimize=True)
    _images[name] = crop
    return name


def bbox_crop(scenario, file, pad=0.45):
    """Cadre serre sur l'objet du centre d'une capture 3D (ni herbe, ni ciel)."""
    source = SHOTS / scenario / f"{file}.png"
    if not source.exists():
        return None
    im = Image.open(source).convert("RGB")
    W, H = im.size
    px = im.load()
    xs, ys = [], []
    for y in range(int(H * 0.12), int(H * 0.75), 3):
        for x in range(int(W * 0.30), int(W * 0.70), 3):
            r, g, b = px[x, y]
            if not (g > r + 8 and g > b + 15) and not (b > 170 and b > r):
                xs.append(x)
                ys.append(y)
    x0, x1, y0, y1 = min(xs), max(xs), min(ys), max(ys)
    cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
    half = max(x1 - x0, (y1 - y0) * 4 / 3) * (0.5 + pad / 2)
    bw, bh = int(half * 2), int(half * 2 * 3 / 4)
    X0 = int(max(0, min(W - bw, cx - bw / 2)))
    Y0 = int(max(0, min(H - bh, cy - bh / 2)))
    return (X0, Y0, X0 + bw, Y0 + bh)


def image_dims(path):
    with Image.open(WIKI / path) as im:
        return im.size


def img_path(path, alt, cls="", lazy=True):
    w, h = image_dims(path)
    return f'<img src="{e(path)}" width="{w}" height="{h}" alt="{e(alt)}"' + (f' class="{e(cls)}"' if cls else '') + (' loading="lazy"' if lazy else '') + ' decoding="async">'


def src_img(name, alt, cls=""):
    return img_path(f"img/{name}.jpg", alt, cls)


def zoom(name, alt, pins="", gui=False):
    path=f"img/{name}.jpg"
    cls="zoom-link hero" + (" gui" if gui else "")
    return f'<a class="{cls}" href="{path}" data-zoom aria-label="Agrandir : {e(alt)}">{src_img(name, alt)}{pins}<span class="zoom-tag">{icon("expand")} Agrandir</span></a>'


def hero(name, alt, markers, legend, small=False):
    """Image annotée : coordonnées calculées à partir de la capture d'origine."""
    x0, y0, x1, y1 = _images[name]
    w, h = x1-x0, y1-y0
    assert len(markers)==len(legend)
    assert all(x0<=mx<=x1 and y0<=my<=y1 for mx,my in markers), name
    pins = "".join(f'<span class="rep" style="left:{(mx-x0)/w*100:.2f}%;top:{(my-y0)/h*100:.2f}%" aria-hidden="true">{i+1}</span>' for i,(mx,my) in enumerate(markers))
    items = "".join(f'<li><span class="n">{i+1}</span><span>{t}</span></li>' for i,t in enumerate(legend))
    return f'<div class="annotated">{capture_meta(name)}{zoom(name,alt,pins,small)}<ol class="legende">{items}</ol></div>'


def figure(name, alt, caption):
    return f'<figure>{zoom(name,alt)}<figcaption>{caption}<br>{capture_meta(name)}</figcaption></figure>'


def detail(name, scenario, file, fallback, crop, width=1200):
    """Crop a real source capture; if raw PNG is absent, use versioned full-view JPEG."""
    source=SHOTS/scenario/f"{file}.png"
    if source.exists():
        return shot(name,scenario,file,crop=crop,width=width)
    if (IMG/f"{name}.jpg").exists():
        _images[name]=crop
        return name
    with Image.open(IMG/f"{fallback}.jpg") as original:
        im=original.convert("RGB")
    sx,sy=im.width/1920,im.height/1080
    x0,y0,x1,y1=crop
    im=im.crop(tuple(round(v*(sx if i%2==0 else sy)) for i,v in enumerate(crop)))
    if im.width>width: im=im.resize((width,round(im.height*width/im.width)),Image.LANCZOS)
    im.save(IMG/f"{name}.jpg",quality=90,optimize=True)
    _images[name]=crop
    return name


# ---------------------------------------------------------------------------------------------- recettes
FR = {"iron_ingot": "Lingot de fer", "redstone": "Redstone", "comparator": "Comparateur", "ender_pearl": "Perle de l'Ender", "coal": "Charbon",
      "furnace": "Four", "flint": "Silex", "gunpowder": "Poudre à canon", "dispenser": "Distributeur", "water_bucket": "Seau d'eau",
      "fire_charge": "Boule de feu", "paper": "Papier", "redstone_lamp": "Lampe de redstone", "amethyst_shard": "Éclat d'améthyste",
      "quartz_block": "Bloc de quartz", "glass_pane": "Vitre", "gold_nugget": "Pépite d'or", "quartz": "Quartz", "diamond": "Diamant",
      "note_block": "Bloc musical", "jukebox": "Jukebox", "black_wool": "Laine noire", "iron_block": "Bloc de fer", "copper_ingot": "Lingot de cuivre", "gold_ingot": "Lingot d’or", "emerald": "Émeraude", "glowstone": "Pierre lumineuse"}


def recipe(rid, result_name, result_img=None, result_icon=None):
    data = json.loads((RECIPES / f"{rid}.json").read_text(encoding="utf-8"))
    key = {k: v["item"].split(":")[1] for k, v in data["key"].items()}
    rows = [r.ljust(3) for r in data["pattern"]]
    cells = []
    for r in rows:
        for c in r:
            if c == " ":
                cells.append('<div class="case"></div>')
            else:
                it = key[c]
                cells.append(f'<div class="case" title="{e(FR[it])}">{img_path(f"img/objets/{it}.png", FR[it], "px")}</div>')
    used = []
    for k in "".join(rows):
        if k != " " and key[k] not in used:
            used.append(key[k])
    ingr = "".join(f'<span>{img_path(f"img/objets/{u}.png", "", "px")}{e(FR[u])}</span>' for u in used)
    count = data["result"].get("count", 1)
    if result_img:
        res = src_img(result_img, result_name, "r")
    elif result_icon:
        res = img_path(result_icon, result_name, "r px")
    else:
        res = ""
    return (f'<div class="card recette-card"><h3>{e(result_name)} · recette</h3><div class="recette"><div class="grille">{"".join(cells)}</div><span class="fleche">→</span>'
            f'<div class="resultat">{res}<b>{e(result_name)}{f" ×{count}" if count > 1 else ""}</b></div></div>'
            f'<div class="ingr">{ingr}</div><p class="note">Fabrication à l’établi, forme libre dans la grille ci-dessus : les cases doivent être placées comme sur l’image.</p>{capture_meta(result_img) if result_img else ""}</div>')


# ---------------------------------------------------------------------------------------------- pages
def chips(*pairs):
    return '<div class="chips">' + "".join(f'<div class="chip"><small>{e(a)}</small><b>{e(b)}</b></div>' for a, b in pairs) + '</div>'


def etape(n, titre, contenu):
    return f'<section class="etape" id="e{n}"><h2><span class="num">{n}</span>{e(titre)}</h2>{contenu}</section>'


def frise(items):
    return '<nav class="frise" aria-label="Les étapes">' + "".join(f'<a href="#e{i+1}"><i>{i+1:02d}</i><b>{e(t)}</b></a>' for i,(_,t) in enumerate(items)) + '</nav>'


def bloque(rows):
    """« Si ça bloque » : le message exact du jeu dans un encadré noir, la cause dessous."""
    out = "".join(f'<div class="pb"><div class="msg">{e(msg)}</div><div>{cause}</div></div>' for msg, cause in rows)
    return f'<section class="etape"><h2>Si ça bloque</h2><div class="bloque">{out}</div></section>'


def ensuite(slug, titre, sous):
    return f'<a class="ensuite" href="{slug}.html"><span><small>{e(sous)}</small><strong>{e(titre)}</strong></span><strong>→</strong></a>'


def staff(titre, contenu):
    return f'<details class="pourquoi"><summary>{e(titre)}</summary><div class="corps">{contenu}</div></details>'


def head(ariane, titre, chapeau):
    assert len(chapeau) <= 160, (titre, len(chapeau))
    return f'<div class="sec chapter-head"><div class="ariane">{ariane}</div><h1>{e(titre)}</h1><p class="chapeau">{chapeau}</p></div>'


def build():
    import shutil
    for icon in ("usb_stick", "link_remote"):   # icones du mod (16 x 16), copiees pour que le wiki soit autonome
        shutil.copyfile(ROOT / f"src/main/resources/assets/djparties/textures/item/{icon}.png", IMG / "objets" / f"{icon}.png")
    # ---- images (captures reelles) ----
    shot("c-biblio", "preview", "preview_1_choisi")
    shot("t-console", "stage", "stage_3_console_en_marche", crop=(40, 100, 1100, 530))
    shot("t-deck", "dj", "dj_3_deux_pistes", crop=(0, 90, 1000, 760))
    shot("c-reperes", "preview", "preview_3_pause")
    shot("c-progress", "computer", "computer_4_progress", crop=(1120, 100, 1900, 420))
    shot("c-ecoute", "preview", "preview_2_ecoute", crop=(30, 806, 1890, 1062))
    shot("c-ajoute", "computer", "computer_5_added", crop=(1120, 100, 1900, 420))
    shot("d-platine", "dj", "dj_3_deux_pistes")
    shot("d-transition", "dj", "dj_4_transition")
    shot("d-loaded", "dj", "dj_2_charge")
    shot("d-collab", "dj", "dj_collaboratif")
    shot("d-automix", "dj", "dj_7_automix", crop=(700, 100, 1220, 770), width=1000)
    shot("d-scratch", "dj", "dj_6_scratch", crop=(1400, 320, 1745, 632), width=900)
    shot("d-boucle", "dj", "dj_5_boucle", crop=(1240, 100, 1890, 760))
    shot("d-mixeur", "dj", "dj_3_deux_pistes", crop=(700, 100, 1220, 760))
    shot("o-platine", "turntable", "turntable_dj", crop=bbox_crop("turntable", "turntable_dj", 0.5), width=900)
    shot("o-ordi", "turntable", "turntable_ordinateurs", crop=bbox_crop("turntable", "turntable_ordinateurs", 0.6), width=900)
    shot("r-console", "regie", "regie_3_console_gauche", crop=bbox_crop("regie", "regie_3_console_gauche", 0.9))
    shot("r-rack", "regie", "regie_7_rack", crop=bbox_crop("regie", "regie_7_rack", 0.9))
    shot("g-vide", "stage", "stage_2_console_vide")
    shot("g-marche", "stage", "stage_3_console_en_marche")
    shot("g-urgence", "stage", "stage_4_arret_urgence")
    shot("g-liste", "stage", "stage_3_console_en_marche", crop=(1140, 110, 1880, 670))
    shot("g-scenes", "stage", "stage_5_scene_rappelee", crop=(40, 905, 1100, 1020))
    shot("g-show", "stage", "stage_show_timeline")
    shot("g-group-detail", "stage", "stage_3_console_en_marche", crop=(40, 435, 1100, 905), width=1200)
    shot("g-effects-detail", "stage", "stage_3_console_en_marche", crop=(40, 100, 1100, 416), width=1200)
    shot("s-console-front", "stage", "stage_1b_devant_la_console", crop=(80, 60, 1840, 1000), width=1600)
    detail("d-controls-a", "dj", "dj_3_deux_pistes", "d-platine", (30, 330, 680, 760))
    detail("d-fader-detail", "dj", "dj_3_deux_pistes", "d-platine", (700, 540, 1220, 760))
    detail("g-scene-controls", "stage", "stage_5_scene_rappelee", "g-marche", (40, 905, 1100, 1020))
    detail("g-timeline-detail", "stage", "stage_show_timeline", "g-show", (1140, 110, 1880, 425))
    shot("g-acces", "stage", "stage_3_console_en_marche", crop=(1140, 870, 1880, 1020))
    shot("s-scene", "stage", "stage_6b_scene_large")
    shot("s-machines", "stage", "stage_7b_machines")
    shot("s-sol", "stage", "stage_8b_sol_et_boule")
    # 0.2.1 stage_9_projecteurs is an unusable dark camera angle. Retain the
    # authentic historical illustration until a valid close-up is available.
    shot("s-projo", "historique", "projecteurs_valides")
    shot("s-boule", "stage", "stage_9b_boule")
    shot("l-rangee", "lights", "lights_1_nuit_rangee1")
    shot("l-rangee3", "lights", "lights_2_nuit_rangee3")
    shot("l-gauche", "lights", "lights_3_gauche")
    machines = {"smoke_machine": ("fumee", "Machine à fumée"), "spark_machine": ("spark", "Machine à spark"), "water_cannon": ("eau", "Lance-eau"),
                "flame_thrower": ("feu", "Lance-feu"), "confetti_cannon": ("confettis", "Lance-confettis")}
    for rid, (n, _) in machines.items():
        shot(f"m-{n}", "regie", f"regie_8_{n}_face", crop=bbox_crop("regie", f"regie_8_{n}_face"), width=900)

    pages = {}

    # ================================================================== AJOUTER UN SON
    corps = head('<a href="index.html">Accueil</a> › Ajouter un son', "Ajouter un son", "Tu colles un lien, le serveur télécharge l’audio et le range sur ta clé USB. La clé fait le lien entre ordinateur et platine.")
    corps += chips(("Fabrique", "établi"), ("Pose", "un ordinateur"), ("Utilise", "tout joueur avec la clé"), ("Limite", "30 sons, 5 min (réglable)"))
    corps += hero("c-biblio", "Bibliothèque de l’ordinateur Pro 0.2.0", [(1370,32),(160,215),(465,135),(1020,220),(1580,245),(1800,495),(1450,730),(1500,775),(1700,840),(212,1015)],
                  ["Clé USB et nombre de pistes ; le bouton à droite éjecte la clé.", "Liste des morceaux : sélectionner un son pour afficher sa fiche.", "Search, ordre, filtre de playlist.", "Monter, descendre, renommer et supprimer.", "Ajouter un lien autorisé, ou import local par un opérateur.", "META : artiste et genre.", "Beatgrid, BPM ajustable, tonalité estimée et RMS ; FIRST BEAT après sélection.", "Nom de playlist, + LIST ou - LIST.", "Écouter : pré-écoute privée.", "Huit repères enregistrés : SET pose, X efface."], small=True)
    corps += frise([("o-ordi", "Fabriquer"), ("c-biblio", "Insérer la clé"), ("c-progress", "Ajouter un lien"), ("c-reperes", "Poser des repères")])
    corps += etape(1, "Fabriquer", '<div class="row">'
                   + recipe("usb_stick", "Clé USB", result_icon="img/objets/usb_stick.png")
                   + recipe("computer", "Ordinateur", result_img="o-ordi") + '</div>'
                   + '<p class="texte">Une clé neuve est « vierge » : elle prend son numéro la première fois que tu l’insères. Ce numéro désigne la bibliothèque, rangée sur le serveur : changer de machine ne change rien.</p>')
    corps += etape(2, "Insérer la clé", '<p class="texte">Pose l’ordinateur. <b>Clic droit avec la clé en main</b> : elle entre dans l’ordinateur. Ensuite, un clic droit à main nue ouvre l’écran.</p>'
                   f'<p class="note">Sans clé, le jeu te dit : « {e(L("djparties.computer.no_usb"))} »</p>')
    corps += etape(3, "Ajouter un lien", '<div class="row"><div class="card"><p class="texte">Colle le lien, clique <b>Ajouter</b>. L’écran suit le travail du serveur, étape par étape, avec une barre de progression :</p>'
                   '<p class="texte">' + " · ".join(e(L(k).rstrip(".")) for k in ("djparties.stage.checking", "djparties.stage.downloading", "djparties.stage.converting", "djparties.stage.analyzing", "djparties.stage.done"))
                   + '.</p><p class="note">Un seul téléchargement à la fois, par joueur. Seul l’audio est gardé.</p></div>'
                   + '</div><div class="row">' + figure("c-progress", "Barre de progression du téléchargement", "Capture historique : la barre avance avec le serveur pendant la conversion.")
                   + figure("c-ajoute", "Son ajouté", "Capture historique : « Son ajouté ! », le son apparaît dans la bibliothèque.") + '</div>')
    corps += etape(4, "Poser des repères", '<p class="texte">Un repère est un point du morceau (le drop, le refrain) où tu pourras sauter d’un clic à la platine. Il y en a huit par son. Ils sont à toi : ce que tu poses ne change rien pour les autres joueurs.</p>'
                   + figure("c-reperes", "Forme d’onde et huit repères 0.2.0", "Vraie capture de la version 0.2.0. Sélectionne un morceau, clique sur la forme d’onde et sur SET à côté du repère souhaité. Le repère 1 a été déplacé sur la position écoutée.")
                   + '<div class="sec">' + figure("c-ecoute", "Écoute d'un son sur l'ordinateur", "Pendant l’écoute, la ligne ambre avance avec le son ; la ligne blanche reste là où tu as visé.")
                   + '</div><div class="card"><h3>Écouter pour choisir</h3><ul class="legende">'
                   '<li><span class="n">▶</span><span><b>Écouter</b> (ou <kbd>Espace</kbd>) joue le son à partir du point visé, sinon du début. Le son sort chez toi seulement, au volume « Jukebox / blocs musicaux » du jeu. La première fois, il faut un instant : le bouton affiche « Chargement… ».</span></li>'
                   '<li><span class="n">↔</span><span>Clique sur la forme d’onde pendant l’écoute : le son saute à cet endroit.</span></li>'
                   '<li><span class="n">1</span><span>« SET » (ou les touches <kbd>1</kbd> à <kbd>8</kbd>) pose le repère <b>sur ce que tu entends à l’instant</b>, sans arrêter le son.</span></li>'
                   '<li><span class="n">❚❚</span><span><b>Pause</b> : le point visé reste là où tu t’es arrêté.</span></li></ul></div>')
    corps += bloque([(L("djparties.error.tool_missing"), "Le serveur n’a pas ffmpeg ou son relais de téléchargement ne répond pas. C’est l’hôte qui règle ça : voir <a href='serveur.html'>Pour l’hôte</a>."),
                     (L("djparties.error.download_failed"), "Le site a refusé, ou le lien n’est pas une vidéo ou une piste. Essaie un autre lien ; si tout échoue, préviens l’hôte."),
                     (L("djparties.error.too_long"), "Le son est plus long que le maximum du serveur (5 minutes par défaut)."),
                     (L("djparties.error.library_full"), "La clé a atteint son maximum de sons. Supprime-en un (✕) ou demande à l’hôte d’augmenter la limite."),
                     (L("djparties.error.busy"), "Attends la fin du téléchargement en cours avant d’en lancer un autre."),
                     (L("djparties.error.bad_url"), "Le lien doit commencer par https://."),
                     (L("djparties.error.no_duration"), "Un direct n’a pas de durée : il ne peut pas être ajouté."),
                     (L("djparties.computer.preview.error"), "Le son n’a pas pu être lu chez toi (fichier abîmé). Supprime-le de la clé (✕) et ajoute-le de nouveau.")])
    corps += ensuite("platine", "Mixer sur la platine", "Ensuite")
    pages["ajouter-un-son"] = ("Ajouter un son", corps, True)

    # ================================================================== PLATINE
    corps = head('<a href="index.html">Accueil</a> › Mixer', "Mixer sur la platine", "Deux pistes, un crossfader, des effets. Les joueurs à portée entendent ton mix, calculé chez chacun d’eux.")
    corps += chips(("Fabrique", "établi"), ("Pose", "2 blocs"), ("Utilise", "jusqu’à 8 DJ"), ("Entendu", "4 à 64 blocs"))
    corps += hero("d-platine", "Écran de la platine : deux pistes et la table de mixage", [(750,57),(1156,40),(1437,57),(104,383),(360,475),(616,475),(780,230),(960,735),(155,987),(582,731)],
                  ["La portée du son (SOUND RANGE, 4 à 64 blocs, 24 par défaut). Plein volume à moins de 3 blocs, puis le son baisse jusqu’à la limite.",
                   "DUAL superpose les formes d’onde pour comparer les pulsations.",
                   "MASTER VOLUME : volume général de la platine, distinct des faders de chaque voie.",
                   "Lecture / pause. La barre d’espace fait pareil pour la piste du côté du crossfader.",
                   "Le plateau : glisse dessus pour « scratcher », comme sur un vrai disque.",
                   "Le fader de tempo : ±16 %. SYNC règle le tempo ; avec Q ON et la piste de référence en lecture, il cale aussi la phase si le tempo est compatible. Boucle : 1 à 32 temps.",
                   "Égaliseur (aigus, médiums, graves), filtre, écho, réverb et flanger, voie par voie.",
                   "Le crossfader passe d’une piste à l’autre. MIX fait un fondu ponctuel de 8 secondes ; SET AUTO joue une liste entière. MODE PRO puis AUTO DJ PRO active la planification et les effets avancés.",
                   "Ta bibliothèque : Deck A ou Deck B (Piste A/B selon la langue) charge un son, ou glisse la carte sur le plateau.",
                   "Huit pads en deux rangées de quatre : repères et modes de performance."], small=True)
    corps += frise([("o-platine", "Poser et insérer"), ("d-platine", "Charger"), ("d-boucle", "Jouer"), ("d-mixeur", "Mixer")])
    corps += etape(1, "Fabriquer et poser", recipe("turntable", "Platine de DJ", result_img="o-platine") +
                   '<p class="texte">Elle fait <b>deux blocs</b> côte à côte : le deuxième apparaît à ta droite. Casser l’un retire l’autre ; une seule platine est récupérée avec l’outil adapté en survie, et la clé USB insérée est éjectée une seule fois. Comme pour l’ordinateur, <b>clic droit avec la clé</b> pour l’insérer, puis clic droit pour ouvrir l’écran.</p>'
                   f'<p class="note">Jusqu’à huit DJ autorisés : ouvre simplement la même platine avec un autre joueur. Le compteur indique combien de DJ la contrôlent. Les droits de la régie liée s’appliquent. Les sons ne se posent pas ici : ajoute-les d’abord depuis <a href="ajouter-un-son.html">l’ordinateur</a>.</p>')
    corps += etape(2, "Charger deux pistes", '<p class="texte">En bas, ta bibliothèque. Clique <b>Deck A</b> ou <b>Deck B</b> (Piste A/B selon la langue) sous un son, ou glisse sa carte sur un plateau. Une carte chargée porte le badge A ou B ; READY indique que la piste est prête.</p>' + figure("d-loaded", "Deux pistes chargées et prêtes", "Les deux fichiers sont chargés, à 126,4 et 113,1 BPM. READY s’affiche avant la lecture ; PLAY est disponible."))
    corps += etape(3, "Jouer, boucler, sauter", '<div class="row">' + figure("d-boucle", "Une piste avec ses repères et sa boucle", "Huit pads sous chaque plateau, en 4 × 2 (ici HOT CUE). LOOP répète 1, 2, 4, 8, 16 ou 32 temps ; la capture montre 4 temps actifs sur B.")
                   + '<div class="card"><h3>Les gestes</h3><ul class="legende"><li><span class="n">▶</span><span>Lecture : le gros bouton, ou <kbd>Espace</kbd>.</span></li>'
                   '<li><span class="n">1</span><span>Repères 1 à 8 : un clic saute au point posé en mode HOT CUE.</span></li>'
                   '<li><span class="n">↻</span><span>Boucle : 1, 2, 4, 8, 16 ou 32 temps ; reclique la longueur active pour quitter.</span></li>'
                   '<li><span class="n">⇄</span><span>SYNC cale le tempo ; avec Q ON, référence en lecture et tempo compatible, il cale la phase. Une grille incorrecte nécessite une correction du premier temps.</span></li></ul></div></div>')
    corps += etape(4, "Mixer", '<div class="row">' + figure("d-mixeur", "La table de mixage", "Une voie par piste : égaliseur, filtre, effets, fader de voie et vu-mètre.")
                   + '<div class="card"><h3>CASQUE : écouter sans que les autres entendent</h3><p class="texte">Le bouton <b>CUE (CASQUE)</b>, en haut de chaque voie, te fait entendre cette voie seule, en pré-écoute avant le fader de voie ; HP règle son niveau et CUE/MIX dose écoute privée et mix principal. Les auditeurs n’entendent rien de différent. Il se relâche quand tu fermes l’écran.</p>'
                   '<p class="texte">Le volume suit le réglage <b>Jukebox / blocs musicaux</b> du jeu de chacun.</p></div></div>'
                   + figure("d-transition", "Fin du fondu de A vers B", "Fin de transition : le crossfader est à droite sur B ; LOW et FILTER sur A sont abaissés. Les deux pistes jouent toujours, mais B domine le mix."))
    corps += etape(5, "Mixer à plusieurs", '<p class="texte">Les huit DJ autorisés voient les réglages et la lecture synchronisés en direct. Chacun garde son écoute casque. Deux gestes sur des réglages différents se combinent ; sur un même réglage, la dernière commande acceptée par le serveur prévaut. Répartissez les pistes et convenez de qui contrôle le master et le crossfader. Le compteur en haut indique les DJ connectés à la platine.</p>')
    corps += staff("Pour comprendre : qui entend quoi", '<p class="texte">Le serveur n’envoie pas de son : il envoie tes <b>réglages</b> (pistes, positions, crossfader…). Chaque joueur à portée refait le mix sur son ordinateur, et télécharge les sons qui lui manquent la première fois qu’il s’approche. Deux platines au plus s’entendent en même temps chez un joueur.</p>'
                   '<p class="texte">Il faut donc le <b>même mod</b> chez tous. Un joueur sans le mod n’entend rien.</p>')
    corps += bloque([(L("djparties.turntable.no_usb"), "Il n’y a pas de clé dans la platine : clic droit avec la clé en main."),
                     (L("djparties.turntable.busy"), "Huit DJ contrôlent déjà cette platine. Attends qu’un DJ ferme son écran."),
                     (L("djparties.turntable.no_access"), "Les permissions de la régie liée ne permettent pas le contrôle."),
                     (L("djparties.dj.loading"), "Le son se télécharge ou se décode chez toi : patiente un instant. La lecture est bloquée tant qu’il n’est pas prêt.")])
    corps += ensuite("regie", "Monter ma régie", "Ensuite")
    pages["platine"] = ("Mixer", corps, True)

    # ================================================================== REGIE
    corps = head('<a href="index.html">Accueil</a> › La régie', "Monter ma régie", "Une console pilote, sans fil, machines et lumières. Plusieurs opérateurs la tiennent en même temps et se voient travailler.")
    corps += chips(("Fabrique", "établi"), ("Pose", "console 2 blocs, rack"), ("Lie avec", "la télécommande"), ("Portée", "64 blocs (128 avec rack)"))
    corps += hero("g-marche", "L'écran de la console de régie en marche", [(970,45),(1690,45),(94,382),(416,504),(800,504),(111,998),(815,925),(1790,140),(1660,227),(1480,735),(1690,895)],
                  ["Le tempo (120 BPM ici) provient de la platine liée. Le voyant suit la musique ; à droite, nombre d’opérateurs et d’appareils.",
                   "EMERGENCY STOP (Arrêt d’urgence) : désarme le show, coupe et verrouille les effets machine. RESUME (Reprendre) rétablit le contrôle. Les modes de lumière sont conservés.",
                   "Une carte par effet machine : OFF, ON, BEAT (Temps) ou BAR (Mesure).",
                   "Styles d’un groupe : AUD/LOW/MID/HI, couleur RGB/C1 à C7/W, intensité en pourcentage, SPD (vitesse). Le compteur lit indique les éléments actuellement allumés.",
                   "Huit groupes lumineux : OFF / ON / BEAT (Temps) / ALT (Alterné) / STROBE.",
                   "Store (Mémoriser), Recall (Rappeler) : 16 scènes avec leur état et styles.",
                   "PAGE : 4 scènes à la fois, quatre pages.",
                   "SHOW ouvre la timeline ; DEVICES ramène la liste des appareils.",
                   "Liste des appareils : zone pour platines/enceintes, groupe pour lumières, position, Test (Essai), X pour délier.",
                   "LOG : journal des opérations ; l’exemple affiche une action de Bob.",
                   "Owner / Guests : propriétaire et invités autorisés."], small=True)
    corps += frise([("r-rack", "Fabriquer"), ("r-console", "Poser"), ("g-liste", "Lier"), ("g-marche", "Piloter")])
    corps += etape(1, "Fabriquer", '<div class="row">'
                   + recipe("regie_console", "Console de régie", result_img="r-console")
                   + recipe("regie_rack", "Rack de liaison sans fil", result_img="r-rack")
                   + recipe("link_remote", "Télécommande de liaison", result_icon="img/objets/link_remote.png") + '</div>')
    corps += etape(2, "Poser la console", '<div class="row">' + figure("r-console", "La console de régie, vue de côté", "Écran et clavier d’un côté, contrôleur incliné de l’autre.")
                   + '<div class="card"><p class="texte">La console fait <b>deux blocs</b> : écran et clavier, puis le contrôleur à ta droite. <b>Celui qui la pose en est le propriétaire.</b> Casser l’une des deux moitiés retire l’autre, et la régie avec ses liaisons.</p>'
                   '<p class="texte">Clic droit à main nue : l’écran de la régie s’ouvre.</p>'
                   '<p class="note">Un opérateur du serveur (niveau 2) gère toutes les régies.</p></div></div>' + figure("s-console-front", "Installation de régie avant la mise en marche", "Console et enceintes installées sur la scène 0.2.1, avant déclenchement des effets."))
    corps += etape(3, "Lier les appareils", '<p class="texte">Prends la <b>télécommande de liaison</b>. Clic droit sur la <b>console</b> : elle retient cette régie (elle brille). Puis clic droit sur chaque <b>machine, lumière, rack, platine ou enceinte</b> : l’appareil est lié. Un second clic le délie.</p>'
                   '<div class="row">' + figure("g-liste", "La liste des appareils liés", "Chaque ligne : nom (clique pour le changer), position, zone audio ou groupe lumineux, Test (Essai, selon le type), X pour délier en deux clics.")
                   + '<div class="card"><h3>Ce qu’il faut savoir</h3><ul class="legende">'
                   '<li><span class="n">64</span><span>La console joint ce qui est à 64 blocs (réglable). Au-delà, pose un <b>rack</b> à portée de la console : il relaie jusqu’à 128 blocs de lui.</span></li>'
                   '<li><span class="n">♪</span><span>Lie aussi ta <b>platine</b> : elle donne le tempo aux modes TEMPS, MESURE et ALTERNÉ.</span></li>'
                   '<li><span class="n">✓</span><span>« Test » (Essai) fait clignoter ou fonctionner l’appareil une seconde, pour le reconnaître.</span></li></ul></div></div>')
    corps += etape(4, "Piloter, à plusieurs", '<p class="texte">Tout ce que fait un opérateur apparaît chez les autres en une fraction de seconde : le serveur décide, puis envoie l’état à chaque console ouverte. Pas besoin de rouvrir l’écran.</p>'
                   '<div class="etats"><div class="etat ok">' + zoom("g-marche", "Effets en marche") + '<div><b>En marche</b><span class="mu">Effets allumés, lumières en cadence, tempo affiché.</span><span class="capture-meta">Capture 0.2.1</span></div></div>'
                   '<div class="etat ko">' + zoom("g-urgence", "Arrêt d'urgence") + '<div><b>Arrêt d’urgence</b><span class="mu">Effets machine OFF et verrouillés jusqu’à RESUME (Reprendre). L’état des lumières reste affiché : le STOP ne les éteint pas toutes.</span><span class="capture-meta">Capture 0.2.1</span></div></div></div>'
                   '<div class="row">' + figure("g-scenes", "Quatre des seize scènes", "Store (Mémoriser) avant le drop, Recall (Rappeler) d’un clic. Le voyant de scène mémorisée passe au vert.")
                   + figure("g-acces", "Propriétaire et invités", "Invite un joueur connecté par son pseudo, ou ouvre à tous.") + '</div>')
    corps += staff("Pour le staff : droits et sécurité", '<p class="texte"><b>Qui peut quoi.</b> Le propriétaire (ou un opérateur du serveur) gère : invitations, accès libre, nom. Un invité, ou n’importe qui si l’accès est libre, pilote effets, groupes, scènes, arrêt d’urgence et liaisons.</p>'
                   '<p class="texte"><b>Après un redémarrage</b>, les effets repartent éteints et l’arrêt d’urgence est levé : rien ne se déclenche seul. Les liaisons, les modes des lumières et les scènes sont gardés.</p>'
                   '<p class="texte"><b>Limites réglables</b> : portée, portée d’un rack, nombre d’appareils (64) et durée maximale d’un effet laissé en ON (120 s) : voir <a href="serveur.html">Pour l’hôte</a>.</p>')
    corps += bloque([("Hors de portée (… blocs de la console, ou d'un rack lui-même à portée)", "L’appareil est trop loin. Rapproche-le de la console, ou pose un rack entre les deux."),
                     ("Ce bloc ne se lie pas à une régie", "Seuls machines, lumières, rack, platine et enceintes se lient."),
                     ("Vous n'avez pas accès à cette régie", "Demande au propriétaire de t’inviter, ou d’ouvrir l’accès à tous."),
                     ("Clic droit sur une console pour lier la télécommande", "La télécommande ne sait pas encore quelle régie : clique d’abord la console avec."),
                     ("Cette régie n'existe plus", "La console a été cassée : lie la télécommande à la nouvelle.")])
    corps += ensuite("machines", "Les machines", "Ensuite")
    pages["regie"] = ("La régie", corps, True)

    # ================================================================== MACHINES
    corps = head('<a href="index.html">Accueil</a> › Machines', "Machines à effets", "Fumée, spark, eau, feu, confettis : cinq machines illimitées, à lier à la console. Rien n’est posé, cassé ni brûlé.")
    corps += chips(("Fabrique", "établi"), ("Pose", "face au public"), ("Pilote", "la console de régie"), ("Conso", "aucune, illimitées"))
    corps += figure("s-machines", "Les cinq machines en action", "Vue de la démo : effets de fumée, spark, eau, feu et confettis configurés dans la console, visibles selon leur cycle.")
    corps += frise([("m-fumee", "Fumée"), ("m-spark", "Spark"), ("m-eau", "Eau"), ("m-feu", "Feu"), ("m-confettis", "Confettis")])
    n = 0
    for rid, (nm, titre) in machines.items():
        n += 1
        corps += etape(n, titre, '<div class="row">' + figure(f"m-{nm}", titre, "La buse regarde de ton côté quand tu la poses : place-toi devant la scène, face au public.") + recipe(rid, titre, result_img=f"m-{nm}") + '</div>')
    corps += '<section class="etape"><h2>Les modes</h2><div class="card"><table class="table"><tr><th>Mode</th><th>Ce que ça fait</th></tr>' \
             '<tr><td><span class="tag mode-on">ON</span></td><td>En continu. S’arrête seul au bout de 120 secondes (réglable) : une machine oubliée ne tourne pas toute la nuit.</td></tr>' \
             '<tr><td><span class="tag mode-beat">TEMPS</span></td><td>Une impulsion à chaque temps de la musique de la platine liée.</td></tr>' \
             '<tr><td><span class="tag mode-beat">MESURE</span></td><td>Une impulsion tous les 4 temps.</td></tr>' \
             '<tr><td><span class="tag">OFF</span></td><td>Éteinte. L’arrêt d’urgence remet tout en OFF.</td></tr></table>' \
             '<p class="note">TEMPS et MESURE ne font rien tant qu’aucune piste ne joue sur la platine liée (la console affiche alors « Pas de tempo »).</p></div></section>'
    corps += staff("Pour le staff : sécurité", '<p class="texte">Les machines n’envoient que des <b>particules et des sons</b>. Elles ne posent, ne cassent et n’enflamment aucun bloc, même le lance-feu. Le lance-feu ne blesse les créatures que si <code>flameHurts</code> vaut <code>true</code> dans la config (faux par défaut).</p>')
    corps += ensuite("lumieres", "Les lumières", "Ensuite")
    pages["machines"] = ("Machines", corps, True)

    # ================================================================== LUMIERES
    corps = head('<a href="index.html">Accueil</a> › Lumières', "Éclairer la fête", "Des lampes de déco qui marchent seules, et des lumières de scène qui se pilotent par groupes depuis la console.")
    corps += chips(("Fabrique", "établi"), ("Pose", "où tu veux"), ("Seules", "clic droit ou redstone"), ("Avec la régie", "8 groupes"))
    corps += figure("l-rangee", "Les lampes de la collection", "Une partie des 40 lumières, allumées et éteintes.")
    corps += etape(1, "Les lampes : de la déco qui marche seule", '<div class="row"><div class="card"><p class="texte">Les <b>40 lumières</b> de l’onglet créatif « DJParties Lumières » viennent de Simply Light : pas d’entité de bloc, donc très légères, même par centaines. Elles marchent <b>sans régie</b>, pour décorer une maison.</p>'
                   '<ul class="legende"><li><span class="n">⚡</span><span>Une lampe normale <b>s’allume avec la redstone</b>.</span></li>'
                   '<li><span class="n">↺</span><span>Sa version « Inverted » est allumée au départ et <b>s’éteint avec la redstone</b>.</span></li>'
                   '<li><span class="n">16</span><span>Seize couleurs pour les blocs pleins.</span></li></ul></div>' + figure("l-rangee3", "Blocs colorés allumés et éteints", "Les blocs de couleur, allumés et éteints.") + '</div>')
    corps += etape(2, "Les lumières de scène", '<p class="texte">Six blocs de scène : stroboscope, projecteur, boule, sol, laser et panneau LED. Tous s’allument <b>à la main (clic droit)</b> ou depuis la console.</p>'
                   '<div class="row">' + figure("s-projo", "Projecteurs de scène aux deux bouts de la scène", "Illustration historique conservée : les projecteurs aux deux bouts lancent un faisceau coloré qui balaie la salle.")
                   + figure("s-boule", "Boule à facettes suspendue", "La boule à facettes, suspendue à sa chaîne : elle jette des éclats de lumière autour d’elle.") + '</div>'
                   '<div class="row">' + figure("s-sol", "Sol lumineux", "Le sol lumineux : huit motifs de couleurs. Maj + clic droit passe au motif suivant ; sur le tempo, il change de motif à chaque temps.") + '</div>'
                   '<div class="row">' + recipe("stage_strobe", "Stroboscope") + recipe("stage_spot", "Projecteur de scène") + '</div><div class="row">' + recipe("mirror_ball", "Boule à facettes") + recipe("dance_floor", "Sol lumineux") + '</div>'
                   '<p class="note">Les faisceaux et les éclats sont dessinés chez chaque joueur : ils ne coûtent rien au serveur. Le stroboscope peut clignoter rapidement : prudence pour les yeux sensibles ; l’hôte peut désactiver les flashes rapides.</p>')
    corps += etape(3, "Les piloter depuis la console", '<p class="texte">Avec la <a href="regie.html">télécommande de liaison</a>, lie tes lampes (ou lumières de scène) à la console. Dans la liste des appareils, le bouton <b>Groupe</b> d’une lampe change son groupe (de 1 à 8). Chaque groupe a un mode :</p>'
                   '<div class="card"><table class="table"><tr><th>Mode</th><th>Ce que ça fait</th></tr>'
                   '<tr><td><span class="tag">OFF</span> <span class="tag mode-on">ON</span></td><td>Tout le groupe éteint ou allumé.</td></tr>'
                   '<tr><td><span class="tag mode-beat">TEMPS</span></td><td>Un flash à chaque temps de la musique.</td></tr>'
                   '<tr><td><span class="tag mode-beat">ALTERNÉ</span></td><td>Allumé un temps sur deux (les groupes alternent entre eux).</td></tr>'
                   '<tr><td><span class="tag mode-beat">STROBO</span></td><td>Clignotement rapide.</td></tr></table>'
                   '<p class="note">Un sol lumineux en TEMPS ou ALTERNÉ reste allumé et change de motif à chaque temps, au lieu de clignoter.</p></div>'
                   + figure("l-gauche", "Lumières de la collection, à gauche", "Les groupes se règlent depuis la console, même à plusieurs."))
    corps += staff("Pour le staff : crédits", '<p class="texte">Les 40 lampes reprennent le code et les ressources de <b>Simply Light</b> (Flanks255, licence MIT). La licence est dans <code>licenses/SimplyLight-MIT.txt</code> du dépôt.</p>')
    corps += ensuite("serveur", "Pour l'hôte du serveur", "Ensuite")
    pages["lumieres"] = ("Lumières", corps, True)

    # ================================================================== SERVEUR
    corps = head('<a href="index.html">Accueil</a> › Pour l\'hôte', "Pour l'hôte du serveur", "Ce qu’il faut mettre sur le serveur pour que les sons se téléchargent, et les réglages de la config.")
    corps += chips(("Mod", "même jar partout"), ("Programmes", "ffmpeg (auto)"), ("Téléchargements", "yt-dlp ou relais"), ("Config", "config/djparties-common.toml"))
    corps += etape(1, "Installer", '<ul class="legende"><li><span class="n">1</span><span>Dépose le jar de DJParties dans <code>mods/</code> du serveur <b>et</b> chez chaque joueur : la même version partout.</span></li>'
                   '<li><span class="n">2</span><span>Démarre le serveur : le fichier <code>config/djparties-common.toml</code> est créé.</span></li>'
                   '<li><span class="n">3</span><span>Ajoute un premier son depuis l’ordinateur pour tout tester : le serveur télécharge ce dont il a besoin.</span></li></ul>')
    corps += etape(2, "Les outils de téléchargement", '<p class="texte">Le serveur range ses outils dans <code>djparties/tools/</code> (dossier du serveur).</p>'
                   '<div class="row"><div class="card"><h3>ffmpeg</h3><p class="texte">Installé tout seul s’il manque (environ 29 Mo, depuis GitHub). Si tu en déposes un à la main et qu’il ne se lance pas (droit d’exécution perdu, mauvais binaire), le mod le remplace par un bon.</p></div>'
                   '<div class="card"><h3>yt-dlp</h3><p class="texte">Installé aussi, mais <b>YouTube refuse souvent les adresses d’hébergeur</b> (erreur 403). Utilise uniquement une source dont tu peux disposer ; privilégie l’import local ou un relais configuré par l’hôte.</p></div></div>')
    corps += etape(3, "Le relais de téléchargement", '<p class="texte">Un hébergeur qui se fait refuser par YouTube peut faire télécharger par un autre ordinateur, chez toi par exemple. Le mod ne parle alors qu’à ce relais.</p>'
                   '<div class="card"><p class="texte">Dépose <code>relay.txt</code> dans <code>djparties/tools/</code> : <b>ligne 1</b>, l’adresse https du relais ; <b>ligne 2</b>, le jeton secret. Rien d’autre n’est à ouvrir côté serveur Minecraft, seulement l’accès sortant vers cette adresse.</p>'
                   '<p class="note">Garde le jeton secret : quiconque le connaît peut utiliser ton relais. Une adresse en http n’est acceptée que pour un essai en local.</p></div>')
    corps += etape(4, "Les réglages", '<div class="card"><table class="table"><tr><th>Réglage</th><th>Défaut</th><th>Rôle</th></tr>'
                   '<tr><td><code>maxTracksPerUsb</code></td><td>30</td><td>Sons par clé, de 1 à 1000.</td></tr>'
                   '<tr><td><code>maxTrackMinutes</code></td><td>5</td><td>Durée maximale d’un son, de 1 à 10 minutes. Chaque minute pèse environ 10 Mo de mémoire chez chaque auditeur qui la joue.</td></tr>'
                   '<tr><td><code>linkRange</code></td><td>64</td><td>Portée de la console, en blocs.</td></tr>'
                   '<tr><td><code>rackRange</code></td><td>128</td><td>Portée d’un rack, en blocs.</td></tr>'
                   '<tr><td><code>maxDevices</code></td><td>64</td><td>Appareils liés par régie.</td></tr>'
                   '<tr><td><code>effectMaxSeconds</code></td><td>120</td><td>Durée d’un effet laissé en ON avant l’arrêt automatique.</td></tr>'
                   '<tr><td><code>flameHurts</code></td><td>false</td><td>Le lance-feu enflamme les créatures devant lui. Il ne touche jamais aux blocs.</td></tr></table>'
                   '<p class="note">Options supplémentaires : voir les paramètres Pro ci-dessous. Les sections sont <code>[bibliotheque]</code> et <code>[regie]</code>. Les limites de la clé sont envoyées aux joueurs : le compteur « x / 30 » de l’ordinateur suit ton réglage.</p></div>')
    corps += bloque([(L("djparties.error.tool_missing"), "Deux causes. (1) ffmpeg ne se lance pas ou ne peut pas être téléchargé : vérifie l’accès sortant vers github.com et que <code>djparties/tools/</code> est inscriptible. (2) Le relais refuse le jeton ou ne répond pas : regarde la console du serveur."),
                     ("[DJParties] telechargement refuse (…) : …", "La console du serveur donne la vraie cause entre parenthèses et après les deux-points : c’est la première ligne à lire."),
                     ("HTTP Error 403: Forbidden", "Le site refuse la requête. Vérifie ses conditions d’accès ; privilégie un fichier audio autorisé, importé localement."),
                     (L("djparties.error.timeout"), "Le site est lent ou la connexion du serveur faible. Réessaie.")])
    corps += staff("Ce qui n'est pas encore prouvé", '<p class="texte">Le relais et le téléchargement de ffmpeg ont été essayés depuis une machine ordinaire, pas depuis un hébergeur payant précis. La régie a été essayée avec des joueurs simulés (plusieurs opérateurs à la fois), pas avec plusieurs vrais joueurs sur un serveur distant.</p>')
    pages["serveur"] = ("Pour l'hôte", corps, True)

    from wiki_pro import extend_pages
    from wiki_redesign import extend_redesign
    extend_pages(pages, globals())
    extend_redesign(pages, globals())
    records=[]
    for slug, (titre, body, art) in pages.items():
        document, indexed, sections = render_page(slug, titre, body, art, VERSION, CAPTURE_VERSION)
        (WIKI / f"{slug}.html").write_text(document, encoding="utf-8", newline="\n")
        records.extend(index_sections(slug,titre,indexed,sections))
    save_search(WIKI / "search-index.js", records)
    print("pages :", ", ".join(pages), "| images :", len(list(IMG.glob("*.jpg"))))


if __name__ == "__main__":
    import argparse
    parser=argparse.ArgumentParser(description="Générer le wiki statique DJParties")
    parser.add_argument("--version", help="Version de documentation pour une copie de travail (par défaut : gradle.properties)")
    args=parser.parse_args()
    if args.version:
        if not re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+(?:[-+][A-Za-z0-9.]+)?",args.version): parser.error("Version invalide")
        VERSION=args.version
    build()
