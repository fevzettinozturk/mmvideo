package com.mmdev.videoaraci;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

class Util {
    static final ExecutorService IO = Executors.newFixedThreadPool(3);
    static final Handler UI = new Handler(Looper.getMainLooper());
    static final Locale TR = new Locale("tr", "TR");

    static String md5(String s) {
        try {
            MessageDigest m = MessageDigest.getInstance("MD5");
            byte[] d = m.digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.substring(0, 16);
        } catch (Exception e) {
            return Integer.toHexString(s.hashCode());
        }
    }

    static String trLower(String s) { return s.toLowerCase(TR); }

    static String fmtTime(double t) {
        int x = Math.max(0, (int) t);
        return (x / 60) + ":" + String.format(Locale.US, "%02d", x % 60);
    }

    /** Metni cümlelere göre sahnelere böler. */
    static List<String> splitScenes(String text, int minChars) {
        List<String> scenes = new ArrayList<String>();
        text = text.replaceAll("\\s+", " ").trim();
        if (text.length() == 0) return scenes;
        String[] parts = text.split("(?<=[.!?…؟])\\s+");
        String buf = "";
        for (String p : parts) {
            buf = (buf + " " + p).trim();
            if (buf.length() >= minChars) { scenes.add(buf); buf = ""; }
        }
        if (buf.length() > 0) {
            if (scenes.size() > 0) scenes.set(scenes.size() - 1, scenes.get(scenes.size() - 1) + " " + buf);
            else scenes.add(buf);
        }
        return scenes;
    }

    private static final Pattern WORD = Pattern.compile("[\\p{IsLatin}]+");

    private static final java.util.Set<String> STOP = new java.util.HashSet<String>(Arrays.asList(
            "için", "gibi", "ancak", "fakat", "çünkü", "ile", "daha", "çok", "kadar", "sonra", "önce", "olan", "olarak",
            "oldu", "olur", "olmak", "olması", "değil", "bile", "ayrıca", "yani", "zaman", "şekilde", "bütün", "tüm", "vardı", "yoktu", "vardır", "yoktur", "daki", "deki", "taki", "teki", "içinde", "altında", "üstünde", "yanında", "önünde", "arkasında", "hakkında", "arasında", "sırasında", "üzerinde", "içine", "içinden",
            "herkes", "hiçbir", "böyle", "şöyle", "böylece", "ise", "ama", "hem", "veya", "yada", "bunu", "bunun",
            "şunu", "onun", "onlar", "bizim", "benim", "senin", "diye", "artık", "hala", "hâlâ", "sadece", "yalnız",
            "this", "that", "with", "from", "have", "were", "they", "their", "which", "would", "there", "about",
            "these", "those", "other", "being", "where", "while", "every", "could", "should", "because", "into", "your", "what", "when", "then", "than",
            "nicht", "auch", "aber", "oder", "dass", "wenn", "noch", "sich", "diese", "dieser", "dieses", "einer", "einem", "einen", "werden", "wurde", "wird", "haben", "sind", "kann", "über", "unter", "nach", "mehr", "sehr", "immer", "schon", "dann", "dort", "hier", "weil",
            "para", "pero", "como", "este", "esta", "esto", "estos", "estas", "entre", "sobre", "desde", "hasta", "todo", "todos", "cada", "tiene", "tienen", "puede", "pueden", "sido", "está", "están", "también", "porque", "cuando", "donde", "aunque", "siempre"));
    private static final String[] VERB_END = {"mak", "mek", "yor", "muş", "miş", "müş", "mış", "arak", "erek", "ınca", "ince",
            "unca", "ünce", "dık", "dik", "duk", "dük", "tık", "tik", "acak", "ecek", "ırken", "irken", "urken", "ürken",
            "dim", "dım", "dum", "düm", "tım", "tim", "mıştı", "mişti", "arken", "erken", "yordu", "iyordu", "ıyordu", "uyordu", "üyordu", "yorum", "yorsun", "yorlar", "ayan", "eyen", "ıyan", "iyen", "lardı", "lerdi", "ıydı", "iydi", "tır", "tir", "dır", "dir"};

    private static boolean verbLike(String w) {
        String l = trLower(w);
        for (String e : VERB_END) if (l.length() > e.length() + 2 && l.endsWith(e)) return true;
        return false;
    }

