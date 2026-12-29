# The ad's original music and sound effects, made from plain waves: python3 sound.py <out dir>
# Add "ctl" for the second ad's effects. Writes music.wav (30 s, about 96 BPM, soft synth pads, bass, arpeggio and drums) and sfx.wav (whooshes on the cuts, a chime on the
# speed warning, a rising tone on the car check, a ding on the reminder).
import numpy as np, wave, sys, os
V = sys.argv[2] if len(sys.argv) > 2 else ''
SR = 44100; T = 15.0 if V.startswith('reel') else 25.0 if V in ('morning', 'illus') else 30.0; N = int(SR * T)
out = sys.argv[1]; os.makedirs(out, exist_ok=True)
t = np.arange(N) / SR
def note(m): return 440.0 * 2 ** ((m - 69) / 12)
def env(n, a=0.01, r=0.2):
    e = np.ones(n); A = max(1, int(a * SR)); Rr = max(1, int(r * SR))
    e[:A] = np.linspace(0, 1, A); e[-Rr:] *= np.linspace(1, 0, Rr); return e
def put(buf, start, sig):
    i = int(start * SR); j = min(len(buf), i + len(sig)); buf[i:j] += sig[: j - i]
BPM = 96; beat = 60 / BPM; bar = beat * 4
# chords (an original order): D minor, B flat, F, C, as MIDI notes
chords = [[62, 65, 69], [58, 62, 65], [53, 57, 60], [60, 64, 67]]
music = np.zeros(N)
nb = int(T / bar) + 1
for b in range(nb):
    ch = chords[b % 4]; st = b * bar; n = int(bar * SR); tt = np.arange(n) / SR
    pad = sum(np.sin(2 * np.pi * note(m) * tt + 0.3 * np.sin(2 * np.pi * 0.5 * tt)) + 0.4 * np.sin(2 * np.pi * note(m + 12) * 1.003 * tt) for m in ch)
    put(music, st, 0.05 * pad * env(n, 0.4, 0.5))
    bass = np.sign(np.sin(2 * np.pi * note(ch[0] - 24) * tt)) * 0.5 + np.sin(2 * np.pi * note(ch[0] - 24) * tt)
    for k in range(4):
        seg = int(beat * SR * 0.9); put(music, st + k * beat, 0.06 * bass[:seg] * env(seg, 0.005, 0.15))
    if st >= 3.6:  # the arpeggio after the opening
        for k in range(8):
            m = ch[k % 3] + 12 + (12 if k in (3, 7) else 0); n2 = int(beat / 2 * SR); tt2 = np.arange(n2) / SR
            put(music, st + k * beat / 2, 0.045 * np.sin(2 * np.pi * note(m) * tt2) * np.exp(-tt2 * 7))
    if st >= 3.6:  # drums
        for k in range(4):
            n3 = int(0.25 * SR); tt3 = np.arange(n3) / SR
            kick = np.sin(2 * np.pi * (50 + 90 * np.exp(-tt3 * 25)) * tt3) * np.exp(-tt3 * 12)
            put(music, st + k * beat, 0.35 * kick)
            hat = np.random.default_rng(b * 10 + k).standard_normal(int(0.05 * SR)) * np.exp(-np.arange(int(0.05 * SR)) / SR * 80)
            put(music, st + k * beat + beat / 2, 0.05 * hat)
            if k in (1, 3):
                sn = np.random.default_rng(b * 99 + k).standard_normal(int(0.18 * SR)) * np.exp(-np.arange(int(0.18 * SR)) / SR * 22)
                put(music, st + k * beat, 0.09 * sn)
music *= np.clip(np.minimum(t / 1.5, (T - t) / 1.8), 0, 1)
sfx = np.zeros(N); rng = np.random.default_rng(3)
def tone(fs, d, dec):
    n = int(d * SR); tt = np.arange(n) / SR; return sum(np.sin(2 * np.pi * f * tt) for f in fs) * np.exp(-tt * dec)
def whoosh(c):
    n = int(0.5 * SR); w = rng.standard_normal(n); w = np.convolve(w, np.ones(30) / 30, 'same')
    put(sfx, c - 0.35, 0.5 * w * np.sin(np.linspace(0, np.pi, n)) ** 2)
