#!/usr/bin/env bash
# The illustrated ads with captions and music only (1080x1920, 25 s): bash tools/social/anime/make-illus.sh <work dir> [trip dad mech night]
#   ->  docs/illus-<name>.mp4
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"; root="$here/../../.."; w="$(mkdir -p "$1" && cd "$1" && pwd)"; shift
python3 "$here/sound.py" "$w" illus
ffmpeg -y -loglevel error -i "$w/music.wav" -i "$w/sfx.wav" -filter_complex "[0]volume=0.8[m];[m][1]amix=inputs=2:normalize=0,alimiter=limit=0.95,atrim=0:25[a]" -map "[a]" -ac 2 -ar 44100 "$w/mix.wav"
cd "$here"
for v in "${@:-trip dad mech night}"; do for n in $v; do
  SCENE=illus.html DUR=25 NODE_PATH=$(npm root -g) node frames.js - 30 all "$n" | ffmpeg -y -loglevel error -f image2pipe -framerate 30 -i - -i "$w/mix.wav" \
    -vf scale=1080:1920:flags=lanczos -c:v libx264 -preset slow -crf 14 -tune animation -pix_fmt yuv420p -c:a aac -b:a 192k -movflags +faststart -shortest "$root/docs/illus-$n.mp4"
done; done
