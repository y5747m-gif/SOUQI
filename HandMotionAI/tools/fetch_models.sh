#!/usr/bin/env bash
# Fetches the MediaPipe HandLandmarker model (≈8 MB) into app/src/main/assets
# so gesture recognition works fully OFFLINE. Run once before building.
set -euo pipefail
cd "$(dirname "$0")/.."

DEST="app/src/main/assets/hand_landmarker.task"
mkdir -p app/src/main/assets

URLS=(
  "https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/1/hand_landmarker.task"
  "https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/latest/hand_landmarker.task"
)

for URL in "${URLS[@]}"; do
  echo "Trying $URL"
  if curl -fSL --retry 2 "$URL" -o "$DEST"; then
    SIZE=$(wc -c <"$DEST")
    echo "Downloaded $DEST ($SIZE bytes)"
    if [ "$SIZE" -lt 1000000 ]; then
      echo "File suspiciously small — please verify the URL." >&2
      exit 1
    fi
    echo "OK — model bundled. Recognition is fully offline."
    exit 0
  fi
done

echo "Could not download the model automatically." >&2
echo "Manual steps:" >&2
echo "  1. Open https://developers.google.com/mediapipe/solutions/vision/hand_landmarker" >&2
echo "  2. Download 'hand_landmarker.task' (float 16)." >&2
echo "  3. Place it at: $DEST" >&2
exit 1
