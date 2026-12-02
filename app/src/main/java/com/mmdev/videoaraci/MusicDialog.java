package com.mmdev.videoaraci;

import android.app.Activity;
import android.app.Dialog;
import android.media.MediaPlayer;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/** Ücretsiz müzik arama (Openverse ses kataloğu, anahtarsız; CC lisanslı). Dinle + seç. */
class MusicDialog {
    interface Result { void picked(File f, String credit); }

    static class Track {
        String title = "", artist = "", page = "", license = "", provider = "", archiveId = "";
        final List<String> urls = new ArrayList<String>();   // denenecek adresler (sırayla)
        long ms, size;
        String credit(String source) {
            StringBuilder sb = new StringBuilder();
            sb.append(title.length() > 0 ? title : "Adsız");
            if (artist.length() > 0) sb.append(" — ").append(artist);
            if (license.length() > 0) sb.append(" / ").append(license);
            sb.append(" / ").append(source);
            if (provider.length() > 0 && !provider.equalsIgnoreCase(source)) sb.append(" (").append(provider).append(")");
            return sb.toString();
        }
    }

    static final String[] SOURCES = {"Openverse", "Internet Archive", "Wikimedia Commons"};

    static String stripTags(String h) {
        return h == null ? "" : h.replaceAll("<[^>]*>", "").replace("&amp;", "&").replace("&quot;", "\"").replace("&#039;", "'").trim();
    }

    static String licFromUrl(String u) {
        if (u == null || u.length() == 0) return "";
        String l = u.toLowerCase();
        if (l.contains("publicdomain/zero")) return "CC0";
        if (l.contains("publicdomain")) return "Kamu malı";
        int i = l.indexOf("/licenses/");
        if (i < 0) return "";
        String[] p = l.substring(i + 10).split("/");
        if (p.length == 0) return "";
        return "CC " + p[0].toUpperCase() + (p.length > 1 ? " " + p[1] : "");
    }

    static boolean audioExt(String ft) {
        ft = ft.toLowerCase();
        return ft.equals("mp3") || ft.equals("ogg") || ft.equals("wav") || ft.equals("m4a") || ft.equals("flac") || ft.equals("oga") || ft.equals("opus");
    }

    static List<Track> search(int src, String query) throws Exception {
        if (src == 1) return searchArchive(query);
        if (src == 2) return searchCommons(query);
        return searchOpenverse(query);
    }

    static List<Track> searchOpenverse(String query) throws Exception {
        String base = "https://api.openverse.org/v1/audio/?q=" + Net.enc(query) + "&page_size=25&category=music";
        String body;
        try {
            body = Net.get(base + "&license_type=commercial", null);
        } catch (Exception e) {
            body = Net.get(base, null);
        }
        List<Track> out = new ArrayList<Track>();
        JSONArray res = new JSONObject(body).optJSONArray("results");
        for (int i = 0; res != null && i < res.length(); i++) {
            JSONObject h = res.getJSONObject(i);
            Track t = new Track();
            t.provider = h.optString("source", h.optString("provider", ""));
            // önce hafif/önizleme (mp3) dosyaları: kimlik doğrulaması istemeyenler
            JSONArray alt = h.optJSONArray("alt_files");
            for (int j = 0; alt != null && j < alt.length(); j++) {
                JSONObject f = alt.optJSONObject(j);
                if (f == null) continue;
                String u = f.optString("url", "");
                if (u.startsWith("http") && (f.optString("filetype", "mp3").length() == 0 || audioExt(f.optString("filetype", "mp3")))) t.urls.add(u);
            }
            String url = h.optString("url", "");
            String ft = h.optString("filetype", "");
            boolean okType = ft.length() == 0 || audioExt(ft);
            // freesound'un asıl dosyası giriş ister (HTTP 401); yalnız önizleme (alt_files) varsa kullan
            boolean needsLogin = url.contains("freesound.org/apiv2") || url.contains("/download/") && url.contains("freesound");
            if (url.startsWith("http") && okType && !needsLogin) t.urls.add(url);
            if (t.urls.isEmpty()) continue;
            t.title = h.optString("title", "");
            t.artist = h.optString("creator", "");
            t.page = h.optString("foreign_landing_url", "");
            t.ms = h.optLong("duration", 0);
            String lic = h.optString("license", "");
            String ver = h.optString("license_version", "");
            if (lic.length() > 0) t.license = lic.equalsIgnoreCase("cc0") || lic.equalsIgnoreCase("pdm") ? lic.toUpperCase() : ("CC " + lic.toUpperCase() + (ver.length() > 0 ? " " + ver : ""));
            out.add(t);
        }
        return out;
    }

