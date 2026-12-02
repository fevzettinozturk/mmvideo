package com.mmdev.videoaraci;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Görsel/video kaynakları: Pixabay, Pexels, Unsplash, Openverse. */
class Providers {
    static class Item {
        String type, url, thumb, page, credit, src, dl;
        String tags = "";   // virgülle ayrılmış etiketler (benzer arama için)
    }

    static class Info {
        String id, name, site, note;
        boolean key, video;
        Info(String id, String name, boolean key, boolean video, String site, String note) {
            this.id = id; this.name = name; this.key = key; this.video = video; this.site = site; this.note = note;
        }
    }

    static final List<String> ORDER = Arrays.asList("pixabay", "pexels", "unsplash", "openverse");
    static final Map<String, Info> INFO = new HashMap<String, Info>();
    static {
        INFO.put("pixabay", new Info("pixabay", "Pixabay", true, true, "https://pixabay.com/api/docs/",
                "Foto + video. Türkçe arama destekler. Anahtar, API sayfasında hazır yazar (hesap açıp giriş yapınca)."));
        INFO.put("pexels", new Info("pexels", "Pexels", true, true, "https://www.pexels.com/api/",
                "Foto + video, kaliteli. Pexels şu an YENİ anahtar vermiyor; daha önce aldığın bir anahtar varsa çalışır."));
        INFO.put("unsplash", new Info("unsplash", "Unsplash", true, false, "https://unsplash.com/developers",
                "Yalnız fotoğraf, İngilizce arama. Uygulama kaydı yapıp 'Access Key' alınır. Deneme sürümünde saatte 50 istek."));
        INFO.put("openverse", new Info("openverse", "Openverse (anahtarsız)", false, false, "https://openverse.org",
                "Anahtar gerekmez, yalnız fotoğraf, İngilizce arama. Anonim sınır: dakikada 20, günde 200 istek. Lisanslar CC'dir, kaynak belirtmek gerekebilir."));
    }

    private static final Map<String, List<Item>> CACHE = new HashMap<String, List<Item>>();

    static List<String> orderFor(String primary) {
        List<String> o = new ArrayList<String>();
        o.add(primary);
        for (String p : ORDER) if (!p.equals(primary)) o.add(p);
        return o;
    }

    static List<Item> searchAny(Map<String, String> keys, List<String> order, String query, String lang, String kind, boolean vertical) throws Exception {
        Exception err = null;
        boolean ok = false;
        for (String pid : order) {
            Info p = INFO.get(pid);
            String key = keys.get(pid);
            if (key == null) key = "";
            if ((p.key && key.length() == 0) || (kind.equals("video") && !p.video)) continue;
            List<Item> res;
            try {
                res = search(pid, key, query, lang, kind, vertical);
                ok = true;
            } catch (Exception e) { err = e; continue; }
            if (res.size() > 0) return res;
        }
        if (err != null && !ok) throw err;
        return new ArrayList<Item>();
    }

    static List<Item> search(String pid, String key, String query, String lang, String kind, boolean vertical) throws Exception {
        String ck = pid + "|" + query + "|" + lang + "|" + kind + "|" + vertical;
        List<Item> c = CACHE.get(ck);
        if (c != null) return c;
        List<Item> res;
        if (pid.equals("pixabay")) res = pixabay(key, query, lang, kind, vertical);
        else if (pid.equals("pexels")) res = pexels(key, query, lang, kind, vertical);
        else if (pid.equals("unsplash")) res = unsplash(key, query, kind, vertical);
        else res = openverse(query, kind, vertical);
        for (Item i : res) i.src = pid;
        if (CACHE.size() > 100) CACHE.clear();
        CACHE.put(ck, res);
        return res;
    }

    private static JSONObject pickVideo(JSONObject vs, boolean vertical) {
        String[] order = vertical ? new String[]{"medium", "small", "large", "tiny"} : new String[]{"small", "medium", "tiny", "large"};
        for (String k : order) {
            JSONObject d = vs.optJSONObject(k);
            if (d != null && d.optString("url").length() > 0) return d;
        }
        return null;
    }

