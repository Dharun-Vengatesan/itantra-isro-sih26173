"""
Evaluation Telemetry & Benchmark Metrics for iTantra (ISRO SIH26173).

Computes:
  - Word Error Rate (WER) and Character Error Rate (CER) using Levenshtein edit distance
  - Compressed payload size (bytes) vs. raw UTF-8 and raw 16kHz 16-bit mono PCM audio
  - End-to-end latency breakdown (VAD + STT + Codec + Lossy Link/ARQ + TTS)
  - Packet-loss recovery rate across simulated low-bitrate channels
"""

from __future__ import annotations

import argparse
import re
import unicodedata
from dataclasses import dataclass
from typing import Dict, List, Sequence, Tuple

from codec import EMERGENCY_PHRASES, IndicCompressor, LANG_BY_CODE, StopAndWaitArq
from link_simulator import LinkConfig, LossyLinkSimulator


def _normalize_for_eval(text: str) -> str:
    text = unicodedata.normalize("NFC", text).strip().lower()
    # Strip common ASCII and Devanagari punctuation (danda U+0964, double danda U+0965)
    text = re.sub(r"[.,!?;:\"'()\-\[\]{}\u0964\u0965]+", " ", text)
    return re.sub(r"\s+", " ", text).strip()


def levenshtein_distance(seq_a: Sequence[str], seq_b: Sequence[str]) -> int:
    n, m = len(seq_a), len(seq_b)
    if n == 0:
        return m
    if m == 0:
        return n
    prev = list(range(m + 1))
    for i in range(1, n + 1):
        curr = [i] + [0] * m
        ai = seq_a[i - 1]
        for j in range(1, m + 1):
            cost = 0 if ai == seq_b[j - 1] else 1
            curr[j] = min(
                prev[j] + 1,      # deletion
                curr[j - 1] + 1,  # insertion
                prev[j - 1] + cost,
            )
        prev = curr
    return prev[m]


def compute_wer(reference: str, hypothesis: str) -> float:
    ref_words = _normalize_for_eval(reference).split()
    hyp_words = _normalize_for_eval(hypothesis).split()
    if not ref_words:
        return 0.0 if not hyp_words else 1.0
    dist = levenshtein_distance(ref_words, hyp_words)
    return dist / len(ref_words)


def compute_cer(reference: str, hypothesis: str) -> float:
    ref_chars = list(_normalize_for_eval(reference).replace(" ", ""))
    hyp_chars = list(_normalize_for_eval(hypothesis).replace(" ", ""))
    if not ref_chars:
        return 0.0 if not hyp_chars else 1.0
    dist = levenshtein_distance(ref_chars, hyp_chars)
    return dist / len(ref_chars)


@dataclass
class CompressionStats:
    raw_utf8_bytes: int
    compressed_payload_bytes: int
    wire_frame_bytes: int
    raw_pcm_bytes: int
    utf8_compression_ratio: float
    pcm_compression_ratio: float


def compute_compression_stats(
    text: str,
    compressed_payload_bytes: int,
    wire_frame_bytes: int,
    audio_duration_s: float,
    sample_rate_hz: int = 16000,
) -> CompressionStats:
    raw_utf8_bytes = len(unicodedata.normalize("NFC", text).encode("utf-8"))
    raw_pcm_bytes = max(1, int(round(audio_duration_s * sample_rate_hz * 2)))
    return CompressionStats(
        raw_utf8_bytes=raw_utf8_bytes,
        compressed_payload_bytes=compressed_payload_bytes,
        wire_frame_bytes=wire_frame_bytes,
        raw_pcm_bytes=raw_pcm_bytes,
        utf8_compression_ratio=raw_utf8_bytes / max(1, compressed_payload_bytes),
        pcm_compression_ratio=raw_pcm_bytes / max(1, wire_frame_bytes),
    )


@dataclass
class StageLatencyMs:
    vad_ms: float
    stt_ms: float
    encode_ms: float
    link_arq_ms: float
    decode_ms: float
    tts_ms: float

    @property
    def total_ms(self) -> float:
        return (
            self.vad_ms
            + self.stt_ms
            + self.encode_ms
            + self.link_arq_ms
            + self.decode_ms
            + self.tts_ms
        )


