package com.mmdev.videoaraci;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;

import java.io.File;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

/** Ses çözme (mp3/m4a/wav → 44.1 kHz mono PCM), karıştırma ve AAC kodlama. */
class AudioUtil {
    static final int SR = 44100;

    static class ShortList {
        short[] a = new short[1 << 16];
        int n;
        void add(short v) {
            if (n == a.length) a = java.util.Arrays.copyOf(a, n * 2);
            a[n++] = v;
        }
        short[] toArray() { return java.util.Arrays.copyOf(a, n); }
    }

    static class Aac {
        MediaFormat format;
        ArrayList<byte[]> data = new ArrayList<byte[]>();
        ArrayList<MediaCodec.BufferInfo> infos = new ArrayList<MediaCodec.BufferInfo>();
    }

    /** maxSamples: 44.1k cinsinden üst sınır (<=0 sınırsız). */
    static short[] decode(String path, int maxSamples) throws Exception {
        if (isWav(path)) return decodeWav(path, maxSamples);
        MediaExtractor ex = new MediaExtractor();
        MediaCodec codec = null;
        try {
            ex.setDataSource(path);
            int track = -1;
            MediaFormat fmt = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) { track = i; fmt = f; break; }
            }
            if (track < 0) throw new Exception("Ses parçası bulunamadı");
            ex.selectTrack(track);
            codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
            codec.configure(fmt, null, null, 0);
            codec.start();

