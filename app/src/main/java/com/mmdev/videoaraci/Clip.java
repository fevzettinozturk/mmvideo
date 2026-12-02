package com.mmdev.videoaraci;

import org.json.JSONObject;

/** Bir sahnenin içindeki tek görsel ya da video klibi. */
class Clip {
    String media = "", kind = "";           // kind: "image" | "video"
    String credit = "", src = "", dl = "";
    double dur = 0;                          // saniye; 0 = otomatik
    float zoom = 1f, px = 0f, py = 0f;       // elle çerçeve: yakınlaştırma ve kaydırma (kare oranı)

    // çalışma zamanı (kaydedilmez): çizim sırasında hesaplanan en fazla kaydırma
    volatile float maxPx = 0f, maxPy = 0f;

    JSONObject toJson() throws Exception {
        JSONObject o = new JSONObject();
        o.put("media", media); o.put("kind", kind);
        o.put("credit", credit); o.put("src", src); o.put("dl", dl);
        o.put("dur", dur);
        o.put("zoom", zoom); o.put("px", px); o.put("py", py);
        return o;
    }

    static Clip fromJson(JSONObject o) {
        Clip c = new Clip();
        c.media = o.optString("media", "");
        c.kind = o.optString("kind", "");
        c.credit = o.optString("credit", "");
        c.src = o.optString("src", "");
        c.dl = o.optString("dl", "");
        c.dur = o.optDouble("dur", 0);
        c.zoom = (float) o.optDouble("zoom", 1.0);
        c.px = (float) o.optDouble("px", 0);
        c.py = (float) o.optDouble("py", 0);
        return c;
    }

    void resetFrame() { zoom = 1f; px = 0f; py = 0f; }
}
