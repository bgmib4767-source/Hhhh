package com.example.ai

import com.example.model.JarvisLanguage

/**
 * Honest, concise spoken feedback strings in English (en-IN), Telugu (te-IN), and Hindi (hi-IN).
 */
object LocalizedMessages {

    fun yesPrompt(lang: JarvisLanguage): String = when (lang) {
        JarvisLanguage.ENGLISH -> "Yes?"
        JarvisLanguage.TELUGU -> "చెప్పండి?"
        JarvisLanguage.HINDI -> "जी, बताइए?"
    }

    fun noApiKey(lang: JarvisLanguage): String = when (lang) {
        JarvisLanguage.ENGLISH -> "Please add your Gemini API key in Settings for AI answers. Phone controls still work offline."
        JarvisLanguage.TELUGU -> "AI సమాధానాల కోసం Settings లో మీ Gemini API key జోడించండి. ఫోన్ కంట్రోల్స్ ఆఫ్‌లైన్‌లో కూడా పనిచేస్తాయి."
        JarvisLanguage.HINDI -> "AI जवाब के लिए Settings में अपनी Gemini API key जोड़ें। फोन कंट्रोल ऑफलाइन भी काम करते हैं।"
    }

    fun invalidApiKey(lang: JarvisLanguage): String = when (lang) {
        JarvisLanguage.ENGLISH -> "Your Gemini API key was rejected. Please check or replace it in Settings."
        JarvisLanguage.TELUGU -> "మీ Gemini API key సరైనది కాదు. Settings లో చెక్ చేసి మార్చండి."
        JarvisLanguage.HINDI -> "आपकी Gemini API key अमान्य है। कृपया Settings में इसे जाँचें या बदलें।"
    }

    fun rateLimit(lang: JarvisLanguage): String = when (lang) {
        JarvisLanguage.ENGLISH -> "Rate limit reached. Please wait a moment and try again."
        JarvisLanguage.TELUGU -> "రేట్ లిమిట్ అయిపోయింది. కొంచెం ఆగి మళ్లీ ప్రయత్నించండి."
        JarvisLanguage.HINDI -> "रेट लिमिट पूरी हो गई है। थोड़ी देर रुककर फिर कोशिश करें।"
    }

    fun noInternet(lang: JarvisLanguage): String = when (lang) {
        JarvisLanguage.ENGLISH -> "No internet connection right now. On-device phone controls still work."
        JarvisLanguage.TELUGU -> "ఇప్పుడు ఇంటర్నెట్ కనెక్షన్ లేదు. ఫోన్ కంట్రోల్స్ ఇప్పటికీ పనిచేస్తాయి."
        JarvisLanguage.HINDI -> "अभी इंटरनेट कनेक्शन नहीं है। फोन कंट्रोल अब भी काम करते हैं।"
    }

    fun timeout(lang: JarvisLanguage): String = when (lang) {
        JarvisLanguage.ENGLISH -> "The request timed out. Please try again."
        JarvisLanguage.TELUGU -> "రిక్వెస్ట్ టైమ్ అవుట్ అయింది. మళ్లీ ప్రయత్నించండి."
        JarvisLanguage.HINDI -> "अनुरोध का समय समाप्त हो गया। कृपया फिर कोशिश करें।"
    }

    fun micDenied(lang: JarvisLanguage): String = when (lang) {
        JarvisLanguage.ENGLISH -> "Microphone permission is needed to listen. You can still type commands."
        JarvisLanguage.TELUGU -> "వినడానికి మైక్రోఫోన్ అనుమతి అవసరం. మీరు టైప్ కూడా చేయవచ్చు."
        JarvisLanguage.HINDI -> "सुनने के लिए माइक्रोफोन की अनुमति चाहिए। आप टाइप भी कर सकते हैं।"
    }

