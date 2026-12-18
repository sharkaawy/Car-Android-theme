# The v4 reels (1080x1920, Arabic voice): python3 tools/social/reels4/make.py <work folder> [reel name ...]
# For each reel in plan.json: the voice of each segment (edge-tts), the frames (frames.js), a slow zoom over each picture (ffmpeg),
# a soft background pad, and the voices placed at the start of their segments. Writes <work>/<name>.mp4 and <name>.srt.
import asyncio, json, os, subprocess, sys
import edge_tts

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(HERE, '../../..'))
SHOTS = ROOT + '/docs/promo-shots/'
VOICE, RATE, FPS = 'ar-OM-AbdullahNeural', '+5%', 25
work = os.path.abspath(sys.argv[1])
plan = json.load(open(os.path.join(HERE, 'plan.json')))
only = sys.argv[2:] or list(plan)

def run(*a, **k): subprocess.run(list(a), check=True, **k)
def dur(f): return float(subprocess.check_output(['ffprobe', '-v', 'error', '-show_entries', 'format=duration', '-of', 'csv=p=0', f]))
def ts(x):
    h, m, s = int(x // 3600), int(x % 3600 // 60), x % 60
    return f"{h:02d}:{m:02d}:{s:06.3f}".replace('.', ',')

async def voices(d, segs):
    for s in segs:
        await edge_tts.Communicate(s['vo'], VOICE, rate=RATE, proxy=os.environ.get('HTTPS_PROXY')).save(f"{d}/v-{s['id']}.mp3")

for name in only:
    d = os.path.join(work, name); os.makedirs(d, exist_ok=True)
    segs = plan[name]['segs']
    asyncio.run(voices(d, segs))
    for s in segs: s['dur'] = round(dur(f"{d}/v-{s['id']}.mp3") + (1.2 if s.get('end') else 0.6), 2)
    json.dump(segs, open(f'{d}/segs.json', 'w'), ensure_ascii=False, indent=1)
    run('node', os.path.join(HERE, 'frames.js'), cwd=d, env={**os.environ, 'NODE_PATH': subprocess.check_output(['npm', 'root', '-g']).decode().strip()})
    lst, srt, t, starts = [], [], 0.0, []
    for i, s in enumerate(segs):
        d_ = s['dur']; N = int(d_ * FPS); ph = s.get('phone')
        if ph: src = f"{d}/src-{s['id']}.png"; WW, WH, X, Y, BW, BH, amp = 1000, 1050, 40, 290, 1000, 1050, 0.22
        else: src = SHOTS + s['imgs'][0] + '.png'; WW, WH, X, Y, BW, BH, amp = 1000, 760, 40, 310, 1351, 760, 0.30
        if s.get('title'): amp = 0.18
        Z = f"(1+{amp}*n/{N})" if i % 2 == 0 else f"(1+{amp}-{amp}*n/{N})"
        P = f"(1-n/{N})" if i % 3 == 1 else f"(n/{N})"
        Q = f"(n/{N})" if ph else "0.5"
        fc = (f"[1:v]scale=iw*2:ih*2:flags=lanczos,scale=w='trunc({BW}*{Z}/2)*2':h='trunc({BH}*{Z}/2)*2':eval=frame:flags=bicubic,"
              f"crop={WW}:{WH}:x='(iw-{WW})*{P}':y='(ih-{WH})*{Q}'[w];"
              f"color=c=black:s=1080x1920:r={FPS}[bg];[bg][w]overlay={X}:{Y}:shortest=1[t];[t][0:v]overlay=0:0:format=auto,"
              f"fade=t=in:st=0:d=0.3,fade=t=out:st={d_-0.3}:d=0.3,format=yuv420p[o]")
        out = f"{d}/clip-{s['id']}.mp4"
        run('ffmpeg', '-y', '-loglevel', 'error', '-loop', '1', '-framerate', str(FPS), '-i', f"{d}/frame-{s['id']}.png", '-loop', '1', '-framerate', str(FPS), '-i', src,
            '-filter_complex', fc, '-map', '[o]', '-t', str(d_), '-r', str(FPS), '-c:v', 'libx264', '-preset', 'medium', '-crf', '19', out)
        lst.append(f"file '{out}'"); srt.append(f"{i+1}\n{ts(t+0.3)} --> {ts(t+d_-0.3)}\n{s['vo']}\n"); starts.append(t); t += d_
    open(f'{d}/list.txt', 'w').write('\n'.join(lst)); open(f'{work}/{name}.srt', 'w').write('\n'.join(srt))
    run('ffmpeg', '-y', '-loglevel', 'error', '-f', 'concat', '-safe', '0', '-i', f'{d}/list.txt', '-c', 'copy', f'{d}/silent.mp4')
    tot = dur(f'{d}/silent.mp4')
    # a calm chord pad (made here, so no music licence is needed)
    run('ffmpeg', '-y', '-loglevel', 'error', '-f', 'lavfi', '-i',
        f"aevalsrc='0.10*sin(2*PI*220*t)*(0.6+0.4*sin(2*PI*0.08*t))+0.08*sin(2*PI*277.18*t)*(0.6+0.4*sin(2*PI*0.11*t+1))+0.08*sin(2*PI*329.63*t)*(0.6+0.4*sin(2*PI*0.07*t+2))+0.05*sin(2*PI*110*t)':s=44100:d={tot+1}",
        '-af', f'lowpass=f=1200,aecho=0.8:0.7:600|900:0.3|0.2,volume=0.5,afade=t=in:d=2,afade=t=out:st={tot-2.5}:d=2.5', f'{d}/pad.wav')
    ins, fl, labels = ['-i', f'{d}/pad.wav'], ['[0:a]volume=0.45[p]'], ['[p]']
    for i, (s, st) in enumerate(zip(segs, starts), 1):
        ins += ['-i', f"{d}/v-{s['id']}.mp3"]; ms = int((st + 0.3) * 1000)
        fl.append(f'[{i}:a]adelay={ms}|{ms},volume=1.7[v{i}]'); labels.append(f'[v{i}]')
    f = ';'.join(fl) + ';' + ''.join(labels) + f'amix=inputs={len(labels)}:normalize=0:duration=longest,alimiter=limit=0.95,atrim=0:{tot}[a]'
    run('ffmpeg', '-y', '-loglevel', 'error', *ins, '-filter_complex', f, '-map', '[a]', '-c:a', 'aac', '-b:a', '192k', f'{d}/voice.m4a')
    run('ffmpeg', '-y', '-loglevel', 'error', '-i', f'{d}/silent.mp4', '-i', f'{d}/voice.m4a', '-c:v', 'copy', '-c:a', 'copy', '-shortest', '-movflags', '+faststart', f'{work}/{name}.mp4')
    print(name, round(tot, 1), 's')
