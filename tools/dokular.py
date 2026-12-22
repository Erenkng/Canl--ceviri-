"""Dört malzemenin döşenebilir (kenarı belli olmayan) dokusunu üretir.

Çıktı yalnızca saydamlık maskesidir; rengi uygulama temadan verir.
Kullanım: python3 tools/dokular.py app/src/main/res/drawable-nodpi
"""
import sys
from pathlib import Path

import numpy as np
from PIL import Image
from scipy.ndimage import gaussian_filter, map_coordinates

N = 768


def noise(rng, sigma):
    """Kenarları birbirine bağlanan, 0 ortalamalı, 1 sapmalı gürültü."""
    n = gaussian_filter(rng.standard_normal((N, N)), sigma, mode="wrap")
    return (n - n.mean()) / n.std()


def warp(img, dx, dy):
    y, x = np.mgrid[0:N, 0:N].astype(float)
    return map_coordinates(img, [y + dy, x + dx], order=1, mode="grid-wrap")


def kil(rng):
    """Pişmemiş kil: ince kum ve seyrek mineral taneleri."""
    a = 0.18 * np.clip(noise(rng, 0.6), 0, 3) / 3
    y, x = np.mgrid[0:N, 0:N]
    for _ in range(620):
        cy, cx = rng.random(2) * N
        r = 0.7 + rng.gamma(1.4, 0.75)
        ang, squash = rng.random() * np.pi, 0.55 + rng.random() * 0.45
        dy = (y - cy + N / 2) % N - N / 2
        dx = (x - cx + N / 2) % N - N / 2
        u = dx * np.cos(ang) + dy * np.sin(ang)
        v = (-dx * np.sin(ang) + dy * np.cos(ang)) / squash
        a += (0.18 + 0.5 * rng.random()) * np.clip(r + 0.5 - np.hypot(u, v), 0, 1)
    return a


def yosun(rng):
    """Yosun: her biri kendi yönüne kıvrılan kısa lifler."""
    a = np.zeros((N, N))
    flow = noise(rng, 60) * 1.3
    for _ in range(9000):
        py, px = rng.random(2) * N
        ang = flow[int(py), int(px)] + rng.normal(0, 0.55)
        bend, strength = rng.normal(0, 0.09), 0.10 + 0.32 * rng.random()
        length = rng.integers(8, 24)
        for t in range(length):
            a[int(py) % N, int(px) % N] += strength * np.sin(np.pi * (t + 1) / (length + 1))
            py, px, ang = py + np.sin(ang), px + np.cos(ang), ang + bend
    return 0.85 * gaussian_filter(a, 0.7, mode="wrap")


def sedef(rng):
    """Sedef: kabuğun büyüme halkaları gibi kıvrılan yumuşak bantlar."""
    field = noise(rng, 96) * 1.15 + noise(rng, 34) * 0.12
    bands = 0.5 + 0.5 * np.sin(field * 2 * np.pi)
    fine = 0.5 + 0.5 * np.sin(field * 2 * np.pi * 4 + noise(rng, 50))
    return 0.13 * bands**2 + 0.045 * fine**3 + 0.03 * np.clip(noise(rng, 0.6), 0, 3)


def gece_tasi(rng):
    """Gece taşı: ince grenli zemin üzerinde dallanan mineral damarları."""
    def vein(sigma, width, gate):
        n = warp(noise(rng, sigma), noise(rng, 9) * 5, noise(rng, 9) * 5)
        gy, gx = np.gradient(n)
        dist = np.abs(n) / (np.hypot(gx, gy) + 1e-3)
        mask = np.clip(noise(rng, 55) - gate, 0, 1)
        return np.exp(-((dist / width) ** 2)) * mask

    a = 0.72 * vein(70, 1.1, 0.0) + 0.42 * vein(38, 0.7, 0.35)
    return a + 0.10 * np.clip(noise(rng, 0.55), 0, 3) / 3


out = Path(sys.argv[1])
for i, make in enumerate((kil, yosun, sedef, gece_tasi)):
    alpha = np.clip(make(np.random.default_rng(1071 + i)), 0, 1)
    rgba = np.full((N, N, 4), 255, np.uint8)
    rgba[..., 3] = (alpha * 255).astype(np.uint8)
    Image.fromarray(rgba).save(out / f"doku_{make.__name__}.webp", quality=60, alpha_quality=100, method=6)