@dataclass
class EvaluationSample:
    lang_code: str
    reference_text: str
    hypothesis_text: str
    compression: CompressionStats
    latency: StageLatencyMs
    delivered: bool
    attempts: int
    dropped_or_corrupted: int


MULTILINGUAL_BENCHMARK_CORPUS: List[Tuple[str, str, float]] = [
    ("en", "Rescue team reached sector four, water level stable now.", 3.6),
    ("hi", "बचाव दल सेक्टर चार में पहुंच गया है, पानी का स्तर स्थिर है।", 4.1),
    ("ta", "மீட்பு குழு நான்காவது பிரிவை அடைந்தது, நீர் மட்டம் சீராக உள்ளது.", 4.3),
    ("te", "రక్షణ బృందం నాలుగో విభాగానికి చేరుకుంది, నీటి మట్టం స్థిరంగా ఉంది.", 4.2),
    ("bn", "উদ্ধারকারী দল চার নম্বর সেক্টরে পৌঁছেছে, জলের স্তর স্থিতিশীল।", 4.0),
    ("mr", "बचाव पथक सेक्टर चारमध्ये पोहोचले आहे, पाण्याची पातळी स्थिर आहे.", 4.1),
    ("gu", "બચાવ ટુકડી સેક્ટર ચારમાં પહોંચી ગઈ છે, પાણીનું સ્તર સ્થિર છે.", 4.2),
    ("kn", "ರಕ್ಷಣಾ ತಂಡ ನಾಲ್ಕನೇ ವಲಯವನ್ನು ತಲುಪಿದೆ, ನೀರಿನ ಮಟ್ಟ ಸ್ಥಿರವಾಗಿದೆ.", 4.2),
    ("ml", "രക്ഷാപ്രവർത്തക സംഘം നാലാം മേഖലയിലെത്തി, ജലനിരപ്പ് സ്ഥിരമാണ്.", 4.3),
    ("or", "ଉଦ୍ଧାରକାରୀ ଦଳ ସେକ୍ଟର ଚାରିରେ ପହଞ୍ଚିଛି, ଜଳ ସ୍ତର ସ୍ଥିର ଅଛି।", 4.1),
    ("pa", "ਬਚਾਅ ਟੀਮ ਸੈਕਟਰ ਚਾਰ ਵਿੱਚ ਪਹੁੰਚ ਗਈ ਹੈ, ਪਾਣੀ ਦਾ ਪੱਧਰ ਸਥਿਰ ਹੈ।", 4.0),
]