    fun speechNotUnderstood(lang: JarvisLanguage): String = when (lang) {
        JarvisLanguage.ENGLISH -> "Sorry, I did not catch that. Please try again."
        JarvisLanguage.TELUGU -> "క్షమించండి, నాకు సరిగ్గా వినిపించలేదు. మళ్లీ చెప్పండి."
        JarvisLanguage.HINDI -> "माफ़ कीजिए, मैं समझ नहीं पाया। कृपया फिर कहिए।"
    }

    fun cannotToggleSetting(lang: JarvisLanguage, settingName: String): String = when (lang) {
        JarvisLanguage.ENGLISH -> "Android does not allow me to toggle $settingName directly. Opening the settings panel for you."
        JarvisLanguage.TELUGU -> "$settingName నేరుగా మార్చడానికి Android అనుమతించదు. సెట్టింగ్స్ ప్యానెల్ తెరుస్తున్నాను."
        JarvisLanguage.HINDI -> "Android मुझे $settingName सीधे बदलने की अनुमति नहीं देता। मैं सेटिंग्स पैनल खोल रहा हूँ।"
    }

    fun languageSwitched(lang: JarvisLanguage): String = when (lang) {
        JarvisLanguage.ENGLISH -> "Switched to English."
        JarvisLanguage.TELUGU -> "తెలుగుకు మార్చాను. ఇప్పుడు తెలుగులో మాట్లాడుతాను."
        JarvisLanguage.HINDI -> "हिन्दी में बदल दिया है। अब मैं हिन्दी में बात करूँगा।"
    }

    fun voiceTestSample(lang: JarvisLanguage): String = when (lang) {
        JarvisLanguage.ENGLISH -> "Systems online. I am Jarvis, ready to assist you."
        JarvisLanguage.TELUGU -> "సిస్టమ్స్ సిద్ధంగా ఉన్నాయి. నేను జార్విస్, సహాయం చేయడానికి రెడీగా ఉన్నాను."
        JarvisLanguage.HINDI -> "सिस्टम तैयार हैं। मैं जार्विस हूँ, आपकी मदद के लिए हाज़िर हूँ।"
    }

    fun askCityForBriefing(lang: JarvisLanguage): String = when (lang) {
        JarvisLanguage.ENGLISH -> "Which city should I check the weather for?"
        JarvisLanguage.TELUGU -> "వాతావరణం కోసం ఏ నగరం చూడాలి?"
        JarvisLanguage.HINDI -> "मौसम के लिए किस शहर की जानकारी देखूँ?"
    }

    fun whichAppMatches(lang: JarvisLanguage, names: String): String = when (lang) {
        JarvisLanguage.ENGLISH -> "Multiple apps match: $names. Which one should I open?"
        JarvisLanguage.TELUGU -> "ఒకటి కంటే ఎక్కువ యాప్స్ ఉన్నాయి: $names. ఏది తెరవాలి?"
        JarvisLanguage.HINDI -> "कई ऐप मिले: $names। कौन सा खोलूँ?"
    }

    fun apiGenericError(lang: JarvisLanguage, code: Int): String = when (lang) {
        JarvisLanguage.ENGLISH -> "Gemini returned an error ($code). Please try again."
        JarvisLanguage.TELUGU -> "Gemini లోపం ($code) వచ్చింది. మళ్లీ ప్రయత్నించండి."
        JarvisLanguage.HINDI -> "Gemini ने त्रुटि ($code) लौटाई। कृपया फिर कोशिश करें।"
    }

    fun genericError(lang: JarvisLanguage): String = when (lang) {
        JarvisLanguage.ENGLISH -> "Something went wrong. Please try again."
        JarvisLanguage.TELUGU -> "ఏదో లోపం జరిగింది. మళ్లీ ప్రయత్నించండి."
        JarvisLanguage.HINDI -> "कुछ गड़बड़ हो गई। कृपया फिर कोशिश करें।"
    }

    fun noteSaved(lang: JarvisLanguage): String = when (lang) {
        JarvisLanguage.ENGLISH -> "Voice note saved."
        JarvisLanguage.TELUGU -> "వాయిస్ నోట్ సేవ్ చేశాను."
        JarvisLanguage.HINDI -> "वॉइस नोट सेव हो गया।"
    }
}
