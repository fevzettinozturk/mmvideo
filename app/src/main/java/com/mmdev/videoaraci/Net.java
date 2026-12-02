package com.mmdev.videoaraci;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Map;

class Net {
    static final String UA = "MMVideoAraci/1.0 (Android)";

    static String enc(String s) {
        try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; }
    }

    static HttpURLConnection open(String url, Map<String, String> headers) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", UA);
        if (headers != null) for (Map.Entry<String, String> e : headers.entrySet()) c.setRequestProperty(e.getKey(), e.getValue());
        int code = c.getResponseCode();
        if (code >= 400) {
            String host = new URL(url).getHost();
            throw new Exception("HTTP " + code + " (" + host + ")");
        }
        return c;
    }

    static String get(String url, Map<String, String> headers) throws Exception {
        HttpURLConnection c = open(url, headers);
        InputStream in = c.getInputStream();
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return bo.toString("UTF-8");
        } finally { in.close(); c.disconnect(); }
    }

    /** İndirir, önbellekte varsa tekrar indirmez. */
    static File download(Context ctx, String url, String prefix, String defExt) throws Exception {
        File dir = new File(ctx.getCacheDir(), "medya");
        dir.mkdirs();
        String ext = Util.extOf(url, defExt);
        File dest = new File(dir, prefix + "_" + Util.md5(url) + ext);
        if (dest.exists() && dest.length() > 0) return dest;
        File tmp = new File(dir, dest.getName() + ".part");
        HttpURLConnection c = open(url, null);
        InputStream in = c.getInputStream();
        FileOutputStream out = new FileOutputStream(tmp);
        try {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        } finally { out.close(); in.close(); c.disconnect(); }
        if (!tmp.renameTo(dest)) throw new Exception("Dosya kaydedilemedi");
        return dest;
    }

    // ---- küçük resim önbelleği ----
    private static final LruCache<String, Bitmap> MEM = new LruCache<String, Bitmap>(40) ;

    static Bitmap thumb(Context ctx, String url, int maxPx) throws Exception {
        Bitmap b = MEM.get(url);
        if (b != null) return b;
        File f = download(ctx, url, "th", ".jpg");
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        int s = 1;
        while (Math.max(o.outWidth, o.outHeight) / (s * 2) >= maxPx) s *= 2;
        o = new BitmapFactory.Options();
        o.inSampleSize = s;
        b = BitmapFactory.decodeFile(f.getPath(), o);
        if (b == null) { f.delete(); throw new Exception("Resim çözülemedi"); }
        MEM.put(url, b);
        return b;
    }
}
