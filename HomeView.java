package br.com.painel;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import java.util.Locale;

/** Tela inicial desenhada em um unico View (leve para centrais com pouca RAM). */
class HomeView extends View {

    interface Listener {
        void onShortcut(int index, boolean longPress);
        void onApps();
        void onSettings();
        void onGps();
        void onMusic();
        void onPlayPause();
        void onNext();
        void onPrev();
    }

    static final int SLOTS = 5;
    private static final int MUTED = 0xFF8091A8;
    private static final int TRACK = 0xFF1C2A40;
    private static final String[] CARD = {"N", "NE", "L", "SE", "S", "SO", "O", "NO"};

    Listener listener;
    String clock = "--:--", date = "", gpsText = "GPS desligado", carName = "";
    boolean gpsOn, hasAlt;
    int speed, maxSpeed, avgSpeed, ramFree, alt, heading = -1;
    float tripKm;
    String nowTitle = "M\u00fasica", nowArtist = "";
    boolean nowPlaying;
    float nowProgress;
    Bitmap nowArt;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bg = new Paint();
    private final Path path = new Path();
    private final RectF rf = new RectF();
    private final Typeface bold = Typeface.create("sans-serif-condensed", Typeface.BOLD);
    private final Typeface norm = Typeface.create("sans-serif-condensed", Typeface.NORMAL);
    private final Handler handler = new Handler();
    private final RectF[] slotRect = new RectF[SLOTS + 1];
    private final RectF gpsRect = new RectF();
    private final RectF setRect = new RectF();
    private final RectF miniRect = new RectF(), playRect = new RectF(), prevRect = new RectF(), nextRect = new RectF();
    private final String[] labels = new String[SLOTS];
    private final Drawable[] icons = new Drawable[SLOTS];
    private Bitmap car;
    private int theme;
    private int accent = Theme.ACCENT[0];
    private float u = 1f, ox, oy, enter = 1f, downX, downY;
    private boolean longFired;
    private Canvas cv;
    private Shader glow, line;

    private final Runnable longPress = new Runnable() {
        @Override
        public void run() {
            int i = hitSlot(downX, downY);
            if (i >= 0 && i < SLOTS && listener != null) {
                longFired = true;
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                listener.onShortcut(i, true);
            }
        }
    };

    HomeView(Context c) {
        super(c);
        for (int i = 0; i < slotRect.length; i++) slotRect[i] = new RectF();
        p.setFilterBitmap(true);
    }

    // ---------- dados ----------
    void setTheme(int t) {
        theme = Math.abs(t) % Theme.NAMES.length;
        accent = Theme.ACCENT[theme];
        buildShaders();
        invalidate();
    }

    void setCar(Bitmap b, String name) {
        car = b;
        carName = name;
        invalidate();
    }

    void setShortcut(int i, String label, Drawable icon) {
        labels[i] = label;
        icons[i] = icon;
        invalidate();
    }

