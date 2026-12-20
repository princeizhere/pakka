#!/usr/bin/env bash
# Records Pakka's clip voice. Every line in SpokenCatalog is spoken once by the Supertonic voice on a
# connected phone or emulator, then encoded as Opus into app/src/main/assets/voice_clips.
# Needs tools/fetch_voice.sh first (for recording only), adb, ffmpeg, and ANDROID_SERIAL if several devices.
# Afterwards the model in app/src/main/assets/voice can be removed: the app speaks from the clips.
set -euo pipefail
cd "$(dirname "$0")/.."
adb=${ADB:-adb}
./gradlew -q :app:installStandardDebug :app:installStandardDebugAndroidTest
"$adb" shell am instrument -w -e class app.pakka.RecordClipsTest -e record true \
  app.pakka.test/androidx.test.runner.AndroidJUnitRunner | tail -3
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
"$adb" pull /sdcard/Android/data/app.pakka/files/clips "$tmp" >/dev/null
out=app/src/main/assets/voice_clips
rm -rf "$out"; mkdir -p "$out"
ls "$tmp"/clips/*.wav | xargs -P 8 -I{} sh -c \
  'ffmpeg -loglevel error -y -i "$1" -c:a libopus -b:a 32k -ar 48000 -ac 1 -application voip "$2/$(basename "$1" .wav).ogg"' _ {} "$out"
cp "$tmp/clips/index.txt" "$out/"
echo "$(ls "$out"/*.ogg | wc -l | tr -d ' ') clips, $(du -sh "$out" | cut -f1) in $out"
