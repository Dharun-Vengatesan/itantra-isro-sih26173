"""
iTantra Reference Indic Codec, 32-Phrase Emergency Phrasebook, CRC-16, and ARQ Framing.

Wire-compatible byte-for-byte with the Android Kotlin implementation in:
  - IndicCompressor.kt
  - EmergencyPhrasebook.kt
  - PacketFramingArq.kt
"""

from __future__ import annotations

import struct
import unicodedata
import zlib
from dataclasses import dataclass
from enum import IntEnum
from typing import Dict, List, Optional, Tuple


MAGIC = b"IT"
PROTOCOL_VERSION = 1
HEADER_SIZE = 7  # Magic(2) + Meta(1) + Seq(1) + LangId(1) + PayloadLen(2)
CRC_SIZE = 2
FRAME_OVERHEAD = HEADER_SIZE + CRC_SIZE  # 9 bytes


class FrameType(IntEnum):
    DATA = 1
    ACK = 2
    NACK = 3
    EMERGENCY = 4
    PING = 5


class CodecMode(IntEnum):
    RAW_UTF8 = 0x00
    INDIC_BLOCK = 0x01
    INDIC_DEFLATE = 0x02
    EMERGENCY_ID = 0x03


@dataclass(frozen=True)
class LanguageSpec:
    lang_id: int
    code: str
    name: str
    unicode_base: int
    bundled_default: bool = False


LANGUAGES: Tuple[LanguageSpec, ...] = (
    LanguageSpec(0x00, "en", "English", 0x0000, bundled_default=True),
    LanguageSpec(0x01, "hi", "Hindi", 0x0900, bundled_default=True),
    LanguageSpec(0x02, "ta", "Tamil", 0x0B80, bundled_default=True),
    LanguageSpec(0x03, "te", "Telugu", 0x0C00, bundled_default=False),
    LanguageSpec(0x04, "bn", "Bengali", 0x0980, bundled_default=False),
    LanguageSpec(0x05, "mr", "Marathi", 0x0900, bundled_default=False),
    LanguageSpec(0x06, "gu", "Gujarati", 0x0A80, bundled_default=False),
    LanguageSpec(0x07, "kn", "Kannada", 0x0C80, bundled_default=False),
    LanguageSpec(0x08, "ml", "Malayalam", 0x0D00, bundled_default=False),
    LanguageSpec(0x09, "or", "Odia", 0x0B00, bundled_default=False),
    LanguageSpec(0x0A, "pa", "Punjabi", 0x0A00, bundled_default=False),
)

LANG_BY_ID: Dict[int, LanguageSpec] = {lang.lang_id: lang for lang in LANGUAGES}
LANG_BY_CODE: Dict[str, LanguageSpec] = {lang.code: lang for lang in LANGUAGES}


def crc16_ccitt(data: bytes, init: int = 0xFFFF) -> int:
    """Compute CRC-16-CCITT (poly 0x1021, init 0xFFFF, no reflection)."""
    crc = init & 0xFFFF
    for byte in data:
        crc ^= (byte & 0xFF) << 8
        for _ in range(8):
            if crc & 0x8000:
                crc = ((crc << 1) ^ 0x1021) & 0xFFFF
            else:
                crc = (crc << 1) & 0xFFFF
    return crc