def run_multilingual_benchmark(
    bitrate_bps: int = 1200,
    drop_rate: float = 0.20,
    corrupt_rate: float = 0.05,
) -> Dict[str, object]:
    link = LossyLinkSimulator(
        LinkConfig(
            bitrate_bps=bitrate_bps,
            drop_rate=drop_rate,
            corrupt_rate=corrupt_rate,
            seed=26173,
        )
    )
    sender_arq = StopAndWaitArq(max_retries=8)
    receiver_arq = StopAndWaitArq(max_retries=8)

    rows: List[Dict[str, object]] = []
    total_lost_events = 0
    recovered_events = 0
    delivered_count = 0

    for lang_code, sentence, duration_s in MULTILINGUAL_BENCHMARK_CORPUS:
        lang = LANG_BY_CODE[lang_code]
        compressed = IndicCompressor.compress(sentence, lang.lang_id)
        tx = link.transmit_with_arq(
            sender_arq=sender_arq,
            receiver_arq=receiver_arq,
            text=sentence,
            src_lang_id=lang.lang_id,
        )
        hyp = tx.decoded_text or ""
        wer = compute_wer(sentence, hyp)
        cer = compute_cer(sentence, hyp)
        comp = compute_compression_stats(
            text=sentence,
            compressed_payload_bytes=len(compressed),
            wire_frame_bytes=tx.frame_bytes,
            audio_duration_s=duration_s,
        )
        faults = tx.dropped_packets + tx.corrupted_packets
        total_lost_events += faults
        if tx.delivered:
            delivered_count += 1
            recovered_events += faults

        rows.append(
            {
                "lang": lang.code,
                "name": lang.name,
                "utf8_bytes": comp.raw_utf8_bytes,
                "payload_bytes": comp.compressed_payload_bytes,
                "wire_bytes": comp.wire_frame_bytes,
                "pcm_bytes": comp.raw_pcm_bytes,
                "utf8_ratio": comp.utf8_compression_ratio,
                "pcm_ratio": comp.pcm_compression_ratio,
                "air_ms": tx.simulated_air_time_ms,
                "attempts": tx.attempts,
                "faults": faults,
                "delivered": tx.delivered,
                "wer": wer,
                "cer": cer,
            }
        )

    # Also benchmark Emergency Phrasebook (ID 1 -> Hindi/Tamil target)
    em_tx = link.transmit_with_arq(
        sender_arq=sender_arq,
        receiver_arq=receiver_arq,
        text=EMERGENCY_PHRASES[1]["en"],
        src_lang_id=LANG_BY_CODE["ta"].lang_id,
        target_lang_id=LANG_BY_CODE["hi"].lang_id,
        emergency_phrase_id=1,
    )

    recovery_rate = (
        (recovered_events / total_lost_events) * 100.0 if total_lost_events > 0 else 100.0
    )
    return {
        "bitrate_bps": bitrate_bps,
        "drop_rate": drop_rate,
        "corrupt_rate": corrupt_rate,
        "rows": rows,
        "delivered_pct": (delivered_count / len(rows)) * 100.0,
        "packet_recovery_pct": recovery_rate,
        "emergency_wire_bytes": em_tx.frame_bytes,
        "emergency_decoded_hi": em_tx.decoded_text,
    }


def main() -> None:
    parser = argparse.ArgumentParser(description="iTantra Multilingual Benchmark Evaluator")
    parser.add_argument("--bitrate", type=int, default=1200, help="Simulated link bitrate (bps)")
    parser.add_argument("--drop-rate", type=float, default=0.20, help="Packet drop probability")
    parser.add_argument("--corrupt-rate", type=float, default=0.05, help="Bit corruption probability")
    args = parser.parse_args()

    report = run_multilingual_benchmark(
        bitrate_bps=args.bitrate,
        drop_rate=args.drop_rate,
        corrupt_rate=args.corrupt_rate,
    )
    print(
        f"\n=== iTantra Benchmark ({report['bitrate_bps']} bps | "
        f"drop={report['drop_rate']*100:.0f}% | corrupt={report['corrupt_rate']*100:.0f}%) ==="
    )
    header = (
        f"{'Lang':<6} {'Name':<11} {'UTF8(B)':>7} {'Comp(B)':>7} {'Wire(B)':>7} "
        f"{'PCM Ratio':>10} {'Air(ms)':>9} {'Try':>4} {'WER':>6} {'CER':>6} {'OK':>4}"
    )
    print(header)
    print("-" * len(header))
    for r in report["rows"]:  # type: ignore[index]
        print(
            f"{r['lang']:<6} {r['name']:<11} {r['utf8_bytes']:>7} {r['payload_bytes']:>7} "
            f"{r['wire_bytes']:>7} {r['pcm_ratio']:>9.1f}x {r['air_ms']:>9.1f} "
            f"{r['attempts']:>4} {r['wer']:>6.2f} {r['cer']:>6.2f} "
            f"{'YES' if r['delivered'] else 'NO':>4}"
        )
    print("-" * len(header))
    print(
        f"Delivery Success: {report['delivered_pct']:.1f}% | "
        f"ARQ Loss/Corruption Recovery Rate: {report['packet_recovery_pct']:.1f}%"
    )
    print(
        f"Emergency Phrasebook (#1 TA->HI): wire={report['emergency_wire_bytes']} bytes -> "
        f"{report['emergency_decoded_hi']}\n"
    )


if __name__ == "__main__":
    main()
