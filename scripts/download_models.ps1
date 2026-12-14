$ErrorActionPreference = "Stop"

# Offline Model & sherpa-onnx AAR Downloader for iTantra (ISRO SIH26173)
$RootDir = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$PyModels = Join-Path $RootDir "python-harness\models"
$AndroidAssets = Join-Path $RootDir "android-app\app\src\main\assets\models"
$AndroidLibs = Join-Path $RootDir "android-app\app\libs"

New-Item -ItemType Directory -Force -Path $PyModels, $AndroidAssets, $AndroidLibs | Out-Null

function Fetch-File([string]$Url, [string]$OutFile) {
    & curl.exe -fL --retry 3 --connect-timeout 15 $Url -o $OutFile
    if ($LASTEXITCODE -ne 0) { throw "Failed downloading $Url" }
}

Write-Host "[1/3] Downloading Silero VAD v5 ONNX..."
$VadDest = Join-Path $AndroidAssets "silero_vad.onnx"
Fetch-File "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx" $VadDest
Copy-Item -Force $VadDest (Join-Path $PyModels "silero_vad.onnx")

Write-Host "[2/3] Downloading Piper VITS English offline voice..."
$TtsArchive = Join-Path $env:TEMP "vits-piper-en_US-lessac-low.tar.bz2"
Fetch-File "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-lessac-low.tar.bz2" $TtsArchive
$TtsDir = Join-Path $PyModels "tts-en"
New-Item -ItemType Directory -Force -Path $TtsDir | Out-Null
tar -xjf $TtsArchive -C $TtsDir --strip-components=1

Write-Host "[3/3] Downloading sherpa-onnx-2.0.4.aar for Android..."
$AarDest = Join-Path $AndroidLibs "sherpa-onnx-2.0.4.aar"
Fetch-File "https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.4/sherpa-onnx-2.0.4.aar" $AarDest

Write-Host "Done. Cached models under $PyModels / $AndroidAssets and AAR in $AndroidLibs."