            int ch = fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT) ? fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 2;
            int rate = fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE) ? fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) : SR;
            boolean isFloat = false;
            ShortList out = new ShortList();
            int srcMax = maxSamples > 0 ? (int) ((long) maxSamples * rate / SR) + 16 : Integer.MAX_VALUE;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inDone = false, outDone = false;
            while (!outDone && out.n < srcMax) {
                if (!inDone) {
                    int ii = codec.dequeueInputBuffer(10000);
                    if (ii >= 0) {
                        ByteBuffer ib = codec.getInputBuffer(ii);
                        int sz = ex.readSampleData(ib, 0);
                        if (sz < 0) {
                            codec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inDone = true;
                        } else {
                            codec.queueInputBuffer(ii, 0, sz, ex.getSampleTime(), 0);
                            ex.advance();
                        }
                    }
                }
                int oi = codec.dequeueOutputBuffer(info, 10000);
                if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat of = codec.getOutputFormat();
                    if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) ch = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) rate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    isFloat = of.containsKey("pcm-encoding") && of.getInteger("pcm-encoding") == 4;
                } else if (oi >= 0) {
                    ByteBuffer ob = codec.getOutputBuffer(oi);
                    ob.position(info.offset);
                    ob.limit(info.offset + info.size);
                    ob.order(ByteOrder.nativeOrder());
                    if (isFloat) {
                        java.nio.FloatBuffer fb = ob.asFloatBuffer();
                        while (fb.remaining() >= ch) {
                            float sum = 0;
                            for (int c = 0; c < ch; c++) sum += fb.get();
                            float v = sum / ch;
                            out.add((short) Math.max(-32768, Math.min(32767, (int) (v * 32767f))));
                        }
                    } else {
                        java.nio.ShortBuffer sb = ob.asShortBuffer();
                        while (sb.remaining() >= ch) {
                            int sum = 0;
                            for (int c = 0; c < ch; c++) sum += sb.get();
                            out.add((short) (sum / ch));
                        }
                    }
                    codec.releaseOutputBuffer(oi, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true;
                }
            }
            short[] mono = out.toArray();
            return limit(resample(mono, rate), maxSamples);
        } finally {
            try { if (codec != null) { codec.stop(); codec.release(); } } catch (Exception e) { }
            ex.release();
        }
    }

    private static short[] limit(short[] a, int max) {
        if (max > 0 && a.length > max) return java.util.Arrays.copyOf(a, max);
        return a;
    }

    static short[] resample(short[] a, int rate) {
        if (rate == SR || a.length == 0) return a;
        int n = (int) ((long) a.length * SR / rate);
        short[] o = new short[n];
        double step = (double) rate / SR;
        for (int i = 0; i < n; i++) {
            double p = i * step;
            int i0 = (int) p;
            int i1 = Math.min(a.length - 1, i0 + 1);
            double f = p - i0;
            o[i] = (short) (a[Math.min(i0, a.length - 1)] * (1 - f) + a[i1] * f);
        }
        return o;
    }

    static boolean isWav(String path) {
        try {
            RandomAccessFile f = new RandomAccessFile(path, "r");
            try {
                byte[] h = new byte[12];
                f.readFully(h);
                return h[0] == 'R' && h[1] == 'I' && h[2] == 'F' && h[3] == 'F' && h[8] == 'W' && h[9] == 'A' && h[10] == 'V' && h[11] == 'E';
            } finally { f.close(); }
        } catch (Exception e) { return false; }
    }

    private static int le32(byte[] b, int o) { return (b[o] & 255) | (b[o + 1] & 255) << 8 | (b[o + 2] & 255) << 16 | (b[o + 3] & 255) << 24; }
    private static int le16(byte[] b, int o) { return (b[o] & 255) | (b[o + 1] & 255) << 8; }

    static short[] decodeWav(String path, int maxSamples) throws Exception {
        RandomAccessFile f = new RandomAccessFile(path, "r");
        try {
            byte[] hdr = new byte[12];
            f.readFully(hdr);
            int ch = 1, rate = SR, bits = 16, fmtTag = 1;
            long dataPos = -1, dataLen = 0;
            byte[] ck = new byte[8];
            while (f.getFilePointer() + 8 <= f.length()) {
                f.readFully(ck);
                long len = le32(ck, 4) & 0xFFFFFFFFL;
                String id = new String(ck, 0, 4, "US-ASCII");
                if (id.equals("fmt ")) {
                    byte[] fm = new byte[(int) Math.min(len, 40)];
                    f.readFully(fm);
                    fmtTag = le16(fm, 0); ch = Math.max(1, le16(fm, 2)); rate = le32(fm, 4); bits = le16(fm, 14);
                    long rest = len - fm.length;
                    if (rest > 0) f.seek(f.getFilePointer() + rest);
                } else if (id.equals("data")) {
                    dataPos = f.getFilePointer();
                    long remain = f.length() - dataPos;
                    dataLen = (len == 0 || len > remain) ? remain : len;
                    break;
                } else {
                    f.seek(f.getFilePointer() + len + (len & 1));
                }
            }
            if (dataPos < 0) throw new Exception("WAV veri bölümü yok");
            if (bits != 16 || (fmtTag != 1 && fmtTag != 0xFFFE)) throw new Exception("Desteklenmeyen WAV biçimi (" + bits + " bit)");
            int frames = (int) (dataLen / (2L * ch));
            if (maxSamples > 0) frames = (int) Math.min(frames, (long) maxSamples * rate / SR + 16);
            byte[] raw = new byte[frames * 2 * ch];
            f.seek(dataPos);
            f.readFully(raw);
            short[] mono = new short[frames];
            for (int i = 0; i < frames; i++) {
                int sum = 0;
                for (int c = 0; c < ch; c++) {
                    int o = (i * ch + c) * 2;
                    sum += (short) ((raw[o] & 255) | (raw[o + 1] << 8));
                }
                mono[i] = (short) (sum / ch);
            }
            return limit(resample(mono, rate), maxSamples);
        } finally { f.close(); }
    }

    /** Telefon sesini yazan MediaRecorder'dan gelen m4a için süre okumak gerekirse. */
    static double seconds(short[] pcm) { return pcm == null ? 0 : (double) pcm.length / SR; }

    // ---------------------------------------------------------------- AAC kodlama
    static Aac encodeAac(short[] pcm, AtomicBoolean cancel) throws Exception {
        MediaFormat fmt = MediaFormat.createAudioFormat("audio/mp4a-latm", SR, 1);
        fmt.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        fmt.setInteger(MediaFormat.KEY_BIT_RATE, 96000);
        fmt.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384);
        MediaCodec enc = MediaCodec.createEncoderByType("audio/mp4a-latm");
        enc.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        enc.start();
        Aac res = new Aac();
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        int pos = 0;
        boolean inDone = false, outDone = false;
        try {
            while (!outDone) {
                if (cancel != null && cancel.get()) throw new InterruptedException("iptal");
                if (!inDone) {
                    int ii = enc.dequeueInputBuffer(10000);
                    if (ii >= 0) {
                        ByteBuffer ib = enc.getInputBuffer(ii);
                        ib.clear();
                        int cap = ib.capacity() / 2;
                        int cnt = Math.min(cap, pcm.length - pos);
                        long pts = (long) pos * 1000000L / SR;
                        if (cnt <= 0) {
                            enc.queueInputBuffer(ii, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inDone = true;
                        } else {
                            ib.order(ByteOrder.nativeOrder());
                            ib.asShortBuffer().put(pcm, pos, cnt);
                            enc.queueInputBuffer(ii, 0, cnt * 2, pts, 0);
                            pos += cnt;
                        }
                    }
                }
                int oi = enc.dequeueOutputBuffer(info, 10000);
                if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    res.format = enc.getOutputFormat();
                } else if (oi >= 0) {
                    ByteBuffer ob = enc.getOutputBuffer(oi);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && info.size > 0) {
                        byte[] b = new byte[info.size];
                        ob.position(info.offset);
                        ob.limit(info.offset + info.size);
                        ob.get(b);
                        MediaCodec.BufferInfo bi = new MediaCodec.BufferInfo();
                        bi.set(0, info.size, info.presentationTimeUs, info.flags & ~MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        res.data.add(b);
                        res.infos.add(bi);
                    }
                    enc.releaseOutputBuffer(oi, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true;
                }
            }
        } finally {
            try { enc.stop(); } catch (Exception e) { }
            enc.release();
        }
        if (res.format == null) throw new Exception("AAC biçimi alınamadı");
        return res;
    }

    // ---------------------------------------------------------------- karıştırma
    /** Sahne seslerini ve müziği tek parçada birleştirir. */
    static short[] mix(java.util.List<Scene> sc, Lay[] lay, double total, short[] music, float musicVol, boolean duck) {
        int n = (int) Math.ceil(total * SR) + SR / 4;
        int[] acc = new int[n];
        for (int k = 0; k < sc.size(); k++) {
            short[] p = sc.get(k).pcm;
            if (p == null) continue;
            int off = (int) Math.round((lay[k].start + lay[k].lead) * SR);
            for (int i = 0; i < p.length && off + i < n; i++) if (off + i >= 0) acc[off + i] += p[i];
        }
        if (music != null && music.length > 0) {
            int fade = (int) (1.5 * SR);
            int endAt = (int) Math.round(total * SR);
            // konuşma varken müziği kıs (ducking): 10 ms bloklarla ses var mı bak, yumuşakça alçalt/yükselt
            final int BL = SR / 100;
            float[] env = null;
            if (duck) {
                int nb = n / BL + 2;
                env = new float[nb];
                boolean[] speech = new boolean[nb];
                for (int b = 0; b < nb; b++) {
                    int from = b * BL, to = Math.min(n, from + BL), pk = 0;
                    for (int i = from; i < to; i++) { int v = Math.abs(acc[i]); if (v > pk) pk = v; }
                    speech[b] = pk > 1500;
                }
                float cur = 1f;
                int hang = 0;
                for (int b = 0; b < nb; b++) {
                    // 80 ms ileriye bak: konuşma başlamadan müzik alçalmaya başlasın
                    boolean sp = speech[b] || (b + 8 < nb && speech[b + 8]);
                    if (sp) hang = 30; else if (hang > 0) hang--;
                    float target = hang > 0 ? 0.3f : 1f;
                    cur += (target - cur) * (target < cur ? 0.25f : 0.03f);
                    env[b] = cur;
                }
            }
            for (int i = 0; i < n; i++) {
                float g = musicVol;
                if (env != null) {
                    int b = i / BL;
                    float fr = (i % BL) / (float) BL;
                    g *= env[b] + (env[b + 1] - env[b]) * fr;
                }
                int fromEnd = endAt - i;
                if (fromEnd < fade) g *= Math.max(0f, fromEnd / (float) fade);
                if (i < SR / 4) g *= i / (float) (SR / 4);
                acc[i] += (int) (music[i % music.length] * g);
            }
        }
        short[] o = new short[n];
        for (int i = 0; i < n; i++) o[i] = (short) Math.max(-32768, Math.min(32767, acc[i]));
        return o;
    }

    static File dummy() { return null; }
}
