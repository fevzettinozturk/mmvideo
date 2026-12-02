package com.mmdev.videoaraci;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.UUID;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Microsoft Edge "Sesli okuma" nöral sesleri (masaüstü sürümdeki edge-tts ile aynı ses ailesi).
 * İnternet ister. Kitaplık yok: küçük bir WebSocket istemcisi içinde.
 * Bağlanamazsa anlaşılır bir hata verir; telefon sesi etkilenmez.
 */
class EdgeTts {
    static final String TOKEN = "6A5AA1D4EAFF4E9FB37E23D68491D6F4";
    static final String CHROME_VER = "130.0.2849.68";
    static final String PREFIX = "edge:";

    // test için değiştirilebilir
    static String host = "speech.platform.bing.com";
    static int port = 443;
    static boolean tls = true;
    static boolean custom = false;   // testte host değiştirildiyse tek uç nokta denenir
    static volatile long skewMs = 0;  // sunucu saati ile telefon saati farkı
    static final String NEW_HOST = "api.msedgeservices.com";
    static final String NEW_PATH = "/tts/cognitiveservices/websocket/v1";
    static final String OLD_PATH = "/consumer/speech/synthesize/readaloud/edge/v1";
    static volatile int lastGood = -1; // 0 yeni, 1 eski uç nokta

    /** Bağlantı kurulamadı: HTTP kodu ile. */
    static class HttpEx extends Exception {
        final int code;
        HttpEx(int code, String m) { super(m); this.code = code; }
    }

    static class V {
        final String id, name, lang, gender;
        V(String id, String name, String lang, String gender) { this.id = id; this.name = name; this.lang = lang; this.gender = gender; }
    }

    static final List<V> VOICES = new ArrayList<V>();
    static {
        VOICES.add(new V("tr-TR-EmelNeural", "Emel", "tr", "f"));
        VOICES.add(new V("tr-TR-AhmetNeural", "Ahmet", "tr", "m"));
        VOICES.add(new V("en-US-JennyNeural", "Jenny", "en", "f"));
        VOICES.add(new V("en-US-AriaNeural", "Aria", "en", "f"));
        VOICES.add(new V("en-US-MichelleNeural", "Michelle", "en", "f"));
        VOICES.add(new V("en-GB-SoniaNeural", "Sonia (UK)", "en", "f"));
        VOICES.add(new V("en-US-GuyNeural", "Guy", "en", "m"));
        VOICES.add(new V("en-US-DavisNeural", "Davis", "en", "m"));
        VOICES.add(new V("en-US-TonyNeural", "Tony", "en", "m"));
        VOICES.add(new V("en-GB-RyanNeural", "Ryan (UK)", "en", "m"));
        VOICES.add(new V("ar-SA-ZariyahNeural", "Zariyah", "ar", "f"));
        VOICES.add(new V("ar-SA-HamedNeural", "Hamed", "ar", "m"));
        VOICES.add(new V("ar-EG-SalmaNeural", "Salma (Mısır)", "ar", "f"));
        VOICES.add(new V("ar-EG-ShakirNeural", "Shakir (Mısır)", "ar", "m"));
        VOICES.add(new V("de-DE-KatjaNeural", "Katja", "de", "f"));
        VOICES.add(new V("de-DE-AmalaNeural", "Amala", "de", "f"));
        VOICES.add(new V("de-DE-ConradNeural", "Conrad", "de", "m"));
        VOICES.add(new V("de-DE-KillianNeural", "Killian", "de", "m"));
        VOICES.add(new V("es-ES-ElviraNeural", "Elvira", "es", "f"));
        VOICES.add(new V("es-MX-DaliaNeural", "Dalia (Meksika)", "es", "f"));
        VOICES.add(new V("es-ES-AlvaroNeural", "Álvaro", "es", "m"));
        VOICES.add(new V("es-MX-JorgeNeural", "Jorge (Meksika)", "es", "m"));
    }

    static boolean isEdge(String voiceName) { return voiceName != null && voiceName.startsWith(PREFIX); }

    static V find(String voiceName) {
        if (!isEdge(voiceName)) return null;
        String id = voiceName.substring(PREFIX.length());
        for (V v : VOICES) if (v.id.equals(id)) return v;
        return null;
    }

