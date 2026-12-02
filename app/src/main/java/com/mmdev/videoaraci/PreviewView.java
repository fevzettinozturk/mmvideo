package com.mmdev.videoaraci;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Önizleme ekranı. Kareler ARKA PLAN iş parçacığında çizilir (video çözme ağır olabilir),
 * ana iş parçacığı yalnız hazır kareyi ekrana basar. Sarma sırasında yalnız en son istek çizilir.
 */
class PreviewView extends View {
    double t;
    int rw = 640, rh = 360;
    String message = "Önizleme için ▶ düğmesine bas";

    private final Paint hint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint blit = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect src = new Rect(), dst = new Rect();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Object lock = new Object();

    private Renderer renderer;      // yalnız worker iş parçacığında kullanılır
    private Bitmap frame, work;     // frame: ekranda gösterilen, work: çizilmekte olan
    private boolean busy;
    private double pending = -1;
    private boolean logged;

    // ---- düzenleme modu (parmakla kaydır / büyüt)
    interface EditListener {
        void down(float nx, float ny);
        void drag(float dnx, float dny);
        void scale(float factor);
        void up();
    }
    boolean editMode;
    EditListener edit;
    RectF selBox;                              // seçili yazı/ikon çerçevesi (0..1 oranları)
    private final Paint selPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint editPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ScaleGestureDetector sgd;
    private float lx, ly;

    PreviewView(Context c) {
        super(c);
        setBackgroundColor(Color.BLACK);
        hint.setColor(0xFF94A3B8);
        hint.setTextSize(Ui.dp(c, 14));
        hint.setTextAlign(Paint.Align.CENTER);
        selPaint.setStyle(Paint.Style.STROKE);
        selPaint.setStrokeWidth(Ui.dp(c, 2));
        selPaint.setColor(0xFF22C55E);
        selPaint.setPathEffect(new android.graphics.DashPathEffect(new float[]{Ui.dp(c, 6), Ui.dp(c, 4)}, 0));
        editPaint.setStyle(Paint.Style.STROKE);
        editPaint.setStrokeWidth(Ui.dp(c, 3));
        editPaint.setColor(0xFF3B82F6);
        sgd = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                if (edit != null) edit.scale(d.getScaleFactor());
                return true;
            }
        });
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!editMode || edit == null || getWidth() == 0 || getHeight() == 0) return super.onTouchEvent(e);
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        sgd.onTouchEvent(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lx = e.getX(); ly = e.getY();
                edit.down(lx / getWidth(), ly / getHeight());
                break;
            case MotionEvent.ACTION_MOVE:
                if (e.getPointerCount() == 1 && !sgd.isInProgress()) {
                    float x = e.getX(), y = e.getY();
                    edit.drag((x - lx) / getWidth(), (y - ly) / getHeight());
                    lx = x; ly = y;
                }
                break;
            case MotionEvent.ACTION_POINTER_UP: {
                int keep = e.getActionIndex() == 0 ? 1 : 0;
                if (keep < e.getPointerCount()) { lx = e.getX(keep); ly = e.getY(keep); }
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                edit.up();
                break;
            default:
                break;
        }
        return true;
    }

    boolean hasRenderer() { return renderer != null; }

    void setSize(int w, int h) { rw = w; rh = h; requestLayout(); }

    /** Yeni renderer verir ve ilk kareyi ister. */
    void setRenderer(Renderer r) {
        clearRenderer();
        synchronized (lock) { renderer = r; frame = null; work = null; pending = -1; }
        request(0);
    }

    /** Eskisini (varsa) worker üzerinde güvenle serbest bırakır. */
    void clearRenderer() {
        final Renderer old;
        synchronized (lock) { old = renderer; renderer = null; pending = -1; frame = null; }
        if (old != null) {
            worker.execute(new Runnable() { public void run() { try { old.release(); } catch (Throwable e) { } } });
        }
        postInvalidate();
    }

    void shutdown() {
        clearRenderer();
        worker.shutdown();
    }

    /** Verilen andaki kareyi çizmesini ister (meşgulse en sonuncusu bekletilir). */
    void request(double time) {
        t = time;
        final Renderer r;
        synchronized (lock) {
            r = renderer;
            if (r == null) return;
            if (busy) { pending = time; return; }
            busy = true;
        }
        final double tt = time;
        worker.execute(new Runnable() { public void run() { renderLoop(r, tt); } });
    }

    private void renderLoop(Renderer r, double time) {
        while (true) {
            try {
                Bitmap w;
                synchronized (lock) { w = work; }
                if (w == null || w.getWidth() != r.W || w.getHeight() != r.H) w = Bitmap.createBitmap(r.W, r.H, Bitmap.Config.ARGB_8888);
                r.draw(new Canvas(w), time);
                synchronized (lock) {
                    if (renderer == r) { Bitmap old = frame; frame = w; work = old; }
                }
            } catch (Throwable e) {
                if (!logged) { logged = true; Util.log(null, "Önizleme çizim hatası: " + Util.stack(e)); }
            }
            postInvalidate();
            synchronized (lock) {
                if (pending >= 0 && renderer == r) { time = pending; pending = -1; continue; }
                busy = false;
                return;
            }
        }
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int h = (int) (w * (rh / (float) rw));
        int maxH = Ui.dp(getContext(), 420);
        if (h > maxH) { h = maxH; w = (int) (h * (rw / (float) rh)); }
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onDraw(Canvas c) {
        synchronized (lock) {
            if (frame == null || frame.isRecycled()) {
                c.drawText(message, getWidth() / 2f, getHeight() / 2f, hint);
                return;
            }
            src.set(0, 0, frame.getWidth(), frame.getHeight());
            dst.set(0, 0, getWidth(), getHeight());
            c.drawBitmap(frame, src, dst, blit);
        }
        if (editMode) {
            c.drawRect(0, 0, getWidth(), getHeight(), editPaint);
            RectF b = selBox;
            if (b != null) c.drawRect(b.left * getWidth(), b.top * getHeight(), b.right * getWidth(), b.bottom * getHeight(), selPaint);
        }
    }
}