    static List<Track> searchArchive(String query) throws Exception {
        String q = "(" + query + ") AND mediatype:audio AND (licenseurl:*creativecommons* OR licenseurl:*publicdomain*)";
        String body = Net.get("https://archive.org/advancedsearch.php?q=" + Net.enc(q)
                + "&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=creator&fl%5B%5D=licenseurl&sort%5B%5D=downloads+desc&rows=30&output=json", null);
        List<Track> out = new ArrayList<Track>();
        JSONObject r = new JSONObject(body).optJSONObject("response");
        JSONArray docs = r == null ? null : r.optJSONArray("docs");
        for (int i = 0; docs != null && i < docs.length(); i++) {
            JSONObject d = docs.getJSONObject(i);
            String id = d.optString("identifier", "");
            String lic = licFromUrl(d.optString("licenseurl", ""));
            if (id.length() == 0 || lic.toLowerCase().contains("-nc")) continue;   // ticari kullanıma kapalıları alma
            Track t = new Track();
            t.archiveId = id;
            t.title = d.optString("title", id);
            Object c = d.opt("creator");
            if (c instanceof JSONArray && ((JSONArray) c).length() > 0) t.artist = ((JSONArray) c).optString(0, "");
            else if (c != null) t.artist = String.valueOf(c);
            t.license = lic;
            t.page = "https://archive.org/details/" + id;
            t.provider = "archive.org";
            out.add(t);
        }
        return out;
    }

    static List<Track> searchCommons(String query) throws Exception {
        String body = Net.get("https://commons.wikimedia.org/w/api.php?action=query&format=json&generator=search&gsrnamespace=6&gsrlimit=25"
                + "&gsrsearch=" + Net.enc(query + " filetype:audio")
                + "&prop=imageinfo&iiprop=url%7Csize%7Cmime%7Cextmetadata&iiextmetadatafilter=LicenseShortName%7CArtist", null);
        List<Track> out = new ArrayList<Track>();
        JSONObject qo = new JSONObject(body).optJSONObject("query");
        JSONObject pages = qo == null ? null : qo.optJSONObject("pages");
        if (pages == null) return out;
        java.util.Iterator<String> it = pages.keys();
        while (it.hasNext()) {
            JSONObject pg = pages.optJSONObject(it.next());
            if (pg == null) continue;
            JSONArray ii = pg.optJSONArray("imageinfo");
            if (ii == null || ii.length() == 0) continue;
            JSONObject inf = ii.getJSONObject(0);
            String url = inf.optString("url", "");
            if (!url.startsWith("http")) continue;
            long size = inf.optLong("size", 0);
            if (size > 40L * 1024 * 1024) continue;
            Track t = new Track();
            t.urls.add(url);
            t.size = size;
            String title = pg.optString("title", "");
            if (title.startsWith("File:")) title = title.substring(5);
            int dot = title.lastIndexOf('.');
            t.title = dot > 0 ? title.substring(0, dot) : title;
            JSONObject em = inf.optJSONObject("extmetadata");
            if (em != null) {
                JSONObject ar = em.optJSONObject("Artist");
                if (ar != null) t.artist = stripTags(ar.optString("value", ""));
                JSONObject lc = em.optJSONObject("LicenseShortName");
                if (lc != null) t.license = stripTags(lc.optString("value", ""));
            }
            t.page = "https://commons.wikimedia.org/wiki/" + pg.optString("title", "").replace(' ', '_');
            t.provider = "Wikimedia";
            out.add(t);
        }
        return out;
    }

