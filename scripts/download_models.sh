#!/usr/bin/env bash
set -euo pipefail

# Offline Model & sherpa-onnx AAR Downloader for iTantra (ISRO SIH26173)
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PY_MODELS="$ROOT_DIR/python-harness/models"
ANDROID_ASSETS="$ROOT_DIR/android-app/app/src/main/assets/models"
ANDROID_LIBS="$ROOT_DIR/android-app/app/libs"

mkdir -p "$PY_MODELS" "$ANDROID_ASSETS" "$ANDROID_LIBS"

echo "[1/3] Downloading Silero VAD v5 ONNX..."
curl -fL "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx" \
  -o "$ANDROID_ASSETS/silero_vad.onnx"
cp "$ANDROID_ASSETS/silero_vad.onnx" "$PY_MODELS/silero_vad.onnx"

echo "[2/3] Downloading Piper VITS English offline voice..."
mkdir -p "$PY_MODELS/tts-en"
curl -fL "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-lessac-low.tar.bz2" \
  -o /tmp/tts-en.tar.bz2
tar -xjf /tmp/tts-en.tar.bz2 -C "$PY_MODELS/tts-en" --strip-components=1

echo "[3/3] Downloading sherpa-onnx-2.0.4.aar for Android..."
curl -fL "https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.4/sherpa-onnx-2.0.4.aar" \
  -o "$ANDROID_LIBS/sherpa-onnx-2.0.4.aar"

echo "Done. Models cached under $PY_MODELS / $ANDROID_ASSETS and AAR in $ANDROID_LIBS."
