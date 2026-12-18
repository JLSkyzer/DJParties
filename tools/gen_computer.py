#!/usr/bin/env python3
"""Genere le modele de l'ordinateur (un bloc : ecran, clavier, souris) et sa texture 128 x 64.

    python tools/gen_computer.py

Ecrit textures/block/computer.png, models/block/computer.json (sans cle) et computer_usb.json (cle enfichee sur le cote).
Meme principe que gen_turntable.py : une palette de cellules de 4 x 4 pixels et deux zones peintes (ecran, clavier).
"""
import json
import pathlib

from PIL import Image, ImageDraw

ROOT = pathlib.Path(__file__).resolve().parent.parent
RES = ROOT / "src/main/resources/assets/djparties"
W, H = 128, 64
PAL_X0 = 64
palette = {}


def cell_uv(color):
    color = color.lower()
    if color not in palette:
        palette[color] = len(palette)
    i = palette[color]
    px, py = PAL_X0 + (i % 16) * 4 + 1, (i // 16) * 4 + 1
    return [px * 16 / W, py * 16 / H, (px + 2) * 16 / W, (py + 2) * 16 / H]


def px_uv(x1, y1, x2, y2):
    return [x1 * 16 / W, y1 * 16 / H, x2 * 16 / W, y2 * 16 / H]


def box(x1, x2, y1, y2, z1, z2, color, side=None, faces=None):
    side = side or color
    f = {k: {"uv": [round(v, 4) for v in cell_uv(side)], "texture": "#0"} for k in ("north", "south", "east", "west", "down")}
    f["up"] = {"uv": [round(v, 4) for v in cell_uv(color)], "texture": "#0"}
    for k, uv in (faces or {}).items():
        f[k] = {"uv": [round(v, 4) for v in uv], "texture": "#0"}
    return {"from": [x1, y1, z1], "to": [x2, y2, z2], "faces": f}


SCREEN_UV = px_uv(0, 0, 64, 40)
KEYS_UV = px_uv(0, 42, 60, 62)


def base_elements():
    return [
        box(4.5, 11.5, 0, 0.8, 7.5, 11.5, "#2b303b"),                                   # pied
        box(7.2, 8.8, 0.8, 4.6, 8.6, 10.2, "#3a404c"),                                   # col
        box(1.2, 14.8, 4.2, 14.4, 6.6, 9.0, "#15181e", "#20242d"),                        # boitier de l'ecran
        box(1.9, 14.1, 4.9, 13.7, 6.55, 6.6, "#0b0d12", "#0b0d12", {"north": SCREEN_UV}),  # dalle peinte
        box(2.6, 13.4, 0, 0.9, 1.0, 5.0, "#c3c8d4", "#8b93a3", {"up": KEYS_UV}),           # clavier
        box(13.9, 15.3, 0, 0.7, 2.2, 4.2, "#c3c8d4", "#8b93a3"),                          # souris
        box(0.6, 3.0, 0, 3.2, 8.4, 11.8, "#20242d", "#171a20"),                           # petite unite centrale
        box(0.9, 2.7, 2.2, 2.6, 8.35, 8.4, "#22d3ee", "#22d3ee"),                         # voyant
    ]


def usb_elements():
    return [
        box(14.8, 15.6, 8.4, 9.0, 7.2, 8.4, "#c3c8d4", "#8b93a3"),                       # embout metal
        box(15.6, 16.0, 8.1, 9.3, 6.9, 8.7, "#2563eb", "#1d4ed8"),                       # corps de la cle
    ]


def model(elements):
    return {"texture_size": [W, H], "textures": {"0": "djparties:block/computer", "particle": "djparties:block/computer"},
            "elements": elements,
            "display": {"gui": {"rotation": [30, 225, 0], "scale": [0.62, 0.62, 0.62]},
                        "ground": {"scale": [0.5, 0.5, 0.5], "translation": [0, 3, 0]},
                        "fixed": {"rotation": [0, 180, 0], "scale": [0.6, 0.6, 0.6]}}}


base = base_elements()
with_usb = base + usb_elements()
(RES / "models/block").mkdir(parents=True, exist_ok=True)
(RES / "models/block/computer.json").write_text(json.dumps(model(base), indent=1), encoding="utf-8")
(RES / "models/block/computer_usb.json").write_text(json.dumps(model(with_usb), indent=1), encoding="utf-8")

# ------------------------------------------------------------------ texture
tex = Image.new("RGBA", (W, H), (0, 0, 0, 0))
dr = ImageDraw.Draw(tex)
# ecran 64 x 40 : maquette de l'application (titre, liste de sons, forme d'onde)
dr.rectangle([0, 0, 63, 39], fill="#0b0d12")
dr.rectangle([0, 0, 63, 4], fill="#151922")
dr.rectangle([2, 1, 3, 3], fill="#22d3ee")
dr.rectangle([6, 2, 22, 2], fill="#e8eaf0")
dr.rectangle([40, 1, 61, 3], fill="#3b2430")
for i in range(5):
    y = 8 + i * 4
    dr.rectangle([2, y, 40, y + 2], fill="#22d3ee" if i == 1 else "#181c26")
    dr.rectangle([4, y + 1, 20 + (i * 5) % 14, y + 1], fill="#e8eaf0" if i == 1 else "#8c93a6")
dr.rectangle([44, 8, 61, 22], fill="#151922")
dr.rectangle([46, 10, 59, 11], fill="#22d3ee")
dr.rectangle([46, 14, 54, 14], fill="#8c93a6")
dr.rectangle([46, 17, 56, 17], fill="#8c93a6")
dr.rectangle([2, 29, 61, 37], fill="#151922")
for x in range(3, 61):
    h = 1 + int(3.5 * (1 + __import__("math").sin(x * 0.55) * __import__("math").sin(x * 0.13)))
    dr.line([x, 33 - h, x, 33 + h], fill="#22d3ee")
for x, c in ((14, "#f43f5e"), (30, "#34d399"), (48, "#f59e0b")):
    dr.line([x, 29, x, 37], fill=c)
# clavier 60 x 20
dr.rectangle([0, 42, 59, 61], fill="#aab0bf")
for r in range(4):
    for k in range(13):
        x = 2 + k * 4.4
        y = 44 + r * 4.3
        dr.rectangle([x, y, x + 3, y + 2.6], fill="#e8ebf2")
dr.rectangle([14, 59, 44, 60], fill="#e8ebf2")
for color, i in palette.items():
    px, py = PAL_X0 + (i % 16) * 4, (i // 16) * 4
    dr.rectangle([px, py, px + 3, py + 3], fill=color)
out = RES / "textures/block/computer.png"
tex.save(out)
print("ecrit", out, "palette", len(palette))
