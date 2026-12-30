"""Membuat tekstur aura (jalankan dari folder repo). Butuh numpy dan Pillow."""
import numpy as np
from PIL import Image

OUT = 'src/main/resources/assets/reflexpower/textures/aura/'
W, H, FRAMES = 128, 192, 8


def smooth(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def flame_frame(t):
    """Satu frame selubung api; t = 0..1 dan gerakannya berulang mulus."""
    xs = (np.arange(W) + 0.5) / W * 2 - 1
    ys = 1 - (np.arange(H) + 0.5) / H          # 0 = bawah, 1 = atas
    x, y = np.meshgrid(xs, ys)
    tau = 2 * np.pi

    # Lidah api di sisi: gerigi tajam yang merambat ke atas.
    def teeth(phase, freq, speed):
        s = (y * freq - t * speed + phase) % 1.0
        return (1 - s) ** 2.2                   # naik tajam, turun halus

    side = np.where(x < 0, 0.0, 0.37)
    width = 0.60 * np.sin(np.pi * np.clip(y * 0.70 + 0.16, 0, 1)) ** 0.55
    width = width * (1 + 0.42 * teeth(side, 4.0, 1) + 0.16 * teeth(side * 2 + 0.2, 9.0, 2))
    # Puncak: beberapa ujung api dengan tinggi berbeda.
    top = np.full_like(x, 0.62)
    for cx, h, w, ph in ((0.0, 0.36, 0.34, 0.0), (-0.32, 0.27, 0.23, 0.33), (0.33, 0.29, 0.23, 0.66),
                         (-0.56, 0.12, 0.18, 0.8), (0.57, 0.15, 0.18, 0.15)):
        wob = 0.05 * np.sin(tau * (t + ph) + y * 9)
        peak = np.clip(1 - np.abs(x - cx - wob) / w, 0, 1) ** 1.7
        top = np.maximum(top, 0.62 + h * peak * (0.85 + 0.15 * np.sin(tau * (t + ph))))

    wobble = 0.045 * np.sin(y * 13 - tau * t * 2) * y
    r = np.abs(x + wobble) / np.maximum(width, 1e-3)
    d = np.maximum(r, y / np.maximum(top, 1e-3))  # 1 = tepi luar

    outline = smooth(0.78, 0.88, d) * (1 - smooth(0.96, 1.03, d))
    band = smooth(0.55, 0.68, d) * (1 - smooth(0.80, 0.86, d))
    inner = 1 - smooth(0.96, 1.02, d)
    alpha = np.clip(outline * 0.95 + band * 0.55 + inner * 0.16, 0, 1)

    # Garis-garis energi yang naik di bagian dalam.
    streak = np.clip(np.sin(x * 23 + np.sin(y * 7) * 1.5) * np.sin((y * 3 - t) * tau + x * 11), 0, 1) ** 3
    alpha = np.clip(alpha + streak * inner * smooth(0.25, 0.7, d) * 0.45, 0, 1)
    return alpha * smooth(0.0, 0.07, y)


def save(name, alpha):
    a = (np.clip(alpha, 0, 1) * 255).astype(np.uint8)
    white = np.full_like(a, 255)
    # versi warna: putih + alpha; versi glow: abu-abu di atas hitam (untuk blending aditif)
    Image.fromarray(np.dstack([white, white, white, a]), 'RGBA').save(OUT + name + '.png')
    Image.fromarray(np.dstack([a, a, a, white]), 'RGBA').save(OUT + name + '_glow.png')


save('flame', np.hstack([flame_frame(i / FRAMES) for i in range(FRAMES)]))

# Cincin di tanah
n = 128
g = (np.arange(n) + 0.5) / n * 2 - 1
x, y = np.meshgrid(g, g)
r, ang = np.hypot(x, y), np.arctan2(y, x)
ring = np.exp(-((r - 0.82) / 0.055) ** 2) + 0.55 * np.exp(-((r - 0.60) / 0.025) ** 2)
swirl = np.clip(np.sin(ang * 6 + r * 11), 0, 1) ** 4 * smooth(0.3, 0.6, r) * (1 - smooth(0.78, 0.95, r))
save('ring', ring * (0.75 + 0.25 * np.sin(ang * 9)) + 0.6 * swirl)
