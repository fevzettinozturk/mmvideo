package com.mmdev.videoaraci;

import android.content.Context;
import android.content.SharedPreferences;

class Prefs {
    final SharedPreferences sp;

    Prefs(Context c) { sp = c.getSharedPreferences("mmvideo", Context.MODE_PRIVATE); }

    String key(String pid) { return sp.getString("key_" + pid, ""); }
    void setKey(String pid, String v) { sp.edit().putString("key_" + pid, v.trim()).apply(); }

    String primary() { return sp.getString("primary", "pixabay"); }
    void setPrimary(String v) { sp.edit().putString("primary", v).apply(); }

    String lang() { return sp.getString("lang", "tr"); }
    void setLang(String v) { sp.edit().putString("lang", v).apply(); }

    String voice() { return sp.getString("voice", ""); }
    void setVoice(String v) { sp.edit().putString("voice", v).apply(); }

    float rate() { return sp.getFloat("rate", 1.0f); }
    void setRate(float v) { sp.edit().putFloat("rate", v).apply(); }

    int format() { return sp.getInt("format", 0); }
    void setFormat(int v) { sp.edit().putInt("format", v).apply(); }

    boolean subs() { return sp.getBoolean("subs", true); }
    void setSubs(boolean v) { sp.edit().putBoolean("subs", v).apply(); }

    boolean useVideo() { return sp.getBoolean("useVideo", true); }
    void setUseVideo(boolean v) { sp.edit().putBoolean("useVideo", v).apply(); }

    String music() { return sp.getString("music", ""); }
    void setMusic(String v) { sp.edit().putString("music", v).apply(); }

    int musicVol() { return sp.getInt("musicVol", 18); }
    void setMusicVol(int v) { sp.edit().putInt("musicVol", v).apply(); }

    String defTrans() { return sp.getString("defTrans", "fade"); }
    void setDefTrans(String v) { sp.edit().putString("defTrans", v).apply(); }

    String musicCredit() { return sp.getString("musicCredit", ""); }
    void setMusicCredit(String v) { sp.edit().putString("musicCredit", v).apply(); }

    boolean duck() { return sp.getBoolean("duck", true); }
    void setDuck(boolean v) { sp.edit().putBoolean("duck", v).apply(); }

    long logSeen() { return sp.getLong("logSeen", 0L); }
    void setLogSeen(long v) { sp.edit().putLong("logSeen", v).apply(); }

    String ttsEngine() { return sp.getString("ttsEngine", ""); }
    void setTtsEngine(String v) { sp.edit().putString("ttsEngine", v).apply(); }

    String voiceGender(String id) { return sp.getString("vgender_" + id, ""); }
    void setVoiceGender(String id, String v) { sp.edit().putString("vgender_" + id, v).apply(); }

    String voiceName(String id) { return sp.getString("vname_" + id, ""); }
    void setVoiceName(String id, String v) { sp.edit().putString("vname_" + id, v.trim()).apply(); }

    // sabit giriş/çıkış klibi: slot = "intro" | "outro"
    String fxPath(String slot) { return sp.getString("fx_" + slot + "_path", ""); }
    String fxKind(String slot) { return sp.getString("fx_" + slot + "_kind", ""); }
    float fxDur(String slot) { return sp.getFloat("fx_" + slot + "_dur", 4f); }
    boolean fxOn(String slot) { return sp.getBoolean("fx_" + slot + "_on", true); }
    void setFx(String slot, String path, String kind) { sp.edit().putString("fx_" + slot + "_path", path).putString("fx_" + slot + "_kind", kind).apply(); }
    void setFxDur(String slot, float v) { sp.edit().putFloat("fx_" + slot + "_dur", v).apply(); }
    void setFxOn(String slot, boolean v) { sp.edit().putBoolean("fx_" + slot + "_on", v).apply(); }
    boolean introSecond() { return sp.getBoolean("fx_intro_second", false); }
    void setIntroSecond(boolean v) { sp.edit().putBoolean("fx_intro_second", v).apply(); }

    // tema: 0 sistem, 1 koyu (varsayılan), 2 açık
    int theme() { return sp.getInt("theme", 1); }
    void setTheme(int v) { sp.edit().putInt("theme", v).apply(); }
    boolean isDark(Context c) {
        int t = theme();
        if (t == 1) return true;
        if (t == 2) return false;
        return (c.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }
}
