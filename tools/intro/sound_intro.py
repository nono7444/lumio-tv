# Son original de l'intro Lumio : deux coups graves (« boum… BOUM ») puis une nappe qui monte pendant la plongée
import numpy as np, wave
SR = 48000; DUR = 3.2
t = np.arange(int(SR*DUR))/SR
out = np.zeros_like(t)
rng = np.random.default_rng(3)
def hit(at, f0, f1, amp, decay):
    tt = np.clip(t-at, 0, None); on = (t >= at)
    f = f1 + (f0-f1)*np.exp(-tt*18)                      # chute de hauteur rapide (coup de grosse caisse)
    ph = 2*np.pi*np.cumsum(f)/SR
    body = np.sin(ph) * np.exp(-tt*decay)
    click = rng.normal(0,1,len(t)) * np.exp(-tt*90) * 0.25   # attaque
    sub = np.sin(2*np.pi*f1*0.5*tt) * np.exp(-tt*decay*0.7) * 0.5
    return (body + click + sub) * amp * on
out += hit(0.27, 140, 52, 0.55, 5.0)
out += hit(0.60, 170, 46, 0.85, 3.2)
# Nappe : accord (ré mineur 9) qui monte en intensité et en brillance, avec un léger battement stéréo
pad = np.zeros_like(t)
env = np.clip((t-1.2)/1.4, 0, 1)**2 * np.clip((3.15-t)/0.35, 0, 1)
for f in (73.4, 110.0, 146.8, 174.6, 220.0, 329.6, 440.0):
    for det in (-0.6, 0.6):
        bright = 1 + 2*np.clip((t-1.4)/1.3, 0, 1)
        pad += (np.sin(2*np.pi*(f+det)*t) + 0.25*np.sin(2*np.pi*2*(f+det)*t)*bright) / f**0.35
pad = pad/np.abs(pad).max() * 0.45 * env
# Souffle lumineux (bruit filtré qui s'ouvre) pendant la plongée
noise = rng.normal(0,1,len(t))
k = np.exp(-np.arange(200)/40); k /= k.sum()
air = np.convolve(noise, k, 'same')
air = (noise - air) * 0.08 * np.clip((t-1.5)/1.1, 0, 1)**2 * np.clip((3.1-t)/0.4, 0, 1)
L = out + pad + air
R = out + np.roll(pad, 240) + np.roll(air, 120)
st = np.stack([L, R], 1)
st = np.tanh(st*1.2) / np.tanh(1.2)                      # léger écrêtage doux (puissance)
st *= 0.89 / np.abs(st).max()
fade = np.clip((DUR - t)/0.08, 0, 1)[:,None]
st = (st*fade*32767).astype(np.int16)
with wave.open('intro.wav','wb') as w:
    w.setnchannels(2); w.setsampwidth(2); w.setframerate(SR); w.writeframes(st.tobytes())
print('ok')
