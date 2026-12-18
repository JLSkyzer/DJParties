#!/usr/bin/env python3
"""Genere le modele 3D et la texture de la platine de DJ (deux demi-blocs de 16 x 16) :

    python tools/gen_turntable.py

Ecrit assets/djparties/textures/block/turntable.png (256 x 128) et les modeles
turntable_main.json (moitie gauche vue du DJ, celle qui porte la logique), turntable_ext.json (moitie droite)
et turntable_item.json (l'objet : la platine entiere).

Repere "vue du DJ" (vx, d) en unites de bloc : vx 0..32 de gauche a droite, d 0..16 du bord proche au bord eloigne.
Repere du modele (cx, cz) pour un bloc FACING=nord : cx = 32 - vx (la gauche du DJ est du cote +X), cz = d.
La texture dessinee est le plan vu du DJ ; elle est tournee de 180 degres pour etre lue a l'endroit en jeu.
"""
import json
import math
import pathlib

from PIL import Image, ImageDraw, ImageFont

ROOT = pathlib.Path(__file__).resolve().parent.parent
RES = ROOT / "src/main/resources/assets/djparties"
TEX_W, TEX_H = 256, 128
TOP_PX = 4                      # pixels de texture par unite de bloc pour le dessus
CELL = 4                        # cellule de palette : 4 x 4 pixels, on echantillonne le centre
PAL_X0 = 128                    # la palette occupe x 128..255, y 0..63

# ------------------------------------------------------------------ palette
palette = {}


def cell(color):
    color = color.lower()
    if color not in palette:
        i = len(palette)
        if i >= 32 * 16:
            raise RuntimeError("palette pleine")
        palette[color] = i
    return palette[color]


