import struct
import sys
from pathlib import Path

import pytest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from codec import (
    EMERGENCY_PHRASES,
    EmergencyPhrasebook,
    Frame,
    FrameType,
    IndicCompressor,
    LANG_BY_CODE,
    StopAndWaitArq,
    crc16_ccitt,
)


MULTILINGUAL_SAMPLES = {
    "en": "Rescue team reached sector four, water level is stable.",
    "hi": "बचाव दल सेक्टर चार में पहुंच गया है, पानी का स्तर स्थिर है।",
    "ta": "மீட்பு குழு நான்காவது பிரிவை அடைந்தது, நீர் மட்டம் சீராக உள்ளது.",
    "te": "రక్షణ బృందం నాలుగో విభాగానికి చేరుకుంది, నీటి మట్టం స్థిరంగా ఉంది.",
    "bn": "উদ্ধারকারী দল চার নম্বর সেক্টরে পৌঁছেছে, জলের স্তর স্থিতিশীল।",
    "mr": "बचाव पथक सेक्टर चारमध्ये पोहोचले आहे, पाण्याची पातळी स्थिर आहे.",
    "gu": "બચાવ ટુકડી સેક્ટર ચારમાં પહોંચી ગઈ છે, પાણીનું સ્તર સ્થિર છે.",
    "kn": "ರಕ್ಷಣಾ ತಂಡ ನಾಲ್ಕನೇ ವಲಯವನ್ನು ತಲುಪಿದೆ, ನೀರಿನ ಮಟ್ಟ ಸ್ಥಿರವಾಗಿದೆ.",
    "ml": "രക്ഷാപ്രവർത്തക സംഘം നാലാം മേഖലയിലെത്തി, ജലനിരപ്പ് സ്ഥിരമാണ്.",
    "or": "ଉଦ୍ଧାରକାରୀ ଦଳ ସେକ୍ଟର ଚାରିରେ ପହଞ୍ଚିଛି, ଜଳ ସ୍ତର ସ୍ଥିର ଅଛି।",
    "pa": "ਬਚਾਅ ਟੀਮ ਸੈਕਟਰ ਚਾਰ ਵਿੱਚ ਪਹੁੰਚ ਗਈ ਹੈ, ਪਾਣੀ ਦਾ ਪੱਧਰ ਸਥਿਰ ਹੈ।",
}


def test_all_11_languages_roundtrip_and_size_budget():
    for code, sentence in MULTILINGUAL_SAMPLES.items():
        lang_id = LANG_BY_CODE[code].lang_id
        compressed = IndicCompressor.compress(sentence, lang_id)
        restored = IndicCompressor.decompress(compressed, lang_id)
        assert restored == sentence
        assert len(compressed) <= 150, f"{code} exceeded 150B budget: {len(compressed)}B"
        if code != "en":
            raw_utf8 = len(sentence.encode("utf-8"))
            assert len(compressed) < raw_utf8, f"{code} did not compress below UTF-8"


def test_mixed_script_escape_roundtrip():
    mixed = "GPS 12.97N चेकपॉइंट Ω-4 पर पानी है।"
    lang_id = LANG_BY_CODE["hi"].lang_id
    compressed = IndicCompressor.compress(mixed, lang_id)
    assert IndicCompressor.decompress(compressed, lang_id) == mixed


def test_emergency_phrasebook_32_ids_cross_lingual():
    assert len(EMERGENCY_PHRASES) == 32
    for pid in range(1, 33):
        encoded = EmergencyPhrasebook.encode_id(pid)
        assert len(encoded) == 2
        assert struct.unpack(">H", encoded)[0] == pid
        for code, spec in LANG_BY_CODE.items():
            phrase = EmergencyPhrasebook.decode(pid, spec.lang_id)
            assert phrase and isinstance(phrase, str)


def test_crc16_vector_and_corruption_rejection():
    # Standard CRC-16/CCITT-FALSE check value for b"123456789" is 0x29B1
    assert crc16_ccitt(b"123456789") == 0x29B1

    frame = Frame(
        frame_type=FrameType.DATA,
        seq=7,
        lang_id=LANG_BY_CODE["hi"].lang_id,
        payload=IndicCompressor.compress(MULTILINGUAL_SAMPLES["hi"], 0x01),
    )
    raw = bytearray(frame.serialize())
    parsed = Frame.deserialize(bytes(raw))
    assert parsed.seq == 7

    # Flip one bit in payload and verify CRC rejects it
    raw[-5] ^= 0x01
    with pytest.raises(ValueError, match="CRC-16 mismatch"):
        Frame.deserialize(bytes(raw))


def test_arq_dedup_and_emergency_cross_decode():
    tx = StopAndWaitArq()
    rx = StopAndWaitArq()

    f1 = tx.build_emergency_frame(phrase_id=1, src_lang_id=LANG_BY_CODE["ta"].lang_id)
    raw1 = f1.serialize()
    assert len(raw1) == 11  # 9-byte frame overhead + 2-byte emergency ID

    ack1, decoded_hi, is_dup1 = rx.receive_bytes(raw1, target_lang_id=LANG_BY_CODE["hi"].lang_id)
    assert ack1.frame_type == FrameType.ACK
    assert not is_dup1
    assert decoded_hi == EMERGENCY_PHRASES[1]["hi"]

    # Simulate lost ACK -> sender retransmits identical frame -> receiver marks duplicate
    ack2, _, is_dup2 = rx.receive_bytes(raw1, target_lang_id=LANG_BY_CODE["hi"].lang_id)
    assert ack2.frame_type == FrameType.ACK
    assert is_dup2
