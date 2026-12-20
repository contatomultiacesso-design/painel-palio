package br.com.painel;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;

/** Desenha uma placa Mercosul (padrao branca ou preta de colecionador) em um bitmap. */
final class PlateArt {
    private PlateArt() {
    }

    static Bitmap render(String text, boolean dark, int w) {
        int h = Math.round(w / 3.08f);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float r = h * 0.1f;
        int body = dark ? 0xFF121212 : 0xFFF5F5F5;
        int ink = dark ? 0xFFD9D9D9 : 0xFF161616;
        p.setColor(body);
        c.drawRoundRect(0, 0, w, h, r, r, p);
        if (!dark) {
            c.save();
            c.clipRect(0, 0, w, h * 0.27f);
            p.setColor(0xFF1A3A8F);
            c.drawRoundRect(0, 0, w, h, r, r, p);
            c.restore();
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(h * 0.035f);
        p.setColor(dark ? 0xFF6A6A6A : 0xFF50555F);
        c.drawRoundRect(h * 0.02f, h * 0.02f, w - h * 0.02f, h - h * 0.02f, r, r, p);
        p.setStyle(Paint.Style.FILL);
        p.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        // "BRASIL"
        p.setColor(dark ? 0xFFAAAAAA : Color.WHITE);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(h * 0.19f);
        p.setLetterSpacing(0.12f);
        c.drawText("BRASIL", w / 2f, h * 0.2f, p);
        p.setLetterSpacing(0f);
        // bandeirinha
        float fx = w - h * 0.5f, fy = h * 0.05f, fw = h * 0.36f, fh = h * 0.17f;
        p.setColor(0xFF1E9B3C);
        c.drawRect(fx, fy, fx + fw, fy + fh, p);
        p.setColor(0xFFF5D100);
        Path d = new Path();
        d.moveTo(fx + fw / 2f, fy + fh * 0.12f);
        d.lineTo(fx + fw * 0.88f, fy + fh / 2f);
        d.lineTo(fx + fw / 2f, fy + fh * 0.88f);
        d.lineTo(fx + fw * 0.12f, fy + fh / 2f);
        d.close();
        c.drawPath(d, p);
        p.setColor(0xFF1A3A8F);
        c.drawCircle(fx + fw / 2f, fy + fh / 2f, fh * 0.2f, p);
        // emblema (esquerda)
        p.setColor(dark ? 0xFF999999 : Color.WHITE);
        c.drawCircle(h * 0.3f, h * 0.135f, h * 0.075f, p);
        // caracteres
        String t = text == null ? "" : text;
        p.setColor(ink);
        float size = h * 0.66f;
        p.setTextSize(size);
        p.setLetterSpacing(0.04f);
        while (size > 8f && p.measureText(t) > w * 0.86f) {
            size -= 2f;
            p.setTextSize(size);
        }
        c.drawText(t, w / 2f, h * 0.9f, p);
        return b;
    }
}
