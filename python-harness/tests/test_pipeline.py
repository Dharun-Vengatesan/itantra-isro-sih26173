import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from codec import StopAndWaitArq
from demo_loopback import run_loopback
from evaluate_metrics import compute_cer, compute_wer, run_multilingual_benchmark
from link_simulator import LinkConfig, LossyLinkSimulator


def test_wer_and_cer_math():
    ref = "बचाव दल सेक्टर चार में पहुंच गया है।"
    assert compute_wer(ref, ref) == 0.0
    assert compute_cer(ref, ref) == 0.0

    hyp_one_word_err = "बचाव दल सेक्टर पांच में पहुंच गया है।"
    wer = compute_wer(ref, hyp_one_word_err)
    assert 0.0 < wer < 0.25


def test_lossy_link_arq_recovery():
    sim = LossyLinkSimulator(
        LinkConfig(bitrate_bps=600, drop_rate=0.25, corrupt_rate=0.15, max_retries=10, seed=99)
    )
    tx = StopAndWaitArq(max_retries=10)
    rx = StopAndWaitArq(max_retries=10)
    msg = "Flash flood warning, move to higher ground."
    res = sim.transmit_with_arq(tx, rx, text=msg, src_lang_id=0x00)
    assert res.delivered is True
    assert res.decoded_text == msg


def test_end_to_end_loopback_wav_pipeline(tmp_path: Path):
    res = run_loopback(
        text="மீட்பு குழு நான்காவது பிரிவை அடைந்தது.",
        src_lang="ta",
        target_lang="ta",
        out_dir=tmp_path,
        bitrate_bps=1200,
        drop_rate=0.20,
        corrupt_rate=0.05,
    )
    assert res.delivered is True
    assert res.input_wav.exists()
    assert res.output_wav.exists()
    assert res.wire_bytes <= 150
    assert res.pcm_compression_ratio > 500.0
    assert res.wer == 0.0
    assert res.cer == 0.0


def test_multilingual_benchmark_summary():
    report = run_multilingual_benchmark(bitrate_bps=1200, drop_rate=0.20, corrupt_rate=0.05)
    assert report["delivered_pct"] == 100.0
    assert len(report["rows"]) == 11
