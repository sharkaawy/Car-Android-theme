#!/usr/bin/env bash
# The illustrated ad "the morning before work" (1080x1920, 25 s, Omani voice): bash tools/social/anime/make-morning.sh <work dir>  ->  docs/anime-ad-morning.mp4
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"; root="$here/../../.."; w="$(mkdir -p "$1" && cd "$1" && pwd)"
python3 - "$w" <<'P'
import asyncio, edge_tts, os, sys, time
L = {"a": "يومُك يبدأ من سيارتك.", "b": "شاشةٌ واحدةٌ لكلِّ شيء: الخريطةُ والموسيقى.", "c": "السرعةُ والوقودُ وحرارةُ المحرّك، أمامَ عينك.",
     "d": "ويذكّرُك بمواعيدِ الصيانة قبل أن تفوتَك.", "e": "تصلُ بأمان، وسيارتُك بخير.", "f": "كار لانشر. حمّلْهُ الآن."}
async def go():
    for k, t in L.items():
        f = f'{sys.argv[1]}/v-{k}.mp3'
        for n in range(8):
            if os.path.exists(f) and os.path.getsize(f) > 1000: break
            try: await edge_tts.Communicate(t, 'ar-OM-AbdullahNeural', rate='+4%', proxy=os.environ.get('HTTPS_PROXY')).save(f)
            except Exception as e: print('retry', k, e); time.sleep(4)
asyncio.run(go())
P
python3 "$here/sound.py" "$w" morning
cd "$w"
ffmpeg -y -loglevel error -i music.wav -i sfx.wav -i v-a.mp3 -i v-b.mp3 -i v-c.mp3 -i v-d.mp3 -i v-e.mp3 -i v-f.mp3 -filter_complex "\
[2]adelay=500|500[a];[3]adelay=4900|4900[b];[4]adelay=9500|9500[c];[5]adelay=14100|14100[d];[6]adelay=18400|18400[e];[7]adelay=21500|21500[f];\
[a][b][c][d][e][f]amix=inputs=6:normalize=0,volume=1.6,asplit=2[vo][key];\
[0]volume=0.55[m];[m][key]sidechaincompress=threshold=0.03:ratio=6:attack=20:release=400[md];\
[md][1][vo]amix=inputs=3:normalize=0,alimiter=limit=0.95,atrim=0:25[aout]" -map "[aout]" -ac 2 -ar 44100 mix.wav
cd "$here"
SCENE=morning.html DUR=25 NODE_PATH=$(npm root -g) node frames.js - 30 | ffmpeg -y -loglevel error -f image2pipe -framerate 30 -i - -i "$w/mix.wav" \
  -vf scale=1080:1920:flags=lanczos -c:v libx264 -preset slow -crf 14 -tune animation -pix_fmt yuv420p -c:a aac -b:a 192k -movflags +faststart -shortest "$root/docs/anime-ad-morning.mp4"
