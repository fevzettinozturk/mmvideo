package com.mmdev.videoaraci;

import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import org.json.JSONObject;

/** Sahnenin üstüne konan yazı ya da ikon (emoji). Konum ve boyut kare oranıdır. */
class Overlay {
    static final int[] COLORS = {0xFFFFFFFF, 0xFFFACC15, 0xFFEF4444, 0xFF22D3EE, 0xFF22C55E, 0xFFF472B6, 0xFF000000};
    static final String[] ICONS = {"⭐", "❤", "🔥", "👍", "😀", "😂", "😍", "✅", "❌", "⚠", "📌", "🎵",
            "💡", "➡", "⬅", "⬆", "⬇", "📷", "🎬", "🏆", "💰", "✨", "👑", "🎉", "❓", "❗", "☀", "🌙", "🚀", "💎"};

    String type = "text";                    // text | icon
    String text = "";
    float x = 0.5f, y = 0.5f;                // merkez (0..1)
    float size = 0.07f;                      // kısa kenara oranla harf boyu
    int color = 0xFFFFFFFF;

    static Overlay text(String t) {
        Overlay o = new Overlay();
        o.type = "text"; o.text = t; o.size = 0.07f; o.y = 0.35f;
        return o;
    }

    static Overlay icon(String t) {
        Overlay o = new Overlay();
        o.type = "icon"; o.text = t; o.size = 0.16f; o.y = 0.3f;
        return o;
    }

    boolean isIcon() { return "icon".equals(type); }

    JSONObject toJson() throws Exception {
        JSONObject o = new JSONObject();
        o.put("type", type); o.put("text", text);
        o.put("x", x); o.put("y", y); o.put("size", size); o.put("color", color);
        return o;
    }

    static Overlay fromJson(JSONObject o) {
        Overlay v = new Overlay();
        v.type = o.optString("type", "text");
        v.text = o.optString("text", "");
        v.x = (float) o.optDouble("x", 0.5);
        v.y = (float) o.optDouble("y", 0.5);
        v.size = (float) o.optDouble("size", 0.07);
        v.color = o.optInt("color", 0xFFFFFFFF);
        return v;
    }

    TextPaint paint(int W, int H, boolean stroke) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        float px = Math.max(8f, size * Math.min(W, H));
        p.setTextSize(px);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        if (stroke) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(px * 0.14f);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setColor(color == 0xFF000000 ? Color.WHITE : Color.BLACK);
        } else {
            p.setColor(color);
        }
        return p;
    }

    StaticLayout layout(int W, int H, boolean stroke) {
        TextPaint p = paint(W, H, stroke);
        String t = text.length() == 0 ? " " : text;
        int maxw = (int) (W * 0.9f);
        int w = (int) Math.min(maxw, Math.ceil(StaticLayout.getDesiredWidth(t, p)));
        if (w < 1) w = 1;
        return new StaticLayout(t, p, w, Layout.Alignment.ALIGN_CENTER, 1f, 0f, false);
    }

    /** Ekrandaki kutu (piksel). Dokunma testi ve seçim çerçevesi için. */
    RectF bounds(int W, int H) {
        StaticLayout l = layout(W, H, false);
        float w = l.getWidth(), h = l.getHeight();
        float cx = x * W, cy = y * H;
        return new RectF(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
    }
}
