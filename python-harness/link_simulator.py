"""
Low-bitrate lossy RF/LoRa channel simulator with Stop-and-Wait ARQ delivery.
"""

from __future__ import annotations

import random
import time
from dataclasses import dataclass
from typing import Optional

from codec import Frame, FrameType, StopAndWaitArq


@dataclass
class LinkConfig:
    bitrate_bps: int = 1200
    drop_rate: float = 0.15
    corrupt_rate: float = 0.05
    propagation_delay_ms: float = 12.0
    max_retries: int = 6
    simulate_realtime_sleep: bool = False
    seed: Optional[int] = 42


@dataclass
class TransmissionResult:
    delivered: bool
    decoded_text: Optional[str]
    frame_bytes: int
    attempts: int
    dropped_packets: int
    corrupted_packets: int
    nacks_received: int
    simulated_air_time_ms: float
    wall_time_ms: float


class LossyLinkSimulator:
    """
    Simulates transmission of iTantra frames across a narrowband lossy RF/LoRa link.
    Tracks drops, CRC-16 corruption recoveries, NACKs, and channel air-time latency.
    """

    def __init__(self, config: Optional[LinkConfig] = None):
        self.config = config or LinkConfig()
        self.rng = random.Random(self.config.seed)

    def _serialization_ms(self, num_bytes: int) -> float:
        return (num_bytes * 8.0 / max(1, self.config.bitrate_bps)) * 1000.0

    def _corrupt_random_byte(self, raw: bytes) -> bytes:
        buf = bytearray(raw)
        idx = self.rng.randrange(0, len(buf))
        buf[idx] ^= 0x5A
        return bytes(buf)

    def transmit_with_arq(
        self,
        sender_arq: StopAndWaitArq,
        receiver_arq: StopAndWaitArq,
        text: str,
        src_lang_id: int,
        target_lang_id: Optional[int] = None,
        emergency_phrase_id: Optional[int] = None,
    ) -> TransmissionResult:
        t0 = time.perf_counter()

        if emergency_phrase_id is not None:
            tx_frame = sender_arq.build_emergency_frame(emergency_phrase_id, src_lang_id)
        else:
            tx_frame = sender_arq.build_data_frame(text, src_lang_id)

        raw_tx = tx_frame.serialize()
        frame_bytes = len(raw_tx)

        attempts = 0
        dropped = 0
        corrupted = 0
        nacks = 0
        air_time_ms = 0.0
        final_text: Optional[str] = None
        delivered = False

        for _ in range(self.config.max_retries + 1):
            attempts += 1
            tx_air = self._serialization_ms(frame_bytes) + self.config.propagation_delay_ms
            air_time_ms += tx_air
            if self.config.simulate_realtime_sleep:
                time.sleep(tx_air / 1000.0)

            # Simulate forward-link packet drop
            if self.rng.random() < self.config.drop_rate:
                dropped += 1
                # Timeout waiting for ACK
                air_time_ms += self._serialization_ms(9) + self.config.propagation_delay_ms * 2
                continue

            # Simulate forward-link bit/byte corruption
            wire_bytes = raw_tx
            if self.rng.random() < self.config.corrupt_rate:
                corrupted += 1
                wire_bytes = self._corrupt_random_byte(raw_tx)

            reply_frame, decoded, _ = receiver_arq.receive_bytes(
                wire_bytes, target_lang_id=target_lang_id
            )
            raw_reply = reply_frame.serialize()
            ack_air = self._serialization_ms(len(raw_reply)) + self.config.propagation_delay_ms
            air_time_ms += ack_air

            if reply_frame.frame_type == FrameType.NACK:
                nacks += 1
                continue

            if decoded is not None:
                final_text = decoded

            # Simulate reverse-link ACK loss
            if self.rng.random() < (self.config.drop_rate * 0.5):
                dropped += 1
                continue

            if reply_frame.frame_type == FrameType.ACK and reply_frame.seq == tx_frame.seq:
                delivered = True
                break

        wall_ms = (time.perf_counter() - t0) * 1000.0
        return TransmissionResult(
            delivered=delivered,
            decoded_text=final_text,
            frame_bytes=frame_bytes,
            attempts=attempts,
            dropped_packets=dropped,
            corrupted_packets=corrupted,
            nacks_received=nacks,
            simulated_air_time_ms=air_time_ms,
            wall_time_ms=wall_ms,
        )
