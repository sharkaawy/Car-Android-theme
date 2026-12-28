#!/usr/bin/env bash
# The anime ad (1080x1920, 30 s, Arabic voice): bash tools/social/anime/make.sh <work dir>  ->  docs/anime-ad-ar.mp4
# The voice (edge-tts, Omani voice), the frames (scene.html via frames.js), the music and effects (sound.py), then the mix.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"; root="$here/../../.."; w="$(mkdir -p "$1" && cd "$1" && pwd)"
python3 - "$w" <<'P'
import asyncio, edge_tts, os, sys
L = {"a": "سيارتُك تستحقُّ شاشةً أذكى.", "b": "مع كار لانشر، تتحوّلُ شاشةُ سيارتك إلى لوحةِ قيادةٍ ذكية.", "c": "تنبّهُك قبل تجاوزِ السرعة،",
     "d": "وتفحصُ سيارتَك وتكشفُ الأعطال.", "e": "ومن جوّالك، خطّطْ لرحلتك: الوقودُ والتكلفةُ والوقت.", "f": "ويذكّرُك بمواعيدِ الصيانة قبل أن تفوتَك.", "g": "كار لانشر. حمّلْهُ الآن."}
async def go():
    for k, t in L.items(): await edge_tts.Communicate(t, 'ar-OM-AbdullahNeural', rate='+4%', proxy=os.environ.get('HTTPS_PROXY')).save(f'{sys.argv[1]}/v-{k}.mp3')
asyncio.run(go())
P
NODE_PATH=$(npm root -g) node "$here/frames.js" "$w/frames" 30
python3 "$here/sound.py" "$w"
cd "$w"
ffmpeg -y -loglevel error -i music.wav -i sfx.wav -i v-a.mp3 -i v-b.mp3 -i v-c.mp3 -i v-d.mp3 -i v-e.mp3 -i v-f.mp3 -i v-g.mp3 -filter_complex "\
[2]adelay=600|600[a];[3]adelay=4300|4300[b];[4]adelay=10200|10200[c];[5]adelay=13500|13500[d];[6]adelay=17500|17500[e];[7]adelay=23050|23050[f];[8]adelay=26700|26700[g];\
[a][b][c][d][e][f][g]amix=inputs=7:normalize=0,volume=1.6,asplit=2[vo][key];\
[0]volume=0.55[m];[m][key]sidechaincompress=threshold=0.03:ratio=6:attack=20:release=400[md];\
[md][1][vo]amix=inputs=3:normalize=0,alimiter=limit=0.95,atrim=0:30[aout]" -map "[aout]" -ac 2 -ar 44100 mix.wav
ffmpeg -y -loglevel error -framerate 30 -i frames/f%04d.jpg -i mix.wav -c:v libx264 -preset slow -crf 18 -pix_fmt yuv420p -c:a aac -b:a 192k -movflags +faststart -shortest "$root/docs/anime-ad-ar.mp4"
