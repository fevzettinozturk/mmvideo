package com.mmdev.videoaraci;

import android.content.Context;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Telefonun yazıdan-sese (TTS) motoruyla sahne seslendirmesi üretir. */
class TtsHelper {
    private TextToSpeech tts;
    private final CountDownLatch ready = new CountDownLatch(1);
    volatile boolean ok = false;
    private final Context ctx;

    /** İptal bayrağı (MainActivity verir); uzun beklemeleri keser. */
    volatile java.util.concurrent.atomic.AtomicBoolean cancel;

    /** engine: ses motorunun paket adı; boşsa telefonun varsayılanı. */
    TtsHelper(Context c, String engine) {
        ctx = c.getApplicationContext();
        TextToSpeech.OnInitListener l = new TextToSpeech.OnInitListener() {
            public void onInit(int status) {
                ok = status == TextToSpeech.SUCCESS;
                ready.countDown();
            }
        };
        if (engine != null && engine.length() > 0) tts = new TextToSpeech(ctx, l, engine);
        else tts = new TextToSpeech(ctx, l);
    }

    /** Telefondaki ses motorları: {paket, görünen ad}. */
    List<String[]> engines() {
        List<String[]> o = new ArrayList<String[]>();
        if (!waitReady()) return o;
        try {
            for (TextToSpeech.EngineInfo e : tts.getEngines()) o.add(new String[]{e.name, e.label});
        } catch (Throwable e) { }
        return o;
    }

    /** Bir ses: kimlik, kalite, internet ister mi, cinsiyet tahmini ("f" / "m" / ""). */
    static class VInfo {
        String id;
        int quality;
        boolean net, edge;
        String gender = "";
        String edgeName = "";
    }

    /** Google ses kodlarından bilinen cinsiyetler (tr). Bilinmeyen kod boş döner. */
    static String guessGender(String id, java.util.Set<String> features) {
        String l = id.toLowerCase(Locale.US);
        if (features != null) {
            for (String f : features) {
                String x = f.toLowerCase(Locale.US);
                if (x.contains("female") || x.equals("gender=female")) return "f";
                if (x.contains("male") || x.equals("gender=male")) return "m";
            }
        }
        if (l.contains("female")) return "f";
        if (l.contains("-male") || l.contains("_male")) return "m";
        if (l.startsWith("tr-tr-x-")) {
            if (l.contains("-afs") || l.contains("-cfs") || l.contains("-dfc")) return "f";
            if (l.contains("-ama") || l.contains("-tmc")) return "m";
        }
        return "";
    }

    /** Edge sesleri + telefon sesleri; en kaliteliler başta. */
    List<VInfo> voices(String lang) {
        List<VInfo> out = new ArrayList<VInfo>();
        String l = Langs.base(lang);
        for (EdgeTts.V v : EdgeTts.forLang(l)) {
            VInfo i = new VInfo();
            i.id = EdgeTts.PREFIX + v.id; i.edge = true; i.net = true; i.quality = 1000;
            i.gender = v.gender; i.edgeName = v.name;
            out.add(i);
        }
        if (!waitReady()) return out;
        try {
            java.util.Set<Voice> vs = tts.getVoices();
            if (vs != null) {
                List<VInfo> loc = new ArrayList<VInfo>();
                for (Voice v : vs) {
                    if (v.getLocale() == null || !v.getLocale().getLanguage().equals(l)) continue;
                    VInfo i = new VInfo();
                    i.id = v.getName(); i.quality = v.getQuality(); i.net = v.isNetworkConnectionRequired();
                    i.gender = guessGender(v.getName(), v.getFeatures());
                    loc.add(i);
                }
                java.util.Collections.sort(loc, new java.util.Comparator<VInfo>() {
                    public int compare(VInfo a, VInfo b) {
                        if (a.quality != b.quality) return b.quality - a.quality;
                        return a.id.compareTo(b.id);
                    }
                });
                out.addAll(loc);
            }
        } catch (Exception e) { }
        return out;
    }

    boolean waitReady() {
        try { ready.await(15, TimeUnit.SECONDS); } catch (InterruptedException e) { }
        return ok;
    }

    static Locale localeFor(String lang) { return Langs.locale(lang); }

    /** 0: tamam, 1: dil verisi eksik, 2: dil yok/motor yok */
    int langStatus(String lang) {
        if (!waitReady()) return 2;
        int r = tts.isLanguageAvailable(localeFor(lang));
        if (r == TextToSpeech.LANG_MISSING_DATA) return 1;
        if (r == TextToSpeech.LANG_NOT_SUPPORTED) return 2;
        return 0;
    }

    List<String> voiceNames(String lang) {
        List<String> names = new ArrayList<String>();
        if (!waitReady()) return names;
        try {
            java.util.Set<Voice> vs = tts.getVoices();
            if (vs == null) return names;
            String l = Langs.base(lang);
            for (Voice v : vs) {
                if (v.getLocale() != null && v.getLocale().getLanguage().equals(l)) names.add(v.getName());
            }
            java.util.Collections.sort(names);
        } catch (Exception e) { }
        return names;
    }

