#!/usr/bin/env bash
set -euo pipefail

# Offline Model & sherpa-onnx AAR Downloader for iTantra (ISRO SIH26173)
# Downloads open-source Silero VAD + INT8 STT/TTS packs for local testing & Android APK bundling.

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PY_MODELS="$ROOT_DIR/python-harness/models"
ANDROID_ASSETS="$ROOT_DIR/android-app/app/src/main/assets/models"
ANDROID_LIBS="$ROOT_DIR/android-app/app/libs"

mkdir -p "$PY_MODELS" "$ANDROID_ASSETS" "$ANDROID_LIBS"

echo "[1/3] Downloading Silero VAD v5 ONNX..."
curl -fL "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx" \
  -o "$ANDROID_ASSETS/silero_vad.onnx"
cp "$ANDROID_ASSETS/silero_vad.onnx" "$PY_MODELS/silero_vad.onnx"

echo "[2/3] Downloading sample English + Hindi Piper TTS & Zipformer INT8 models..."
mkdir -p "$PY_MODELS/stt-en" "$PY_MODELS/tts-en"
curl -fL "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-lessac-low.tar.bz2" \
  -o /tmp/tts-en.tar.bz2
tar -xjf /tmp/tts-en.tar.bz2 -C "$PY_MODELS/tts-en" --strip-components=1

echo "[3/3] Optional: place sherpa-onnx Android AAR in $ANDROID_LIBS/"
echo "See https://github.com/k2-fsa/sherpa-onnx/releases for the latest sherpa-onnx-*.aar"
echo "Done. Models cached under $PY_MODELS and $ANDROID_ASSETS."