    private static List<Item> pixabay(String key, String q, String lang, String kind, boolean vertical) throws Exception {
        List<Item> out = new ArrayList<Item>();
        if (kind.equals("all") || kind.equals("video")) {
            String u = "https://pixabay.com/api/videos/?key=" + Net.enc(key) + "&q=" + Net.enc(q) + "&lang=" + Langs.apiLang(lang) + "&per_page=20&safesearch=true";
            JSONArray hits = new JSONObject(Net.get(u, null)).optJSONArray("hits");
            for (int i = 0; hits != null && i < hits.length(); i++) {
                JSONObject h = hits.getJSONObject(i);
                JSONObject vs = h.optJSONObject("videos");
                if (vs == null) continue;
                JSONObject d = pickVideo(vs, vertical);
                if (d == null) continue;
                String thumb = d.optString("thumbnail", "");
                if (thumb.length() == 0) {
                    String pid = h.optString("picture_id", "");
                    if (pid.length() > 0) thumb = "https://i.vimeocdn.com/video/" + pid + "_640x360.jpg";
                }
                Item it = new Item();
                it.type = "video"; it.url = d.getString("url"); it.thumb = thumb;
                it.page = h.optString("pageURL", ""); it.credit = "Pixabay";
                it.tags = h.optString("tags", "");
                out.add(it);
            }
        }
        if (kind.equals("all") || kind.equals("photo")) {
            String u = "https://pixabay.com/api/?key=" + Net.enc(key) + "&q=" + Net.enc(q) + "&lang=" + Langs.apiLang(lang)
                    + "&per_page=20&image_type=photo&safesearch=true" + (vertical ? "&orientation=vertical" : "");
            JSONArray hits = new JSONObject(Net.get(u, null)).optJSONArray("hits");
            for (int i = 0; hits != null && i < hits.length(); i++) {
                JSONObject h = hits.getJSONObject(i);
                String url = h.optString("largeImageURL", "");
                if (url.length() == 0) url = h.optString("webformatURL", "");
                if (url.length() == 0) continue;
                Item it = new Item();
                it.type = "image"; it.url = url;
                it.thumb = h.optString("webformatURL", h.optString("previewURL", url));
                it.page = h.optString("pageURL", ""); it.credit = "Pixabay";
                it.tags = h.optString("tags", "");
                out.add(it);
            }
        }
        return out;
    }

