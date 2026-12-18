package br.com.painel;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Botao redondo com icone desenhado (anterior, proxima, tocar, pausar). */
class IconButton extends View {
    static final int PREV = 0, NEXT = 1, PLAY = 2, PAUSE = 3;
    private int type;
    private int bg = 0xFF142033;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rf = new RectF();

    IconButton(Context c, int type) {
        super(c);
        this.type = type;
        setClickable(true);
    }

    void setType(int t) {
        if (t != type) {
            type = t;
            invalidate();
        }
    }

    void setBg(int c) {
        bg = c;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas cv) {
        float w = getWidth(), h = getHeight(), s = Math.min(w, h) / 2f, cx = w / 2f, cy = h / 2f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(bg);
        cv.drawCircle(cx, cy, s - 1, p);
        p.setColor(Color.WHITE);
        path.reset();
        switch (type) {
            case PLAY:
                path.moveTo(cx - 0.3f * s, cy - 0.5f * s);
                path.lineTo(cx - 0.3f * s, cy + 0.5f * s);
                path.lineTo(cx + 0.55f * s, cy);
                path.close();
                cv.drawPath(path, p);
                break;
            case PAUSE:
                rf.set(cx - 0.45f * s, cy - 0.45f * s, cx - 0.12f * s, cy + 0.45f * s);
                cv.drawRect(rf, p);
                rf.set(cx + 0.12f * s, cy - 0.45f * s, cx + 0.45f * s, cy + 0.45f * s);
                cv.drawRect(rf, p);
                break;
            case NEXT:
                path.moveTo(cx - 0.45f * s, cy - 0.42f * s);
                path.lineTo(cx - 0.45f * s, cy + 0.42f * s);
                path.lineTo(cx + 0.25f * s, cy);
                path.close();
                cv.drawPath(path, p);
                rf.set(cx + 0.3f * s, cy - 0.42f * s, cx + 0.46f * s, cy + 0.42f * s);
                cv.drawRect(rf, p);
                break;
            default:
                path.moveTo(cx + 0.45f * s, cy - 0.42f * s);
                path.lineTo(cx + 0.45f * s, cy + 0.42f * s);
                path.lineTo(cx - 0.25f * s, cy);
                path.close();
                cv.drawPath(path, p);
                rf.set(cx - 0.46f * s, cy - 0.42f * s, cx - 0.3f * s, cy + 0.42f * s);
                cv.drawRect(rf, p);
        }
    }
}
