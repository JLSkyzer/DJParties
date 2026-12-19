#!/usr/bin/env python3
"""Genere les modeles 3D et la texture de la regie de DJParties :

    python tools/gen_regie.py

Console de regie (2 demi-blocs : ecran a gauche vu de l'operateur, controleur a droite), rack de liaison sans fil (1 bloc),
machine a fumee, machine a spark, lance-eau, lance-feu, lance-confettis (1 bloc chacune).
Ecrit assets/djparties/textures/block/regie.png (256 x 256), les modeles block/*.json, les etats de bloc, les modeles d'objets
et les tables de butin. Meme methode que gen_turntable.py : palette de cellules 4 x 4 + zones peintes.

Repere d'un bloc FACING=nord : l'avant (celui que regarde l'operateur) est a z = 0, le fond a z = 16, x croit vers l'est.
Console : repere "vue de l'operateur" (vx 0..32 de gauche a droite, d 0..16 du bord proche au fond), cx = 32 - vx, cz = d.
"""
import json
import math
import pathlib

from PIL import Image, ImageDraw, ImageFont

ROOT = pathlib.Path(__file__).resolve().parent.parent
RES = ROOT / "src/main/resources/assets/djparties"
DATA = ROOT / "src/main/resources/data/djparties"
TEX_W = TEX_H = 256
CELL = 4
PAL_X0 = 128
FONT = RES / "font/barlow.ttf"

palette = {}