    /** Verilen dil için Edge seslerinin kimlikleri ("edge:..."). */
    static List<V> forLang(String lang) {
        List<V> o = new ArrayList<V>();
        for (V v : VOICES) if (v.lang.equals(lang)) o.add(v);
        return o;
    }

    // ----------------------------------------------------------------- yardımcılar
    static String base64(byte[] d) {
        String t = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < d.length; i += 3) {
            int b0 = d[i] & 0xff, b1 = i + 1 < d.length ? d[i + 1] & 0xff : 0, b2 = i + 2 < d.length ? d[i + 2] & 0xff : 0;
            sb.append(t.charAt(b0 >> 2));
            sb.append(t.charAt(((b0 & 3) << 4) | (b1 >> 4)));
            sb.append(i + 1 < d.length ? t.charAt(((b1 & 15) << 2) | (b2 >> 6)) : '=');
            sb.append(i + 2 < d.length ? t.charAt(b2 & 63) : '=');
        }
        return sb.toString();
    }

    static String gec() throws Exception {
        long ticks = (System.currentTimeMillis() + skewMs) / 1000L + 11644473600L;
        ticks -= ticks % 300;
        ticks *= 10000000L;
        MessageDigest m = MessageDigest.getInstance("SHA-256");
        byte[] d = m.digest((ticks + TOKEN).getBytes("US-ASCII"));
        StringBuilder sb = new StringBuilder();
        for (byte b : d) sb.append(String.format(Locale.US, "%02X", b));
        return sb.toString();
    }

    static String stamp() {
        SimpleDateFormat f = new SimpleDateFormat("EEE MMM dd yyyy HH:mm:ss 'GMT+0000 (Coordinated Universal Time)'", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date());
    }

    static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;");
    }

    private static final SecureRandom RND = new SecureRandom();

    private static void send(OutputStream out, int op, byte[] data) throws Exception {
        ByteArrayOutputStream f = new ByteArrayOutputStream();
        f.write(0x80 | op);
        int len = data.length;
        if (len < 126) f.write(0x80 | len);
        else if (len < 65536) { f.write(0x80 | 126); f.write(len >> 8); f.write(len & 0xff); }
        else {
            f.write(0x80 | 127);
            for (int i = 7; i >= 0; i--) f.write((int) (((long) len >> (8 * i)) & 0xff));
        }
        byte[] mask = new byte[4];
        RND.nextBytes(mask);
        f.write(mask);
        byte[] m = new byte[len];
        for (int i = 0; i < len; i++) m[i] = (byte) (data[i] ^ mask[i & 3]);
        f.write(m);
        out.write(f.toByteArray());
        out.flush();
    }

    private static void readFully(InputStream in, byte[] b) throws Exception {
        int o = 0;
        while (o < b.length) {
            int n = in.read(b, o, b.length - o);
            if (n < 0) throw new Exception("Bağlantı koptu");
            o += n;
        }
    }

    private static String readHeaders(InputStream in) throws Exception {
        StringBuilder sb = new StringBuilder();
        while (sb.length() < 16384) {
            int c = in.read();
            if (c < 0) throw new Exception("Sunucu yanıt vermedi");
            sb.append((char) c);
            int n = sb.length();
            if (n >= 4 && sb.charAt(n - 4) == '\r' && sb.charAt(n - 3) == '\n' && sb.charAt(n - 2) == '\r' && sb.charAt(n - 1) == '\n') break;
        }
        return sb.toString();
    }

    // ----------------------------------------------------------------- ana iş
    /** Metni seslendirir; MP3 baytlarını verir. Yeni uç noktayı, olmazsa eskisini dener. */
    static byte[] synth(String text, String voiceName, float rate, java.util.concurrent.atomic.AtomicBoolean cancel) throws Exception {
        if (custom) return synthOn(host, port, tls, false, text, voiceName, rate, cancel);
        int[] order = lastGood == 1 ? new int[]{1, 0} : new int[]{0, 1};
        Exception last = null;
        for (int k = 0; k < order.length; k++) {
            int ep = order[k];
            for (int attempt = 0; attempt < 3; attempt++) {
                try {
                    byte[] r = ep == 0 ? synthOn(NEW_HOST, 443, true, true, text, voiceName, rate, cancel)
                                       : synthOn("speech.platform.bing.com", 443, true, false, text, voiceName, rate, cancel);
                    lastGood = ep;
                    return r;
                } catch (HttpEx e) {
                    last = e;
                    if (e.code == 429 && attempt < 2) { sleepCancel(3000L * (attempt + 1), cancel); continue; }
                    if (e.code == 403 && attempt == 0 && skewMs != 0) continue; // saat düzeltildi, bir kez daha
                    break; // diğer uç noktaya geç
                } catch (java.net.SocketException e) {
                    last = e; break;
                } catch (javax.net.ssl.SSLException e) {
                    last = e; break;
                }
            }
        }
        throw last != null ? last : new Exception("Edge sesi bağlanamadı");
    }

    private static void sleepCancel(long ms, java.util.concurrent.atomic.AtomicBoolean cancel) throws Exception {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            if (cancel != null && cancel.get()) throw new Exception("İptal edildi");
            Thread.sleep(100);
        }
    }

    private static void syncClock(String resp) {
        try {
            int i = resp.toLowerCase(Locale.US).indexOf("\r\ndate:");
            if (i < 0) return;
            int e = resp.indexOf("\r\n", i + 2);
            String d = resp.substring(i + 7, e < 0 ? resp.length() : e).trim();
            SimpleDateFormat f = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US);
            Date dt = f.parse(d);
            if (dt != null) skewMs = dt.getTime() - System.currentTimeMillis();
        } catch (Exception ex) { }
    }

    private static byte[] synthOn(String host, int port, boolean tls, boolean newApi, String text, String voiceName, float rate,
                                  java.util.concurrent.atomic.AtomicBoolean cancel) throws Exception {
        V v = find(voiceName);
        if (v == null) throw new Exception("Bilinmeyen Edge sesi");
        String lang = v.id.substring(0, 5);
        String reqId = UUID.randomUUID().toString().replace("-", "");
        String path = newApi
                ? NEW_PATH + "?Ocp-Apim-Subscription-Key=" + TOKEN + "&ConnectionId=" + reqId + "&Sec-MS-GEC=" + gec() + "&Sec-MS-GEC-Version=1-" + CHROME_VER
                : OLD_PATH + "?TrustedClientToken=" + TOKEN + "&ConnectionId=" + reqId + "&Sec-MS-GEC=" + gec() + "&Sec-MS-GEC-Version=1-" + CHROME_VER;

        Socket plain = new Socket();
        Socket s = null;
        try {
            plain.connect(new InetSocketAddress(host, port), 10000);
            if (tls) {
                SSLSocket ss = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault()).createSocket(plain, host, port, true);
                ss.startHandshake();
                HostnameVerifier hv = HttpsURLConnection.getDefaultHostnameVerifier();
                if (!hv.verify(host, ss.getSession())) throw new Exception("Sunucu sertifikası doğrulanamadı");
                s = ss;
            } else s = plain;
            s.setSoTimeout(10000);
            InputStream in = new BufferedInputStream(s.getInputStream(), 16384);
            OutputStream out = s.getOutputStream();

            byte[] key = new byte[16];
            RND.nextBytes(key);
            String muid = UUID.randomUUID().toString().replace("-", "").toUpperCase(Locale.US);
            String req = "GET " + path + " HTTP/1.1\r\n"
                    + "Host: " + host + "\r\n"
                    + "Connection: Upgrade\r\n"
                    + "Upgrade: websocket\r\n"
                    + "Sec-WebSocket-Key: " + base64(key) + "\r\n"
                    + "Sec-WebSocket-Version: 13\r\n"
                    + "Pragma: no-cache\r\n"
                    + "Cache-Control: no-cache\r\n"
                    + "Origin: chrome-extension://jdiccldimpdaibmpdkjnbmckianbfold\r\n"
                    + "User-Agent: Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/"
                    + CHROME_VER.substring(0, CHROME_VER.indexOf('.')) + ".0.0.0 Safari/537.36 Edg/" + CHROME_VER + "\r\n"
                    + "Accept-Language: en-US,en;q=0.9\r\n"
                    + "Cookie: muid=" + muid + ";\r\n\r\n";
            out.write(req.getBytes("US-ASCII"));
            out.flush();
            String resp = readHeaders(in);
            if (!resp.startsWith("HTTP/1.1 101")) {
                String first = resp.length() > 0 ? resp.substring(0, Math.min(resp.indexOf('\r') < 0 ? resp.length() : resp.indexOf('\r'), 60)) : "";
                int code = 0;
                try { code = Integer.parseInt(first.split(" ")[1]); } catch (Exception ex) { }
                if (code == 403) syncClock(resp);
                throw new HttpEx(code, "Edge sesi bağlantısı reddedildi (" + first + ")");
            }

            String cfg = "X-Timestamp:" + stamp() + "\r\nContent-Type:application/json; charset=utf-8\r\nPath:speech.config\r\n\r\n"
                    + "{\"context\":{\"synthesis\":{\"audio\":{\"metadataoptions\":{\"sentenceBoundaryEnabled\":\"false\",\"wordBoundaryEnabled\":\"false\"},"
                    + "\"outputFormat\":\"audio-24khz-48kbitrate-mono-mp3\"}}}}\r\n";
            send(out, 1, cfg.getBytes("UTF-8"));
            int pct = Math.round((rate - 1f) * 100f);
            String ssml = "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='" + lang + "'>"
                    + "<voice name='" + v.id + "'><prosody pitch='+0Hz' rate='" + (pct >= 0 ? "+" : "") + pct + "%' volume='+0%'>"
                    + esc(text) + "</prosody></voice></speak>";
            String msg = "X-RequestId:" + reqId + "\r\nContent-Type:application/ssml+xml\r\nX-Timestamp:" + stamp() + "Z\r\nPath:ssml\r\n\r\n" + ssml;
            send(out, 1, msg.getBytes("UTF-8"));

            ByteArrayOutputStream audio = new ByteArrayOutputStream();
            ByteArrayOutputStream acc = new ByteArrayOutputStream();
            int curOp = 0;
            boolean done = false;
            long deadline = System.currentTimeMillis() + 45000;
            while (!done) {
                if (cancel != null && cancel.get()) throw new Exception("İptal edildi");
                if (System.currentTimeMillis() > deadline) throw new java.net.SocketTimeoutException("Edge sesi zaman aşımı");
                int b0 = in.read(), b1 = in.read();
                if (b0 < 0 || b1 < 0) throw new Exception("Bağlantı koptu");
                boolean fin = (b0 & 0x80) != 0;
                int op = b0 & 0x0f;
                long len = b1 & 0x7f;
                if (len == 126) { byte[] e = new byte[2]; readFully(in, e); len = ((e[0] & 0xff) << 8) | (e[1] & 0xff); }
                else if (len == 127) { byte[] e = new byte[8]; readFully(in, e); len = 0; for (int i = 0; i < 8; i++) len = (len << 8) | (e[i] & 0xff); }
                byte[] mask = null;
                if ((b1 & 0x80) != 0) { mask = new byte[4]; readFully(in, mask); }
                if (len > 8 * 1024 * 1024) throw new Exception("Beklenmeyen veri boyutu");
                byte[] pl = new byte[(int) len];
                readFully(in, pl);
                if (mask != null) for (int i = 0; i < pl.length; i++) pl[i] ^= mask[i & 3];
                if (op == 8) throw new Exception(audio.size() > 0 ? "Bağlantı erken kapandı" : "Edge sesi bağlantıyı kapattı");
                if (op == 9) { send(out, 10, pl); continue; }
                if (op == 10) continue;
                if (op == 1 || op == 2) { curOp = op; acc.reset(); }
                acc.write(pl, 0, pl.length);
                if (!fin) continue;
                byte[] m = acc.toByteArray();
                if (curOp == 1) {
                    if (new String(m, "UTF-8").contains("Path:turn.end")) done = true;
                } else if (m.length >= 2) {
                    int hl = ((m[0] & 0xff) << 8) | (m[1] & 0xff);
                    if (2 + hl <= m.length && new String(m, 2, hl, "UTF-8").contains("Path:audio") && m.length > 2 + hl)
                        audio.write(m, 2 + hl, m.length - 2 - hl);
                }
            }
            if (audio.size() < 200) throw new Exception("Edge sesi boş döndü");
            return audio.toByteArray();
        } finally {
            try { if (s != null) s.close(); } catch (Exception e) { }
            try { plain.close(); } catch (Exception e) { }
        }
    }
}
