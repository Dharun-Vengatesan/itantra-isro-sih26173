package com.isro.itantra

import com.isro.itantra.codec.EmergencyPhrasebook
import com.isro.itantra.codec.IndicCompressor
import com.isro.itantra.codec.LanguageRegistry
import com.isro.itantra.transport.Frame
import com.isro.itantra.transport.FrameType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CodecAndArqTest {

    @Test
    fun crc16MatchesCcittFalseVector() {
        val crc = IndicCompressor.crc16Ccitt("123456789".toByteArray(Charsets.US_ASCII))
        assertEquals(0x29B1, crc)
    }

    @Test
    fun allElevenLanguagesCompressAndRoundTrip() {
        val samples = mapOf(
            "en" to "Rescue team reached sector four, water level is stable.",
            "hi" to "बचाव दल सेक्टर चार में पहुंच गया है, पानी का स्तर स्थिर है।",
            "ta" to "மீட்பு குழு நான்காவது பிரிவை அடைந்தது, நீர் மட்டம் சீராக உள்ளது.",
            "te" to "రక్షణ బృందం నాలుగో విభాగానికి చేరుకుంది, నీటి మట్టం స్థిరంగా ఉంది.",
            "bn" to "উদ্ধারকারী দল চার নম্বর সেক্টরে পৌঁছেছে, জলের স্তর স্থিতিশীল।",
            "mr" to "बचाव पथक सेक्टर चारमध्ये पोहोचले आहे, पाण्याची पातळी स्थिर आहे.",
            "gu" to "બચાવ ટુકડી સેક્ટર ચારમાં પહોંચી ગઈ છે, પાણીનું સ્તર સ્થિર છે.",
            "kn" to "ರಕ್ಷಣಾ ತಂಡ ನಾಲ್ಕನೇ ವಲಯವನ್ನು ತಲುಪಿದೆ, ನೀರಿನ ಮಟ್ಟ ಸ್ಥಿರವಾಗಿದೆ.",
            "ml" to "രക്ഷാപ്രവർത്തക സംഘം നാലാം മേഖലയിലെത്തി, ജലനിരപ്പ് സ്ഥിരമാണ്.",
            "or" to "ଉଦ୍ଧାରକାରୀ ଦଳ ସେକ୍ଟର ଚାରିରେ ପହଞ୍ଚିଛି, ଜଳ ସ୍ତର ସ୍ଥିର ଅଛି।",
            "pa" to "ਬਚਾਅ ਟੀਮ ਸੈਕਟਰ ਚਾਰ ਵਿੱਚ ਪਹੁੰਚ ਗਈ ਹੈ, ਪਾਣੀ ਦਾ ਪੱਧਰ ਸਥਿਰ ਹੈ।"
        )
        for ((code, text) in samples) {
            val langId = LanguageRegistry.fromCode(code).langId
            val compressed = IndicCompressor.compress(text, langId)
            val restored = IndicCompressor.decompress(compressed, langId)
            assertEquals(text, restored)
            assertTrue("Payload for $code exceeded 150B", compressed.size <= 150)
        }
    }

    @Test
    fun emergencyPhrasebookHas32CrossLingualIds() {
        assertEquals(32, EmergencyPhrasebook.PHRASES.size)
        val encoded = EmergencyPhrasebook.encodeId(1)
        assertEquals(2, encoded.size)
        val frame = Frame(FrameType.EMERGENCY, seq = 0, langId = 0x02, payload = encoded)
        val raw = frame.serialize()
        assertEquals(11, raw.size)
        val parsed = Frame.deserialize(raw)
        assertEquals(FrameType.EMERGENCY, parsed.frameType)
        val hiText = EmergencyPhrasebook.decode(1, LanguageRegistry.fromCode("hi").langId)
        assertTrue(hiText.isNotEmpty())
    }

    @Test(expected = IllegalArgumentException::class)
    fun frameDeserializeRejectsCorruptedCrc() {
        val payload = IndicCompressor.compress("बचाव सहायता", 0x01)
        val raw = Frame(FrameType.DATA, seq = 3, langId = 0x01, payload = payload).serialize()
        raw[raw.lastIndex - 3] = (raw[raw.lastIndex - 3].toInt() xor 0xFF).toByte()
        Frame.deserialize(raw)
    }
}