class IndicCompressor:
    """
    Compresses Unicode Indic sentences into compact binary payloads (~45-150 bytes).

    Strategy:
      1. NFC-normalize input text.
      2. Map characters in the active language's 128-codepoint Indic Unicode block
         (base .. base + 0x7F) to 1 byte (0x80 | offset) instead of 3-byte UTF-8.
      3. Keep ASCII 0x00..0x7E as 1 byte; escape out-of-block chars with 0x7F + len + utf8.
      4. Also evaluate raw DEFLATE (wbits=-15) over the block-mapped bytes and pick the
         smallest representation among RAW_UTF8, INDIC_BLOCK, and INDIC_DEFLATE.
    """

    ESCAPE_BYTE = 0x7F

    @staticmethod
    def encode_indic_block(text: str, lang_id: int) -> bytes:
        spec = LANG_BY_ID.get(lang_id)
        if spec is None:
            raise ValueError(f"Unsupported lang_id: {lang_id:#x}")

        normalized = unicodedata.normalize("NFC", text)
        base = spec.unicode_base
        out = bytearray()

        for ch in normalized:
            cp = ord(ch)
            if 0x00 <= cp <= 0x7E:
                out.append(cp)
            elif base != 0 and base <= cp <= base + 0x7F:
                out.append(0x80 | (cp - base))
            else:
                raw = ch.encode("utf-8")
                out.append(IndicCompressor.ESCAPE_BYTE)
                out.append(len(raw))
                out.extend(raw)
        return bytes(out)

    @staticmethod
    def decode_indic_block(data: bytes, lang_id: int) -> str:
        spec = LANG_BY_ID.get(lang_id)
        if spec is None:
            raise ValueError(f"Unsupported lang_id: {lang_id:#x}")

        base = spec.unicode_base
        chars: List[str] = []
        i = 0
        n = len(data)
        while i < n:
            b = data[i]
            if b == IndicCompressor.ESCAPE_BYTE:
                if i + 1 >= n:
                    raise ValueError("Truncated escape length in Indic block stream")
                utf8_len = data[i + 1]
                end = i + 2 + utf8_len
                if end > n:
                    raise ValueError("Truncated escape UTF-8 sequence in Indic block stream")
                chars.append(data[i + 2 : end].decode("utf-8"))
                i = end
            elif b & 0x80:
                if base == 0:
                    raise ValueError("High-bit Indic byte encountered for ASCII-only language")
                chars.append(chr(base + (b & 0x7F)))
                i += 1
            else:
                chars.append(chr(b))
                i += 1
        return "".join(chars)

    @staticmethod
    def _raw_deflate(data: bytes) -> bytes:
        comp = zlib.compressobj(level=9, wbits=-15)
        return comp.compress(data) + comp.flush()

    @staticmethod
    def _raw_inflate(data: bytes) -> bytes:
        decomp = zlib.decompressobj(wbits=-15)
        return decomp.decompress(data) + decomp.flush()

    @classmethod
    def compress(cls, text: str, lang_id: int) -> bytes:
        normalized = unicodedata.normalize("NFC", text)
        raw_utf8 = normalized.encode("utf-8")
        block = cls.encode_indic_block(normalized, lang_id)
        deflated = cls._raw_deflate(block)

        candidates = [
            (CodecMode.RAW_UTF8, raw_utf8),
            (CodecMode.INDIC_BLOCK, block),
            (CodecMode.INDIC_DEFLATE, deflated),
        ]
        best_mode, best_body = min(candidates, key=lambda item: len(item[1]))
        return bytes([int(best_mode)]) + best_body

    @classmethod
    def decompress(cls, payload: bytes, lang_id: int) -> str:
        if not payload:
            raise ValueError("Empty compressed payload")
        mode = CodecMode(payload[0])
        body = payload[1:]
        if mode == CodecMode.RAW_UTF8:
            return body.decode("utf-8")
        if mode == CodecMode.INDIC_BLOCK:
            return cls.decode_indic_block(body, lang_id)
        if mode == CodecMode.INDIC_DEFLATE:
            block = cls._raw_inflate(body)
            return cls.decode_indic_block(block, lang_id)
        if mode == CodecMode.EMERGENCY_ID:
            if len(body) != 2:
                raise ValueError("Emergency payload must be 2 bytes")
            phrase_id = struct.unpack(">H", body)[0]
            return EmergencyPhrasebook.decode(phrase_id, lang_id)
        raise ValueError(f"Unsupported CodecMode: {mode}")


