$ErrorActionPreference = "Stop"

# Offline Model & sherpa-onnx AAR Downloader for iTantra (ISRO SIH26173)
$RootDir = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$PyModels = Join-Path $RootDir "python-harness\models"
$AndroidAssets = Join-Path $RootDir "android-app\app\src\main\assets\models"
$AndroidLibs = Join-Path $RootDir "android-app\app\libs"

New-Item -ItemType Directory -Force -Path $PyModels, $AndroidAssets, $AndroidLibs | Out-Null

Write-Host "[1/3] Downloading Silero VAD v5 ONNX..."
$VadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx"
$VadDest = Join-Path $AndroidAssets "silero_vad.onnx"
Invoke-WebRequest -Uri $VadUrl -OutFile $VadDest
Copy-Item -Force $VadDest (Join-Path $PyModels "silero_vad.onnx")

Write-Host "[2/3] Downloading Piper VITS English offline voice..."
$TtsArchive = Join-Path $env:TEMP "vits-piper-en_US-lessac-low.tar.bz2"
Invoke-WebRequest -Uri "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-lessac-low.tar.bz2" -OutFile $TtsArchive
$TtsDir = Join-Path $PyModels "tts-en"
New-Item -ItemType Directory -Force -Path $TtsDir | Out-Null
tar -xjf $TtsArchive -C $TtsDir --strip-components=1

Write-Host "[3/3] Place sherpa-onnx-*.aar inside $AndroidLibs for on-device ONNX JNI acceleration."
Write-Host "Done."