    /** Internet Archive parçaları için gerçek dosya adresini bulur (ağ çağrısı: arka planda çağır). */
    static void resolve(Track t) throws Exception {
        if (!t.urls.isEmpty() || t.archiveId.length() == 0) return;
        JSONObject m = new JSONObject(Net.get("https://archive.org/metadata/" + Net.enc(t.archiveId).replace("+", "%20"), null));
        JSONArray files = m.optJSONArray("files");
        String best = null, alt = null;
        for (int i = 0; files != null && i < files.length(); i++) {
            JSONObject f = files.optJSONObject(i);
            if (f == null) continue;
            String fmt = f.optString("format", "").toLowerCase();
            String name = f.optString("name", "");
            long size = 0;
            try { size = Long.parseLong(f.optString("size", "0")); } catch (Exception e) { }
            if (name.length() == 0 || size > 40L * 1024 * 1024 || size < 50 * 1024) continue;
            if (best == null && fmt.contains("mp3")) { best = name; t.size = size; try { t.ms = (long) (Double.parseDouble(f.optString("length", "0")) * 1000); } catch (Exception e) { } }
            else if (alt == null && (fmt.contains("ogg") || fmt.contains("flac") || fmt.contains("wave") || fmt.contains("m4a"))) alt = name;
        }
        String pick = best != null ? best : alt;
        if (pick == null) throw new Exception("Bu kayıtta indirilebilir ses dosyası yok");
        String enc = Net.enc(pick).replace("+", "%20").replace("%2F", "/");
        t.urls.add("https://archive.org/download/" + Net.enc(t.archiveId).replace("+", "%20") + "/" + enc);
    }

    private static final String[][] TAGS = {
            {"Sakin", "calm ambient"}, {"Epik", "epic cinematic"}, {"Neşeli", "happy upbeat"},
            {"Piyano", "piano"}, {"Lo-fi", "lofi chill"}, {"Gerilim", "dark tension"}, {"Akustik", "acoustic guitar"}, {"Elektronik", "electronic"}};

    private final Activity act;
    private final Result cb;
    private Dialog dlg;
    private EditText q;
    private TextView status;
    private LinearLayout list;
    private MediaPlayer mp;
    private String playingUrl = "";
    private int searchId = 0;
    private boolean busy;
    private android.widget.Spinner srcSp;
    private int curSrc = 0;

    MusicDialog(Activity a, Result cb) { act = a; this.cb = cb; }

