# iTantra — ISRO SIH26173
**Indian Multilingual TTS & STT Aided Neural Transceiver Radio Access for Low Bitrate Links**

`iTantra` is a **100% offline-first, open-source** speech-over-ultra-low-bitrate transceiver built for disaster-response, remote terrain, and narrowband RF/LoRa/Bluetooth/Wi-Fi Direct communication. Instead of transmitting raw 16 kHz PCM audio (`256,000 bps`), `iTantra` extracts speech offline via VAD + INT8 ONNX STT, compresses Indic Unicode text into **~45–150 byte packets** (or **11-byte wire frames** for 32 language-neutral emergency IDs), delivers them reliably with **CRC-16 + Stop-and-Wait ARQ**, and synthesizes natural speech offline at the receiver.

---

## System Architecture

```mermaid
flowchart LR
    A["16kHz Mic / WAV"] --> B["Silero VAD Segmentation"]
    B --> C["Offline STT (sherpa-onnx INT8)"]
    C --> D["IndicCompressor (7-bit Block + DEFLATE) / 2B Emergency ID"]
    D --> E["ARQ Frame + CRC-16-CCITT"]
    E --> F["Low-Bitrate Link (Bluetooth SPP / Wi-Fi Direct / Lossy RF Sim)"]
    F --> G["ARQ Receiver + ACK/NACK"]
    G --> H["Indic Decompress / Cross-Lingual Phrasebook"]
    H --> I["Offline TTS (Piper VITS / Android Offline TTS)"]
```

---

## Wire Protocol & Indic Codec

| Field | Size | Description |
|---|---|---|
| `Magic` | 2 B | `0x49 0x54` (`"IT"`) |
| `Meta` | 1 B | `Version (2b) \| FrameType (3b: DATA, ACK, NACK, EMERGENCY, PING) \| Flags (3b)` |
| `SeqNum` | 1 B | Sequence counter `0..255` for Stop-and-Wait ARQ & duplicate filtering |
| `LangId` | 1 B | `0x00` EN, `0x01` HI, `0x02` TA, `0x03` TE, `0x04` BN, `0x05` MR, `0x06` GU, `0x07` KN, `0x08` ML, `0x09` OR, `0x0A` PA |
| `PayloadLen` | 2 B | Big-endian `uint16` |
| `Payload` | `N` B | `[CodecMode (1B)] + compressed bytes`, or `2B` Emergency Phrasebook ID (`0x0001..0x0020`) |
| `CRC16` | 2 B | CRC-16-CCITT (`poly=0x1021`, `init=0xFFFF`) |

- **Indic Compression:** Standard UTF-8 takes 3 bytes per Indic character (`U+0900..U+0D7F`). `IndicCompressor` maps the active language's 128-codepoint Unicode block into 1-byte offsets (`0x80 | offset`), optionally applies raw DEFLATE (`wbits=-15` / `nowrap=true`), and automatically selects the smallest encoding—achieving **>1,700x compression vs. raw 16 kHz PCM** and **~2.3x–2.8x reduction vs. raw UTF-8**.
- **Cross-Lingual Emergency Phrasebook:** 32 standardized distress IDs (`0x0001..0x0020`) transmit in **11 bytes total on the wire** and resolve into the receiver's chosen Indian language.

---

## Quick Verification: Python Test & Benchmark Harness

```powershell
cd python-harness
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.txt

# 1. Run unit & cross-lingual codec/ARQ tests
.\.venv\Scripts\python.exe -m pytest -v

# 2. Run 11-language benchmark at 1200 bps with 20% packet drop + 5% corruption
.\.venv\Scripts\python.exe evaluate_metrics.py --bitrate 1200 --drop-rate 0.20 --corrupt-rate 0.05

# 3. Run end-to-end WAV -> STT -> Packet -> Lossy Link -> TTS WAV loopback
.\.venv\Scripts\python.exe demo_loopback.py --src-lang hi --target-lang hi --bitrate 1200 --drop-rate 0.20

# 4. Run cross-lingual Emergency SOS loopback (Tamil TX -> Hindi RX, 11-byte frame)
.\.venv\Scripts\python.exe demo_loopback.py --src-lang ta --target-lang hi --emergency-id 1 --bitrate 600 --drop-rate 0.25
```

---

## Downloading Offline ONNX Models & `sherpa-onnx` AAR

Run the cross-platform script to cache Silero VAD + Piper VITS / INT8 packs locally:
- **Windows PowerShell:** `.\scripts\download_models.ps1`
- **Linux / macOS:** `bash scripts/download_models.sh`

For full native ONNX neural inference on Android, place the downloaded `sherpa-onnx-*.aar` into `android-app/app/libs/` and INT8 language packs into `android-app/app/src/main/assets/models/` (default bundled: `en`, `hi`, `ta`; remaining 8 languages swappable via `language_packs.json`).

---

## Two-Phone Offline Airplane Mode Demo Guide (Bluetooth SPP)

1. Open `android-app/` in **Android Studio** (JDK 17, Android SDK 35) and install the APK on **Phone A** and **Phone B**.
2. Enable **Airplane Mode** on both phones, then turn **Bluetooth ON** and pair Phone A and Phone B once in Android Bluetooth settings.
3. Launch **iTantra Transceiver** on both phones and grant Microphone + Bluetooth permissions.
4. Select **Bluetooth SPP** on both devices:
   - On **Phone A (Receiver):** tap **Listen (Server)**.
   - On **Phone B (Transmitter):** tap **Connect &lt;Phone A&gt;**.
5. Set **TX Speech** language on Phone B (e.g., Hindi) and **RX Synthesis** language on Phone A, then use **Push-to-Talk**, **Hands-Free Silero VAD**, or **SOS (2B)** to transmit and observe real-time **WER/CER, wire bytes vs. PCM ratio, E2E latency, and ARQ recovery** in the HUD.