if V.startswith('reel'):  # the 15 s reels: reel-maint, reel-trips, reel-safe
    for c in (2.3, 6.3, 9.9, 12.8): whoosh(c)
    put(sfx, 0.15, 0.3 * tone([392, 784], 0.6, 4))                                           # the hook
    if V == 'reel-maint':
        put(sfx, 3.9, 0.3 * tone([784, 1175, 1568], 1.0, 4)); put(sfx, 10.45, 0.28 * tone([1047, 1568], 0.8, 5))
    if V == 'reel-trips':
        for at in (2.6, 3.8, 6.7, 7.7): put(sfx, at, 0.16 * tone([1320, 1980], 0.25, 12))
    if V == 'reel-safe':
        for k in range(3): put(sfx, 2.4 + k * 0.22, 0.22 * tone([880, 1320], 0.2, 14)); put(sfx, 6.4 + k * 0.22, 0.2 * tone([660, 990], 0.2, 14))
        put(sfx, 10.4, 0.2 * tone([523, 784], 1.2, 3))
    put(sfx, 13.1, 0.25 * tone([523, 659, 784, 1047], 1.6, 2.5))
elif V == 'morning':  # the illustrated morning ad
    for c in (4.5, 9.0, 13.5, 18.0, 21.5): whoosh(c)
    put(sfx, 5.6, 0.25 * tone([523, 1046], 0.6, 6))                                          # the screen lights up
    for at in (10.0, 10.5, 11.0): put(sfx, at, 0.16 * tone([1320, 1980], 0.25, 12))          # each reading
    put(sfx, 14.6, 0.3 * tone([1047, 1568], 0.8, 5))                                         # the reminder
    put(sfx, 22.0, 0.25 * tone([523, 659, 784, 1047], 1.6, 2.5))                             # the end
elif V == 'illus':  # the illustrated ads without a voice (illus.html): music and soft effects only
    for c in (4.5, 9.0, 13.5, 18.0, 21.5): whoosh(c)
    for at in (5.4, 10.2, 14.4, 19.0): put(sfx, at, 0.2 * tone([1047, 1568], 0.7, 5))
    put(sfx, 22.0, 0.25 * tone([523, 659, 784, 1047], 1.6, 2.5))
elif V == 'ctl':  # the second ad: the home screen, then the phone controls
    for c in (3.8, 10.4, 13.0, 15.4, 17.9, 20.4, 23.2, 25.8): whoosh(c)
    for at in (4.1, 4.8, 5.7, 7.3, 8.7): put(sfx, at, 0.16 * tone([1320, 1980], 0.25, 12))   # each figure lighting up
    for k in range(3): put(sfx, 10.5 + k * 0.22, 0.22 * tone([880, 1320], 0.2, 14))          # speed warning
    for at in (16.4, 18.6, 24.0): put(sfx, at, 0.25 * tone([1500], 0.08, 40))                 # taps on the phone
    put(sfx, 16.95, 0.28 * tone([1047, 1568], 0.7, 5))                                       # the place arrives
    put(sfx, 19.1, 0.22 * tone([784, 1175], 0.6, 5))                                         # playing on the screen
    put(sfx, 21.0, 0.28 * tone([1047, 1568], 0.8, 5))                                        # the car's state
    put(sfx, 24.5, 0.2 * tone([1568, 2093], 0.9, 4))                                         # the new look
    put(sfx, 26.7, 0.25 * tone([523, 659, 784, 1047], 1.6, 2.5))                             # the end
else:
    for c in (4.0, 9.6, 13.2, 17.2, 22.8, 26.4):  # whoosh into each cut
        n = int(0.5 * SR); w = rng.standard_normal(n); w = np.convolve(w, np.ones(30) / 30, 'same')
        put(sfx, c - 0.35, 0.5 * w * np.sin(np.linspace(0, np.pi, n)) ** 2)
    put(sfx, 4.55, 0.25 * tone([523, 1046], 0.6, 6))                         # the start button
    for k in range(3): put(sfx, 11.35 + k * 0.22, 0.22 * tone([880, 1320], 0.2, 14))  # speed warning
    n = int(1.8 * SR); tt = np.arange(n) / SR
    put(sfx, 13.2, 0.12 * np.sin(2 * np.pi * (300 + 500 * tt / 1.8) * tt) * env(n, 0.1, 0.2))  # scan
    put(sfx, 15.0, 0.3 * tone([784, 1175, 1568], 1.0, 4))                     # all good
    put(sfx, 23.3, 0.3 * tone([1047, 1568], 0.8, 5))                          # reminder ding
    put(sfx, 27.3, 0.25 * tone([523, 659, 784, 1047], 1.6, 2.5))              # the end

def save(name, x):
    x = np.clip(x, -1, 1); s = (x * 32767).astype('<i2')
    with wave.open(os.path.join(out, name), 'wb') as f: f.setnchannels(1); f.setsampwidth(2); f.setframerate(SR); f.writeframes(s.tobytes())
save('music.wav', music / max(1e-9, np.abs(music).max()) * 0.8); save('sfx.wav', sfx)