    private static List<Item> pexels(String key, String q, String lang, String kind, boolean vertical) throws Exception {
        Map<String, String> hdr = new HashMap<String, String>();
        hdr.put("Authorization", key);
        String loc = Langs.pexelsLocale(lang);
        String ori = vertical ? "portrait" : "landscape";
        List<Item> out = new ArrayList<Item>();
        if (kind.equals("all") || kind.equals("video")) {
            String u = "https://api.pexels.com/v1/videos/search?query=" + Net.enc(q) + "&locale=" + loc + "&orientation=" + ori + "&per_page=20";
            JSONArray vids = new JSONObject(Net.get(u, hdr)).optJSONArray("videos");
            final int target = vertical ? 1280 : 720;
            for (int i = 0; vids != null && i < vids.length(); i++) {
                JSONObject h = vids.getJSONObject(i);
                JSONArray files = h.optJSONArray("video_files");
                if (files == null) continue;
                JSONObject best = null;
                long bestScore = Long.MAX_VALUE;
                for (int j = 0; j < files.length(); j++) {
                    JSONObject f = files.getJSONObject(j);
                    if (f.optString("link").length() == 0) continue;
                    String ft = f.optString("file_type", "video/mp4");
                    if (!ft.contains("mp4")) continue;
                    int hh = f.optInt("height", 0);
                    long score = (hh < target ? 100000 : 0) + Math.abs(hh - target);
                    if (score < bestScore) { bestScore = score; best = f; }
                }
                if (best == null) continue;
                String thumb = h.optString("image", "");
                JSONObject usr = h.optJSONObject("user");
                Item it = new Item();
                it.type = "video"; it.url = best.getString("link"); it.thumb = thumb;
                it.page = h.optString("url", "");
                it.credit = "Pexels" + (usr != null && usr.optString("name").length() > 0 ? " / " + usr.optString("name") : "");
                out.add(it);
            }
        }
        if (kind.equals("all") || kind.equals("photo")) {
            String u = "https://api.pexels.com/v1/search?query=" + Net.enc(q) + "&locale=" + loc + "&orientation=" + ori + "&per_page=20";
            JSONArray ph = new JSONObject(Net.get(u, hdr)).optJSONArray("photos");
            for (int i = 0; ph != null && i < ph.length(); i++) {
                JSONObject h = ph.getJSONObject(i);
                JSONObject src = h.optJSONObject("src");
                if (src == null) continue;
                String url = src.optString("large2x", src.optString("large", src.optString("original", "")));
                if (url.length() == 0) continue;
                Item it = new Item();
                it.type = "image"; it.url = url;
                it.thumb = src.optString("medium", src.optString("small", url));
                it.page = h.optString("url", "");
                it.credit = "Pexels" + (h.optString("photographer").length() > 0 ? " / " + h.optString("photographer") : "");
                it.tags = h.optString("alt", "");
                out.add(it);
            }
        }
        return out;
    }

    private static List<Item> unsplash(String key, String q, String kind, boolean vertical) throws Exception {
        List<Item> out = new ArrayList<Item>();
        if (kind.equals("video")) return out;
        Map<String, String> hdr = new HashMap<String, String>();
        hdr.put("Authorization", "Client-ID " + key);
        hdr.put("Accept-Version", "v1");
        String u = "https://api.unsplash.com/search/photos?query=" + Net.enc(q) + "&per_page=20&orientation=" + (vertical ? "portrait" : "landscape");
        JSONArray res = new JSONObject(Net.get(u, hdr)).optJSONArray("results");
        for (int i = 0; res != null && i < res.length(); i++) {
            JSONObject h = res.getJSONObject(i);
            JSONObject us = h.optJSONObject("urls");
            if (us == null) continue;
            String url = us.optString("regular", us.optString("full", ""));
            if (url.length() == 0) continue;
            JSONObject links = h.optJSONObject("links");
            JSONObject usr = h.optJSONObject("user");
            Item it = new Item();
            it.type = "image"; it.url = url;
            it.thumb = us.optString("small", us.optString("thumb", url));
            it.page = links != null ? links.optString("html", "") : "";
            it.dl = links != null ? links.optString("download_location", "") : "";
            it.credit = (usr != null ? usr.optString("name", "") + " / " : "") + "Unsplash";
            JSONArray tg = h.optJSONArray("tags");
            StringBuilder tb = new StringBuilder();
            for (int j = 0; tg != null && j < tg.length(); j++) {
                JSONObject t = tg.optJSONObject(j);
                if (t != null && t.optString("title").length() > 0) { if (tb.length() > 0) tb.append(", "); tb.append(t.optString("title")); }
            }
            it.tags = tb.length() > 0 ? tb.toString() : h.optString("alt_description", "");
            out.add(it);
        }
        return out;
    }

