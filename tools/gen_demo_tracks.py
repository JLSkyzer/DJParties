#!/usr/bin/env python3
"""Fabrique deux morceaux de demonstration (musique de synthese, libre de droits) pour les films et essais automatiques.

    python tools/gen_demo_tracks.py build/demo-tracks      # ecrit des .wav ; ffmpeg les passe en .ogg

Piste A "Neon Pulse" 124 BPM (la mineur), piste B "Midnight Groove" 128 BPM (re mineur) : grosse caisse, charleston,
basse, accords, claps / arpege. 32 mesures chacune.
"""
import pathlib
import sys
import wave

import numpy as np

SR = 44100
rng = np.random.default_rng(7)


def env_exp(n, decay):
    return np.exp(-np.arange(n) / (SR * decay))


def kick(n=int(SR * 0.35)):
    t = np.arange(n) / SR
    f = 50 + 110 * np.exp(-t * 28)
    phase = 2 * np.pi * np.cumsum(f) / SR
    return np.sin(phase) * env_exp(n, 0.12) * 0.95


def hat(n=int(SR * 0.06), open_=False):
    n = int(SR * (0.25 if open_ else 0.05))
    noise = rng.standard_normal(n)
    hp = noise - np.convolve(noise, np.ones(8) / 8, mode="same")
    return hp * env_exp(n, 0.2 if open_ else 0.02) * 0.28


def clap(n=int(SR * 0.22)):
    noise = rng.standard_normal(n)
    bp = np.convolve(noise, np.ones(4) / 4, mode="same")
    e = env_exp(n, 0.07)
    for k in (0, 0.012, 0.024):
        e[int(k * SR):] *= 1.0
    return bp * e * 0.55


def saw(freq, n, detune=0.0):
    t = np.arange(n) / SR
    out = np.zeros(n)
    for h in range(1, 8):
        out += np.sin(2 * np.pi * freq * (1 + detune) * h * t) / h
    return out / 2


def render(bpm, root, scale, name, bars=32, style="house"):
    beat = 60.0 / bpm
    total = int(SR * beat * 4 * bars)
    mix = np.zeros(total + SR)
    k = kick()
    h = hat()
    ho = hat(open_=True)
    c = clap()
    chords = [(0, 3, 7), (-2, 2, 5), (-4, 0, 3), (-5, -1, 2)]
    for bar in range(bars):
        bs = bar * 4 * beat
        # grosse caisse sur chaque temps (la premiere et la derniere mesure par blocs de 8 sont allegees : respirations)
        quiet = bar % 8 == 7
        for b in range(4):
            if not quiet or b == 0:
                i = int((bs + b * beat) * SR)
                mix[i:i + len(k)] += k
        # charleston : contretemps
        for b in range(4):
            i = int((bs + b * beat + beat / 2) * SR)
            mix[i:i + len(ho)] += ho * 0.6
            if style == "groove":
                for s in (0.25, 0.75):
                    j = int((bs + b * beat + s * beat) * SR)
                    mix[j:j + len(h)] += h * 0.7
        if bar >= 2:
            for b in (1, 3):
                i = int((bs + b * beat) * SR)
                mix[i:i + len(c)] += c
        # basse : croche sur les contretemps
        chord = chords[(bar // 2) % 4]
        for b in range(4):
            for off in (0.5,):
                f = root * 2 ** ((chord[0]) / 12) / 2
                n = int(beat * 0.45 * SR)
                i = int((bs + b * beat + off * beat) * SR)
                note = saw(f, n) * env_exp(n, 0.25) * 0.5
                mix[i:i + n] += note
        # accords tenus (a partir de la mesure 4)
        if bar >= 4 and not quiet:
            n = int(beat * 4 * SR)
            i = int(bs * SR)
            pad = np.zeros(n)
            for semitone in chord:
                pad += saw(root * 2 ** ((semitone + 12) / 12), n, 0.002) * 0.12
            fade = np.minimum(1, np.arange(n) / (SR * 0.3)) * np.minimum(1, (n - np.arange(n)) / (SR * 0.3))
            mix[i:i + n] += pad * fade
        # arpege (groove)
        if style == "groove" and bar >= 8:
            for step in range(16):
                semitone = chord[step % 3] + (12 if step % 4 == 3 else 24)
                n = int(beat * 0.22 * SR)
                i = int((bs + step * beat / 4) * SR)
                mix[i:i + n] += saw(root * 2 ** (semitone / 12), n) * env_exp(n, 0.08) * 0.14
    mix = mix[:total]
    mix = np.tanh(mix * 1.1) * 0.9
    out = np.stack([mix, mix], axis=1)
    path = pathlib.Path(sys.argv[1]) / f"{name}.wav"
    path.parent.mkdir(parents=True, exist_ok=True)
    with wave.open(str(path), "wb") as w:
        w.setnchannels(2)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes((out * 32767).astype(np.int16).tobytes())
    print("ecrit", path, f"{total / SR:.1f} s", bpm, "BPM")


render(124, 110.0, "minor", "neon_pulse", style="house")
render(128, 73.42, "minor", "midnight_groove", style="groove")
