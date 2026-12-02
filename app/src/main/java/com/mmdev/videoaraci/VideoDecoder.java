package com.mmdev.videoaraci;

import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;

import java.nio.ByteBuffer;

/**
 * Video klibi ardışık olarak çözer (MediaCodec) ve istenen zamandaki kareyi verir.
 * MediaMetadataRetriever bazı telefonlarda ilk kareden sonrasını vermediği için bu kullanılır.
 */
class VideoDecoder {
    private MediaExtractor ex;
    private MediaCodec codec;
    private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
    private final int maxSide;
    private int rot;
    long durUs;
    private long lastPtsUs = -1;
    private boolean inDone;
    private Bitmap last;
    private int[] px;
    private int pxW, pxH;

    VideoDecoder(String path, int maxSide) throws Exception {
        this.maxSide = maxSide;
        ex = new MediaExtractor();
        try {
            ex.setDataSource(path);
            int track = -1;
            MediaFormat fmt = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String m = f.getString(MediaFormat.KEY_MIME);
                if (m != null && m.startsWith("video/")) { track = i; fmt = f; break; }
            }
            if (track < 0) throw new Exception("Video parçası yok");
            ex.selectTrack(track);
            rot = fmt.containsKey("rotation-degrees") ? fmt.getInteger("rotation-degrees") : 0;
            durUs = fmt.containsKey(MediaFormat.KEY_DURATION) ? fmt.getLong(MediaFormat.KEY_DURATION) : 0;
            fmt.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
            codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
            codec.configure(fmt, null, null, 0);
            codec.start();
        } catch (Exception e) {
            release();
            throw e;
        }
    }

    private void restart() { seekTo(0); }

    /** Hedefin önündeki anahtar kareye atlar; oradan hedefe kadar ilerletilir. */
    private void seekTo(long us) {
        ex.seekTo(us, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
        codec.flush();
        inDone = false;
        lastPtsUs = -1;
    }

    /** tSec: klip başından itibaren süre (klip bitince başa sarılır). */
    Bitmap frameAt(double tSec) throws Exception {
        long target = (long) (tSec * 1000000.0);
        if (durUs > 0) target = target % durUs;
        if (lastPtsUs >= 0 && (target < lastPtsUs - 150000 || target > lastPtsUs + 1500000)) seekTo(target);
        if (last != null && lastPtsUs >= target) return last;
        int idle = 0;
        while (true) {
            if (!inDone) {
                int ii = codec.dequeueInputBuffer(0);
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
            if (oi >= 0) {
                idle = 0;
                long pts = info.presentationTimeUs;
                boolean eos = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                boolean want = info.size > 0 && (pts >= target || eos);
                if (want) {
                    Image img = codec.getOutputImage(oi);
                    if (img == null) { codec.releaseOutputBuffer(oi, false); throw new Exception("Kare alınamadı (Image yok)"); }
                    try { convert(img); } finally { img.close(); }
                    lastPtsUs = pts;
                }
                codec.releaseOutputBuffer(oi, false);
                if (want) return last;
                if (eos) {          // klip hedefe varmadan bitti: başa sar, son kareyi ver
                    restart();
                    if (last != null) return last;
                }
            } else if (oi == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (++idle > 400) throw new Exception("Video çözücü yanıt vermedi");
            }
        }
    }

    private void convert(Image img) {
        Rect crop = img.getCropRect();
        int cw = crop.width(), ch = crop.height();
        float sc = Math.min(1f, (float) maxSide / Math.max(cw, ch));
        int ow = Math.max(2, ((int) (cw * sc)) & ~1), oh = Math.max(2, ((int) (ch * sc)) & ~1);
        if (px == null || pxW != ow || pxH != oh) { px = new int[ow * oh]; pxW = ow; pxH = oh; }
        Image.Plane[] p = img.getPlanes();
        yuvToArgb(p[0].getBuffer(), p[1].getBuffer(), p[2].getBuffer(),
                p[0].getRowStride(), p[0].getPixelStride(),
                p[1].getRowStride(), p[1].getPixelStride(),
                p[2].getRowStride(), p[2].getPixelStride(),
                crop.left, crop.top, cw, ch, ow, oh, px);
        Bitmap b = Bitmap.createBitmap(px, ow, oh, Bitmap.Config.ARGB_8888);
        if (rot != 0) {
            Matrix m = new Matrix();
            m.postRotate(rot);
            Bitmap r = Bitmap.createBitmap(b, 0, 0, ow, oh, m, true);
            if (r != b) { b.recycle(); b = r; }
        }
        Bitmap old = last;
        last = b;
        if (old != null) old.recycle();
    }

    /** YUV420 (planar ya da yarı-planar, adım değerleriyle) → ARGB, en yakın komşu ile küçültme. */
    static void yuvToArgb(ByteBuffer yb, ByteBuffer ub, ByteBuffer vb,
                          int yRow, int yPix, int uRow, int uPix, int vRow, int vPix,
                          int left, int top, int cw, int ch, int ow, int oh, int[] out) {
        for (int y = 0; y < oh; y++) {
            int sy = top + (int) ((long) y * ch / oh);
            int yBase = sy * yRow, uBase = (sy >> 1) * uRow, vBase = (sy >> 1) * vRow;
            int o = y * ow;
            for (int x = 0; x < ow; x++) {
                int sx = left + (int) ((long) x * cw / ow);
                int Y = (yb.get(yBase + sx * yPix) & 255) - 16;
                if (Y < 0) Y = 0;
                int U = (ub.get(uBase + (sx >> 1) * uPix) & 255) - 128;
                int V = (vb.get(vBase + (sx >> 1) * vPix) & 255) - 128;
                int c = 298 * Y + 128;
                int r = (c + 409 * V) >> 8;
                int g = (c - 100 * U - 208 * V) >> 8;
                int b = (c + 516 * U) >> 8;
                if (r < 0) r = 0; else if (r > 255) r = 255;
                if (g < 0) g = 0; else if (g > 255) g = 255;
                if (b < 0) b = 0; else if (b > 255) b = 255;
                out[o + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
    }

    void release() {
        try { if (codec != null) { codec.stop(); } } catch (Throwable e) { }
        try { if (codec != null) { codec.release(); } } catch (Throwable e) { }
        try { if (ex != null) ex.release(); } catch (Throwable e) { }
        if (last != null) { last.recycle(); last = null; }
        codec = null; ex = null;
    }
}