    void show(String initial) {
        dlg = new Dialog(act, Ui.dialogTheme());
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout root = Ui.col(act);
        root.setBackgroundColor(Ui.BG);
        int p = Ui.dp(act, 10);
        root.setPadding(p, p, p, p);
        root.addView(Ui.text(act, "Ücretsiz müzik ara", 18, Ui.FG));
        root.addView(Ui.text(act, "Üç ücretsiz kaynak, anahtar gerekmez. Biri çalışmazsa üstten diğerini seç. İngilizce kelime daha çok sonuç verir. "
                + "Parçalar CC lisanslıdır; adı 'Kaynakları kopyala' ile videonun açıklamasına yazabilirsin.", 11, Ui.MUTED));

        srcSp = Ui.spinner(act, java.util.Arrays.asList(SOURCES));
        srcSp.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            public void onItemSelected(android.widget.AdapterView<?> p, View v, int pos, long id) {
                if (pos != curSrc) { curSrc = pos; if (q.getText().toString().trim().length() > 0) doSearch(); }
            }
            public void onNothingSelected(android.widget.AdapterView<?> p) { }
        });
        root.addView(srcSp);
        LinearLayout r1 = Ui.row(act);
        q = Ui.edit(act, "Örn: calm piano", 1);
        q.setSingleLine(true);
        q.setText(initial);
        r1.addView(q, Ui.lp(0, Ui.WRAP, 1f, 0, Ui.dp(act, 6), Ui.dp(act, 6), 0));
        r1.addView(Ui.button(act, "Ara", new View.OnClickListener() {
            public void onClick(View v) { doSearch(); }
        }));
        root.addView(r1);

        HorizontalScrollView hs = new HorizontalScrollView(act);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = Ui.row(act);
        for (int i = 0; i < TAGS.length; i++) {
            final String kw = TAGS[i][1];
            chips.addView(Ui.smallButton(act, TAGS[i][0], new View.OnClickListener() {
                public void onClick(View v) { q.setText(kw); doSearch(); }
            }), Ui.lp(Ui.WRAP, Ui.WRAP, 0, 0, 0, Ui.dp(act, 6), 0));
        }
        hs.addView(chips);
        root.addView(hs);

        status = Ui.text(act, "", 12, Ui.MUTED);
        root.addView(status, Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, Ui.dp(act, 6), 0, 0));

        ScrollView sv = new ScrollView(act);
        list = Ui.col(act);
        sv.addView(list);
        root.addView(sv, Ui.lp(Ui.MATCH, 0, 1f, 0, 0, 0, 0));

        root.addView(Ui.smallButton(act, "Kapat", new View.OnClickListener() {
            public void onClick(View v) { dlg.dismiss(); }
        }), Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, Ui.dp(act, 6), 0, 0));

        dlg.setContentView(root);
        dlg.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            public void onDismiss(android.content.DialogInterface d) { searchId++; stopPreview(); }
        });
        dlg.show();
        if (initial != null && initial.length() > 0) doSearch();
    }

    private void stopPreview() {
        playingUrl = "";
        if (mp != null) { try { mp.release(); } catch (Exception e) { } mp = null; }
    }

    private void doSearch() {
        final String query = q.getText().toString().trim();
        if (query.length() == 0) { status.setText("Bir kelime yaz."); return; }
        stopPreview();
        final int id = ++searchId;
        final int first = curSrc;
        list.removeAllViews();
        status.setText("Aranıyor: " + SOURCES[first] + " ...");
        Util.IO.execute(new Runnable() {
            public void run() {
                List<Track> r = new ArrayList<Track>();
                int used = first;
                String note = "";
                String lastErr = null;
                // seçili kaynak hata verirse (örn. HTTP 401) diğerlerini sırayla dene
                for (int k = 0; k < SOURCES.length; k++) {
                    int src = (first + k) % SOURCES.length;
                    try {
                        r = search(src, query);
                        lastErr = null;
                        used = src;
                        if (k > 0) note = SOURCES[first] + " yanıt vermedi, " + SOURCES[src] + " gösteriliyor. ";
                        if (r.size() > 0 || k == SOURCES.length - 1) break;
                        if (k == 0) { note = SOURCES[first] + "'de sonuç yok, " + SOURCES[(first + 1) % SOURCES.length] + " deneniyor. "; }
                    } catch (Exception e) {
                        lastErr = SOURCES[src] + ": " + e.getMessage();
                    }
                    if (id != searchId) return;
                }
                final List<Track> fr = r;
                final String fe = lastErr;
                final int fu = used;
                final String fn = note;
                Util.UI.post(new Runnable() {
                    public void run() {
                        if (id != searchId) return;
                        if (fe != null && fr.isEmpty()) { status.setText("Arama hatası (" + fe + "). İnternet var mı?"); return; }
                        curSrc = fu;
                        srcSp.setSelection(fu);
                        status.setText(fn + (fr.size() == 0 ? "Sonuç yok. Başka (İngilizce) kelime dene." : fr.size() + " parça. ▶ dinle, 'Seç' ile ekle."));
                        for (Track t : fr) list.addView(row(t));
                    }
                });
            }
        });
    }

    private View row(final Track t) {
        LinearLayout card = Ui.col(act);
        card.setBackground(Ui.round(Ui.CARD, 10, act));
        int p = Ui.dp(act, 8);
        card.setPadding(p, p, p, p);
        TextView name = Ui.text(act, t.title.length() > 0 ? t.title : "Adsız", 14, Ui.FG);
        card.addView(name);
        String dur = t.ms > 0 ? (t.ms / 60000) + ":" + String.format(java.util.Locale.US, "%02d", (t.ms / 1000) % 60) + "  ·  "
                : t.size > 0 ? String.format(java.util.Locale.US, "%.1f MB", t.size / 1048576.0) + "  ·  " : "";
        card.addView(Ui.text(act, dur + (t.artist.length() > 0 ? t.artist + "  ·  " : "") + t.license, 11, Ui.MUTED));
        LinearLayout b = Ui.row(act);
        final Button play = Ui.smallButton(act, "▶ Dinle", null);
        play.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { preview(t, play); }
        });
        b.addView(play);
        b.addView(Ui.smallButton(act, "Seç", new View.OnClickListener() {
            public void onClick(View v) { choose(t); }
        }), Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(act, 6), 0, 0, 0));
        card.addView(b, Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, Ui.dp(act, 4), 0, 0));
        LinearLayout.LayoutParams lp = Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, Ui.dp(act, 6), 0, 0);
        card.setLayoutParams(lp);
        return card;
    }

    private void preview(final Track t, final Button btn) {
        final String key = t.archiveId.length() > 0 ? t.archiveId : (t.urls.isEmpty() ? t.title : t.urls.get(0));
        if (key.equals(playingUrl)) { stopPreview(); btn.setText("▶ Dinle"); status.setText(""); return; }
        stopPreview();
        playingUrl = key;
        status.setText("Parça hazırlanıyor...");
        Util.IO.execute(new Runnable() {
            public void run() {
                String err = null;
                try { resolve(t); } catch (Exception e) { err = e.getMessage(); }
                final String fe = err;
                Util.UI.post(new Runnable() {
                    public void run() {
                        if (!key.equals(playingUrl)) return;
                        if (fe != null || t.urls.isEmpty()) { playingUrl = ""; status.setText("Bu parça alınamadı: " + fe); return; }
                        playUrl(t, 0, key, btn);
                    }
                });
            }
        });
    }

    /** idx. adresi dener; çalmazsa sıradakine geçer. */
    private void playUrl(final Track t, final int idx, final String key, final Button btn) {
        if (idx >= t.urls.size()) { stopPreview(); btn.setText("▶ Dinle"); status.setText("Bu parça çalınamadı (izin yok olabilir), başkasını dene."); return; }
        try {
            final MediaPlayer m = new MediaPlayer();
            if (mp != null) { try { mp.release(); } catch (Exception e) { } }
            mp = m;
            playingUrl = key;
            m.setDataSource(t.urls.get(idx));
            m.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                public void onPrepared(MediaPlayer x) {
                    if (mp != x) return;
                    x.start();
                    status.setText("Çalıyor: " + (t.title.length() > 0 ? t.title : "parça"));
                    btn.setText("■ Durdur");
                }
            });
            m.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                public boolean onError(MediaPlayer x, int w, int e) {
                    if (mp == x) playUrl(t, idx + 1, key, btn);
                    return true;
                }
            });
            m.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                public void onCompletion(MediaPlayer x) { if (mp == x) { stopPreview(); btn.setText("▶ Dinle"); } }
            });
            m.prepareAsync();
        } catch (Exception e) {
            playUrl(t, idx + 1, key, btn);
        }
    }

    private void choose(final Track t) {
        if (busy) return;
        busy = true;
        stopPreview();
        final String srcName = SOURCES[curSrc];
        status.setText("İndiriliyor: " + (t.title.length() > 0 ? t.title : "parça") + " ... (bekle)");
        Util.IO.execute(new Runnable() {
            public void run() {
                String err = null;
                File out = null;
                try {
                    resolve(t);
                    Exception last = null;
                    for (String u : t.urls) {          // olmazsa sıradaki adresi dene (401/403 vb.)
                        try {
                            File src = Net.download(act, u, "muz", ".mp3");
                            File dir = new File(act.getFilesDir(), "muzik");
                            dir.mkdirs();
                            File o = new File(dir, Util.md5(u) + Util.extOf(src.getName(), ".mp3"));
                            FileInputStream in = new FileInputStream(src);
                            FileOutputStream fo = new FileOutputStream(o);
                            try {
                                byte[] buf = new byte[65536];
                                int n;
                                while ((n = in.read(buf)) > 0) fo.write(buf, 0, n);
                            } finally { in.close(); fo.close(); }
                            short[] test = AudioUtil.decode(o.getPath(), AudioUtil.SR * 3);   // çalınabilir mi?
                            if (test == null || test.length < AudioUtil.SR / 2) { o.delete(); throw new Exception("Parça boş ya da çözülemedi"); }
                            out = o;
                            last = null;
                            break;
                        } catch (Exception e) { last = e; }
                    }
                    if (out == null) throw last != null ? last : new Exception("İndirilemedi");
                } catch (Exception e) {
                    err = e.getMessage() == null ? e.toString() : e.getMessage();
                }
                final String fe = err;
                final File fo2 = out;
                Util.UI.post(new Runnable() {
                    public void run() {
                        busy = false;
                        if (fe != null) {
                            boolean auth = fe.contains("401") || fe.contains("403");
                            status.setText("Alınamadı: " + fe + (auth ? " — bu parça indirmeye izin vermiyor. Başka parça ya da başka kaynak seç." : ". Başka parça dene."));
                            return;
                        }
                        cb.picked(fo2, t.credit(srcName));
                        dlg.dismiss();
                    }
                });
            }
        });
    }
}