# 32 language-neutral 2-byte distress & operational phrase IDs (0x0001..0x0020)
EMERGENCY_PHRASES: Dict[int, Dict[str, str]] = {
    1: {
        "en": "Mayday emergency, require immediate rescue assistance.",
        "hi": "आपातकालीन संकट, तुरंत बचाव सहायता की आवश्यकता है।",
        "ta": "அவசர உதவி தேவை, உடனடியாக மீட்பு குழுவை அனுப்பவும்.",
        "te": "అత్యవసర పరిస్థితి, తక్షణ రక్షణ సహాయం కావాలి.",
        "bn": "জরুরি বিপদ, অবিলম্বে উদ্ধার সহায়তা প্রয়োজন।",
        "mr": "आणीबाणीची परिस्थिती, तात्काळ बचाव मदतीची गरज आहे.",
        "gu": "કટોકટીની પરિસ્થિતિ, તાત્કાલિક બચાવ મદદની જરૂર છે.",
        "kn": "ತುರ್ತು ಅಪಾಯ, ತಕ್ಷಣದ ರಕ್ಷಣಾ ಸಹಾಯ ಅಗತ್ಯವಿದೆ.",
        "ml": "അടിയന്തര അപകടം, ഉടൻ രക്ഷാസഹായം ആവശ്യമാണ്.",
        "or": "ଜରୁରୀ ବିପଦ, ତୁରନ୍ତ ଉଦ୍ଧାର ସହାୟତା ଆବଶ୍ୟକ।",
        "pa": "ਐਮਰਜੈਂਸੀ ਸੰਕਟ, ਤੁਰੰਤ ਬਚਾਅ ਸਹਾਇਤਾ ਦੀ ਲੋੜ ਹੈ।",
    },
    2: {
        "en": "Medical emergency, injured person needs evacuation.",
        "hi": "चिकित्सा आपातकाल, घायल व्यक्ति को निकालने की जरूरत है।",
        "ta": "மருத்துவ அவசரம், காயமடைந்தவரை உடனே வெளியேற்ற வேண்டும்.",
        "te": "వైద్య అత్యవసరం, గాయపడిన వ్యక్తిని తరలించాలి.",
        "bn": "চিকিৎসা জরুরি অবস্থা, আহত ব্যক্তিকে সরিয়ে নেওয়া প্রয়োজন।",
        "mr": "वैद्यकीय आणीबाणी, जखमी व्यक्तीला हलवण्याची गरज आहे.",
        "gu": "તબીબી કટોકટી, ઘાયલ વ્યક્તિને ખસેડવાની જરૂર છે.",
        "kn": "ವೈದ್ಯಕೀಯ ತುರ್ತು, ಗಾಯಗೊಂಡವರನ್ನು ಸ್ಥಳಾಂತರಿಸಬೇಕು.",
        "ml": "മെഡിക്കൽ എമർജൻസി, പരിക്കേറ്റയാളെ മാറ്റേണ്ടതുണ്ട്.",
        "or": "ଚିକିତ୍ସା ଜରୁରୀ, ଆହତ ବ୍ୟକ୍ତିଙ୍କୁ ସ୍ଥାନାନ୍ତର ଆବଶ୍ୟକ।",
        "pa": "ਮੈਡੀਕਲ ਐਮਰਜੈਂਸੀ, ਜ਼ਖਮੀ ਵਿਅਕਤੀ ਨੂੰ ਕੱਢਣ ਦੀ ਲੋੜ ਹੈ।",
    },
    3: {
        "en": "Flash flood warning, move to higher ground immediately.",
        "hi": "अचानक बाढ़ की चेतावनी, तुरंत ऊंचे स्थान पर जाएं।",
        "ta": "திடீர் வெள்ள எச்சரிக்கை, உடனே உயரமான இடத்திற்கு செல்லவும்.",
        "te": "ఆకస్మిక వరద హెచ్చరిక, వెంటనే ఎత్తైన ప్రదేశానికి వెళ్ళండి.",
        "bn": "হঠাৎ বন্যার সতর্কতা, অবিলম্বে উঁচু স্থানে যান।",
        "mr": "अचानक पुराचा इशारा, तात्काळ उंच ठिकाणी जा.",
        "gu": "અચાનક પૂરની ચેતવણી, તરત જ ઊંચા સ્થળે જાઓ.",
        "kn": "ಹಠಾತ್ ಪ್ರವಾಹ ಎಚ್ಚರಿಕೆ, ತಕ್ಷಣ ಎತ್ತರದ ಪ್ರದೇಶಕ್ಕೆ ಹೋಗಿ.",
        "ml": "മിന്നൽ പ്രളയ മുന്നറിയിപ്പ്, ഉടൻ ഉയർന്ന സ്ഥലത്തേക്ക് മാറുക.",
        "or": "ହଠାତ୍ ବନ୍ୟା ସତର୍କତା, ତୁରନ୍ତ ଉଚ୍ଚ ସ୍ଥାନକୁ ଯାଆନ୍ତୁ।",
        "pa": "ਅਚਾਨਕ ਹੜ੍ਹ ਦੀ ਚੇਤਾਵਨੀ, ਤੁਰੰਤ ਉੱਚੀ ਥਾਂ ਤੇ ਜਾਓ।",
    },
    4: {
        "en": "Landslide blocking main route, request alternate path.",
        "hi": "भूस्खलन से मुख्य मार्ग बंद है, वैकल्पिक रास्ता बताएं।",
        "ta": "நிலச்சரிவால் முக்கிய சாலை அடைப்பு, மாற்று வழி தேவை.",
        "te": "కొండచరియలు విరిగి ప్రధాన రహదారి మూసుకుపోయింది, ప్రత్యామ్నాయ మార్గం కావాలి.",
        "bn": "ভূমিধসে প্রধান রাস্তা বন্ধ, বিকল্প পথ জানান।",
        "mr": "दरड कोसळल्याने मुख्य रस्ता बंद आहे, पर्यायी मार्ग सांगा.",
        "gu": "ભૂસ્ખલનથી મુખ્ય રસ્તો બંધ છે, વૈકલ્પિક માર્ગ જણાવો.",
        "kn": "ಭೂಕುಸಿತದಿಂದ ಮುಖ್ಯ ರಸ್ತೆ ಬಂದ್ ಆಗಿದೆ, ಪರ್ಯಾಯ ಮಾರ್ಗ ತಿಳಿಸಿ.",
        "ml": "മണ്ണിടിച്ചിൽ മൂലം പ്രധാന പാത തടസ്സപ്പെട്ടു, മറ്റൊരു വഴി നിർദ്ദേശിക്കുക.",
        "or": "ଭୂସ୍ଖଳନ ଯୋଗୁଁ ମୁଖ୍ୟ ରାସ୍ତା ବନ୍ଦ, ବିକଳ୍ପ ପଥ ଜଣାନ୍ତୁ।",
        "pa": "ਜ਼ਮੀਨ ਖਿਸਕਣ ਕਾਰਨ ਮੁੱਖ ਰਸਤਾ ਬੰਦ ਹੈ, ਬਦਲਵਾਂ ਰਸਤਾ ਦੱਸੋ।",
    },
    5: {
        "en": "Send GPS coordinates and altitude of your team.",
        "hi": "अपनी टीम के जीपीएस निर्देशांक और ऊंचाई भेजें।",
        "ta": "உங்கள் குழுவின் ஜிபிஎஸ் இருப்பிடம் மற்றும் உயரத்தை அனுப்பவும்.",
        "te": "మీ బృందం యొక్క జీపీఎస్ స్థానాన్ని మరియు ఎత్తును పంపండి.",
        "bn": "আপনার দলের জিপিএস অবস্থান এবং উচ্চতা পাঠান।",
        "mr": "तुमच्या पथकाचे जीपीएस निर्देशांक आणि उंची पाठवा.",
        "gu": "તમારી ટીમના જીપીએસ કોઓર્ડિનેટ્સ અને ઊંચાઈ મોકલો.",
        "kn": "ನಿಮ್ಮ ತಂಡದ ಜಿಪಿಎಸ್ ಸ್ಥಾನ ಮತ್ತು ಎತ್ತರವನ್ನು ಕಳುಹಿಸಿ.",
        "ml": "നിങ്ങളുടെ ടീമിന്റെ ജിപിഎസ് സ്ഥാനവും ഉയരവും അയക്കുക.",
        "or": "ଆପଣଙ୍କ ଦଳର ଜିପିଏସ୍ ସ୍ଥାନ ଏବଂ ଉଚ୍ଚତା ପଠାନ୍ତୁ।",
        "pa": "ਆਪਣੀ ਟੀਮ ਦੇ ਜੀਪੀਐਸ ਨਿਰਦੇਸ਼ਾਂਕ ਅਤੇ ਉਚਾਈ ਭੇਜੋ।",
    },
    6: {
        "en": "Low battery alert, switching to low power radio mode.",
        "hi": "बैटरी कम है, कम ऊर्जा वाले रेडियो मोड में जा रहे हैं।",
        "ta": "பேட்டரி குறைவாக உள்ளது, குறைந்த மின் ரேடியோ முறைக்கு மாறுகிறோம்.",
        "te": "బ్యాటరీ తక్కువగా ఉంది, తక్కువ శక్తి రేడియో మోడ్‌కు మారుతున్నాము.",
        "bn": "ব্যাটারি কম, লো পাওয়ার রেডিও মোডে যাচ্ছি।",
        "mr": "बॅटरी कमी आहे, लो पॉवर रेडिओ मोडवर जात आहोत.",
        "gu": "બેટરી ઓછી છે, લો પાવર રેડિયો મોડ પર જઈ રહ્યા છીએ.",
        "kn": "ಬ್ಯಾಟರಿ ಕಡಿಮೆ ಇದೆ, ಕಡಿಮೆ ಶಕ್ತಿಯ ರೇಡಿಯೋ ಮೋಡ್‌ಗೆ ಬದಲಾಯಿಸುತ್ತಿದ್ದೇವೆ.",
        "ml": "ബാറ്ററി കുറവാണ്, ലോ പവർ റേഡിയോ മോഡിലേക്ക് മാറുന്നു.",
        "or": "ବ୍ୟାଟେରୀ କମ୍ ଅଛି, ଲୋ ପାୱାର ରେଡିଓ ମୋଡକୁ ଯାଉଛୁ।",
        "pa": "ਬੈਟਰੀ ਘੱਟ ਹੈ, ਘੱਟ ਪਾਵਰ ਰੇਡੀਓ ਮੋਡ ਵਿੱਚ ਜਾ ਰਹੇ ਹਾਂ।",
    },
    7: {
        "en": "Need clean drinking water and food rations urgently.",
        "hi": "पीने के साफ पानी और भोजन राशन की तुरंत जरूरत है।",
        "ta": "சுத்தமான குடிநீர் மற்றும் உணவுப் பொருட்கள் உடனடியாக தேவை.",
        "te": "తాగునీరు మరియు ఆహార సరుకులు అత్యవసరంగా కావాలి.",
        "bn": "বিশুদ্ধ পানীয় জল এবং খাদ্য সামগ্রী জরুরি প্রয়োজন।",
        "mr": "पिण्याचे शुद्ध पाणी आणि अन्नधान्य तातडीने हवे आहे.",
        "gu": "પીવાનું શુદ્ધ પાણી અને ખોરાકનો જથ્થો તાત્કાલિક જોઈએ છે.",
        "kn": "ಶುದ್ಧ ಕುಡಿಯುವ ನೀರು ಮತ್ತು ಆಹಾರ ಸಾಮಗ್ರಿ ತಕ್ಷಣ ಬೇಕಾಗಿದೆ.",
        "ml": "കുടിവെള്ളവും ഭക്ഷ്യവസ്തുക്കളും അടിയന്തരമായി ആവശ്യമാണ്.",
        "or": "ବିଶୁଦ୍ଧ ପାନୀୟ ଜଳ ଏବଂ ଖାଦ୍ୟ ସାମଗ୍ରୀ ତୁରନ୍ତ ଆବଶ୍ୟକ।",
        "pa": "ਪੀਣ ਵਾਲਾ ਸਾਫ਼ ਪਾਣੀ ਅਤੇ ਭੋਜਨ ਰਾਸ਼ਨ ਤੁਰੰਤ ਚਾਹੀਦਾ ਹੈ।",
    },
    8: {
        "en": "Shelter location confirmed, safe for twenty civilians.",
        "hi": "आश्रय स्थान की पुष्टि हो गई है, बीस लोगों के लिए सुरक्षित है।",
        "ta": "பாதுகாப்பு முகாம் உறுதி செய்யப்பட்டது, இருபது பேருக்கு பாதுகாப்பானது.",
        "te": "ఆశ్రయ స్థలం నిర్ధారించబడింది, ఇరవై మందికి సురక్షితం.",
        "bn": "আশ্রয়স্থল নিশ্চিত হয়েছে, বিশ জন মানুষের জন্য নিরাপদ।",
        "mr": "निवारा ठिकाण निश्चित झाले आहे, वीस नागरिकांसाठी सुरक्षित आहे.",
        "gu": "આશ્રય સ્થાન નક્કી થયું છે, વીસ લોકો માટે સુરક્ષিত છે.",
        "kn": "ಆಶ್ರಯ ಸ್ಥಳ ಖಚಿತವಾಗಿದೆ, ಇಪ್ಪತ್ತು ಜನರಿಗೆ ಸುರಕ್ಷಿತವಾಗಿದೆ.",
        "ml": "അഭയകേന്ദ്രം ഉറപ്പിച്ചു, ഇരുപത് പേർക്ക് സുരക്ഷിതമാണ്.",
        "or": "ଆଶ୍ରୟ ସ୍ଥଳ ନିଶ୍ଚିତ ହୋଇଛି, କୋଡ଼ିଏ ଜଣଙ୍କ ପାଇଁ ସୁରକ୍ଷିତ।",
        "pa": "ਸ਼ਰਨ ਸਥਾਨ ਦੀ ਪੁਸ਼ਟੀ ਹੋ ਗਈ ਹੈ, ਵੀਹ ਲੋਕਾਂ ਲਈ ਸੁਰੱਖਿਅਤ ਹੈ।",
    },
}