    private static List<Item> openverse(String q, String kind, boolean vertical) throws Exception {
        List<Item> out = new ArrayList<Item>();
        if (kind.equals("video")) return out;
        String body;
        try {
            body = Net.get("https://api.openverse.org/v1/images/?q=" + Net.enc(q) + "&page_size=20&license_type=commercial&aspect_ratio="
                    + (vertical ? "tall" : "wide"), null);
        } catch (Exception e) {
            body = Net.get("https://api.openverse.org/v1/images/?q=" + Net.enc(q) + "&page_size=20", null);
        }
        JSONArray res = new JSONObject(body).optJSONArray("results");
        for (int i = 0; res != null && i < res.length(); i++) {
            JSONObject h = res.getJSONObject(i);
            String url = h.optString("url", "");
            String low = url.toLowerCase().split("\\?")[0];
            if (url.length() == 0 || low.endsWith(".svg") || low.endsWith(".gif")) continue;
            String lic = (h.optString("license", "") + " " + h.optString("license_version", "")).trim();
            String who = h.optString("creator", "");
            StringBuilder cr = new StringBuilder();
            if (who.length() > 0) cr.append(who).append(" / ");
            if (lic.length() > 0) cr.append("CC ").append(lic).append(" / ");
            cr.append("Openverse");
            Item it = new Item();
            it.type = "image"; it.url = url;
            it.thumb = h.optString("thumbnail", url);
            it.page = h.optString("foreign_landing_url", "");
            it.credit = cr.toString();
            JSONArray tg = h.optJSONArray("tags");
            StringBuilder tb = new StringBuilder();
            for (int j = 0; tg != null && j < tg.length(); j++) {
                JSONObject t = tg.optJSONObject(j);
                if (t != null && t.optString("name").length() > 0) { if (tb.length() > 0) tb.append(", "); tb.append(t.optString("name")); }
            }
            it.tags = tb.length() > 0 ? tb.toString() : h.optString("title", "");
            out.add(it);
        }
        return out;
    }

    /** Bir öğenin etiketlerinden "benzer" arama sözcüğü üretir (en çok 4 etiket; asıl aramayı da katar). */
    static String similarQuery(Item it, String current) {
        List<String> w = new ArrayList<String>();
        if (it.tags != null) {
            String[] parts = it.tags.split("[,;]");
            for (String t : parts) {
                t = t.trim();
                if (t.length() < 2 || w.contains(t.toLowerCase())) continue;
                w.add(t.toLowerCase());
                if (w.size() >= 4) break;
            }
        }
        if (w.isEmpty()) return current;
        StringBuilder sb = new StringBuilder();
        for (String t : w) { if (sb.length() > 0) sb.append(' '); sb.append(t); }
        return sb.toString();
    }

    /** Sonuçları, etiketleri arama kelimeleriyle örtüşenler öne gelecek biçimde sıralar (kararlı sıralama). */
    static void rank(List<Item> res, String query) {
        final List<String> qs = new ArrayList<String>();
        for (String w : query.toLowerCase(java.util.Locale.ROOT).split("\\s+")) if (w.length() >= 3) qs.add(w.length() > 5 ? w.substring(0, 5) : w);
        if (qs.isEmpty()) return;
        final Map<Item, Integer> sc = new java.util.IdentityHashMap<Item, Integer>();
        for (Item it : res) {
            String t = (it.tags == null ? "" : it.tags).toLowerCase(java.util.Locale.ROOT);
            int n = 0;
            for (String w : qs) if (t.contains(w)) n++;
            sc.put(it, n);
        }
        Collections.sort(res, new java.util.Comparator<Item>() {
            public int compare(Item a, Item b) { return sc.get(b) - sc.get(a); }
        });
    }

    /** Unsplash kuralı: fotoğraf kullanılınca download_location'a bildirim gider. */
    static void unsplashPing(String key, String url) {
        try {
            Map<String, String> hdr = new HashMap<String, String>();
            hdr.put("Authorization", "Client-ID " + key);
            Net.get(url, hdr);
        } catch (Exception e) { }
    }

    static boolean any(Map<String, String> keys) {
        for (String p : ORDER) if (!INFO.get(p).key || (keys.get(p) != null && keys.get(p).length() > 0)) return true;
        return false;
    }

    static List<String> names() {
        List<String> n = new ArrayList<String>();
        for (String p : ORDER) n.add(INFO.get(p).name);
        return Collections.unmodifiableList(n);
    }
}
