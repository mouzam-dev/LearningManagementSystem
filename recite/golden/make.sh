#!/bin/bash
# Makes the answers of the iPhone's own recitation engine that the Android engine is tested against. On a Mac with Xcode, ffmpeg
# and curl. Run it again when ios/ReciteEngine changes.
#
#   recite/golden/make.sh made-up         renews android-native/recite-engine/src/test/resources/made-up.txt.gz
#   recite/golden/make.sh clips WORK      real recitations (everyayah.com) with the real model (ios/ReciteModel), put in WORK/clips.
#                                         Then, in android-native: RECITE_CLIPS=WORK/clips RECITE_MODEL=a.onnx ./gradlew \
#                                             :recite-engine:test :recite-model:testDebugUnitTest
set -euo pipefail
cd "$(dirname "$0")/../.."
engine=ios/ReciteEngine here=recite/golden sounds=ios/Daura/Resources/recite-sounds
build=$(mktemp -d)
trap 'rm -r "$build"' EXIT
sources=("$here/Answers.swift" "$engine"/{Follower,Teacher,SurahSounds,Sounds,Rule,Likeness,VoiceGate}.swift)

case "${1:-}" in
made-up)
    # The app's own likelihood, with an ear that needs no model.
    { echo 'import Foundation'; sed -n '/^extension Heard {/,/^}/p' "$engine/Ear.swift"; } > "$build/Likelihood.swift"
    swiftc -O -o "$build/made-up" "$here/made-up/main.swift" "$here/MadeUpEar.swift" "$build/Likelihood.swift" "${sources[@]}"
    "$build/made-up" "$sounds" "${2:-80}" | gzip -9 > "${3:-android-native/recite-engine/src/test/resources/made-up.txt.gz}"
    ;;
clips)
    work=${2:?where to put the clips}
    mkdir -p "$work"/{mp3,pcm,sounds,clips}
    cp "$sounds"/recite-*.json "$work/sounds/"
    # "An'amtu" expected while the reciter says "an'amta": the same as a student swapping the vowel.
    python3 - "$work/sounds" <<'PY'
import json, sys
surah = json.load(open(sys.argv[1] + '/recite-001.json', encoding='utf-8'))
for number in set(surah['forms'][22]):
    piece = surah['pieces'][number]
    head, vowel, tail = piece[0].rpartition('\u062a\u064e')
    if vowel:
        piece[0] = head + '\u062a\u064f' + tail
json.dump(surah, open(sys.argv[1] + '/recite-001-wrong.json', 'w', encoding='utf-8'), ensure_ascii=False)
PY
    for clip in $(grep -v '^#' "$here/clips/cases.txt" | cut -d' ' -f6 | tr ',' '\n' | grep -v '^_' | cut -d@ -f1 | sort -u); do
        [ -s "$work/mp3/$clip.mp3" ] || curl -sfL -o "$work/mp3/$clip.mp3" "https://everyayah.com/data/${RECITER:-Husary_64kbps}/$clip.mp3"
        ffmpeg -v error -y -i "$work/mp3/$clip.mp3" -ac 1 -ar 16000 -f s16le "$work/pcm/$clip.pcm"
    done
    xcrun coremlcompiler compile ios/ReciteModel/Recite.mlpackage "$build" > "$build/log"
    # The app's own ear, which also tells what the model said each time.
    sed -e 's/^        return heard$/        Self.record?(audio.count, heard)\n        return heard/' \
        -e 's/^    private let model: MLModel$/&\n    nonisolated(unsafe) static var record: ((Int, Heard) -> Void)?/' "$engine/Ear.swift" > "$build/Ear.swift"
    swiftc -O -o "$build/clips" "$here/clips/main.swift" "$build/Ear.swift" "${sources[@]}"
    "$build/clips" "$build/Recite.mlmodelc" "$work/sounds" "$here/clips/cases.txt" "$work/pcm" "$work/clips"
    cp "$here/clips/cases.txt" "$work/clips/"
    cp "$work/sounds/recite-001-wrong.json" "$work/clips/"
    ;;
*) sed -n '2,9p' "$here/make.sh"; exit 1 ;;
esac
