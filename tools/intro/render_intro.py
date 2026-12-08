# Intro « L » de Lumio — rendu haute qualité hors ligne (1920x1080, 30 i/s)
# Lumière linéaire, anticrénelage au sous-pixel, flou de mouvement (sous-images), bloom multi-rayons, vignettage, grain.
import numpy as np, math, random, subprocess, sys
from scipy.ndimage import gaussian_filter, zoom as nd_zoom

W, H = 1920, 1080
FPS = 30
DUR = 3.2            # secondes
SUB = 5              # sous-images par image (flou de mouvement)
OUT = sys.argv[1] if len(sys.argv) > 1 else '/home/claude/intro/lumio_intro.mp4'
PREVIEW = '--preview' in sys.argv

def srgb(h):  # '#RRGGBB' → linéaire
    c = np.array([int(h[i:i+2], 16) for i in (1, 3, 5)], np.float32) / 255
    return np.where(c <= 0.04045, c / 12.92, ((c + 0.055) / 1.055) ** 2.4).astype(np.float32)

REDS = None
RED = srgb('#E50914'); RED_D = srgb('#B20710'); RED_DD = srgb('#5C0408'); RED_L = srgb('#FF4D4D')
SPECTRUM = [srgb(c) for c in ['#E50914', '#FF2E63', '#FF5DA2', '#C724E8', '#7B2CFF', '#3D5AFE', '#1E90FF',
                              '#00B8F0', '#00D1C1', '#3DDC84', '#FFD400', '#FF9500', '#FF4E1A', '#B20710']]

# ——— Géométrie du L (en pixels écran, caméra au repos) ———
LH = H * 0.44                 # hauteur
LW = LH * 0.235               # épaisseur des rubans
FOOT = LH * 0.62              # longueur du pied
X0 = W / 2 - FOOT / 2         # bord gauche
TOP = H / 2 - LH / 2
BOT = H / 2 + LH / 2
PIV = np.array([X0 + FOOT / 2, H / 2])

# ——— Bandes de lumière (dans l'épaisseur de la barre) ———
rng = random.Random(7)
N = 150
STRIPS = []
for i in range(N):
    u0 = i / N + (rng.random() - 0.5) * 0.4 / N          # position sur la largeur du L (0 = bord gauche, 1 = bout du pied)
    STRIPS.append(dict(
        u=u0, w=(1 / N) * (0.3 + rng.random() * 0.6),
        col=SPECTRUM[rng.randrange(len(SPECTRUM))], gain=0.55 + rng.random() * 0.9,
        red=[srgb(c) for c in ('#E50914', '#B20710', '#FF2A2A', '#831010', '#FF4D4D', '#C11119')][rng.randrange(6)],
        hot=rng.random() < 0.06, speed=(rng.random() - 0.5) * 1.6, len=0.8 + rng.random() * 1.6,
        die=2.55 + rng.random() * 0.45, born=rng.random() * 0.25))

def clamp(x, a=0.0, b=1.0): return max(a, min(b, x))
def ph(t, a, b): return clamp((t - a) / (b - a))
def ease_out(x): return 1 - (1 - x) ** 3
def ease_inout(x): return x * x * (3 - 2 * x)

def camera(t):
    """Zoom et décalage : léger rapprochement, puis plongée exponentielle recentrée sur la barre."""
    push = ease_inout(ph(t, 0.9, 1.45))
    d = ph(t, 1.35, 2.75)
    dive = d ** 2.6
    z = (1 + 0.07 * push) * math.exp(math.log(38) * dive)
    shift = (W / 2 - PIV[0]) * ease_inout(clamp(d * 1.4))
    return z, shift, d

def to_screen(x, y, z, shift):
    return PIV[0] + (x - PIV[0]) * z + shift, PIV[1] + (y - PIV[1]) * z

def cov(lo, hi, n):
    """Couverture anticrénelée de l'intervalle [lo, hi] sur les pixels 0..n-1 → (i0, i1, poids)."""
    i0 = max(int(math.floor(lo)), 0); i1 = min(int(math.ceil(hi)), n)
    if i1 <= i0: return None
    p = np.arange(i0, i1, dtype=np.float32)
    w = np.clip(np.minimum(p + 1, hi) - np.maximum(p, lo), 0, 1)
    return i0, i1, w

