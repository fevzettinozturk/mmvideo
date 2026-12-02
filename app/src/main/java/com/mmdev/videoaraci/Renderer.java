package com.mmdev.videoaraci;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.media.ExifInterface;
import android.media.MediaMetadataRetriever;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;

/** Bir anın karesini çizer. Hem önizleme hem dışa aktarma bunu kullanır. */
class Renderer {
    final int W, H;
    final List<Scene> scenes;
    final Lay[] lay;
    final boolean subs;
    final boolean fast;      // önizleme: video karelerini hızlı (anahtar kare) al

    private final Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint solid = new Paint();
    private final HashMap<Integer, Bitmap> imgs = new HashMap<Integer, Bitmap>();
    private final HashMap<Integer, VideoSrc> vids = new HashMap<Integer, VideoSrc>();
    private final List<Span> spans = new ArrayList<Span>();
    private final TextPaint fill = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint stroke = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final HashMap<String, StaticLayout[]> layouts = new HashMap<String, StaticLayout[]>();
    private final Matrix mx = new Matrix();

    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    Renderer(int w, int h, List<Scene> sc, Lay[] lay, boolean subs, boolean fast) {
        W = w; H = h; scenes = sc; this.lay = lay; this.subs = subs; this.fast = fast;
        float size = Math.min(W, H) * 0.058f;
        fill.setTextSize(size); fill.setColor(Color.WHITE); fill.setTypeface(Typeface.DEFAULT_BOLD);
        stroke.setTextSize(size); stroke.setColor(Color.BLACK); stroke.setTypeface(Typeface.DEFAULT_BOLD);
        stroke.setStyle(Paint.Style.STROKE); stroke.setStrokeWidth(size * 0.16f); stroke.setStrokeJoin(Paint.Join.ROUND);
        int maxc = W >= H ? 44 : 26;
        for (int k = 0; k < sc.size(); k++) {
            Scene s = sc.get(k);
            if (s.segText != null) {
                for (int j = 0; j < s.segText.length; j++)
                    spans.addAll(Util.chunkSpans(s.segText[j], maxc, lay[k].start + lay[k].lead + s.segStart[j], s.segDur[j]));
                continue;
            }
            String pt = Util.plain(s.text);
            if (pt.length() == 0) continue;
            spans.addAll(Util.chunkSpans(pt, maxc, lay[k].start + lay[k].lead, lay[k].narr));
        }
    }

    // ----------------------------------------------------------------- görsel kaynakları
    private static class VideoSrc {
        VideoDecoder dec;            // asıl yol: ardışık MediaCodec çözümü
        MediaMetadataRetriever r;    // yedek yol
        double dur = 1;
        Bitmap last;
        long lastKey = Long.MIN_VALUE;
        boolean ok;
    }