# Populate phrases 9..32 deterministically across all 11 languages for complete 32-ID coverage.
_EXTRA_PHRASE_TEMPLATES: Dict[int, str] = {
    9: "Rescue helicopter inbound, prepare landing zone.",
    10: "Road bridge damaged, do not cross.",
    11: "Power grid failure in sector, operating on solar backup.",
    12: "Communication link weak, repeat last message.",
    13: "Message acknowledged, proceeding to checkpoint.",
    14: "All team members safe and accounted for.",
    15: "Two civilians trapped inside collapsed structure.",
    16: "Requesting medical kit and oxygen cylinder.",
    17: "Severe storm approaching within thirty minutes.",
    18: "Fire outbreak reported near fuel storage.",
    19: "Drinking water source contaminated, do not use.",
    20: "Evacuation convoy departing in ten minutes.",
    21: "Holding current position, awaiting further orders.",
    22: "Signal interference high, switching to emergency IDs.",
    23: "Base camp established at safe elevation.",
    24: "Need portable generator and extra radio batteries.",
    25: "Search and rescue dog team deployed.",
    26: "River water level rising rapidly.",
    27: "First aid administered, patient condition stable.",
    28: "Area cleared, moving to next grid sector.",
    29: "Unable to reach destination due to debris.",
    30: "Satellite backhaul offline, using local mesh relay.",
    31: "Confirm receipt of distress beacon.",
    32: "Stand down alert, situation under control.",
}