def fill(img, alpha_acc, x0, y0, x1, y1, color_fn, a=1.0, add=False):
    cx = cov(x0, x1, W); cy = cov(y0, y1, H)
    if cx is None or cy is None or a <= 0: return
    (i0, i1, wx), (j0, j1, wy) = cx, cy
    m = (wy[:, None] * wx[None, :]) * a
    col = color_fn(np.arange(i0, i1, dtype=np.float32), np.arange(j0, j1, dtype=np.float32))
    reg = img[j0:j1, i0:i1]
    if add:
        reg += col * m[..., None]
    else:
        reg *= (1 - m[..., None]); reg += col * m[..., None]

def render(t):
    img = np.zeros((H, W, 3), np.float32)
    z, sh, d = camera(t)
    stem = ease_out(ph(t, 0.25, 0.62))
    foot = ease_out(ph(t, 0.52, 0.88))
    letter_a = 1 - ph(t, 1.55, 1.85)
    sweep = ph(t, 0.95, 1.45)

    def S(x, y): return to_screen(x, y, z, sh)

    if letter_a > 0:
        # Pied : dégradé rouge sombre → rouge, éclairé par le dessus
        if foot > 0:
            ax, ay = S(X0, BOT - LW); bx, by = S(X0 + FOOT * foot, BOT)
            def fcol(xs, ys, ax=ax, bx=bx, ay=ay, by=by):
                u = np.clip((xs - ax) / max(S(X0 + FOOT, 0)[0] - ax, 1), 0, 1)[None, :, None]
                v = np.clip((ys - ay) / max(by - ay, 1), 0, 1)[:, None, None]
                c = RED_D * (1 - u) + RED * u
                return c * (1.05 - 0.25 * v)
            fill(img, None, ax, ay, bx, by, fcol, letter_a)
            # Ombre portée de la barre sur le pied (le ruban est plié)
            sx0, sy0 = S(X0 + LW, BOT - LW); sx1, sy1 = S(X0 + LW + LW * 1.6, BOT)
            def shcol(xs, ys, sx0=sx0, sx1=sx1):
                u = np.clip((xs - sx0) / max(sx1 - sx0, 1), 0, 1)[None, :, None]
                return np.broadcast_to(RED_DD, (len(ys), len(xs), 3)) * 1.0 + 0 * u
            def sha(xs, ys, sx0=sx0, sx1=sx1):
                return None
            cx_ = cov(sx0, min(sx1, S(X0 + FOOT * foot, 0)[0]), W); cy_ = cov(sy0, sy1, H)
            if cx_ and cy_:
                (i0, i1, wx), (j0, j1, wy) = cx_, cy_
                u = np.clip((np.arange(i0, i1) - sx0) / max(sx1 - sx0, 1), 0, 1)
                m = wy[:, None] * (wx * (1 - u) ** 1.6 * 0.75)[None, :] * letter_a
                img[j0:j1, i0:i1] *= (1 - m[..., None])
        # Barre : du rouge clair en haut au rouge, un peu plus sombre sur le bord droit (volume)
        if stem > 0:
            ax, ay = S(X0, TOP); bx, by = S(X0 + LW, TOP + LH * stem)
            topy, boty = S(0, TOP)[1], S(0, BOT)[1]
            def scol(xs, ys, ax=ax, bx=bx):
                v = np.clip((ys - topy) / max(boty - topy, 1), 0, 1)[:, None, None]
                u = np.clip((xs - ax) / max(bx - ax, 1), 0, 1)[None, :, None]
                c = RED_L * (1 - v) * 0.35 + RED * (0.65 + 0.35 * v)
                return c * (1.0 - 0.18 * u)
            fill(img, None, ax, ay, bx, by, scol, letter_a)
        # Reflet qui balaie la lettre
        if 0 < sweep < 1:
            sx = X0 - LW + (FOOT + 2 * LW) * ease_inout(sweep)
            for (rx0, ry0, rx1, ry1) in [(X0, TOP, X0 + LW, BOT), (X0 + LW, BOT - LW, X0 + FOOT, BOT)]:
                ax, ay = S(rx0, ry0); bx, by = S(rx1, ry1)
                c0 = S(sx, 0)[0]; hw = LW * 0.9 * z
                def gcol(xs, ys, c0=c0, hw=hw):
                    g = np.exp(-((xs - c0) / hw) ** 2)[None, :, None]
                    return np.ones((len(ys), len(xs), 3), np.float32) * g * 0.55
                fill(img, None, ax, ay, bx, by, gcol, letter_a, add=True)

    # Bandes de lumière : la surface de la barre se révèle faite de fines bandes qui partent du rouge vers tout le spectre
    if d > 0:
        reveal = ph(d, 0.08, 0.4)
        spread = ease_inout(ph(d, 0.3, 0.6)) * (1 - ease_inout(ph(t, 2.2, 2.6)))   # spectre, puis retour au rouge
        for s in STRIPS:
            pa = clamp((reveal - s['born']) / 0.4)
            if pa <= 0: continue
            death = 1 - ph(t, s['die'], s['die'] + 0.22)
            if death <= 0: continue
            a = pa * death
            wx0 = X0 + s['u'] * FOOT; wx1 = wx0 + s['w'] * FOOT
            # Forme de départ : la lettre elle-même (barre = toute la hauteur, pied = son épaisseur),
            # puis chaque bande s'étire en hauteur et glisse à sa vitesse
            in_stem = s['u'] * FOOT < LW
            sy0, sy1 = (TOP, BOT) if in_stem else (BOT - LW, BOT)
            g = ease_inout(clamp(d * 1.3))
            slide = s['speed'] * LH * 0.9 * d
            half = LH * 0.5 * (s['len'] + 2.5 * d)
            wy0 = sy0 * (1 - g) + (H / 2 - half + slide) * g
            wy1 = sy1 * (1 - g) + (H / 2 + half + slide) * g
            ax, ay = S(wx0, wy0); bx, by = S(wx1, wy1)
            base = s['red'] * (1 - spread) + s['col'] * spread
            gain = s['gain'] * (1.8 if s['hot'] else 1.0)
            def bcol(xs, ys, ax=ax, bx=bx, ay=ay, by=by, base=base, gain=gain, hot=s['hot']):
                u = np.clip((xs - ax) / max(bx - ax, 1e-3), 0, 1)
                prof = (np.sin(np.pi * u) ** 0.8)[None, :, None]             # ruban : plus clair au centre
                v = np.clip((ys - ay) / max(by - ay, 1e-3), 0, 1)
                vp = (np.sin(np.pi * v) ** 0.6)[:, None, None]                # extrémités fondues
                c = base * (0.12 + 0.88 * prof) * gain
                if hot: c = c + np.float32(0.35) * prof ** 3                        # cœur blanc des bandes chaudes
                return c * vp
            fill(img, None, ax, ay, bx, by, bcol, a, add=s['hot'])
    return img

