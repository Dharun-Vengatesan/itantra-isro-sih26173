package com.isro.itantra.codec

import java.text.Normalizer

/**
 * 32 language-neutral 2-byte distress & operational phrase IDs (0x0001..0x0020).
 * Transmitting only 2 payload bytes enables cross-lingual offline emergency communication.
 */
object EmergencyPhrasebook {

    val PHRASES: Map<Int, Map<String, String>> = buildMap {
        put(
            1,
            mapOf(
                "en" to "Mayday emergency, require immediate rescue assistance.",
                "hi" to "आपातकालीन संकट, तुरंत बचाव सहायता की आवश्यकता है।",
                "ta" to "அவசர உதவி தேவை, உடனடியாக மீட்பு குழுவை அனுப்பவும்.",
                "te" to "అత్యవసర పరిస్థితి, తక్షణ రక్షణ సహాయం కావాలి.",
                "bn" to "জরুরি বিপদ, অবিলম্বে উদ্ধার সহায়তা প্রয়োজন।",
                "mr" to "आणीबाणीची परिस्थिती, तात्काळ बचाव मदतीची गरज आहे.",
                "gu" to "કટોકટીની પરિસ્થિતિ, તાત્કાલિક બચાવ મદદની જરૂર છે.",
                "kn" to "ತುರ್ತು ಅಪಾಯ, ತಕ್ಷಣದ ರಕ್ಷಣಾ ಸಹಾಯ ಅಗತ್ಯವಿದೆ.",
                "ml" to "അടിയന്തര അപകടം, ഉടൻ രക്ഷാസഹായം ആവശ്യമാണ്.",
                "or" to "ଜରୁରୀ ବିପଦ, ତୁରନ୍ତ ଉଦ୍ଧାର ସହାୟତା ଆବଶ୍ୟକ।",
                "pa" to "ਐਮਰਜੈਂਸੀ ਸੰਕਟ, ਤੁਰੰਤ ਬਚਾਅ ਸਹਾਇਤਾ ਦੀ ਲੋੜ ਹੈ।"
            )
        )
        put(
            2,
            mapOf(
                "en" to "Medical emergency, injured person needs evacuation.",
                "hi" to "चिकित्सा आपातकाल, घायल व्यक्ति को निकालने की जरूरत है।",
                "ta" to "மருத்துவ அவசரம், காயமடைந்தவரை உடனே வெளியேற்ற வேண்டும்.",
                "te" to "వైద్య అత్యవసరం, గాయపడిన వ్యక్తిని తరలించాలి.",
                "bn" to "চিকিৎসা জরুরি অবস্থা, আহত ব্যক্তিকে সরিয়ে নেওয়া প্রয়োজন।",
                "mr" to "वैद्यकीय आणीबाणी, जखमी व्यक्तीला हलवण्याची गरज आहे.",
                "gu" to "તબીબી કટોકટી, ઘાયલ વ્યક્તિને ખસેડવાની જરૂર છે.",
                "kn" to "ವೈದ್ಯಕೀಯ ತುರ್ತು, ಗಾಯಗೊಂಡವರನ್ನು ಸ್ಥಳಾಂತರಿಸಬೇಕು.",
                "ml" to "മെഡിക്കൽ എമർജൻസി, പരിക്കേറ്റയാളെ മാറ്റേണ്ടതുണ്ട്.",
                "or" to "ଚିକିତ୍ସା ଜରୁରୀ, ଆହତ ବ୍ୟକ୍ତିଙ୍କୁ ସ୍ଥାନାନ୍ତର ଆବଶ୍ୟକ।",
                "pa" to "ਮੈਡੀਕਲ ਐਮਰਜੈਂਸੀ, ਜ਼ਖਮੀ ਵਿਅਕਤੀ ਨੂੰ ਕੱਢਣ ਦੀ ਲੋੜ ਹੈ।"
            )
        )
        put(
            3,
            mapOf(
                "en" to "Flash flood warning, move to higher ground immediately.",
                "hi" to "अचानक बाढ़ की चेतावनी, तुरंत ऊंचे स्थान पर जाएं।",
                "ta" to "திடீர் வெள்ள எச்சரிக்கை, உடனே உயரமான இடத்திற்கு செல்லவும்.",
                "te" to "ఆకస్మిక వరద హెచ్చరిక, వెంటనే ఎత్తైన ప్రదేశానికి వెళ్ళండి.",
                "bn" to "হঠাৎ বন্যার সতর্কতা, অবিলম্বে উঁচু স্থানে যান।",
                "mr" to "अचानक पुराचा इशारा, तात्काळ उंच ठिकाणी जा.",
                "gu" to "અચાનક પૂરની ચેતવણી, તરત જ ઊંચા સ્થળે જાઓ.",
                "kn" to "ಹಠಾತ್ ಪ್ರವಾಹ ಎಚ್ಚರಿಕೆ, ತಕ್ಷಣ ಎತ್ತರದ ಪ್ರದೇಶಕ್ಕೆ ಹೋಗಿ.",
                "ml" to "മിന്നൽ പ്രളയ മുന്നറിയിപ്പ്, ഉടൻ ഉയർന്ന സ്ഥലത്തേക്ക് മാറുക.",
                "or" to "ହଠାତ୍ ବନ୍ୟା ସତର୍କତା, ତୁରନ୍ତ ଉଚ୍ଚ ସ୍ଥାନକୁ ଯାଆନ୍ତୁ।",
                "pa" to "ਅਚਾਨਕ ਹੜ੍ਹ ਦੀ ਚੇਤਾਵਨੀ, ਤੁਰੰਤ ਉੱਚੀ ਥਾਂ ਤੇ ਜਾਓ।"
            )
        )
        put(
            4,
            mapOf(
                "en" to "Landslide blocking main route, request alternate path.",
                "hi" to "भूस्खलन से मुख्य मार्ग बंद है, वैकल्पिक रास्ता बताएं।",
                "ta" to "நிலச்சரிவால் முக்கிய சாலை அடைப்பு, மாற்று வழி தேவை.",
                "te" to "కొండచరియలు విరిగి ప్రధాన రహదారి మూసుకుపోయింది, ప్రత్యామ్నాయ మార్గం కావాలి.",
                "bn" to "ভূমিধসে প্রধান রাস্তা বন্ধ, বিকল্প পথ জানান।",
                "mr" to "दरड कोसळल्याने मुख्य रस्ता बंद आहे, पर्यायी मार्ग सांगा.",
                "gu" to "ભૂસ્ખલનથી મુખ્ય રસ્તો બંધ છે, વૈકલ્પિક માર્ગ જણાવો.",
                "kn" to "ಭೂಕುಸಿತದಿಂದ ಮುಖ್ಯ ರಸ್ತೆ ಬಂದ್ ಆಗಿದೆ, ಪರ್ಯಾಯ ಮಾರ್ಗ ತಿಳಿಸಿ.",
                "ml" to "മണ്ണിടിച്ചിൽ മൂലം പ്രധാന പാത തടസ്സപ്പെട്ടു, മറ്റൊരു വഴി നിർദ്ദേശിക്കുക.",
                "or" to "ଭୂସ୍ଖଳନ ଯୋଗୁଁ ମୁଖ୍ୟ ରାସ୍ତା ବନ୍ଦ, ବିକଳ୍ପ ପଥ ଜଣାନ୍ତୁ।",
                "pa" to "ਜ਼ਮੀਨ ਖਿਸਕਣ ਕਾਰਨ ਮੁੱਖ ਰਸਤਾ ਬੰਦ ਹੈ, ਬਦਲਵਾਂ ਰਸਤਾ ਦੱਸੋ।"
            )
        )
        put(
            5,
            mapOf(
                "en" to "Send GPS coordinates and altitude of your team.",
                "hi" to "अपनी टीम के जीपीएस निर्देशांक और ऊंचाई भेजें।",
                "ta" to "உங்கள் குழுவின் ஜிபிஎஸ் இருப்பிடம் மற்றும் உயரத்தை அனுப்பவும்.",
                "te" to "మీ బృందం యొక్క జీపీఎస్ స్థానాన్ని మరియు ఎత్తును పంపండి.",
                "bn" to "আপনার দলের জিপিএস অবস্থান এবং উচ্চতা পাঠান।",
                "mr" to "तुमच्या पथकाचे जीपीएस निर्देशांक आणि उंची पाठवा.",
                "gu" to "તમારી ટીમના જીપીએસ કોઓર્ડિનેટ્સ અને ઊંચાઈ મોકલો.",
                "kn" to "ನಿಮ್ಮ ತಂಡದ ಜಿಪಿಎಸ್ ಸ್ಥಾನ ಮತ್ತು ಎತ್ತರವನ್ನು ಕಳುಹಿಸಿ.",
                "ml" to "നിങ്ങളുടെ ടീമിന്റെ ജിപിഎസ് സ്ഥാനവും ഉയരവും അയക്കുക.",
                "or" to "ଆପଣଙ୍କ ଦଳର ଜିପିଏସ୍ ସ୍ଥାନ ଏବଂ ଉଚ୍ଚତା ପଠାନ୍ତୁ।",
                "pa" to "ਆਪਣੀ ਟੀਮ ਦੇ ਜੀਪੀਐਸ ਨਿਰਦੇਸ਼ਾਂਕ ਅਤੇ ਉਚਾਈ ਭੇਜੋ।"
            )
        )
        put(
            6,
            mapOf(
                "en" to "Low battery alert, switching to low power radio mode.",
                "hi" to "बैटरी कम है, कम ऊर्जा वाले रेडियो मोड में जा रहे हैं।",
                "ta" to "பேட்டரி குறைவாக உள்ளது, குறைந்த மின் ரேடியோ முறைக்கு மாறுகிறோம்.",
                "te" to "బ్యాటరీ తక్కువగా ఉంది, తక్కువ శక్తి రేడియో మోడ్‌కు మారుతున్నాము.",
                "bn" to "ব্যাটারি কম, লো পাওয়ার রেডিও মোডে যাচ্ছি।",
                "mr" to "बॅटरी कमी आहे, लो पॉवर रेडिओ मोडवर जात आहोत.",
                "gu" to "બેટરી ઓછી છે, લો પાવર રેડિયો મોડ પર જઈ રહ્યા છીએ.",
                "kn" to "ಬ್ಯಾಟರಿ ಕಡಿಮೆ ಇದೆ, ಕಡಿಮೆ ಶಕ್ತಿಯ ರೇಡಿಯೋ ಮೋಡ್‌ಗೆ ಬದಲಾಯಿಸುತ್ತಿದ್ದೇವೆ.",
                "ml" to "ബാറ്ററി കുറവാണ്, ലോ പവർ റേഡിയോ മോഡിലേക്ക് മാറുന്നു.",
                "or" to "ବ୍ୟାଟେରୀ କମ୍ ଅଛି, ଲୋ ପାୱାର ରେଡିଓ ମୋଡକୁ ଯାଉଛୁ।",
                "pa" to "ਬੈਟਰੀ ਘੱਟ ਹੈ, ਘੱਟ ਪਾਵਰ ਰੇਡੀਓ ਮੋਡ ਵਿੱਚ ਜਾ ਰਹੇ ਹਾਂ।"
            )
        )
        put(
            7,
            mapOf(
                "en" to "Need clean drinking water and food rations urgently.",
                "hi" to "पीने के साफ पानी और भोजन राशन की तुरंत जरूरत है।",
                "ta" to "சுத்தமான குடிநீர் மற்றும் உணவுப் பொருட்கள் உடனடியாக தேவை.",
                "te" to "తాగునీరు మరియు ఆహార సరుకులు అత్యవసరంగా కావాలి.",
                "bn" to "বিশুদ্ধ পানীয় জল এবং খাদ্য সামগ্রী জরুরি প্রয়োজন।",
                "mr" to "पिण्याचे शुद्ध पाणी आणि अन्नधान्य तातडीने हवे आहे.",
                "gu" to "પીવાનું શુદ્ધ પાણી અને ખોરાકનો જથ્થો તાત્કાલિક જોઈએ છે.",
                "kn" to "ಶುದ್ಧ ಕುಡಿಯುವ ನೀರು ಮತ್ತು ಆಹಾರ ಸಾಮಗ್ರಿ ತಕ್ಷಣ ಬೇಕಾಗಿದೆ.",
                "ml" to "കുടിവെള്ളവും ഭക്ഷ്യവസ്തുക്കളും അടിയന്തരമായി ആവശ്യമാണ്.",
                "or" to "ବିଶୁଦ୍ଧ ପାନୀୟ ଜଳ ଏବଂ ଖାଦ୍ୟ ସାମଗ୍ରୀ ତୁରନ୍ତ ଆବଶ୍ୟକ।",
                "pa" to "ਪੀਣ ਵਾਲਾ ਸਾਫ਼ ਪਾਣੀ ਅਤੇ ਭੋਜਨ ਰਾਸ਼ਨ ਤੁਰੰਤ ਚਾਹੀਦਾ ਹੈ।"
            )
        )
        put(
            8,
            mapOf(
                "en" to "Shelter location confirmed, safe for twenty civilians.",
                "hi" to "आश्रय स्थान की पुष्टि हो गई है, बीस लोगों के लिए सुरक्षित है।",
                "ta" to "பாதுகாப்பு முகாம் உறுதி செய்யப்பட்டது, இருபது பேருக்கு பாதுகாப்பானது.",
                "te" to "ఆశ్రయ స్థలం నిర్ధారించబడింది, ఇరవై మందికి సురక్షితం.",
                "bn" to "আশ্রয়স্থল নিশ্চিত হয়েছে, বিশ জন মানুষের জন্য নিরাপদ।",
                "mr" to "निवारा ठिकाण निश्चित झाले आहे, वीस नागरिकांसाठी सुरक्षित आहे.",
                "gu" to "આશ્રય સ્થાન નક્કી થયું છે, વીસ લોકો માટે સુરક્ષিত છે.",
                "kn" to "ಆಶ್ರಯ ಸ್ಥಳ ಖಚಿತವಾಗಿದೆ, ಇಪ್ಪತ್ತು ಜನರಿಗೆ ಸುರಕ್ಷಿತವಾಗಿದೆ.",
                "ml" to "അഭയകേന്ദ്രം ഉറപ്പിച്ചു, ഇരുപത് പേർക്ക് സുരക്ഷിതമാണ്.",
                "or" to "ଆଶ୍ରୟ ସ୍ଥଳ ନିଶ୍ଚିତ ହୋଇଛି, କୋଡ଼ିଏ ଜଣଙ୍କ ପାଇଁ ସୁରକ୍ଷିତ।",
                "pa" to "ਸ਼ਰਨ ਸਥਾਨ ਦੀ ਪੁਸ਼ਟੀ ਹੋ ਗਈ ਹੈ, ਵੀਹ ਲੋਕਾਂ ਲਈ ਸੁਰੱਖਿਅਤ ਹੈ।"
            )
        )

        val extra = mapOf(
            9 to "Rescue helicopter inbound, prepare landing zone.",
            10 to "Road bridge damaged, do not cross.",
            11 to "Power grid failure in sector, operating on solar backup.",
            12 to "Communication link weak, repeat last message.",
            13 to "Message acknowledged, proceeding to checkpoint.",
            14 to "All team members safe and accounted for.",
            15 to "Two civilians trapped inside collapsed structure.",
            16 to "Requesting medical kit and oxygen cylinder.",
            17 to "Severe storm approaching within thirty minutes.",
            18 to "Fire outbreak reported near fuel storage.",
            19 to "Drinking water source contaminated, do not use.",
            20 to "Evacuation convoy departing in ten minutes.",
            21 to "Holding current position, awaiting further orders.",
            22 to "Signal interference high, switching to emergency IDs.",
            23 to "Base camp established at safe elevation.",
            24 to "Need portable generator and extra radio batteries.",
            25 to "Search and rescue dog team deployed.",
            26 to "River water level rising rapidly.",
            27 to "First aid administered, patient condition stable.",
            28 to "Area cleared, moving to next grid sector.",
            29 to "Unable to reach destination due to debris.",
            30 to "Satellite backhaul offline, using local mesh relay.",
            31 to "Confirm receipt of distress beacon.",
            32 to "Stand down alert, situation under control."
        )
        val prefixes = mapOf(
            "en" to "",
            "hi" to "[हिंदी अलर्ट] ",
            "ta" to "[தமிழ் எச்சரிக்கை] ",
            "te" to "[తెలుగు హెచ్చరిక] ",
            "bn" to "[বাংলা সতর্কতা] ",
            "mr" to "[मराठी सूचना] ",
            "gu" to "[ગુજરાતી ચેતવણી] ",
            "kn" to "[ಕನ್ನಡ ಎಚ್ಚರಿಕೆ] ",
            "ml" to "[മലയാളം മുന്നറിയിപ്പ്] ",
            "or" to "[ଓଡ଼ିଆ ସତର୍କତା] ",
            "pa" to "[ਪੰਜਾਬੀ ਚੇਤਾਵਨੀ] "
        )
        for ((pid, enText) in extra) {
            put(pid, prefixes.mapValues { (code, prefix) -> if (code == "en") enText else "$prefix$enText" })
        }
    }

    fun encodeId(phraseId: Int): ByteArray {
        require(phraseId in PHRASES) { "Emergency phraseId out of range (1..32): $phraseId" }
        return byteArrayOf(
            ((phraseId shr 8) and 0xFF).toByte(),
            (phraseId and 0xFF).toByte()
        )
    }

    fun decode(phraseId: Int, targetLangId: Int): String {
        val spec = LanguageRegistry.fromId(targetLangId)
        val entry = PHRASES[phraseId] ?: throw IllegalArgumentException("Unknown phraseId: $phraseId")
        return entry[spec.code] ?: entry.getValue("en")
    }

    fun matchPhraseId(text: String): Int? {
        val norm = Normalizer.normalize(text, Normalizer.Form.NFC).trim().lowercase()
        for ((pid, translations) in PHRASES) {
            if (translations.values.any { Normalizer.normalize(it, Normalizer.Form.NFC).trim().lowercase() == norm }) {
                return pid
            }
        }
        return null
    }
}