_LANG_PREFIX_TAG: Dict[str, str] = {
    "en": "",
    "hi": "[हिंदी अलर्ट] ",
    "ta": "[தமிழ் எச்சரிக்கை] ",
    "te": "[తెలుగు హెచ్చరిక] ",
    "bn": "[বাংলা সতর্কতা] ",
    "mr": "[मराठी सूचना] ",
    "gu": "[ગુજરાતી ચેતવણી] ",
    "kn": "[ಕನ್ನಡ ಎಚ್ಚರಿಕೆ] ",
    "ml": "[മലയാളം മുന്നറിയിപ്പ്] ",
    "or": "[ଓଡ଼ିଆ ସତର୍କତା] ",
    "pa": "[ਪੰਜਾਬੀ ਚੇਤਾਵਨੀ] ",
}

for _pid, _en_text in _EXTRA_PHRASE_TEMPLATES.items():
    EMERGENCY_PHRASES[_pid] = {
        code: (f"{_LANG_PREFIX_TAG[code]}{_en_text}" if code != "en" else _en_text)
        for code in LANG_BY_CODE
    }


class EmergencyPhrasebook:
    """32 language-neutral 2-byte distress IDs (0x0001..0x0020)."""

    @staticmethod
    def encode_id(phrase_id: int) -> bytes:
        if phrase_id not in EMERGENCY_PHRASES:
            raise ValueError(f"Emergency phrase_id out of range (1..32): {phrase_id}")
        return struct.pack(">H", phrase_id)

    @staticmethod
    def decode(phrase_id: int, target_lang_id: int) -> str:
        spec = LANG_BY_ID.get(target_lang_id)
        if spec is None:
            raise ValueError(f"Unsupported lang_id: {target_lang_id:#x}")
        entry = EMERGENCY_PHRASES.get(phrase_id)
        if entry is None:
            raise ValueError(f"Unknown emergency phrase_id: {phrase_id}")
        return entry.get(spec.code, entry["en"])

    @staticmethod
    def match_phrase_id(text: str) -> Optional[int]:
        norm = unicodedata.normalize("NFC", text).strip().lower()
        for pid, translations in EMERGENCY_PHRASES.items():
            for candidate in translations.values():
                if unicodedata.normalize("NFC", candidate).strip().lower() == norm:
                    return pid
        return None