    // [ara] [ara3] [ara1,5] = konuşmada sessizlik (sn); [soru] = sonraki cümle soru olarak okunur; diğer [..] = görsel ipucu
    private static final Pattern HINT = Pattern.compile("\\[(?!\\s*(?:ara\\s*\\d*(?:[.,]\\d+)?|soru|ünlem|unlem)\\s*\\])([^\\]]{1,80})\\]", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern PAUSE = Pattern.compile("\\[\\s*ara\\s*(\\d+(?:[.,]\\d+)?)?\\s*\\]", Pattern.CASE_INSENSITIVE);
    private static final String TAGS_RE = "(?iu)\\[\\s*(?:soru|ünlem|unlem)\\s*\\]";
    private static final Pattern QTAG = Pattern.compile("\\[\\s*(soru|ünlem|unlem)\\s*\\]\\s*([^.!?…\\[]*)([.!?…]*)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** Metindeki tüm köşeli etiketleri siler. */
    static String stripAllTags(String s) { return s.replaceAll("\\[[^\\]]*\\]\\s?", ""); }

    /** Altyazı/açıklama için düz metin: tüm köşeli etiketler atılır. */
    static String plain(String s) {
        s = stripHints(s);
        s = PAUSE.matcher(s).replaceAll(" ");
        s = s.replaceAll(TAGS_RE, " ");
        return s.replaceAll("\\s+", " ").trim();
    }

    static boolean hasSpeechTags(String s) {
        return PAUSE.matcher(s).find() || Pattern.compile(TAGS_RE).matcher(s).find();
    }

    /** Konuşma parçası: text doluysa seslendirilir, değilse pause saniye sessizlik. */
    static class Piece { String text; double pause; }

    static List<Piece> speechPieces(String raw) {
        String s = stripHints(raw);
        List<Piece> out = new ArrayList<Piece>();
        Matcher m = PAUSE.matcher(s);
        int last = 0;
        while (m.find()) {
            addSpeech(out, s.substring(last, m.start()));
            Piece p = new Piece();
            double d = 1.0;
            try { if (m.group(1) != null) d = Double.parseDouble(m.group(1).replace(',', '.')); } catch (Exception e) { }
            p.pause = Math.max(0.2, Math.min(10.0, d));
            out.add(p);
            last = m.end();
        }
        addSpeech(out, s.substring(last));
        return out;
    }

    private static void addSpeech(List<Piece> out, String t) {
        // [soru] işaretli cümleyi soru işaretiyle bitir
        Matcher m = QTAG.matcher(t);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String body = m.group(2).trim();
            String term = m.group(1).toLowerCase(java.util.Locale.ROOT).startsWith("s") ? "?" : "!";
            m.appendReplacement(sb, Matcher.quoteReplacement(body.length() > 0 ? body + term : ""));
        }
        m.appendTail(sb);
        String r = sb.toString().replaceAll(TAGS_RE, " ").replaceAll("\\s+", " ").trim();
        if (r.length() == 0) return;
        Piece p = new Piece();
        p.text = r;
        out.add(p);
    }


    /** Metindeki [köşeli parantez] ipuçları: arama kelimesi olarak kullanılır, seslendirilmez. */
    static String hintOf(String s) {
        Matcher m = HINT.matcher(s);
        StringBuilder sb = new StringBuilder();
        while (m.find()) { if (sb.length() > 0) sb.append(' '); sb.append(m.group(1).trim()); }
        return sb.toString();
    }

    static String stripHints(String s) { return HINT.matcher(s).replaceAll("").replaceAll("\\s+", " ").trim(); }

    private static final java.util.Set<String> GENERIC = new java.util.HashSet<String>(Arrays.asList(
            "hızlı", "güzel", "büyük", "küçük", "yeni", "eski", "farklı", "önemli", "bazı", "birçok", "çeşitli", "özel",
            "gerçek", "kendi", "başka", "diğer", "harika", "muhteşem", "inanılmaz", "fazla", "bugün", "dün", "yarın",
            "şimdi", "burada", "orada", "şey", "bunlar", "şunlar", "yıllar", "günler", "zamanlar",
            "hikaye", "hikâye", "konu", "olay", "durum", "sebep", "neden", "örnek", "bölüm", "parça", "sahne", "video", "mesele", "bilgi", "çalışma"));
    private static final String[] SUFFIX = {"larından", "lerinden", "larında", "lerinde", "ından", "inden", "undan", "ünden",
            "lardan", "lerden", "larda", "lerde", "ların", "lerin", "ları", "leri", "lara", "lere", "daki", "deki", "taki", "teki",
            "sinde", "sında", "sunda", "sünde", "inde", "ında", "unda", "ünde", "nde", "nda", "ta", "te", "da", "de", "sı", "si", "su", "sü", "nın", "nin", "nun", "nün", "dan", "den", "tan", "ten", "lar", "ler", "ın", "in", "un", "ün"};

    /** Türkçe ek atma (kaba): "atların" -> "at" olmasın diye kök en az 4 harf kalmalı. */
    static String stem(String w) {
        String l = trLower(w), best = "";
        for (String e : SUFFIX) if (l.endsWith(e) && l.length() - e.length() >= 4 && e.length() > best.length()) best = e;
        return l.substring(0, l.length() - best.length());
    }

    static String guessKeywords(String sentence) { return guessKeywords(sentence, true); }

    /** Cümleden arama kelimeleri: [köşeli] ipucu varsa o; yoksa dolgu/fiil elenir, ekler atılır, sıfat yerine isim öne çıkar. */
    static String guessKeywords(String sentence, boolean tr) {
        String hint = hintOf(sentence);
        if (hint.length() > 0) return trLower(hint);
        sentence = plain(sentence);
        List<String> words = new ArrayList<String>();
        List<Integer> scores = new ArrayList<Integer>();
        List<String> allW = new ArrayList<String>();
        Matcher m = WORD.matcher(sentence);
        int pos = 0;
        while (m.find()) {
            String w = m.group();
            boolean first = pos++ == 0;
            if (w.length() <= 3) continue;
            String lw = trLower(w);
            String st = tr ? stem(w) : lw;
            allW.add(st);
            if (STOP.contains(lw) || (tr && verbLike(w))) continue;
            if (words.contains(st)) continue;
            int sc = Math.min(st.length(), 7);
            if (!first && Character.isUpperCase(w.charAt(0))) sc += 4;     // özel isim
            if ((GENERIC.contains(lw) || GENERIC.contains(st))) sc -= 8;
            words.add(st);
            scores.add(sc);
        }
        if (words.isEmpty()) {
            for (String a : allW) if (!words.contains(a)) { words.add(a); scores.add(Math.min(a.length(), 9)); }
        }
        // en yüksek puanlı 2 kelime, cümledeki sırasıyla
        List<Integer> idx = new ArrayList<Integer>();
        for (int k = 0; k < 2 && k < words.size(); k++) {
            int bi = -1;
            for (int j = 0; j < words.size(); j++) if (!idx.contains(j) && (bi < 0 || scores.get(j) > scores.get(bi))) bi = j;
            idx.add(bi);
        }
        Collections.sort(idx);
        StringBuilder sb = new StringBuilder();
        for (int j : idx) { if (sb.length() > 0) sb.append(' '); sb.append(words.get(j)); }
        return sb.length() == 0 ? "nature" : sb.toString();
    }

    static List<String> chunkText(String text, int maxc) {
        List<String> chunks = new ArrayList<String>();
        String cur = "";
        for (String w : text.trim().split("\\s+")) {
            if (w.length() == 0) continue;
            if (cur.length() > 0 && cur.length() + 1 + w.length() > maxc) { chunks.add(cur); cur = w; }
            else cur = (cur + " " + w).trim();
        }
        if (cur.length() > 0) chunks.add(cur);
        return chunks;
    }

    static List<Span> chunkSpans(String text, int maxc, double t0, double dur) {
        List<String> ch = chunkText(text, maxc);
        int total = 0;
        for (String c : ch) total += c.length();
        if (total == 0) total = 1;
        List<Span> spans = new ArrayList<Span>();
        double t = t0;
        for (String c : ch) {
            double d = dur * c.length() / total;
            spans.add(new Span(t, t + d, c));
            t += d;
        }
        return spans;
    }

    /** content:// adresini uygulama klasörüne kopyalar. */
    static File copyUri(Context ctx, Uri uri, File dir, String ext) throws Exception {
        dir.mkdirs();
        File f = new File(dir, md5(uri.toString() + System.nanoTime()) + ext);
        InputStream in = ctx.getContentResolver().openInputStream(uri);
        if (in == null) throw new Exception("Dosya açılamadı");
        OutputStream out = new FileOutputStream(f);
        try {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        } finally {
            try { in.close(); } catch (Exception e) { }
            out.close();
        }
        return f;
    }

    static String extOf(String name, String def) {
        if (name == null) return def;
        int q = name.indexOf('?');
        if (q >= 0) name = name.substring(0, q);
        int i = name.lastIndexOf('.');
        if (i < 0 || name.length() - i > 6) return def;
        return name.substring(i).toLowerCase(Locale.US);
    }

    static Context appCtx;

    static void log(Context ctx, String msg) {
        try {
            if (ctx == null) ctx = appCtx;
            if (ctx == null) return;
            File f = new File(ctx.getExternalFilesDir(null), "hata.log");
            FileOutputStream o = new FileOutputStream(f, true);
            o.write((new java.util.Date() + "  " + msg + "\n").getBytes("UTF-8"));
            o.close();
        } catch (Exception e) { }
    }

    static String stack(Throwable t) {
        java.io.StringWriter sw = new java.io.StringWriter();
        t.printStackTrace(new java.io.PrintWriter(sw));
        return sw.toString();
    }
}