    void startEnter() {
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(900);
        a.setInterpolator(new DecelerateInterpolator());
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator va) {
                enter = (Float) va.getAnimatedValue();
                invalidate();
            }
        });
        a.start();
    }

    // ---------- layout ----------
    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        u = Math.min(w / 178f, h / 100f);
        ox = (w - 178f * u) / 2f;
        oy = (h - 100f * u) / 2f;
        buildShaders();
    }

    private float X(float v) {
        return ox + v * u;
    }

    private float Y(float v) {
        return oy + v * u;
    }

    private void buildShaders() {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        bg.setShader(new RadialGradient(w / 2f, h * 0.48f, Math.max(w, h) * 0.75f,
                Theme.BG_CENTER[theme], Theme.BG_EDGE[theme], Shader.TileMode.CLAMP));
        int clear = accent & 0x00FFFFFF;
        glow = new RadialGradient(X(89), Y(52), 38 * u, clear | 0x66000000, clear, Shader.TileMode.CLAMP);
        line = new LinearGradient(X(55), 0, X(123), 0, new int[]{clear, accent, clear}, null, Shader.TileMode.CLAMP);
    }

    // ---------- desenho ----------
    @Override
    protected void onDraw(Canvas c) {
        cv = c;
        c.drawRect(0, 0, getWidth(), getHeight(), bg);
        drawCar();
        drawPanels();
        drawTop();
        drawShortcuts();
        drawMini();
    }

    private void txt(String s, float vx, float vy, float size, int color, Paint.Align al, Typeface tf) {
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        p.setColor(color);
        p.setTextAlign(al);
        p.setTypeface(tf);
        p.setTextSize(size * u);
        cv.drawText(s, X(vx), Y(vy), p);
    }

    private void drawCar() {
        p.setStyle(Paint.Style.FILL);
        p.setShader(glow);
        cv.drawCircle(X(89), Y(52), 38 * u, p);
        p.setShader(line);
        cv.drawRect(X(55), Y(70.8f), X(123), Y(71.6f), p);
        p.setShader(null);
        if (car != null) {
            float wv = 76 * u;
            float hv = wv * car.getHeight() / car.getWidth();
            float cx = X(89) + (1f - enter) * (-8 * u);
            float bottom = Y(70.5f);
            rf.set(cx - wv / 2, bottom - hv, cx + wv / 2, bottom);
            p.setColor(Color.WHITE);
            p.setAlpha((int) (255 * enter));
            cv.drawBitmap(car, null, rf, p);
            p.setAlpha(255);
        }
        txt(carName, 89, 74.3f, 2.4f, MUTED, Paint.Align.CENTER, norm);
    }

    private void drawPanels() {
        // velocidade (esquerda)
        path.reset();
        path.moveTo(X(3), Y(26));
        path.lineTo(X(52), Y(26));
        path.lineTo(X(47), Y(68));
        path.lineTo(X(3), Y(68));
        path.close();
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        p.setColor(0x14FFFFFF);
        cv.drawPath(path, p);
        p.setColor(accent);
        cv.drawRect(X(3), Y(26), X(3.8f), Y(68), p);
        txt("VELOCIDADE", 8, 33, 2.1f, MUTED, Paint.Align.LEFT, norm);
        String s = String.valueOf(speed);
        txt(s, 8, 53, 22, Color.WHITE, Paint.Align.LEFT, bold);
        float wv = p.measureText(s) / u;
        txt("km/h", 8 + wv + 2, 53, 4.5f, MUTED, Paint.Align.LEFT, norm);
        int filled = Math.min(24, Math.round(speed / 180f * 24));
        for (int i = 0; i < 24; i++) {
            p.setColor(i < filled ? accent : TRACK);
            rf.set(X(8 + i * 1.75f), Y(60), X(8 + i * 1.75f + 1.35f), Y(62.5f));
            cv.drawRoundRect(rf, 0.3f * u, 0.3f * u, p);
        }

        // viagem (direita)
        path.reset();
        path.moveTo(X(131), Y(26));
        path.lineTo(X(175), Y(26));
        path.lineTo(X(175), Y(68));
        path.lineTo(X(126), Y(68));
        path.close();
        p.setColor(0x14FFFFFF);
        cv.drawPath(path, p);
        p.setColor(accent);
        cv.drawRect(X(174.2f), Y(26), X(175), Y(68), p);
        txt("DIST\u00c2NCIA DA VIAGEM", 170, 33, 2.1f, MUTED, Paint.Align.RIGHT, norm);
        valueUnit(String.format(Locale.US, "%.1f", tripKm).replace('.', ','), "km", 170, 44);
        txt("VELOCIDADE M\u00c1XIMA", 170, 53, 2.1f, MUTED, Paint.Align.RIGHT, norm);
        valueUnit(String.valueOf(maxSpeed), "km/h", 170, 63);
    }

    private void valueUnit(String value, String unit, float rightX, float baseY) {
        txt(unit, rightX, baseY, 3.6f, MUTED, Paint.Align.RIGHT, norm);
        float uw = p.measureText(unit) / u;
        txt(value, rightX - uw - 1.5f, baseY, 9.5f, Color.WHITE, Paint.Align.RIGHT, bold);
    }

    private void drawTop() {
        gauge(36, 9, 5, ramFree / 100f, ramFree + "%", "RAM LIVRE");
        gauge(49, 9, 5, hasAlt ? Math.min(1f, Math.max(0, alt) / 500f) : 0f, hasAlt ? String.valueOf(alt) : "-", "ALTITUDE");
        boolean hd = heading >= 0;
        gauge(129, 9, 5, hd ? heading / 360f : 0f, hd ? CARD[Math.round(heading / 45f) % 8] : "-", "RUMO");
        gauge(142, 9, 5, Math.min(1f, avgSpeed / 120f), avgSpeed > 0 ? String.valueOf(avgSpeed) : "-", "M\u00c9DIA");

        txt(clock, 89, 12.5f, 10.5f, Color.WHITE, Paint.Align.CENTER, bold);
        txt(date, 89, 18.5f, 2.8f, MUTED, Paint.Align.CENTER, norm);

        gpsRect.set(X(3), Y(3), X(27), Y(12));
        button(3, 3, 27, 12, gpsOn ? "Desativar GPS" : "Ativar GPS", false);
        txt(gpsText, 3, 16, 2.1f, MUTED, Paint.Align.LEFT, norm);

        setRect.set(X(152), Y(3), X(175), Y(12));
        button(152, 3, 175, 12, "Ajustes", false);
    }

    private void button(float l, float t, float r, float b, String label, boolean filled) {
        rf.set(X(l), Y(t), X(r), Y(b));
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        p.setColor(filled ? accent : 0xFF142033);
        cv.drawRoundRect(rf, 1.6f * u, 1.6f * u, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(0.25f * u);
        p.setColor(0xFF22304A);
        cv.drawRoundRect(rf, 1.6f * u, 1.6f * u, p);
        p.setStyle(Paint.Style.FILL);
        txt(label, (l + r) / 2, (t + b) / 2 + 1f, 2.8f, Color.WHITE, Paint.Align.CENTER, bold);
    }

    private void gauge(float cx, float cy, float r, float pct, String center, String label) {
        rf.set(X(cx - r), Y(cy - r), X(cx + r), Y(cy + r));
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.0f * u);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(TRACK);
        cv.drawArc(rf, 0, 360, false, p);
        if (pct > 0.01f) {
            p.setColor(accent);
            cv.drawArc(rf, -90, 360 * Math.min(1f, pct), false, p);
        }
        p.setStyle(Paint.Style.FILL);
        txt(center, cx, cy + 0.9f, 2.6f, Color.WHITE, Paint.Align.CENTER, bold);
        txt(label, cx, cy + r + 3.2f, 1.5f, MUTED, Paint.Align.CENTER, norm);
    }

    private void drawShortcuts() {
        float bw = 27, gap = 1.5f, skew = 3, y1 = 77, y2 = 87;
        float startX = (178 - (6 * bw + 5 * gap)) / 2f;
        int soft = mix(accent, 0xFF0B1220, 0.38f);
        for (int i = 0; i <= SLOTS; i++) {
            float x = startX + i * (bw + gap);
            slotRect[i].set(X(x), Y(y1), X(x + bw), Y(y2));
            path.reset();
            path.moveTo(X(x + skew), Y(y1));
            path.lineTo(X(x + bw), Y(y1));
            path.lineTo(X(x + bw - skew), Y(y2));
            path.lineTo(X(x), Y(y2));
            path.close();
            p.setStyle(Paint.Style.FILL);
            p.setShader(null);
            p.setColor(i == SLOTS ? accent : soft);
            cv.drawPath(path, p);
            float cy = (y1 + y2) / 2f;
            if (i == SLOTS) {
                p.setColor(Color.WHITE);
                float[] d = {-1.7f, 1.7f};
                for (float dx : d) {
                    for (float dy : d) {
                        rf.set(X(x + bw / 2 + dx - 1.2f), Y(cy + dy - 1.2f), X(x + bw / 2 + dx + 1.2f), Y(cy + dy + 1.2f));
                        cv.drawRoundRect(rf, 0.5f * u, 0.5f * u, p);
                    }
                }
                continue;
            }
            String label = labels[i] != null ? labels[i] : "+ Atalho";
            boolean ic = icons[i] != null;
            if (ic) {
                icons[i].setBounds((int) X(x + 5), (int) Y(cy - 3.2f), (int) X(x + 11.4f), (int) Y(cy + 3.2f));
                icons[i].draw(cv);
            }
            float size = 3.3f;
            p.setTypeface(bold);
            p.setTextSize(size * u);
            float max = (bw - (ic ? 15 : 8)) * u;
            while (size > 1.8f && p.measureText(label) > max) {
                size -= 0.2f;
                p.setTextSize(size * u);
            }
            txt(label, x + bw / 2f + (ic ? 3.5f : 0), cy + 1.1f, size, Color.WHITE, Paint.Align.CENTER, bold);
        }
    }

    private String fit(String s, float size, Typeface tf, float maxV) {
        if (s == null) return "";
        p.setTypeface(tf);
        p.setTextSize(size * u);
        int n = p.breakText(s, true, maxV * u, null);
        return n >= s.length() ? s : s.substring(0, Math.max(0, n - 1)) + "\u2026";
    }

    private void glyph(int type, float cx, float cy, float r) {
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        p.setColor(Color.WHITE);
        float x = X(cx), y = Y(cy), s = r * u;
        path.reset();
        switch (type) {
            case 2:
                path.moveTo(x - 0.3f * s, y - 0.5f * s);
                path.lineTo(x - 0.3f * s, y + 0.5f * s);
                path.lineTo(x + 0.55f * s, y);
                path.close();
                cv.drawPath(path, p);
                break;
            case 3:
                rf.set(x - 0.45f * s, y - 0.45f * s, x - 0.12f * s, y + 0.45f * s);
                cv.drawRect(rf, p);
                rf.set(x + 0.12f * s, y - 0.45f * s, x + 0.45f * s, y + 0.45f * s);
                cv.drawRect(rf, p);
                break;
            case 1:
                path.moveTo(x - 0.45f * s, y - 0.42f * s);
                path.lineTo(x - 0.45f * s, y + 0.42f * s);
                path.lineTo(x + 0.25f * s, y);
                path.close();
                cv.drawPath(path, p);
                rf.set(x + 0.3f * s, y - 0.42f * s, x + 0.46f * s, y + 0.42f * s);
                cv.drawRect(rf, p);
                break;
            default:
                path.moveTo(x + 0.45f * s, y - 0.42f * s);
                path.lineTo(x + 0.45f * s, y + 0.42f * s);
                path.lineTo(x - 0.25f * s, y);
                path.close();
                cv.drawPath(path, p);
                rf.set(x - 0.46f * s, y - 0.42f * s, x - 0.3f * s, y + 0.42f * s);
                cv.drawRect(rf, p);
        }
    }

    private void drawMini() {
        float x1 = 4.25f, x2 = 173.75f, y1 = 89.5f, y2 = 98.5f;
        miniRect.set(X(x1), Y(y1), X(x2), Y(y2));
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        p.setColor(0x14FFFFFF);
        cv.drawRoundRect(miniRect, 1.6f * u, 1.6f * u, p);
        // progresso
        p.setColor(TRACK);
        cv.drawRect(X(x1 + 2), Y(y1 + 0.4f), X(x2 - 2), Y(y1 + 0.9f), p);
        p.setColor(accent);
        cv.drawRect(X(x1 + 2), Y(y1 + 0.4f), X(x1 + 2 + (x2 - x1 - 4) * Math.min(1f, nowProgress)), Y(y1 + 0.9f), p);
        // capa
        rf.set(X(6.5f), Y(91.2f), X(6.5f) + 5.8f * u, Y(91.2f) + 5.8f * u);
        if (nowArt != null) {
            p.setColor(Color.WHITE);
            cv.drawBitmap(nowArt, null, rf, p);
        } else {
            p.setColor(0xFF142033);
            cv.drawRoundRect(rf, 0.8f * u, 0.8f * u, p);
            p.setColor(accent);
            cv.drawCircle(rf.centerX(), rf.centerY(), 1.3f * u, p);
        }
        txt(fit(nowTitle, 3.0f, bold, 118), 14, 94.6f, 3.0f, Color.WHITE, Paint.Align.LEFT, bold);
        txt(fit(nowArtist, 2.2f, norm, 118), 14, 97.4f, 2.2f, MUTED, Paint.Align.LEFT, norm);
        float cy = 94.4f;
        prevRect.set(X(143.5f), Y(cy - 4.4f), X(152.5f), Y(cy + 4.4f));
        playRect.set(X(153.5f), Y(cy - 4.4f), X(163.5f), Y(cy + 4.4f));
        nextRect.set(X(164.5f), Y(cy - 4.4f), X(173.5f), Y(cy + 4.4f));
        p.setColor(0xFF142033);
        cv.drawCircle(X(148), Y(cy), 2.9f * u, p);
        cv.drawCircle(X(169), Y(cy), 2.9f * u, p);
        p.setColor(accent);
        cv.drawCircle(X(158.5f), Y(cy), 3.5f * u, p);
        glyph(0, 148, cy, 2.9f);
        glyph(nowPlaying ? 3 : 2, 158.5f, cy, 3.5f);
        glyph(1, 169, cy, 2.9f);
    }

    private static int mix(int a, int b, float t) {
        int r = (int) (Color.red(a) * t + Color.red(b) * (1 - t));
        int g = (int) (Color.green(a) * t + Color.green(b) * (1 - t));
        int bl = (int) (Color.blue(a) * t + Color.blue(b) * (1 - t));
        return Color.rgb(r, g, bl);
    }

    // ---------- toque ----------
    private int hitSlot(float x, float y) {
        for (int i = 0; i <= SLOTS; i++) {
            if (slotRect[i].contains(x, y)) return i;
        }
        return -1;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                longFired = false;
                int i = hitSlot(downX, downY);
                if (i >= 0 && i < SLOTS) handler.postDelayed(longPress, 650);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (Math.abs(e.getX() - downX) > 24 || Math.abs(e.getY() - downY) > 24) {
                    handler.removeCallbacks(longPress);
                }
                return true;
            case MotionEvent.ACTION_UP:
                handler.removeCallbacks(longPress);
                if (!longFired) click(e.getX(), e.getY());
                return true;
            case MotionEvent.ACTION_CANCEL:
                handler.removeCallbacks(longPress);
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    private void click(float x, float y) {
        if (listener == null) return;
        int i = hitSlot(x, y);
        if (i >= 0 && i < SLOTS) listener.onShortcut(i, false);
        else if (i == SLOTS) listener.onApps();
        else if (setRect.contains(x, y)) listener.onSettings();
        else if (gpsRect.contains(x, y)) listener.onGps();
        else if (playRect.contains(x, y)) listener.onPlayPause();
        else if (prevRect.contains(x, y)) listener.onPrev();
        else if (nextRect.contains(x, y)) listener.onNext();
        else if (miniRect.contains(x, y)) listener.onMusic();
    }
}
