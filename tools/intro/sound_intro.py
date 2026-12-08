# Trois sons originaux pour l'intro Lumio (aucun emprunt mélodique) : A Cinéma, B Profond, C Lumineux
import numpy as np, wave
from scipy.signal import fftconvolve, butter, sosfilt
SR = 48000; DUR = 4.0
t = np.arange(int(SR*DUR))/SR
rng = np.random.default_rng(11)

def lp(x, f): return sosfilt(butter(4, f, 'low', fs=SR, output='sos'), x)
def hp(x, f): return sosfilt(butter(2, f, 'high', fs=SR, output='sos'), x)

def boom(at, f0, f1, amp, decay, click=0.25, body=1.0):
    tt = np.clip(t-at, 0, None); on = t >= at
    f = f1 + (f0-f1)*np.exp(-tt*22)
    ph = 2*np.pi*np.cumsum(f)/SR
    b = np.sin(ph)*np.exp(-tt*decay)*body
    sub = np.sin(2*np.pi*f1*0.5*tt)*np.exp(-tt*decay*0.6)*0.6
    n = lp(rng.normal(0,1,len(t)), 2500)*np.exp(-tt*60)*click
    return (b+sub+n)*amp*on

def hall(x, secs=2.6, mix=0.35, damp=3000):
    n = int(SR*secs); k = np.arange(n)/SR
    ir = rng.normal(0,1,n)*np.exp(-k*(6.9/secs))
    ir = lp(ir, damp); ir /= np.abs(ir).sum()**0.5*8
    wet = fftconvolve(x, ir)[:len(x)]
    return x*(1-mix) + wet*mix*6

def pad(freqs, start, peak, end, bright=2.0, amp=0.45):
    env = np.clip((t-start)/(peak-start), 0, 1)**2 * np.clip((end-t)/0.35, 0, 1)
    s = np.zeros_like(t)
    br = 1 + bright*np.clip((t-start)/(peak-start), 0, 1)
    for f in freqs:
        for d in (-0.7, 0.7):
            s += (np.sin(2*np.pi*(f+d)*t) + 0.3*br*np.sin(2*np.pi*2*(f+d)*t) + 0.12*br*np.sin(2*np.pi*3*(f+d)*t)) / f**0.3
    return s/np.abs(s).max()*amp*env

def riser(start, end, amp=0.12):
    env = np.clip((t-start)/(end-start), 0, 1)**3 * (t < end+0.05)
    n = rng.normal(0,1,len(t))
    return hp(n, 1500)*env*amp

def bell(at, freqs, amp, decay=2.5):
    tt = np.clip(t-at, 0, None); on = t >= at
    s = sum(np.sin(2*np.pi*f*tt)*np.exp(-tt*decay*(1+i*0.4))/(1+i) for i, f in enumerate(freqs))
    return s*amp*on

def finish(L, R, name):
    st = np.stack([L, R], 1)
    st = np.tanh(st*1.3)/np.tanh(1.3)
    st *= 0.9/np.abs(st).max()
    st *= (np.clip((DUR-t)/0.7, 0, 1)**1.5)[:, None]   # la résonance s'éteint doucement
    with wave.open(name, 'wb') as w:
        w.setnchannels(2); w.setsampwidth(2); w.setframerate(SR)
        w.writeframes((st*32767).astype(np.int16).tobytes())

# A — Cinéma : deux coups lourds rapprochés dans une grande salle, montée, dernier coup grave au noir
dry = boom(0.27, 150, 48, 0.7, 4.0) + boom(0.47, 180, 42, 1.0, 2.6) + boom(2.85, 120, 36, 0.6, 2.2, click=0.12)
wet = hall(dry, 2.8, 0.4)
p = pad((65.4, 98.0, 130.8, 196.0, 261.6, 392.0), 1.2, 2.9, 3.15, 2.0, 0.42)
r = riser(1.6, 2.95)
finish(wet + p + r, wet + np.roll(p, 300) + np.roll(r, 150), 'son_A_cinema.wav')

print('ok')