    /** Seslendirmeyi WAV dosyasına yazar; önbellekte varsa onu verir. */
    File synth(String text, String lang, String voiceName, float rate) throws Exception {
        File dir = new File(ctx.getCacheDir(), "ses");
        dir.mkdirs();
        if (EdgeTts.isEdge(voiceName)) {
            File ed = new File(dir, Util.md5("edge|" + text + "|" + voiceName + "|" + rate) + ".mp3");
            if (ed.exists() && ed.length() > 200) return ed;
            byte[] mp3;
            try {
                try {
                    mp3 = EdgeTts.synth(text, voiceName, rate, cancel);
                } catch (java.net.UnknownHostException e) {
                    throw e;
                } catch (Exception first) {
                    // geçici hata olabilir: bir kez daha dene (iptal edilmediyse)
                    if (cancel != null && cancel.get()) throw first;
                    try { Thread.sleep(700); } catch (InterruptedException ie) { }
                    mp3 = EdgeTts.synth(text, voiceName, rate, cancel);
                }
            } catch (java.net.UnknownHostException e) {
                throw new Exception("Edge sesi için internet gerekli. Bağlantıyı aç ya da telefon sesi seç.");
            } catch (java.net.SocketTimeoutException e) {
                throw new Exception("Edge sesi zaman aşımına uğradı. İnterneti kontrol et ya da telefon sesi seç.");
            } catch (java.net.ConnectException e) {
                throw new Exception("Edge sesine bağlanılamadı. İnterneti kontrol et ya da telefon sesi seç.");
            } catch (EdgeTts.HttpEx e) {
                throw new Exception("Microsoft Edge ses servisi isteği reddetti (" + e.code + "). Servis kuralları değişmiş olabilir; şimdilik telefon sesi seç.");
            } catch (java.net.SocketException e) {
                throw new Exception("Edge ses servisi bağlantıyı kesti (sunucu reddediyor olabilir). Telefon sesi seç ya da biraz sonra dene.");
            } catch (javax.net.ssl.SSLException e) {
                throw new Exception("Edge ses servisiyle güvenli bağlantı kurulamadı. Telefon sesi seç ya da biraz sonra dene.");
            }
            File tmp = new File(dir, ed.getName() + ".tmp");
            java.io.FileOutputStream fo = new java.io.FileOutputStream(tmp);
            try { fo.write(mp3); } finally { fo.close(); }
            if (!tmp.renameTo(ed)) throw new Exception("Ses dosyası kaydedilemedi");
            return ed;
        }
        if (!waitReady()) throw new Exception("Telefonda yazıdan-sese motoru açılamadı. Ayarlar > Erişilebilirlik > Metinden sese çıkış");
        File dest = new File(dir, Util.md5(text + "|" + lang + "|" + voiceName + "|" + rate) + ".wav");
        if (dest.exists() && dest.length() > 100) return dest;

        synchronized (this) {
            tts.setLanguage(localeFor(lang));
            if (voiceName != null && voiceName.length() > 0) {
                try {
                    for (Voice v : tts.getVoices()) if (v.getName().equals(voiceName)) { tts.setVoice(v); break; }
                } catch (Exception e) { }
            }
            tts.setSpeechRate(rate);
            final CountDownLatch done = new CountDownLatch(1);
            final String[] err = new String[1];
            final String id = "mm" + System.nanoTime();
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                public void onStart(String u) { }
                public void onDone(String u) { if (u.equals(id)) done.countDown(); }
                public void onError(String u) { if (u.equals(id)) { err[0] = "TTS hatası"; done.countDown(); } }
                public void onError(String u, int code) { if (u.equals(id)) { err[0] = "TTS hatası (" + code + ")"; done.countDown(); } }
            });
            File tmp = new File(dir, dest.getName() + ".tmp.wav");
            Bundle b = new Bundle();
            int r = tts.synthesizeToFile(text, b, tmp, id);
            if (r != TextToSpeech.SUCCESS) throw new Exception("TTS başlatılamadı");
            long limit = System.currentTimeMillis() + (25 + text.length() / 6) * 1000L;
            boolean fin = false;
            while (!fin) {
                if (cancel != null && cancel.get()) { try { tts.stop(); } catch (Exception e) { } throw new Exception("İptal edildi"); }
                if (System.currentTimeMillis() > limit) {
                    try { tts.stop(); } catch (Exception e) { }
                    throw new Exception("Ses üretimi çok uzun sürdü. Seçili ses internet istiyor olabilir; internetini kontrol et ya da başka ses seç.");
                }
                fin = done.await(400, TimeUnit.MILLISECONDS);
            }
            if (err[0] != null) throw new Exception(err[0]);
            if (!tmp.exists() || tmp.length() < 100) throw new Exception("TTS boş ses üretti (Türkçe ses verisi kurulu mu?)");
            if (!tmp.renameTo(dest)) throw new Exception("Ses dosyası kaydedilemedi");
        }
        return dest;
    }

    void shutdown() { try { tts.shutdown(); } catch (Exception e) { } }
}