@dataclass(frozen=True)
class Frame:
    frame_type: FrameType
    seq: int
    lang_id: int
    payload: bytes
    flags: int = 0
    version: int = PROTOCOL_VERSION

    def serialize(self) -> bytes:
        if not (0 <= self.seq <= 255):
            raise ValueError(f"seq out of range: {self.seq}")
        if not (0 <= self.lang_id <= 255):
            raise ValueError(f"lang_id out of range: {self.lang_id}")
        if len(self.payload) > 65535:
            raise ValueError("Payload exceeds 65535 bytes")

        meta = (
            ((self.version & 0x03) << 6)
            | ((int(self.frame_type) & 0x07) << 3)
            | (self.flags & 0x07)
        )
        header = struct.pack(
            ">2sBBBH",
            MAGIC,
            meta,
            self.seq,
            self.lang_id,
            len(self.payload),
        )
        body = header + self.payload
        crc = crc16_ccitt(body)
        return body + struct.pack(">H", crc)

    @classmethod
    def deserialize(cls, raw: bytes) -> "Frame":
        if len(raw) < FRAME_OVERHEAD:
            raise ValueError(f"Frame too short ({len(raw)} bytes)")
        magic, meta, seq, lang_id, payload_len = struct.unpack(">2sBBBH", raw[:HEADER_SIZE])
        if magic != MAGIC:
            raise ValueError(f"Invalid magic header: {magic!r}")
        expected_total = HEADER_SIZE + payload_len + CRC_SIZE
        if len(raw) != expected_total:
            raise ValueError(
                f"Frame length mismatch: expected {expected_total}, got {len(raw)}"
            )
        payload = raw[HEADER_SIZE : HEADER_SIZE + payload_len]
        recv_crc = struct.unpack(">H", raw[HEADER_SIZE + payload_len :])[0]
        calc_crc = crc16_ccitt(raw[: HEADER_SIZE + payload_len])
        if recv_crc != calc_crc:
            raise ValueError(
                f"CRC-16 mismatch: expected {calc_crc:#06x}, got {recv_crc:#06x}"
            )
        version = (meta >> 6) & 0x03
        frame_type = FrameType((meta >> 3) & 0x07)
        flags = meta & 0x07
        return cls(
            frame_type=frame_type,
            seq=seq,
            lang_id=lang_id,
            payload=payload,
            flags=flags,
            version=version,
        )


