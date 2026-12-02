package com.mmdev.videoaraci;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Bir sahne: metin + (bir ya da birkaç) görsel/video + yazı/ikonlar + ses + geçiş. */
class Scene {
    static final int MAX_CLIPS = 12;
    static final double MIN_AUTO = 1.0;     // otomatik süreli bir klibe en az verilen süre

    String text = "", kw = "";
    final List<Clip> clips = new CopyOnWriteArrayList<Clip>();
    final List<Overlay> overlays = new CopyOnWriteArrayList<Overlay>();
    String vmode = "ai";                    // ai | rec | file | none
    String audioPath = "";                  // rec / file için ses dosyası
    double silentDur = 3.0;
    String trans = "fade";
    double transDur = 0.6;
    boolean kb = true;                      // Ken Burns (yavaş yakınlaşma)
    String[] segText;                       // geçici: duraklamalı seslendirmede parça metinleri (altyazı zamanlaması)
    double[] segStart, segDur;
    String fixed = "";                      // "" | "intro" | "outro" (sabit giriş/çıkış klibi)

    // çalışma zamanı (kaydedilmez)
    short[] pcm;
    double narr;

    /** Klip süreleri seslendirmeden uzunsa sahne uzar. */
    double minBody() {
        if (clips.isEmpty()) return 0;
        double e = 0;
        int a = 0;
        for (Clip c : clips) { if (c.dur > 0) e += c.dur; else a++; }
        return e + a * MIN_AUTO;
    }

    String firstThumbPath() { return clips.isEmpty() ? "" : clips.get(0).media; }

    JSONObject toJson() throws Exception {
        JSONObject o = new JSONObject();
        o.put("text", text); o.put("kw", kw);
        JSONArray ca = new JSONArray();
        for (Clip c : clips) ca.put(c.toJson());
        o.put("clips", ca);
        JSONArray oa = new JSONArray();
        for (Overlay v : overlays) oa.put(v.toJson());
        o.put("overlays", oa);
        o.put("vmode", vmode); o.put("audioPath", audioPath);
        o.put("silentDur", silentDur);
        o.put("trans", trans); o.put("transDur", transDur);
        o.put("kb", kb);
        o.put("fixed", fixed);
        return o;
    }

    static Scene fromJson(JSONObject o) {
        Scene s = new Scene();
        s.text = o.optString("text", "");
        s.kw = o.optString("kw", "");
        JSONArray ca = o.optJSONArray("clips");
        if (ca != null) {
            for (int i = 0; i < ca.length() && s.clips.size() < MAX_CLIPS; i++) {
                JSONObject co = ca.optJSONObject(i);
                if (co == null) continue;
                Clip c = Clip.fromJson(co);
                if (c.media.length() > 0 && new java.io.File(c.media).exists()) s.clips.add(c);
            }
        } else if (o.optString("media", "").length() > 0) {
            // v1.3 ve öncesi: tek görsel
            Clip c = new Clip();
            c.media = o.optString("media", "");
            c.kind = o.optString("kind", "");
            c.credit = o.optString("credit", "");
            c.src = o.optString("src", "");
            c.dl = o.optString("dl", "");
            if (new java.io.File(c.media).exists()) s.clips.add(c);
        }
        JSONArray oa = o.optJSONArray("overlays");
        if (oa != null) {
            for (int i = 0; i < oa.length(); i++) {
                JSONObject vo = oa.optJSONObject(i);
                if (vo != null) s.overlays.add(Overlay.fromJson(vo));
            }
        }
        s.vmode = o.optString("vmode", "ai");
        s.audioPath = o.optString("audioPath", "");
        s.silentDur = o.optDouble("silentDur", 3.0);
        s.trans = o.optString("trans", "fade");
        s.transDur = o.optDouble("transDur", 0.6);
        s.kb = o.optBoolean("kb", true);
        s.fixed = o.optString("fixed", "");
        if (s.audioPath.length() > 0 && !new java.io.File(s.audioPath).exists()) { s.audioPath = ""; if (!s.vmode.equals("ai")) s.vmode = "none"; }
        return s;
    }
}
