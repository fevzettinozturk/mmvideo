package com.mmdev.videoaraci;

import java.util.Locale;

/** Desteklenen dil paketi: Türkçe, İngilizce, Arapça, Almanca, İspanyolca. */
class Langs {
    static final String[] CODES = {"tr", "en", "ar", "de", "es"};
    static final String[] NAMES = {"Türkçe", "English (İngilizce)", "العربية (Arapça)", "Deutsch (Almanca)", "Español (İspanyolca)"};
    private static final String[] TR_NAMES = {"Türkçe", "İngilizce", "Arapça", "Almanca", "İspanyolca"};
    private static final String[] SAMPLES = {
            "Merhaba, bu benim sesim. Tanıştığımıza memnun oldum.",
            "Hello, this is my voice. Nice to meet you.",
            "مرحبا، هذا هو صوتي. تشرفت بمعرفتك.",
            "Hallo, das ist meine Stimme. Schön, dich kennenzulernen.",
            "Hola, esta es mi voz. Encantado de conocerte."};

    static int index(String code) {
        for (int i = 0; i < CODES.length; i++) if (CODES[i].equals(code)) return i;
        return 0;
    }

    static String base(String code) { return CODES[index(code)]; }
    static String trName(String code) { return TR_NAMES[index(code)]; }
    static String sample(String code) { return SAMPLES[index(code)]; }

    static Locale locale(String code) {
        String c = base(code);
        if (c.equals("en")) return Locale.US;
        if (c.equals("ar")) return new Locale("ar", "SA");
        if (c.equals("de")) return Locale.GERMANY;
        if (c.equals("es")) return new Locale("es", "ES");
        return new Locale("tr", "TR");
    }

    /** Pixabay "lang" parametresi (Arapça desteklenmez: İngilizce aranır). */
    static String apiLang(String code) {
        String c = base(code);
        return c.equals("ar") ? "en" : c;
    }

    /** Pexels "locale" parametresi. */
    static String pexelsLocale(String code) {
        String c = base(code);
        if (c.equals("tr")) return "tr-TR";
        if (c.equals("de")) return "de-DE";
        if (c.equals("es")) return "es-ES";
        return "en-US";
    }

    /** Ses adı havuzu için: Türkçe dışındaki diller yabancı ad havuzunu kullanır. */
    static boolean foreignNames(String code) { return !base(code).equals("tr"); }
}