def cell_uv(color):
    color = color.lower()
    if color not in palette:
        if len(palette) >= 32 * 16:
            raise RuntimeError("palette pleine")
        palette[color] = len(palette)
    i = palette[color]
    px, py = PAL_X0 + (i % 32) * CELL + 1, (i // 32) * CELL + 1
    return [px * 16 / TEX_W, py * 16 / TEX_H, (px + 2) * 16 / TEX_W, (py + 2) * 16 / TEX_H]


def region_uv(x1, y1, x2, y2):
    return [x1 * 16 / TEX_W, y1 * 16 / TEX_H, x2 * 16 / TEX_W, y2 * 16 / TEX_H]


def rnd(v):
    return round(v, 4)


# zones peintes de la texture (pixels)
SCREEN_MAIN = (0, 0, 64, 40)
SCREEN_SIDE = (64, 0, 96, 24)
RACK_FRONT = (0, 44, 48, 108)
KEYS = (52, 44, 112, 74)
CTRL_TOP = (0, 112, 62, 158)
SMOKE_LABEL = (100, 84, 124, 92)


class Model:
    def __init__(self):
        self.elements = []

    def box(self, x1, x2, y1, y2, z1, z2, top, side=None, front=None, rot=None, paint=None, down=False, back=None):
        """Boite. rot = (axe, angle, origine) ; paint = {face: region} pour des faces peintes ; front = couleur de la face avant (z=z1)."""
        side = side or top
        faces = {}
        for name in ("north", "south", "east", "west"):
            faces[name] = side
        faces["up"] = top
        if front:
            faces["north"] = front
        if back:
            faces["south"] = back
        if down or rot:
            faces["down"] = side
        el = {"from": [rnd(x1), rnd(y1), rnd(z1)], "to": [rnd(x2), rnd(y2), rnd(z2)], "faces": {}}
        for name, col in faces.items():
            if paint and name in paint:
                el["faces"][name] = {"uv": [rnd(v) for v in region_uv(*paint[name])], "texture": "#0"}
            else:
                el["faces"][name] = {"uv": [rnd(v) for v in cell_uv(col)], "texture": "#0"}
        if rot:
            axis, angle, origin = rot
            el["rotation"] = {"angle": angle, "axis": axis, "origin": [rnd(o) for o in origin]}
        self.elements.append(el)

    # --- cylindres en bandes : un empilement de boites, une boite par tranche
    def cyl_z(self, cx, cy, r, z1, z2, color, side=None, front=None, rot=None, step=0.5, back=None):
        """Cylindre d'axe z (avant = z1) : tranches horizontales de largeur sqrt(r^2 - dy^2)."""
        n = max(2, round(2 * r / step))
        h = 2 * r / n
        for i in range(n):
            y0 = -r + i * h
            mid = y0 + h / 2
            half = math.sqrt(max(0.0, r * r - mid * mid))
            if half < 0.05:
                continue
            self.box(cx - half, cx + half, cy + y0, cy + y0 + h, z1, z2, color, side or color, front or color, rot, back=back or color)

    def cyl_y(self, cx, cz, r, y1, y2, color, side=None, top=None, step=0.5):
        """Cylindre vertical : tranches de profondeur sqrt(r^2 - dz^2)."""
        n = max(2, round(2 * r / step))
        h = 2 * r / n
        for i in range(n):
            z0 = -r + i * h
            mid = z0 + h / 2
            half = math.sqrt(max(0.0, r * r - mid * mid))
            if half < 0.05:
                continue
            self.box(cx - half, cx + half, y1, y2, cz + z0, cz + z0 + h, top or color, side or color)

    def to_json(self, display=None):
        m = {"texture_size": [TEX_W, TEX_H],
             "textures": {"0": "djparties:block/regie", "particle": "djparties:block/regie"},
             "elements": self.elements}
        if display:
            m["display"] = display
        return m


DISPLAY_1 = {"gui": {"rotation": [30, 225, 0], "scale": [0.62, 0.62, 0.62]},
             "ground": {"scale": [0.5, 0.5, 0.5], "translation": [0, 3, 0]},
             "fixed": {"rotation": [0, 180, 0], "scale": [0.6, 0.6, 0.6]},
             "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.3, 0.3, 0.3]},
             "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 4, 0], "scale": [0.35, 0.35, 0.35]}}
DISPLAY_2 = {"gui": {"rotation": [30, 225, 0], "scale": [0.46, 0.46, 0.46]},
             "ground": {"scale": [0.3, 0.3, 0.3], "translation": [0, 2, 0]},
             "fixed": {"rotation": [0, 180, 0], "scale": [0.45, 0.45, 0.45]},
             "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.2, 0.2, 0.2]},
             "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 4, 0], "scale": [0.28, 0.28, 0.28]}}

# couleurs des effets : on reconnait une machine a sa couleur
SMOKE = "#cbd5e1"
SPARK = "#fbbf24"
WATER = "#3b82f6"
FIRE = "#f97316"
CONFETTI = "#ec4899"
METAL = "#8b93a3"
DARK = "#14161b"
BODY = "#23272f"
BODY2 = "#1b1e25"
VOID = "#07080a"

# =====================================================================================================
# CONSOLE DE REGIE (32 x 16) : cx = 32 - vx. Moitie MAIN = vx 0..16 (cx 16..32) : ecran + clavier. EXT = vx 16..32 : controleur.
# =====================================================================================================
console = []   # (cx1, cx2, args...) en repere cx ; decoupe ensuite en deux


def cbox(vx1, vx2, y1, y2, d1, d2, top, side=None, front=None, rot=None, paint=None, back=None):
    console.append(dict(cx1=32 - vx2, cx2=32 - vx1, y1=y1, y2=y2, z1=d1, z2=d2, top=top, side=side, front=front, rot=rot, paint=paint, back=back))


# caisson du bureau (bas) et plateau
cbox(0, 32, 0, 6.0, 0, 16, DARK, BODY2, front="#171a20")
cbox(0.2, 31.8, 6.0, 7.0, 0.2, 15.8, "#2a2f39", "#2a2f39")
# bandeau lumineux au pied de l'avant : couleurs des cinq effets
for i, col in enumerate((SMOKE, SPARK, WATER, FIRE, CONFETTI)):
    cbox(2 + i * 1.6, 3.4 + i * 1.6, 1.2, 1.8, -0.05, 0.1, col, col, front=col)
for i, col in enumerate((SMOKE, SPARK, WATER, FIRE, CONFETTI)):
    cbox(23 + i * 1.6, 24.4 + i * 1.6, 1.2, 1.8, -0.05, 0.1, col, col, front=col)

# ---- moitie gauche : ecran + clavier + souris
cbox(1.2, 14.8, 7.0, 7.5, 1.0, 7.4, "#c3c8d4", "#8b93a3", paint={"up": KEYS})                  # clavier (dessus peint)
cbox(2.0, 14.0, 7.0, 8.0, 10.0, 15.0, "#15181e", "#20242d")                                       # socle de l'ecran
cbox(6.4, 9.6, 8.0, 10.5, 12.0, 13.6, "#3a404c", "#2b303b")                                       # pied de l'ecran
# dalle : boitier incline vers l'arriere, face avant peinte (tableau de bord)
cbox(1.3, 14.7, 10.0, 15.9, 11.5, 13.2, "#15181e", "#20242d", rot=("x", -22.5, (0, 10.0, 12.35)),
     front=None, paint={"north": SCREEN_MAIN})
cbox(13.2, 14.4, 7.5, 8.2, 8.0, 9.2, "#22d3ee", "#22d3ee")                                        # voyant de liaison

# ---- moitie droite : controleur en pente (dessus peint), boutons, curseurs, ecran d'etat, antenne
# Un element tourne de -22,5 degres autour de l'axe x releve son extremite ARRIERE (z croissant) : le plan monte vers le fond.
Y0, Z0, LEN = 7.0, 0.5, 11.5
SLOPE = math.tan(math.radians(22.5))
TILT = ("x", -22.5, (0, Y0, Z0))
CX_RUN = LEN * math.cos(math.radians(22.5))          # etendue horizontale du plan incline


def tilted(vx1, vx2, y1, y2, d1, d2, top, side=None, paint=None):
    """Element pose sur le plan incline : d = distance sur le plan depuis le bord avant, y1/y2 = hauteur au-dessus du plan."""
    cbox(vx1, vx2, Y0 + y1, Y0 + y2, Z0 + d1, Z0 + d2, top, side, rot=TILT, paint=paint)


tilted(16.3, 31.7, 0, 0.9, 0, LEN, "#2a2f39", "#2a2f39", paint={"up": CTRL_TOP})          # plan incline peint
STEPS = 6
for i in range(1, STEPS):                                                                    # cale en gradins sous le plan
    za = Z0 + i * CX_RUN / STEPS
    cbox(16.3, 31.7, Y0, Y0 + (za - Z0) * SLOPE, za, za + CX_RUN / STEPS + 0.01, "#1b1e25", "#1b1e25")
REAR_TOP = Y0 + CX_RUN * SLOPE + 0.6
cbox(16.3, 31.7, Y0, REAR_TOP, Z0 + CX_RUN, 15.7, "#1b1e25", "#14161b", back="#14161b")      # bloc arriere
EFFECTS = (SMOKE, SPARK, WATER, FIRE, CONFETTI)
for i, col in enumerate(EFFECTS):                                                            # cinq gros boutons d'effet
    vx = 18.0 + i * 2.5
    tilted(vx - 1.0, vx + 1.0, 0.9, 1.8, 1.0, 2.6, col, "#1b1e25")
tilted(29.4, 31.4, 0.9, 2.2, 0.9, 3.2, "#ef4444", "#7f1d1d")                                 # arret d'urgence
for i, col in enumerate(("#f43f5e", "#f59e0b", "#34d399", "#22d3ee", "#a78bfa", "#e5e7eb")):  # curseurs : capuchons sur leur rail
    vx = 17.4 + i * 2.2
    d = 6.0 + (i * 1.7) % 3.6
    tilted(vx - 0.55, vx + 0.55, 0.9, 1.5, d, d + 1.1, col, "#1b1e25")
# petit ecran d'etat sur le bloc arriere, et antenne de liaison sans fil
cbox(17.4, 22.6, REAR_TOP, REAR_TOP + 3.4, 13.4, 14.2, "#15181e", "#20242d", rot=("x", -22.5, (0, REAR_TOP, 13.8)), paint={"north": SCREEN_SIDE})
cbox(29.8, 30.6, REAR_TOP, REAR_TOP + 7.0, 14.4, 15.0, "#20242d", "#14161b")
cbox(29.6, 30.8, REAR_TOP + 7.0, REAR_TOP + 7.8, 14.3, 15.1, "#22d3ee", "#22d3ee")

HALF = 16.0


def split_console(shift, lo, hi):
    """Decoupe la console en deux blocs. Les elements inclines (axe x) ne sont pas coupes : on les garde dans la moitie de leur centre."""
    out = []
    for e in console:
        cx1, cx2 = e["cx1"], e["cx2"]
        rot = None
        if e["rot"]:
            if not (lo <= (cx1 + cx2) / 2 < hi):
                continue
            a, b = cx1, cx2
            axis, angle, origin = e["rot"]
            rot = (axis, angle, ((cx1 + cx2) / 2 - shift, origin[1], origin[2]))
        else:
            a, b = max(cx1, lo), min(cx2, hi)
            if b - a <= 1e-6:
                continue
        m = Model()   # les faces peintes ne traversent jamais la jonction (conception) : pas de decoupe d'UV
        m.box(a - shift, b - shift, e["y1"], e["y2"], e["z1"], e["z2"], e["top"], e["side"], e["front"], rot, e["paint"], back=e["back"])
        out.extend(m.elements)
    return out


# =====================================================================================================
# RACK DE LIAISON SANS FIL (1 bloc, 12 x 16 x 10, avant = z 0)
# =====================================================================================================
rack = Model()
rack.box(2, 14, 0, 16, 3, 13, BODY, BODY2, front=None, paint={"north": RACK_FRONT}, down=True)           # caisson, face avant peinte
rack.box(1.4, 14.6, 0, 1.2, 2.5, 13.5, DARK, DARK, down=True)                                                # socle
rack.box(1.4, 14.6, 14.8, 16, 2.5, 13.5, DARK, DARK)                                                        # chapeau
for x in (3.0, 12.2):                                                                                       # antennes
    rack.box(x, x + 0.7, 16, 20.5, 9.0, 9.7, "#20242d", "#14161b")
    rack.box(x - 0.2, x + 0.9, 20.5, 21.3, 8.8, 9.9, "#22d3ee", "#22d3ee")
for x in (2.6, 12.0):                                                                                       # vis de fixation
    rack.box(x, x + 0.8, 1.6, 2.4, 2.9, 3.0, METAL, METAL, front=METAL)
    rack.box(x, x + 0.8, 13.6, 14.4, 2.9, 3.0, METAL, METAL, front=METAL)

# =====================================================================================================
# MACHINES (avant = z 0, sol = y 0)
# =====================================================================================================
# ---- machine a fumee : caisson, buse conique, reservoir, poignee
smoke = Model()
for x, z in ((3.6, 4.0), (11.6, 4.0), (3.6, 12.0), (11.6, 12.0)):
    smoke.box(x, x + 1.2, 0, 1.0, z, z + 1.2, "#0b0c0f", "#0b0c0f", down=True)
smoke.box(2.5, 13.5, 1.0, 8.4, 3.0, 14.0, BODY, BODY2, front="#2a2f39", down=True)                          # caisson
smoke.box(2.3, 13.7, 8.4, 9.0, 2.8, 14.2, "#323845", "#323845")                                              # couvercle
for i in range(5):                                                                                          # grille de ventilation
    smoke.box(3.4, 12.6, 9.0, 9.2, 4.0 + i * 1.0, 4.45 + i * 1.0, VOID, VOID)
smoke.cyl_z(8, 5.0, 1.9, 1.2, 3.0, "#4b5363", "#374151", "#4b5363")                                         # buse : cone en trois bagues
smoke.cyl_z(8, 5.0, 1.45, 0.5, 1.3, "#6e7685", "#4b5363", "#6e7685")
smoke.cyl_z(8, 5.0, 0.95, 0.3, 0.6, VOID, VOID, VOID)                                                       # sortie
for i in range(4):                                                                                          # fentes d'aeration sous la buse
    smoke.box(3.6, 12.4, 1.8 + i * 0.5, 2.1 + i * 0.5, 2.95, 3.0, VOID, VOID, front=VOID)
for z in (4.6, 6.4, 8.2):                                                                                   # events sur les cotes
    smoke.box(2.45, 2.5, 3.0, 7.0, z, z + 0.5, VOID, VOID, front=VOID)
    smoke.box(13.5, 13.55, 3.0, 7.0, z, z + 0.5, VOID, VOID)
smoke.box(4.0, 9.0, 9.2, 11.8, 8.0, 12.6, "#38bdf8", "#0ea5e9")                                            # reservoir de liquide
smoke.box(4.6, 8.4, 11.8, 12.4, 8.6, 12.0, "#e2e8f0", "#cbd5e1")                                             # bouchon
smoke.box(10.0, 12.6, 9.2, 9.8, 8.0, 12.5, SMOKE, "#94a3b8")                                                # plaque couleur fumee
smoke.box(3.2, 4.0, 9.2, 12.5, 13.0, 13.8, METAL, "#6e7685")                                                # poignee (montants)
smoke.box(12.0, 12.8, 9.2, 12.5, 13.0, 13.8, METAL, "#6e7685")
smoke.box(3.2, 12.8, 12.5, 13.3, 13.0, 13.8, METAL, "#6e7685")                                              # poignee (barre)
smoke.box(10.0, 12.0, 4.2, 6.6, 2.95, 3.0, "#0b0d12", "#0b0d12", front="#0b0d12")                           # petit panneau avant
smoke.box(10.4, 11.0, 5.4, 6.0, 2.9, 3.0, "#34d399", "#34d399", front="#34d399")                           # voyant pret
smoke.box(11.1, 11.7, 5.4, 6.0, 2.9, 3.0, SMOKE, SMOKE, front=SMOKE)
smoke.box(3.6, 5.6, 6.4, 7.6, 2.95, 3.0, SMOKE, SMOKE, front=SMOKE)                                         # etiquette

# ---- machine a spark : fontaine a etincelles froides, verticale, jets en eventail
spark = Model()
spark.cyl_y(8, 8, 4.4, 0, 0.8, "#20242d", "#171a20")                                                         # embase
spark.cyl_y(8, 8, 3.0, 0.8, 2.2, "#14161b", "#0b0c0f")                                                       # piedestal
spark.cyl_y(8, 8, 2.5, 2.2, 8.6, "#2f3541", "#232831")                                                       # corps mince
spark.cyl_y(8, 8, 2.8, 3.2, 3.9, SPARK, "#d99a0b")                                                          # bandes dorees
spark.cyl_y(8, 8, 2.8, 6.9, 7.6, SPARK, "#d99a0b")
spark.cyl_y(8, 8, 1.3, 8.6, 11.4, METAL, "#6e7685")                                                          # col
spark.cyl_y(8, 8, 2.1, 11.4, 12.4, "#c8a64a", "#8c7430")                                                    # tete de buse
spark.cyl_y(8, 8, 1.0, 12.4, 12.55, VOID, VOID)                                                              # sortie
RAY = 3.6
for axis in ("z", "x"):                                                                                     # jets d'etincelles : 8 rayons inclines + 1 droit
    for ang in (-45, -22.5, 22.5, 45):
        spark.box(8 - 0.14, 8 + 0.14, 12.55, 12.55 + RAY, 8 - 0.14, 8 + 0.14, "#fde68a", "#fcd34d", rot=(axis, ang, (8, 12.55, 8)))
spark.box(8 - 0.16, 8 + 0.16, 12.55, 12.55 + RAY + 0.8, 8 - 0.16, 8 + 0.16, "#ffffff", "#fef3c7")
for axis, ang, dx, dz in (("z", -45, 1, 0), ("z", 45, -1, 0), ("x", -45, 0, -1), ("x", 45, 0, 1)):            # pointes brillantes au bout des rayons diagonaux
    spark.box(8 - 0.28, 8 + 0.28, 12.55 + RAY, 12.55 + RAY + 0.5, 8 - 0.28, 8 + 0.28, "#ffffff", "#fff7d6", rot=(axis, ang, (8, 12.55, 8)))
spark.box(7.0, 9.0, 4.4, 6.0, 5.4, 5.7, "#0b0d12", "#0b0d12", front="#0b0d12")                              # voyant (face avant)
spark.box(7.6, 8.4, 4.8, 5.6, 5.35, 5.42, "#34d399", "#34d399", front="#34d399")
spark.box(6.5, 9.5, 0.8, 2.2, 10.6, 11.4, "#14161b", "#14161b")                                             # cable / alimentation arriere

# ---- lance-eau : embase pivotante, fourche, canon incline, arrivee d'eau
ANG_W = ("x", 22.5, (0, 6.6, 7.5))
water = Model()
water.box(3.0, 13.0, 0, 1.2, 3.0, 15.0, "#1f2937", "#111827", down=True)                                     # plaque
water.cyl_y(8, 8, 3.0, 1.2, 3.6, "#334155", "#1e293b")                                                       # pivot
water.box(4.6, 5.8, 3.6, 9.6, 5.5, 11.0, "#475569", "#334155")                                              # fourche
water.box(10.2, 11.4, 3.6, 9.6, 5.5, 11.0, "#475569", "#334155")
water.cyl_z(8, 6.6, 2.2, 0.6, 11.5, "#1e40af", "#1e3a8a", "#1d4ed8", rot=ANG_W, back="#1d4ed8")              # canon
water.cyl_z(8, 6.6, 2.6, 0.0, 1.0, "#cbd5e1", "#94a3b8", "#94a3b8", rot=ANG_W)                               # bague de buse
water.cyl_z(8, 6.6, 1.2, -0.05, 0.1, VOID, VOID, VOID, rot=ANG_W)                                            # orifice
water.cyl_z(8, 6.6, 2.5, 5.0, 5.8, WATER, "#2563eb", "#2563eb", rot=ANG_W)                                  # bande de couleur
water.cyl_z(8, 2.4, 1.3, 12.0, 15.2, "#0ea5e9", "#0284c7", "#0369a1")                                       # arrivee d'eau
water.cyl_z(8, 2.4, 1.7, 13.4, 14.0, "#94a3b8", "#64748b", "#64748b")                                        # raccord
water.cyl_y(10.6, 12.2, 1.0, 1.2, 3.0, "#e5e7eb", "#9ca3af")                                                 # manometre
water.box(10.2, 11.0, 3.0, 3.1, 11.8, 12.6, "#ef4444", "#ef4444")

# ---- lance-feu : bouteille de gaz, canon, veilleuse, bandes de danger
ANG_F = ("x", 22.5, (0, 6.0, 8.0))
fire = Model()
fire.box(3.0, 13.0, 0, 1.2, 2.5, 15.2, "#1f1f1f", "#111111", down=True)
for i in range(6):                                                                                          # bande de danger jaune/noire a l'avant
    fire.box(3.0 + i * 1.667, 3.0 + (i + 1) * 1.667, 0.0, 1.25, 2.5, 3.4, "#facc15" if i % 2 == 0 else "#111111", "#111111",
             front="#facc15" if i % 2 == 0 else "#111111")
fire.cyl_z(8, 5.0, 3.2, 8.5, 15.0, FIRE, "#b91c1c", "#dc2626", back="#dc2626")                              # bouteille de gaz
fire.cyl_z(8, 5.0, 3.5, 9.0, 9.6, "#f97316", "#c2410c", "#f97316")                                          # cerclage
fire.cyl_z(8, 5.0, 3.5, 13.4, 14.0, "#f97316", "#c2410c", "#f97316")
fire.box(7.2, 8.8, 8.2, 9.8, 11.0, 12.6, METAL, "#6e7685")                                                  # robinet
fire.cyl_z(8, 6.0, 1.5, 0.6, 9.0, "#4b5563", "#374151", "#4b5563", rot=ANG_F, back="#374151")               # canon
fire.cyl_z(8, 6.0, 2.1, 0.0, 1.2, "#111111", "#1f2937", "#0b0c0f", rot=ANG_F)                              # evasement
fire.cyl_z(8, 6.0, 1.0, -0.05, 0.1, VOID, VOID, VOID, rot=ANG_F)
fire.cyl_z(8, 6.0, 1.9, 3.0, 3.6, "#7f1d1d", "#7f1d1d", "#7f1d1d", rot=ANG_F)                              # ecran thermique
fire.cyl_z(8, 6.0, 1.9, 4.2, 4.8, "#7f1d1d", "#7f1d1d", "#7f1d1d", rot=ANG_F)
fire.box(7.7, 8.3, 7.6, 8.4, 0.6, 1.4, "#fb923c", "#f97316", rot=ANG_F)                                    # veilleuse
fire.box(10.6, 11.8, 5.0, 9.0, 7.5, 8.6, "#9ca3af", "#6b7280")                                              # flexible
fire.box(4.4, 5.6, 5.0, 9.0, 7.5, 8.6, "#9ca3af", "#6b7280")

# ---- lance-confettis : mortier incline, supports, bouteille de gaz
ANG_C = ("x", 45, (0, 4.5, 8.0))
conf = Model()
conf.box(3.0, 13.0, 0, 1.2, 3.0, 15.0, "#2d1b3d", "#1f1228", down=True)                                      # embase
conf.box(3.6, 5.0, 1.2, 6.0, 6.0, 12.0, "#6d28d9", "#4c1d95")                                               # supports
conf.box(11.0, 12.4, 1.2, 6.0, 6.0, 12.0, "#6d28d9", "#4c1d95")
conf.cyl_z(8, 5.0, 2.5, 1.0, 12.0, "#f472b6", "#db2777", "#ec4899", rot=ANG_C, back="#db2777")              # tube rose
for z1, col in ((3.0, "#facc15"), (5.6, "#8b5cf6"), (8.2, "#38bdf8")):                                         # anneaux de couleur
    conf.cyl_z(8, 5.0, 2.7, z1, z1 + 1.0, col, col, col, rot=ANG_C)
conf.cyl_z(8, 5.0, 3.2, 0.0, 1.1, "#be185d", "#9d174d", "#be185d", rot=ANG_C)                               # pavillon
conf.cyl_z(8, 5.0, 2.0, -0.05, 0.1, VOID, VOID, VOID, rot=ANG_C)                                            # bouche
for dx, dy, dz, col in ((-0.9, 0.3, -0.5, "#facc15"), (0.4, 0.6, -1.4, "#38bdf8"), (0.8, 0.2, -0.8, "#a3e635"), (-0.3, 0.9, -1.9, "#f43f5e"),
                        (0.0, 0.0, -0.3, "#ffffff")):                                                       # confettis a la sortie
    conf.box(8 + dx - 0.3, 8 + dx + 0.3, 7.2 + dy, 7.2 + dy + 0.6, 1.5 + dz, 2.1 + dz, col, col)
conf.cyl_y(12.6, 13.0, 1.2, 1.2, 5.6, "#9ca3af", "#6b7280")                                                  # petite bouteille de gaz
conf.box(12.0, 13.2, 5.6, 6.0, 12.4, 13.6, "#e5e7eb", "#9ca3af")


# =====================================================================================================
# ECRITURE DES MODELES
# =====================================================================================================
def write_json(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=1), encoding="utf-8")


models = RES / "models/block"
console_main = split_console(16.0, 16.0, 32.0001)
console_ext = split_console(0.0, 0.0, 16.0)
console_full = split_console(0.0, 0.0, 32.0001)
write_json(models / "regie_console_main.json", Model().to_json() | {"elements": console_main})
write_json(models / "regie_console_ext.json", Model().to_json() | {"elements": console_ext})
write_json(models / "regie_console_item.json", Model().to_json(DISPLAY_2) | {"elements": console_full})
for name, mdl in (("regie_rack", rack), ("smoke_machine", smoke), ("spark_machine", spark), ("water_cannon", water),
                  ("flame_thrower", fire), ("confetti_cannon", conf)):
    write_json(models / f"{name}.json", mdl.to_json(DISPLAY_1))


# ---- lumieres de scene : stroboscope, projecteur, boule a facettes (variantes eteint / allume)
def strobe(on):
    m = Model()
    m.box(3, 13, 0, 7, 3, 13, "#2a2f39", "#1b1e25", front="#1b1e25", down=True)
    m.box(2.5, 13.5, 0, 1.2, 2.5, 13.5, "#14161b", "#14161b", down=True)
    lens = "#ffffff" if on else "#cbd5e1"
    m.box(4, 12, 1.8, 5.8, 2.55, 3.0, lens, lens, front=lens)
    for i in range(4):                                                                   # barres de grille
        m.box(4 + i * 2.0 + 0.9, 4 + i * 2.0 + 1.2, 1.8, 5.8, 2.45, 2.6, "#14161b", "#14161b", front="#14161b")
    if on:
        m.box(3.4, 12.6, 1.4, 6.2, 2.4, 2.55, "#fde68a", "#fde68a", front="#fde68a")      # halo
    m.box(5.0, 11.0, 7.0, 7.6, 6.0, 10.0, "#14161b", "#14161b")                          # capot
    m.box(6.4, 9.6, 5.6, 7.0, 3.1, 3.5, "#0b0d12", "#0b0d12", front="#0b0d12")
    m.box(7.2, 8.8, 6.0, 6.6, 3.05, 3.15, "#34d399" if on else "#4b5563", "#34d399", front="#34d399" if on else "#4b5563")
    return m


def spot(on):
    m = Model()
    ang = ("x", 22.5, (0, 7.0, 7.5))
    m.box(2, 14, 0, 1.2, 2, 14, "#1f2937", "#111827", down=True)
    m.cyl_y(8, 8, 3.0, 1.2, 3.4, "#334155", "#1e293b")
    m.box(3.6, 4.8, 3.4, 10.0, 5.5, 11.0, "#475569", "#334155")
    m.box(11.2, 12.4, 3.4, 10.0, 5.5, 11.0, "#475569", "#334155")
    m.cyl_z(8, 7.0, 3.0, 2.0, 11.5, "#1e293b", "#0f172a", "#0f172a", rot=ang, back="#0f172a")
    m.cyl_z(8, 7.0, 3.4, 0.5, 2.0, "#334155", "#1e293b", "#334155", rot=ang)
    m.cyl_z(8, 7.0, 2.4, 0.3, 0.7, "#ffffff" if on else "#9ca3af", "#e5e7eb", "#ffffff" if on else "#9ca3af", rot=ang)
    m.cyl_z(8, 7.0, 3.2, 6.0, 6.6, "#a78bfa", "#7c3aed", "#a78bfa", rot=ang)
    return m


def ball(on):
    m = Model()
    m.box(7.5, 8.5, 12.5, 16.0, 7.5, 8.5, "#9ca3af", "#6b7280")                         # fil de suspension
    m.box(6.0, 10.0, 12.2, 13.0, 6.0, 10.0, "#4b5563", "#374151")
    cols = ("#ffffff", "#bfdbfe", "#fbcfe8", "#fef08a") if on else ("#e5e7eb", "#9ca3af", "#cbd5e1", "#6b7280")
    for i in range(10):
        y1 = 1.0 + i * 1.1
        dy = (y1 + 0.55) - 6.6
        r = max(0.6, math.sqrt(max(0.0, 5.6 * 5.6 - dy * dy)))
        m.cyl_y(8, 8, r, y1, y1 + 1.1, cols[i % 4], cols[(i + 1) % 4], step=0.7)
    return m


for name, fn in (("stage_strobe", strobe), ("stage_spot", spot)):
    for on in (False, True):
        write_json(models / f"{name}_{'on' if on else 'off'}.json", fn(on).to_json(DISPLAY_1))
for on in (False, True):
    write_json(models / f"mirror_ball_{'on' if on else 'off'}.json", ball(on).to_json(DISPLAY_1))

# etats de bloc
YROT = {"north": 0, "east": 90, "south": 180, "west": 270}
states = RES / "blockstates"
write_json(states / "regie_console.json", {"variants": {
    f"facing={f},part={p}": {"model": f"djparties:block/regie_console_{p}", "y": y} for f, y in YROT.items() for p in ("main", "ext")}})
for name in ("regie_rack", "smoke_machine", "water_cannon", "flame_thrower", "confetti_cannon"):
    write_json(states / f"{name}.json", {"variants": {f"facing={f}": {"model": f"djparties:block/{name}", "y": y} for f, y in YROT.items()}})
write_json(states / "spark_machine.json", {"multipart": [{"apply": {"model": "djparties:block/spark_machine"}}]})


for name in ("stage_strobe", "stage_spot"):
    write_json(states / f"{name}.json", {"variants": {f"facing={f},on={o}": {"model": f"djparties:block/{name}_{'on' if o == 'true' else 'off'}", "y": y}
                                                      for f, y in YROT.items() for o in ("false", "true")}})
write_json(states / "mirror_ball.json", {"variants": {f"on={o}": {"model": f"djparties:block/mirror_ball_{'on' if o == 'true' else 'off'}"} for o in ("false", "true")}})
variants = {}
for o in ("false", "true"):
    for p in range(8):
        variants[f"on={o},pattern={p}"] = {"model": "djparties:block/dance_floor_" + (f"p{p}" if o == "true" else "off")}
write_json(states / "dance_floor.json", {"variants": variants})
write_json(models / "dance_floor_off.json", {"parent": "minecraft:block/cube_all", "textures": {"all": "djparties:block/dance_floor_off"}})
for p in range(8):
    write_json(models / f"dance_floor_p{p}.json", {"parent": "minecraft:block/cube_all", "textures": {"all": f"djparties:block/dance_floor_{p}"}})

# modeles d'objets
items = RES / "models/item"
for name, fn in (("stage_strobe", "stage_strobe_off"), ("stage_spot", "stage_spot_off"), ("mirror_ball", "mirror_ball_off"), ("dance_floor", "dance_floor_p0")):
    write_json(items / f"{name}.json", {"parent": f"djparties:block/{fn}"})
write_json(items / "link_remote.json", {"parent": "minecraft:item/handheld", "textures": {"layer0": "djparties:item/link_remote"}})
write_json(items / "regie_console.json", {"parent": "djparties:block/regie_console_item"})
for name in ("regie_rack", "smoke_machine", "spark_machine", "water_cannon", "flame_thrower", "confetti_cannon"):
    write_json(items / f"{name}.json", {"parent": f"djparties:block/{name}"})

# tables de butin
for name in ("regie_console", "regie_rack", "smoke_machine", "spark_machine", "water_cannon", "flame_thrower", "confetti_cannon", "stage_strobe", "stage_spot", "mirror_ball", "dance_floor"):
    cond = [{"condition": "minecraft:survives_explosion"}]
    if name == "regie_console":
        cond.append({"condition": "minecraft:block_state_property", "block": "djparties:regie_console", "properties": {"part": "main"}})
    write_json(DATA / f"loot_tables/blocks/{name}.json", {"type": "minecraft:block", "pools": [{
        "rolls": 1.0, "bonus_rolls": 0.0, "entries": [{"type": "minecraft:item", "name": f"djparties:{name}"}], "conditions": cond}]})

# =====================================================================================================
# TEXTURE
# =====================================================================================================
S = 4  # surechantillonnage
tex = Image.new("RGBA", (TEX_W, TEX_H), (0, 0, 0, 0))


def font(px):
    return ImageFont.truetype(str(FONT), max(6, int(px * S)))


def painted(region, draw_fn, rotate180=False):
    x1, y1, x2, y2 = region
    w, h = x2 - x1, y2 - y1
    im = Image.new("RGBA", (w * S, h * S), "#0b0d12")
    draw_fn(ImageDraw.Draw(im), w * S, h * S)
    if rotate180:
        im = im.rotate(180)
    tex.paste(im.resize((w, h), Image.LANCZOS), (x1, y1))


def icon(dr, kind, cx, cy, r, col):
    """Petites icones lisibles : fumee, etincelles, eau, feu, confettis (tracees en pixels de surechantillonnage)."""
    if kind == "smoke":
        for dx, dy, rr in ((-0.5, 0.2, 0.55), (0.1, -0.2, 0.7), (0.6, 0.25, 0.5)):
            dr.ellipse([cx + dx * r - rr * r, cy + dy * r - rr * r, cx + dx * r + rr * r, cy + dy * r + rr * r], fill=col)
    elif kind == "spark":
        for a in range(8):
            ang = a * math.pi / 4
            rr = r if a % 2 == 0 else r * 0.55
            dr.line([cx, cy, cx + rr * math.cos(ang), cy + rr * math.sin(ang)], fill=col, width=max(2, int(r * 0.22)))
    elif kind == "water":
        dr.polygon([(cx, cy - r), (cx - r * 0.7, cy + r * 0.25), (cx + r * 0.7, cy + r * 0.25)], fill=col)
        dr.ellipse([cx - r * 0.7, cy - r * 0.25, cx + r * 0.7, cy + r * 0.95], fill=col)
    elif kind == "fire":
        dr.polygon([(cx, cy - r), (cx + r * 0.8, cy + r * 0.3), (cx + r * 0.4, cy + r * 0.95), (cx - r * 0.4, cy + r * 0.95), (cx - r * 0.8, cy + r * 0.3),
                    (cx - r * 0.2, cy - r * 0.1)], fill=col)
    elif kind == "confetti":
        for dx, dy, c in ((-0.6, -0.3, "#facc15"), (0.5, -0.6, "#38bdf8"), (0.1, 0.1, col), (-0.3, 0.6, "#a3e635"), (0.7, 0.4, "#f43f5e")):
            dr.rectangle([cx + dx * r - r * 0.22, cy + dy * r - r * 0.22, cx + dx * r + r * 0.22, cy + dy * r + r * 0.22], fill=c)


KINDS = (("smoke", SMOKE), ("spark", SPARK), ("water", WATER), ("fire", FIRE), ("confetti", CONFETTI))


def draw_main_screen(dr, w, h):
    dr.rectangle([0, 0, w, h], fill="#0e1118")
    dr.rectangle([0, 0, w, h * 0.16], fill="#171c27")
    dr.rectangle([w * 0.03, h * 0.05, w * 0.07, h * 0.11], fill="#22d3ee")
    dr.text((w * 0.1, h * 0.08), "REGIE", font=font(5.2), fill="#e5e7eb", anchor="lm")
    dr.text((w * 0.97, h * 0.08), "5 / 5", font=font(5.2), fill="#34d399", anchor="rm")
    tile = w / 5
    for i, (kind, col) in enumerate(KINDS):                       # cinq tuiles : une par machine
        x0 = i * tile + tile * 0.08
        dr.rounded_rectangle([x0, h * 0.22, x0 + tile * 0.84, h * 0.58], radius=int(S * 1.4), fill="#1a202c", outline=col, width=max(2, S // 2))
        icon(dr, kind, x0 + tile * 0.42, h * 0.38, tile * 0.27, col)
        dr.rounded_rectangle([x0 + tile * 0.1, h * 0.52, x0 + tile * 0.74, h * 0.555], radius=2, fill=col)
    for i, col in enumerate(("#f43f5e", "#f59e0b", "#34d399", "#22d3ee")):  # groupes de lumieres
        y = h * (0.67 + i * 0.075)
        dr.rounded_rectangle([w * 0.05, y, w * 0.95, y + h * 0.04], radius=3, fill="#161b26")
        dr.rounded_rectangle([w * 0.05, y, w * (0.25 + 0.2 * ((i * 3) % 4)), y + h * 0.04], radius=3, fill=col)


def draw_side_screen(dr, w, h):
    dr.rectangle([0, 0, w, h], fill="#0e1118")
    for i, (kind, col) in enumerate(KINDS):
        y = h * (0.1 + i * 0.17)
        dr.ellipse([w * 0.06, y, w * 0.06 + h * 0.12, y + h * 0.12], fill="#34d399")
        dr.rounded_rectangle([w * 0.3, y + h * 0.02, w * (0.45 + 0.1 * i), y + h * 0.1], radius=2, fill=col)


def draw_rack_front(dr, w, h):
    dr.rectangle([0, 0, w, h], fill="#1c2029")
    dr.rounded_rectangle([w * 0.06, h * 0.05, w * 0.94, h * 0.30], radius=4, fill="#0b0d12", outline="#3b4250", width=S // 2)
    for i in range(5):                                                         # barres de signal
        hh = h * (0.05 + i * 0.035)
        dr.rectangle([w * (0.14 + i * 0.07), h * 0.27 - hh, w * (0.19 + i * 0.07), h * 0.27], fill="#22d3ee")
    dr.text((w * 0.92, h * 0.175), "RF", font=font(5), fill="#22d3ee", anchor="rm")
    for r in range(4):                                                         # rangees de voyants
        y = h * (0.36 + r * 0.075)
        for i, (kind, col) in enumerate(KINDS):
            dr.ellipse([w * (0.1 + i * 0.17), y, w * (0.1 + i * 0.17) + h * 0.04, y + h * 0.04], fill=col if (r + i) % 3 else "#2b303b")
    for i in range(4):
        y = h * (0.68 + i * 0.07)
        dr.rectangle([w * 0.08, y, w * 0.92, y + h * 0.045], fill="#0b0d12", outline="#2f3541", width=1)
        dr.ellipse([w * 0.12, y + h * 0.008, w * 0.12 + h * 0.03, y + h * 0.038], fill="#34d399")


def draw_keys(dr, w, h):
    dr.rectangle([0, 0, w, h], fill="#c3c8d4")
    for r in range(4):
        for c in range(14):
            x = w * (0.04 + c * 0.0625)
            y = h * (0.1 + r * 0.17)
            col = "#2a2f39" if not (r == 0 and c in (1, 3, 5, 7, 9)) else ("#ef4444" if c == 1 else "#f59e0b" if c == 3 else "#34d399" if c == 5 else "#22d3ee" if c == 7 else "#a78bfa")
            dr.rounded_rectangle([x, y, x + w * 0.052, y + h * 0.14], radius=2, fill=col)
    dr.rounded_rectangle([w * 0.2, h * 0.8, w * 0.7, h * 0.94], radius=3, fill="#2a2f39")


def draw_ctrl(dr, w, h):
    """Plan incline du controleur (15,4 x 11,5 unites), dessine tel que le voit l'operateur : bord avant en bas ; tourne de 180 degres ensuite."""
    dr.rectangle([0, 0, w, h], fill="#262b34")
    dr.rounded_rectangle([w * 0.008, h * 0.01, w * 0.992, h * 0.99], radius=int(S * 1.6), outline="#3b4250", width=S)
    u = w / 15.4

    def Y(d):
        return h - d * u

    for i, (kind, col) in enumerate(KINDS):                                  # cinq boutons : socle + icone au-dessus
        vx = 1.7 + i * 2.5
        dr.rounded_rectangle([(vx - 1.2) * u, Y(2.8), (vx + 1.2) * u, Y(0.8)], radius=int(S * 1.2), fill="#10131a", outline=col, width=S // 2)
        icon(dr, kind, vx * u, Y(4.1), u * 0.95, col)
    dr.rounded_rectangle([12.9 * u, Y(3.4), 15.1 * u, Y(0.6)], radius=int(S * 1.2), fill="#10131a", outline="#ef4444", width=S // 2)
    dr.text((14.0 * u, Y(4.3)), "STOP", font=font(4.4), fill="#ef4444", anchor="mm")
    for i, col in enumerate(("#f43f5e", "#f59e0b", "#34d399", "#22d3ee", "#a78bfa", "#e5e7eb")):   # six rails de curseurs
        vx = 1.1 + i * 2.2
        dr.rounded_rectangle([(vx - 0.2) * u, Y(10.8), (vx + 0.2) * u, Y(5.6)], radius=3, fill="#07080a")
        for k in range(8):
            y = Y(5.8 + k * 0.62)
            dr.line([(vx + 0.45) * u, y, (vx + 0.45 + (0.5 if k % 4 == 0 else 0.25)) * u, y], fill="#5b6373", width=2)
        dr.rectangle([(vx - 0.35) * u, Y(11.0), (vx + 0.35) * u, Y(10.85)], fill=col)


painted(SCREEN_MAIN, draw_main_screen)
painted(SCREEN_SIDE, draw_side_screen)
painted(RACK_FRONT, draw_rack_front)
painted(KEYS, draw_keys, rotate180=True)
painted(CTRL_TOP, draw_ctrl, rotate180=True)
for color, i in palette.items():
    px, py = PAL_X0 + (i % 32) * CELL, (i // 32) * CELL
    r, g, b = int(color[1:3], 16), int(color[3:5], 16), int(color[5:7], 16)
    ImageDraw.Draw(tex).rectangle([px, py, px + CELL - 1, py + CELL - 1], fill=(r, g, b, 255))
out = RES / "textures/block/regie.png"
out.parent.mkdir(parents=True, exist_ok=True)
tex.save(out)
print("console : principale", len(console_main), "exterieure", len(console_ext), "| rack", len(rack.elements), "| fumee", len(smoke.elements),
      "| spark", len(spark.elements), "| eau", len(water.elements), "| feu", len(fire.elements), "| confettis", len(conf.elements),
      "| palette", len(palette))
print("ecrit", out)


# ---- sol lumineux : 8 motifs + eteint (16 x 16)
PAT = [("#ec4899", "#22d3ee"), ("#facc15", "#3b82f6"), None, None, None, ("#ef4444", "#f8fafc"), ("#34d399", "#8b5cf6"), None]
RAINBOW = ["#ef4444", "#f97316", "#facc15", "#34d399", "#3b82f6", "#8b5cf6"]


def floor_tex(kind, p=None):
    im = Image.new("RGBA", (16, 16), "#07080a")
    d = ImageDraw.Draw(im)
    for ty in range(4):
        for tx in range(4):
            if kind == "off":
                col = ["#14161b", "#1b1e25"][(tx + ty) % 2]
            elif PAT[p] is not None:
                col = PAT[p][(tx + ty) % 2]
            elif p == 2:
                col = RAINBOW[(ty + 1) % 6]
            elif p == 3:
                col = RAINBOW[(tx * 2 + 1) % 6]
            elif p == 4:
                col = RAINBOW[(tx + ty) % 6]
            else:
                col = RAINBOW[(tx * 4 + ty) % 6]
            d.rectangle([tx * 4 + 1, ty * 4 + 1, tx * 4 + 3, ty * 4 + 3], fill=col)
    return im


tdir = RES / "textures/block"
floor_tex("off").save(tdir / "dance_floor_off.png")
for p in range(8):
    floor_tex("on", p).save(tdir / f"dance_floor_{p}.png")
idir = RES / "textures/item"
idir.mkdir(parents=True, exist_ok=True)
rem = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
dr = ImageDraw.Draw(rem)
dr.rectangle([6, 5, 10, 14], fill="#2a2f39", outline="#14161b")
dr.rectangle([7, 7, 9, 8], fill="#22d3ee")
dr.rectangle([7, 10, 9, 11], fill="#f97316")
dr.rectangle([7, 12, 9, 13], fill="#ec4899")
dr.rectangle([7, 1, 9, 5], fill="#8b93a3")
dr.rectangle([6, 0, 10, 1], fill="#22d3ee")
dr.point([(4, 1), (12, 1), (3, 2), (13, 2)], fill="#22d3ee")
rem.save(idir / "link_remote.png")
print("sol et telecommande ecrits")