def bloom(img):
    small = img[::4, ::4]
    bright = np.clip(small - 0.75, 0, None)
    b = np.zeros_like(small)
    for sigma, k in ((3, 0.6), (10, 0.45), (28, 0.35)):
        b += gaussian_filter(bright, sigma=(sigma, sigma, 0)) * k
    up = nd_zoom(b, (4, 4, 1), order=1)[:H, :W]
    return img + up

yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
VIG = (1 - 0.55 * (((xx - W / 2) / (W / 2)) ** 2 + ((yy - H / 2) / (H / 2)) ** 2) ** 1.4).clip(0.25, 1)[..., None]
grain_rng = np.random.default_rng(1)

def tonemap(img, t):
    x = img * VIG
    x = x / (1 + 0.15 * x)                                             # épaule douce
    x = np.where(x <= 0.0031308, x * 12.92, 1.055 * np.power(np.clip(x, 0, None), 1 / 2.4) - 0.055)
    x = x + grain_rng.normal(0, 0.008, x.shape[:2])[..., None].astype(np.float32)
    fade = clamp((DUR - t) / 0.3) * clamp(t / 0.08)
    return (np.clip(x * fade, 0, 1) * 255 + 0.5).astype(np.uint8)

frames = int(DUR * FPS)
pick = set(int(x * FPS) for x in (0.5, 0.9, 1.4, 1.75, 2.0, 2.25, 2.5, 2.8))
if not PREVIEW:
    p = subprocess.Popen(['ffmpeg', '-v', 'error', '-y', '-f', 'rawvideo', '-pix_fmt', 'rgb24', '-s', f'{W}x{H}', '-r', str(FPS), '-i', '-',
                          '-c:v', 'libx264', '-preset', 'slow', '-crf', '16', '-pix_fmt', 'yuv420p', '-movflags', '+faststart', OUT], stdin=subprocess.PIPE)
from PIL import Image
for k in range(frames):
    if PREVIEW and k not in pick: continue
    acc = np.zeros((H, W, 3), np.float32)
    for s in range(SUB):
        acc += render((k + (s + 0.5) / SUB - 0.5) / FPS)
    acc /= SUB
    fr = tonemap(bloom(acc), k / FPS)
    if k in pick: Image.fromarray(fr).resize((640, 360)).save(f'/home/claude/intro/p_{k:03d}.png')
    if not PREVIEW: p.stdin.write(fr.tobytes())
    print(k, end=' ', flush=True)
if not PREVIEW:
    p.stdin.close(); p.wait()
print('\nfini')
