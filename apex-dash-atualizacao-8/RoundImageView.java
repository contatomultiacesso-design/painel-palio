package br.com.painel;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.widget.ImageView;

/** Imagem com cantos arredondados e um disco de reserva quando nao ha capa. */
class RoundImageView extends ImageView {
    private final Path clip = new Path();
    private final RectF r = new RectF();
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float radius;
    private int accent = 0xFF2F7BFF;

    RoundImageView(Context c, float radiusPx) {
        super(c);
        radius = radiusPx;
        setScaleType(ScaleType.CENTER_CROP);
    }

    void setAccent(int a) {
        accent = a;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        r.set(0, 0, getWidth(), getHeight());
        clip.reset();
        clip.addRoundRect(r, radius, radius, Path.Direction.CW);
        c.save();
        c.clipPath(clip);
        if (getDrawable() == null) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF142033);
            c.drawRect(r, p);
            p.setColor(accent);
            p.setAlpha(60);
            c.drawCircle(r.centerX(), r.centerY(), r.width() * 0.32f, p);
            p.setAlpha(255);
            c.drawCircle(r.centerX(), r.centerY(), r.width() * 0.09f, p);
        } else {
            super.onDraw(c);
        }
        c.restore();
    }
}