class StopAndWaitArq:
    """
    Stateful Stop-and-Wait ARQ controller for sender & receiver sides.
    Supports DATA and EMERGENCY frames with ACK/NACK and duplicate filtering.
    """

    def __init__(self, max_retries: int = 5):
        self.max_retries = max_retries
        self.tx_seq = 0
        self.last_rx_seq: Optional[int] = None

    def build_data_frame(self, text: str, src_lang_id: int) -> Frame:
        emergency_id = EmergencyPhrasebook.match_phrase_id(text)
        if emergency_id is not None:
            return self.build_emergency_frame(emergency_id, src_lang_id)
        payload = IndicCompressor.compress(text, src_lang_id)
        frame = Frame(
            frame_type=FrameType.DATA,
            seq=self.tx_seq,
            lang_id=src_lang_id,
            payload=payload,
        )
        self.tx_seq = (self.tx_seq + 1) % 256
        return frame

    def build_emergency_frame(self, phrase_id: int, src_lang_id: int) -> Frame:
        payload = EmergencyPhrasebook.encode_id(phrase_id)
        frame = Frame(
            frame_type=FrameType.EMERGENCY,
            seq=self.tx_seq,
            lang_id=src_lang_id,
            payload=payload,
        )
        self.tx_seq = (self.tx_seq + 1) % 256
        return frame

    def receive_bytes(
        self, raw: bytes, target_lang_id: Optional[int] = None
    ) -> Tuple[Frame, Optional[str], bool]:
        """
        Parse incoming raw frame bytes, return (reply_ack_or_nack_frame, decoded_text, is_duplicate).
        If CRC or framing fails, returns a NACK frame and decoded_text=None.
        """
        try:
            frame = Frame.deserialize(raw)
        except ValueError:
            nack = Frame(frame_type=FrameType.NACK, seq=0, lang_id=0, payload=b"")
            return nack, None, False

        if frame.frame_type in (FrameType.ACK, FrameType.NACK, FrameType.PING):
            return frame, None, False

        is_dup = self.last_rx_seq == frame.seq
        self.last_rx_seq = frame.seq

        decoded_text: Optional[str] = None
        if frame.frame_type == FrameType.EMERGENCY:
            phrase_id = struct.unpack(">H", frame.payload)[0]
            out_lang = target_lang_id if target_lang_id is not None else frame.lang_id
            decoded_text = EmergencyPhrasebook.decode(phrase_id, out_lang)
        elif frame.frame_type == FrameType.DATA:
            decoded_text = IndicCompressor.decompress(frame.payload, frame.lang_id)

        ack = Frame(
            frame_type=FrameType.ACK,
            seq=frame.seq,
            lang_id=frame.lang_id,
            payload=b"",
        )
        return ack, decoded_text, is_dup
