#!/usr/bin/env bash
# Downloads Pakka's Hindi voice (Supertonic 3, int8 ONNX, 128 MB) into app/src/main/assets/voice.
# Run once before building. Without it the app still builds and uses the phone's own Hindi voice.
set -euo pipefail

name=sherpa-onnx-supertonic-3-tts-int8-2026-05-11
url=https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/$name.tar.bz2
sha256=82fa96f91c4ef8abaae3a14a3f4153facf88bed821d1f7331cec2700f432c427
out="$(cd "$(dirname "$0")/.." && pwd)/app/src/main/assets/voice"

tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
curl -fsSL --proto '=https' -o "$tmp/voice.tar.bz2" "$url"
echo "$sha256  $tmp/voice.tar.bz2" | sha256sum -c -
tar -xjf "$tmp/voice.tar.bz2" -C "$tmp"
mkdir -p "$out"
for f in duration_predictor.int8.onnx text_encoder.int8.onnx vector_estimator.int8.onnx vocoder.int8.onnx tts.json unicode_indexer.bin voice.bin; do
  install -m 644 "$tmp/$name/$f" "$out/$f"
done
echo "Voice ready in $out"