def cell_uv(color):
    i = cell(color)
    px = PAL_X0 + (i % 32) * CELL + 1
    py = (i // 32) * CELL + 1
    return [px * 16 / TEX_W, py * 16 / TEX_H, (px + 2) * 16 / TEX_W, (py + 2) * 16 / TEX_H]


def top_uv(cx1, cz1, cx2, cz2):
    """UV du dessus peint : x et z du modele (entier du controleur, 0..32 x 0..16)."""
    return [cx1 * TOP_PX * 16 / TEX_W, cz1 * TOP_PX * 16 / TEX_H, cx2 * TOP_PX * 16 / TEX_W, cz2 * TOP_PX * 16 / TEX_H]


# ------------------------------------------------------------------ elements (repere du controleur 32 x 16)
elements = []   # dict(from, to, rot, faces)


def rnd(v):
    return round(v, 4)


def add_box(vx1, vx2, y1, y2, d1, d2, top, side=None, rot=0.0, painted_top=False, down=False):
    """Boite en repere vue du DJ. top/side = couleurs hexa. rot = rotation autour de Y (degres) autour du centre."""
    side = side or top
    cx1, cx2 = 32 - vx2, 32 - vx1
    elements.append(dict(cx1=cx1, cx2=cx2, y1=y1, y2=y2, z1=d1, z2=d2, top=top, side=side, rot=rot,
                         painted=painted_top, down=down))


def add_disc(cvx, cd, radius, y1, y2, color, top=None, step=0.5):
    """Disque en bandes (empilement de boites) : des carres tournes ne font pas un disque, leur union fait une etoile."""
    n = max(2, round(2 * radius / step))
    h = 2 * radius / n
    for i in range(n):
        d0 = -radius + i * h
        d1 = d0 + h
        mid = (d0 + d1) / 2
        half = math.sqrt(max(0.0, radius * radius - mid * mid))
        if half < 0.05:
            continue
        add_box(cvx - half, cvx + half, y1, y2, cd + d0, cd + d1, top or color, color)


def add_prism16(cvx, cd, apothem, y1, y2, color, top=None, lower_by=0.0):
    add_disc(cvx, cd, apothem, y1, y2 - lower_by, color, top)


def add_prism8(cvx, cd, apothem, y1, y2, color, top=None):
    add_disc(cvx, cd, apothem, y1, y2, color, top, step=0.3)


DECK_A, DECK_B = (5.5, 9.5), (26.5, 9.5)
CUE_COLORS = ["#f43f5e", "#f59e0b", "#34d399", "#60a5fa"]
DECK_LABEL = {DECK_A: "#f43f5e", DECK_B: "#60a5fa"}

# corps et plaque (le dessus de la plaque est peint)
add_box(0, 32, 0, 3.0, 0, 16, "#14161b", "#171a20", down=True)
add_box(0.2, 31.8, 3.0, 4.2, 0.2, 15.8, "#2a2f39", "#2a2f39", painted_top=True)
# pieds
for fx in (0.6, 30.0):
    for fd in (0.6, 14.4):
        add_box(fx, fx + 1.4, 0, 0.0001, fd, fd + 1.0, "#0b0c0f", "#0b0c0f")

for deck in (DECK_A, DECK_B):
    cvx, cd = deck
    add_prism16(cvx, cd, 4.7, 4.2, 4.9, "#8b93a3", top="#6e7685")
    add_prism16(cvx, cd, 4.4, 4.9, 5.2, "#0b0c0f", top="#0e1015")
    add_prism16(cvx, cd, 3.2, 5.2, 5.23, "#181b22")
    add_prism16(cvx, cd, 1.6, 5.23, 5.3, DECK_LABEL[deck])
    add_box(cvx - 0.18, cvx + 0.18, 5.3, 5.9, cd - 0.18, cd + 0.18, "#d9dde6", "#aeb4c2")
    add_box(cvx + 2.9, cvx + 3.4, 5.2, 5.28, cd - 0.45, cd + 0.45, "#ffffff", "#ffffff")  # repere de rotation
    # pads de repere
    for i in range(4):
        x0 = cvx - 3.8 + i * 1.95
        add_box(x0, x0 + 1.5, 4.2, 4.55, 1.3, 2.4, CUE_COLORS[i], "#1b1e25")
# hauteur de tonalite (pitch)
for vx in (11.3, 20.7):
    add_box(vx - 0.45, vx + 0.45, 4.2, 4.8, 7.0, 8.1, "#cfd4df", "#8b93a3")
    add_box(vx - 0.45, vx + 0.45, 4.8, 4.83, 7.45, 7.65, "#f43f5e", "#f43f5e")
# table de mixage
for vx in (14.2, 17.8):
    add_box(vx - 0.65, vx + 0.65, 4.2, 4.95, 4.8, 5.9, "#d1d5db", "#8b93a3")
    add_box(vx - 0.65, vx + 0.65, 4.95, 4.97, 5.25, 5.45, "#22d3ee", "#22d3ee")
    for d_pos, col in zip((10.0, 11.8, 13.6), ("#ef4444", "#f59e0b", "#3b82f6")):
        add_prism8(vx, d_pos, 0.62, 4.2, 4.95, col, top="#3d4452")
        add_box(vx - 0.07, vx + 0.07, 4.95, 4.97, d_pos - 0.55, d_pos - 0.05, "#ffffff", "#ffffff")
add_box(15.0, 17.0, 4.2, 4.95, 0.5, 1.5, "#e5e7eb", "#8b93a3")
add_box(15.0, 17.0, 4.95, 4.97, 0.9, 1.1, "#f59e0b", "#f59e0b")

# ------------------------------------------------------------------ eclatement en deux blocs
HALF = 16.0


def to_json_elements(shift, lo, hi):
    out = []
    for e in elements:
        cx1, cx2 = e["cx1"], e["cx2"]
        if e["rot"]:
            mid = (cx1 + cx2) / 2
            if not (lo <= mid < hi):
                continue
            parts = [(cx1, cx2)]
        else:
            a, b = max(cx1, lo), min(cx2, hi)
            if b - a <= 1e-6:
                continue
            parts = [(a, b)]
        for (a, b) in parts:
            el = {"from": [rnd(a - shift), rnd(e["y1"]), rnd(e["z1"])], "to": [rnd(b - shift), rnd(e["y2"]), rnd(e["z2"])]}
            if e["rot"]:
                cxm, czm = (e["cx1"] + e["cx2"]) / 2 - shift, (e["z1"] + e["z2"]) / 2
                el["rotation"] = {"angle": e["rot"], "axis": "y", "origin": [rnd(cxm), rnd((e["y1"] + e["y2"]) / 2), rnd(czm)]}
            side = {"uv": [rnd(v) for v in cell_uv(e["side"])], "texture": "#0"}
            if e["painted"]:
                up = {"uv": [rnd(v) for v in top_uv(a, e["z1"], b, e["z2"])], "texture": "#0"}
            else:
                up = {"uv": [rnd(v) for v in cell_uv(e["top"])], "texture": "#0"}
            faces = {"north": side, "south": side, "east": side, "west": side, "up": up}
            if e["down"]:
                faces["down"] = side
            el["faces"] = faces
            out.append(el)
    return out


def model(elems, extra=None):
    m = {"texture_size": [TEX_W, TEX_H], "textures": {"0": "djparties:block/turntable", "particle": "djparties:block/turntable"},
         "elements": elems}
    if extra:
        m.update(extra)
    return m


# Moitie principale (gauche du DJ) : cx 16..32 -> bloc local 0..16 ; moitie exterieure : cx 0..16
main = to_json_elements(16.0, 16.0, 32.0001)
ext = to_json_elements(0.0, 0.0, 16.0)
item_display = {"gui": {"rotation": [30, 225, 0], "translation": [0, 0, 0], "scale": [0.46, 0.46, 0.46]},
                "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.3, 0.3, 0.3]},
                "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [0.45, 0.45, 0.45]},
                "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.2, 0.2, 0.2]},
                "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 4, 0], "scale": [0.28, 0.28, 0.28]}}
full = to_json_elements(0.0, 0.0, 32.0001)
(RES / "models/block").mkdir(parents=True, exist_ok=True)
for name, m in (("turntable_main", model(main)), ("turntable_ext", model(ext)),
                ("turntable_item", model(full, {"display": item_display}))):
    (RES / f"models/block/{name}.json").write_text(json.dumps(m, indent=1), encoding="utf-8")

# ------------------------------------------------------------------ texture
S = 16                                         # surechantillonnage : 16 px par unite, reduit ensuite a 4
W, H = 32 * S, 16 * S
im = Image.new("RGBA", (W, H), (0x23, 0x27, 0x2f, 255))
dr = ImageDraw.Draw(im)
FONT = ROOT / "src/main/resources/assets/djparties/font/barlow.ttf"


def Y(d):
    """Ordonnee image d'une profondeur d : le bord proche du DJ (d = 0) est en BAS de l'image."""
    return (16 - d) * S


def R(vx1, d1, vx2, d2, fill=None, outline=None, width=0.0, radius=0.0):
    box = [vx1 * S, Y(d2), vx2 * S, Y(d1)]
    if radius:
        dr.rounded_rectangle(box, radius=radius * S, fill=fill, outline=outline, width=max(1, round(width * S)) if outline else 0)
    else:
        dr.rectangle(box, fill=fill, outline=outline, width=max(1, round(width * S)) if outline else 0)


def C(cvx, cd, r, fill=None, outline=None, width=0.0):
    dr.ellipse([(cvx - r) * S, Y(cd + r), (cvx + r) * S, Y(cd - r)], fill=fill,
               outline=outline, width=max(1, round(width * S)) if outline else 0)


def L(x1, d1, x2, d2, fill, width=2):
    dr.line([x1 * S, Y(d1), x2 * S, Y(d2)], fill=fill, width=width)


R(0.05, 0.05, 31.95, 15.95, fill="#262b34", outline="#3b4250", width=0.18, radius=0.5)
for deck in (DECK_A, DECK_B):
    C(deck[0], deck[1], 5.25, fill="#12141a", outline="#4a5160", width=0.14)
    C(deck[0], deck[1], 4.95, outline="#1d2027", width=0.1)
    for k in range(60):                          # reperes autour du puits
        a = k * 2 * math.pi / 60
        r1, r2 = 5.0, 5.15 if k % 5 else 5.2
        L(deck[0] + r1 * math.cos(a), deck[1] + r1 * math.sin(a), deck[0] + r2 * math.cos(a), deck[1] + r2 * math.sin(a), "#59617a")
    for i in range(4):                           # puits des pads
        x0 = deck[0] - 3.8 + i * 1.95
        R(x0 - 0.12, 1.18, x0 + 1.62, 2.52, fill="#0d0f13", radius=0.15)
font_big = ImageFont.truetype(str(FONT), int(1.5 * S))
for deck, label in ((DECK_A, "A"), (DECK_B, "B")):
    dr.text((deck[0] * S, Y(14.65)), label, font=font_big, fill="#8c93a6", anchor="mm")

# table de mixage
R(12.3, 0.3, 19.7, 15.7, fill="#101216", outline="#2c313b", width=0.14, radius=0.4)
for vx in (11.3, 20.7):                          # glissieres de pitch
    R(vx - 0.2, 3.5, vx + 0.2, 11.5, fill="#07080a", radius=0.1)
    for k in range(17):
        d = 3.5 + k * 0.5
        w = 0.5 if k % 4 == 0 else 0.25
        L(vx + 0.35, d, vx + 0.35 + w, d, "#5b6373")
for vx in (14.2, 17.8):                          # glissieres des voies
    R(vx - 0.22, 2.4, vx + 0.22, 8.6, fill="#07080a", radius=0.1)
    for k in range(13):
        d = 2.4 + k * 0.5
        w = 0.5 if k % 4 == 0 else 0.25
        L(vx - 0.35 - w, d, vx - 0.35, d, "#5b6373")
    for d_pos in (10.0, 11.8, 13.6):             # couronnes des potards
        C(vx, d_pos, 0.95, outline="#4a5160", width=0.1)
        for k in range(11):
            a = math.radians(135 + k * 27)
            L(vx + 0.98 * math.cos(a), d_pos + 0.98 * math.sin(a), vx + 1.15 * math.cos(a), d_pos + 1.15 * math.sin(a), "#5b6373")
R(13.2, 0.75, 18.8, 1.25, fill="#07080a", radius=0.1)                    # crossfader
for k in range(13):
    x = 13.2 + k * (5.6 / 12)
    L(x, 0.62, x, 0.62 - (0.3 if k % 6 == 0 else 0.15), "#5b6373")
for col in ((15.35, 15.85), (16.15, 16.65)):     # vu-metres : du bas (proche) vers le haut
    for k in range(12):
        d = 2.6 + k * 0.5
        color = "#34d399" if k < 8 else "#f59e0b" if k < 10 else "#f43f5e"
        if k >= 7:
            color = {"#34d399": "#14352b", "#f59e0b": "#3a2a0b", "#f43f5e": "#3b1219"}[color]
        R(col[0], d, col[1], d + 0.38, fill=color)

# rotation de 180 degres (lecture a l'endroit depuis la place du DJ), reduction a 4 px / unite
top = im.rotate(180).resize((32 * TOP_PX, 16 * TOP_PX), Image.LANCZOS)
tex = Image.new("RGBA", (TEX_W, TEX_H), (0, 0, 0, 0))
tex.paste(top, (0, 0))
for color, i in palette.items():
    px, py = PAL_X0 + (i % 32) * CELL, (i // 32) * CELL
    r, g, b = int(color[1:3], 16), int(color[3:5], 16), int(color[5:7], 16)
    ImageDraw.Draw(tex).rectangle([px, py, px + CELL - 1, py + CELL - 1], fill=(r, g, b, 255))
out = RES / "textures/block/turntable.png"
tex.save(out)
print("elements :", len(elements), "| moitie principale :", len(main), "| exterieure :", len(ext), "| palette :", len(palette))
print("ecrit", out)
