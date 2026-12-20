package br.com.painel;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/** Barra de progresso da musica, arrastavel, com visual proprio. */
class SeekView extends View {
    interface Listener {
        void onSeek(float fraction);
        void onDrag(float fraction);
    }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private float progress;
    private boolean dragging;
    private int accent = 0xFF2F7BFF;
    Listener listener;

    SeekView(Context c) {
        super(c);
    }

    void setAccent(int a) {
        accent = a;
        invalidate();
    }

    boolean isDragging() {
        return dragging;
    }

    void setProgress(float f) {
        if (dragging) return;
        progress = Math.max(0f, Math.min(1f, f));
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float d = getResources().getDisplayMetrics().density;
        float h = 6 * d, cy = getHeight() / 2f, pad = 10 * d;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF22304A);
        r.set(pad, cy - h / 2, getWidth() - pad, cy + h / 2);
        c.drawRoundRect(r, h / 2, h / 2, p);
        float x = pad + (getWidth() - 2 * pad) * progress;
        p.setColor(accent);
        r.set(pad, cy - h / 2, x, cy + h / 2);
        c.drawRoundRect(r, h / 2, h / 2, p);
        p.setColor(0xFFFFFFFF);
        c.drawCircle(x, cy, (dragging ? 11 : 8) * d, p);
        p.setColor(accent);
        c.drawCircle(x, cy, (dragging ? 5 : 3.5f) * d, p);
    }

    private float fracAt(float x) {
        float pad = 10 * getResources().getDisplayMetrics().density;
        return Math.max(0f, Math.min(1f, (x - pad) / Math.max(1f, getWidth() - 2 * pad)));
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragging = true;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                progress = fracAt(e.getX());
                if (listener != null) listener.onDrag(progress);
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                progress = fracAt(e.getX());
                if (listener != null) listener.onDrag(progress);
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                progress = fracAt(e.getX());
                dragging = false;
                if (listener != null) listener.onSeek(progress);
                invalidate();
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }
}