    /** key = sahne*100 + klip sırası. Bellek için en fazla 5 görsel tutulur. */
    private Bitmap image(int key, String path) {
        Bitmap b = imgs.get(key);
        if (b != null) return b;
        while (imgs.size() >= 5) {
            int f = farthest(imgs.keySet(), key);
            Bitmap x = imgs.remove(f);
            if (x != null) x.recycle();
        }
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, o);
            int target = (int) (Math.max(W, H) * 1.25f);
            int s = 1;
            while (Math.max(o.outWidth, o.outHeight) / (s * 2) >= target) s *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = s;
            b = BitmapFactory.decodeFile(path, o);
            if (b != null) {
                int rot = 0;
                try {
                    int ori = new ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1);
                    if (ori == 6) rot = 90; else if (ori == 3) rot = 180; else if (ori == 8) rot = 270;
                } catch (Exception e) { }
                if (rot != 0) {
                    Matrix m = new Matrix();
                    m.postRotate(rot);
                    Bitmap r = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
                    if (r != b) { b.recycle(); b = r; }
                }
            }
        } catch (Throwable e) { b = null; }
        if (b != null) imgs.put(key, b);
        return b;
    }

    private static int farthest(java.util.Set<Integer> keys, int cur) {
        int best = -1, bd = -1;
        for (int k : keys) {
            int d = Math.abs(k - cur);
            if (d > bd) { bd = d; best = k; }
        }
        return best;
    }

    private Bitmap videoFrame(int key, String path, double local) {
        VideoSrc v = vids.get(key);
        if (v == null) {
            v = new VideoSrc();
            try {
                v.dec = new VideoDecoder(path, fast ? 640 : Math.max(W, H));
                v.ok = true;
            } catch (Throwable e) {
                Util.log(null, "VideoDecoder açılamadı, yedek yola geçildi: " + e);
                v.dec = null;
                openRetriever(v, path);
            }
            vids.put(key, v);
            while (vids.size() > 3) {
                int f = farthest(vids.keySet(), key);
                VideoSrc x = vids.remove(f);
                if (x != null) closeVideo(x);
            }
        }
        if (!v.ok) return null;
        if (v.dec != null) {
            try {
                return v.dec.frameAt(local);
            } catch (Throwable e) {
                Util.log(null, "VideoDecoder kare hatası, yedek yola geçildi: " + e);
                try { v.dec.release(); } catch (Throwable e2) { }
                v.dec = null;
                openRetriever(v, path);
                if (!v.ok) return null;
            }
        }
        long fk = (long) (local * (fast ? 4 : 12));
        if (fk != v.lastKey || v.last == null) {
            try {
                long tUs = (long) ((local % v.dur) * 1000000);
                Bitmap b = v.r.getFrameAtTime(tUs, fast ? MediaMetadataRetriever.OPTION_CLOSEST_SYNC : MediaMetadataRetriever.OPTION_CLOSEST);
                if (b == null) b = v.r.getFrameAtTime(tUs, MediaMetadataRetriever.OPTION_PREVIOUS_SYNC);
                if (b != null) {
                    if (v.last != null && v.last != b) v.last.recycle();
                    v.last = b;
                }
            } catch (Throwable e) { }
            v.lastKey = fk;
        }
        return v.last;
    }

    private void openRetriever(VideoSrc v, String path) {
        try {
            v.r = new MediaMetadataRetriever();
            v.r.setDataSource(path);
            String d = v.r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            v.dur = Math.max(0.5, Double.parseDouble(d) / 1000.0);
            v.ok = true;
        } catch (Throwable e) { v.ok = false; }
    }

    private void closeVideo(VideoSrc v) {
        try { if (v.dec != null) v.dec.release(); } catch (Throwable e) { }
        try { if (v.r != null) v.r.release(); } catch (Throwable e) { }
        if (v.last != null) v.last.recycle();
    }

    void release() {
        for (Bitmap b : imgs.values()) b.recycle();
        imgs.clear();
        for (VideoSrc v : vids.values()) closeVideo(v);
        vids.clear();
    }

    // ----------------------------------------------------------------- çizim
    private void drawCover(Canvas c, Bitmap b, float p, int idx, boolean kb, Clip cl) {
        float bw = b.getWidth(), bh = b.getHeight();
        float s0 = Math.max(W / bw, H / bh);
        float z = 1f;
        if (kb) z = (idx % 2 == 0) ? 1f + 0.12f * p : 1.12f - 0.12f * p;
        float uz = Math.max(1f, cl.zoom);
        float sc = s0 * z * uz;
        float sw = bw * sc, sh = bh * sc;
        float ox = Math.max(0, (sw - W) / 2f), oy = Math.max(0, (sh - H) / 2f);
        float pan = kb ? (p - 0.5f) * 2f * 0.6f : 0f;
        int[] d = DIRS[idx % 4];
        float left = (W - sw) / 2f + d[0] * pan * ox + cl.px * W;
        float top = (H - sh) / 2f + d[1] * pan * oy + cl.py * H;
        // kare her zaman dolu kalsın
        left = sw >= W ? Math.max(W - sw, Math.min(0f, left)) : (W - sw) / 2f;
        top = sh >= H ? Math.max(H - sh, Math.min(0f, top)) : (H - sh) / 2f;
        cl.maxPx = ox / W;
        cl.maxPy = oy / H;
        mx.reset();
        mx.setScale(sc, sc);
        mx.postTranslate(left, top);
        c.drawBitmap(b, mx, bmpPaint);
    }

    /** Sahne içinde yerel zamana göre hangi klip? st[0]: klibin başlangıcı, st[1]: klibe ayrılan süre. */
    static int clipAt(Clip[] cs, double D, double local, double[] st) {
        double e = 0;
        int a = 0;
        for (Clip c : cs) { if (c.dur > 0) e += c.dur; else a++; }
        double autoDur = a > 0 ? Math.max(0.3, (D - e) / a) : 0;
        double t = 0;
        for (int i = 0; i < cs.length; i++) {
            double d = cs[i].dur > 0 ? cs[i].dur : autoDur;
            boolean last = i == cs.length - 1;
            if (local < t + d || last) {
                st[0] = t;
                st[1] = (last && a == 0) ? Math.max(d, D - t) : d;
                return i;
            }
            t += d;
        }
        st[0] = 0; st[1] = D;
        return 0;
    }

    private final double[] cst = new double[2];

    private void drawScene(Canvas c, int idx, double local) {
        Scene s = scenes.get(idx);
        Clip[] cs = s.clips.toArray(new Clip[0]);
        if (cs.length == 0) {
            c.drawColor(0xFF111827);
        } else {
            int ci = clipAt(cs, lay[idx].D, local, cst);
            Clip cl = cs[ci];
            double cloc = Math.max(0, local - cst[0]);
            float p = (float) Math.max(0, Math.min(1, cloc / Math.max(0.1, cst[1])));
            int key = idx * 100 + ci;
            Bitmap b = null;
            boolean kb = false;
            if ("video".equals(cl.kind) && cl.media.length() > 0) b = videoFrame(key, cl.media, cloc);
            else if ("image".equals(cl.kind) && cl.media.length() > 0) { b = image(key, cl.media); kb = s.kb; }
            if (b != null) drawCover(c, b, p, idx + ci, kb, cl);
            else c.drawColor(0xFF111827);
        }
        drawOverlays(c, s);
    }

    private void drawOverlays(Canvas c, Scene s) {
        for (Overlay o : s.overlays) {
            if (o.text.trim().length() == 0) continue;
            StaticLayout fillL = o.layout(W, H, false);
            float w = fillL.getWidth(), h = fillL.getHeight();
            int sv = c.save();
            c.translate(o.x * W - w / 2f, o.y * H - h / 2f);
            if (!o.isIcon()) o.layout(W, H, true).draw(c);
            fillL.draw(c);
            c.restoreToCount(sv);
        }
    }

    void draw(Canvas c, double t) {
        int n = scenes.size();
        c.drawColor(Color.BLACK);
        if (n == 0) return;
        int k = 0;
        for (int i = 0; i < n; i++) if (lay[i].start <= t + 1e-9) k = i;
        if (t < 0) k = 0;
        boolean trans = k > 0 && (t - lay[k].start) < lay[k - 1].tout;
        if (!trans) {
            drawScene(c, k, t - lay[k].start);
        } else {
            double tout = lay[k - 1].tout;
            float p = (float) ((t - lay[k].start) / tout);
            String nm = lay[k - 1].name;
            int a = k - 1, b = k;
            double la = t - lay[a].start, lb = t - lay[b].start;
            if ("fade".equals(nm)) {
                drawScene(c, a, la);
                int sv = c.saveLayerAlpha(0, 0, W, H, (int) (p * 255), Canvas.ALL_SAVE_FLAG);
                drawScene(c, b, lb);
                c.restoreToCount(sv);
            } else if ("fadeblack".equals(nm)) {
                if (p < 0.5f) { drawScene(c, a, la); solid.setColor(Color.argb((int) (p * 2 * 255), 0, 0, 0)); }
                else { drawScene(c, b, lb); solid.setColor(Color.argb((int) ((1 - p) * 2 * 255), 0, 0, 0)); }
                c.drawRect(0, 0, W, H, solid);
            } else if ("slideleft".equals(nm) || "slideright".equals(nm)) {
                float dir = "slideleft".equals(nm) ? -1f : 1f;
                int sv = c.save();
                c.translate(dir * p * W, 0);
                drawScene(c, a, la);
                c.restoreToCount(sv);
                sv = c.save();
                c.translate(dir * (p - 1f) * W, 0);
                drawScene(c, b, lb);
                c.restoreToCount(sv);
            } else if ("wipeleft".equals(nm)) {
                drawScene(c, a, la);
                int sv = c.save();
                c.clipRect(W * (1f - p), 0, W, H);
                drawScene(c, b, lb);
                c.restoreToCount(sv);
            } else if ("circleopen".equals(nm)) {
                drawScene(c, a, la);
                int sv = c.save();
                Path path = new Path();
                path.addCircle(W / 2f, H / 2f, (float) Math.hypot(W, H) / 2f * p, Path.Direction.CW);
                c.clipPath(path);
                drawScene(c, b, lb);
                c.restoreToCount(sv);
            } else {
                drawScene(c, b, lb);
            }
        }
        if (subs) drawSubtitle(c, t);
    }

    private void drawSubtitle(Canvas c, double t) {
        Span cur = null;
        for (Span s : spans) if (t >= s.t0 && t < s.t1) { cur = s; break; }
        if (cur == null) return;
        StaticLayout[] ls = layouts.get(cur.text);
        if (ls == null) {
            int w = (int) (W * 0.88f);
            ls = new StaticLayout[]{
                    new StaticLayout(cur.text, stroke, w, Layout.Alignment.ALIGN_CENTER, 1.05f, 0f, false),
                    new StaticLayout(cur.text, fill, w, Layout.Alignment.ALIGN_CENTER, 1.05f, 0f, false)};
            if (layouts.size() > 200) layouts.clear();
            layouts.put(cur.text, ls);
        }
        int h = ls[1].getHeight();
        float x = (W - W * 0.88f) / 2f;
        float y = H - H * 0.08f - h;
        int sv = c.save();
        c.translate(x, y);
        ls[0].draw(c);
        ls[1].draw(c);
        c.restoreToCount(sv);
    }
}
