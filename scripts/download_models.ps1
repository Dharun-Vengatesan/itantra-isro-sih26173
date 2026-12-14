$ErrorActionPreference = "Stop"

# Offline Model & sherpa-onnx AAR Downloader for iTantra (ISRO SIH26173)
$RootDir = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$PyModels = Join-Path $RootDir "python-harness\models"
$AndroidAssets = Join-Path $RootDir "android-app\app\src\main\assets\models"
$AndroidLibs = Join-Path $RootDir "android-app\app\libs"
$PyExe = Join-Path $RootDir "python-harness\.venv\Scripts\python.exe"
if (-not (Test-Path $PyExe)) { $PyExe = "python" }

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

# Extract .tar.bz2 via Python stdlib (Windows tar.exe lacks bzip2 filter by default)
& $PyExe -c "import tarfile, pathlib; dst=pathlib.Path(r'$TtsDir'); tf=tarfile.open(r'$TtsArchive','r:bz2'); members=[m for m in tf.getmembers() if '/' in m.name]; [setattr(m,'name', m.name.split('/',1)[1]) for m in members]; tf.extractall(dst, [m for m in members if m.name], filter='data')"
if ($LASTEXITCODE -ne 0) { throw "Failed extracting $TtsArchive" }

Write-Host "[3/3] Downloading sherpa-onnx-2.0.4.aar for Android..."
$AarDest = Join-Path $AndroidLibs "sherpa-onnx-2.0.4.aar"
Fetch-File "https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.4/sherpa-onnx-2.0.4.aar" $AarDest

Write-Host "Done. Cached models under $PyModels / $AndroidAssets and AAR in $AndroidLibs."
