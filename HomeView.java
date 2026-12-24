package br.com.painel;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import java.util.Locale;
import java.util.Random;

/** Tela inicial desenhada em um unico View (leve para centrais com pouca RAM), com animacoes e modo esportivo. */
class HomeView extends View {

    private final android.graphics.RectF switchRect = new android.graphics.RectF();

    interface Listener {
        void onShortcut(int index, boolean longPress);
        void onApps();
        void onSettings();
        void onGps();
        void onMusic();
        void onPlayPause();
        void onNext();
        void onPrev();
        void onSport(boolean on);
        void onCar();
        void onRev(boolean down);
        void onEngineProfile();
        void onNav();
        void onMapBounds();
        void onToggleLayout();
        void onLamp();
    }

    static final int SLOTS = 5;
    private static final int MUTED = 0xFF8091A8;
    private static final int TRACK = 0xFF1C2A40;
    private static final String[] CARD = {"N", "NE", "L", "SE", "S", "SO", "O", "NO"};

    Listener listener;
    String clock = "--:--", date = "", gpsText = "GPS desligado", carName = "";
    String nowTitle = "M\u00fasica", nowArtist = "";
    boolean gpsOn, hasAlt, nowPlaying, light, sport;
    int speed, maxSpeed, avgSpeed, ramFree, alt, heading = -1, rpm, gear;
    float tripKm, nowProgress;
    Bitmap nowArt;
    String sportInfo = "RPM simulado pelo GPS", engineName = "4 cil. turbo";
    Bitmap plateBmp;
    float[] plateQuad;
    private final Matrix plateM = new Matrix();
    private final float[] plateSrc = new float[8], plateDst = new float[8];
    private final RectF revRect = new RectF(), profileRect = new RectF();
    private boolean revPressed;
    int layout = 1;
    private float roadOff, mapHead, mapHeadDisp, curX, curY;
    private final float[] trailX = new float[400], trailY = new float[400];
    private int trailN;
    private double lat0, lon0;
    private boolean hasFix;
    private final RectF[] railRect = new RectF[6];
    private final RectF mapRect = new RectF();
    private Shader skyShader, roadShader, discShader, gaugeSweep;
    private final float[] starX = new float[46], starY = new float[46], starA = new float[46];

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bg = new Paint();
    private final Path path = new Path();
    private final RectF rf = new RectF();
    private final Typeface bold = Typeface.create("sans-serif-condensed", Typeface.BOLD);
    private final Typeface norm = Typeface.create("sans-serif-condensed", Typeface.NORMAL);
    private final Handler handler = new Handler();
    private final RectF[] slotRect = new RectF[SLOTS + 1];
    private final RectF gpsRect = new RectF(), setRect = new RectF(), sportRect = new RectF(), gaugeRect = new RectF();
    private final RectF miniRect = new RectF(), playRect = new RectF(), prevRect = new RectF(), nextRect = new RectF();
    private final String[] labels = new String[SLOTS];
    private final Drawable[] icons = new Drawable[SLOTS];
    private final float[] dispG = new float[4];
    private final float[] sx = new float[14], sy = new float[14], sl = new float[14];
    private final Random rnd = new Random();
    private Bitmap car;
    private int theme;
    private int accent = Theme.ACCENT[0];
    private float u = 1f, ox, oy, downX, downY;
    private boolean longFired;
    private Canvas cv;
    private Shader glow, line, sportGlow, panelL, panelR, btnShader;
    private final RectF rg = new RectF(), carRect = new RectF();

    // animacao
    private float intro, sportT, dispSpeed, pressAmt, phase;
    private int pressIdx = -1;
    private boolean pressing, running, active = true, windowVisible = true;
    private long lastTick;

    private boolean weak;

    private void detectWeak() {
        android.app.ActivityManager am = (android.app.ActivityManager) getContext().getSystemService(android.content.Context.ACTIVITY_SERVICE);
        android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        weak = mi.totalMem < 3L * 1024 * 1024 * 1024;
    }

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            running = false;
            long now = SystemClock.uptimeMillis();
            float dt = Math.min(0.1f, (now - lastTick) / 1000f);
            lastTick = now;
            boolean moving = step(dt);
            boolean idle = !light && active && windowVisible;
            if (!moving && idle && sportT <= 0f && layout == 0 && getWidth() > 0) {
                invalidate((int) X(40), (int) Y(16), (int) X(138), (int) Y(78));
            } else {
                invalidate();
            }
            if (moving || idle) {
                running = true;
                postDelayed(this, weak ? (moving ? 33 : 80) : (moving ? 20 : (layout == 1 ? 40 : 50)));
            }
        }
    };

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
        for (int i = 0; i < railRect.length; i++) railRect[i] = new RectF();
        detectWeak();
        for (int i = 0; i < starX.length; i++) {
            starX[i] = rnd.nextFloat();
            starY[i] = rnd.nextFloat() * 0.5f;
            starA[i] = 0.3f + rnd.nextFloat() * 0.6f;
        }
        for (int i = 0; i < sx.length; i++) {
            sx[i] = rnd.nextFloat();
            sy[i] = 0.15f + rnd.nextFloat() * 0.6f;
            sl[i] = rnd.nextFloat();
        }
        p.setFilterBitmap(true);
    }

    // ---------- controle ----------
    void refresh() {
        wake();
    }

    private void wake() {
        if (!running) {
            running = true;
            lastTick = SystemClock.uptimeMillis();
            post(ticker);
        }
    }

    void setActive(boolean a) {
        active = a;
        if (a) wake();
    }

    void setLight(boolean l) {
        light = l;
        wake();
    }

    private boolean lastMapOn;
    private int lastMapW;

    /** quadro do mapa na interface Moderna; null quando nao deve aparecer */
    android.graphics.Rect mapBounds() {
        if (layout != 1 || sport || mapRect.isEmpty()) return null;
        android.graphics.Rect r = new android.graphics.Rect();
        mapRect.round(r);
        return r;
    }

    private void checkMap() {
        boolean on = mapBounds() != null;
        int w = (int) mapRect.width();
        if (on != lastMapOn || w != lastMapW) {
            lastMapOn = on;
            lastMapW = w;
            post(new Runnable() {
                public void run() {
                    if (listener != null) listener.onMapBounds();
                }
            });
        }
    }

    void setSport(boolean on) {
        if (sport == on) return;
        sport = on;
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        if (listener != null) listener.onSport(on);
        wake();
    }

    void setTheme(int t) {
        theme = Math.abs(t) % Theme.NAMES.length;
        accent = Theme.ACCENT[theme];
        buildShaders();
        wake();
    }

    private Bitmap carLit;
    private float lit;
    private android.animation.ValueAnimator lightAnim;
    private final RectF lampRect = new RectF();

    /** imagem com farois acesos, desenhada por cima da apagada; null quando o carro nao tem */
    void setLit(Bitmap b, boolean on) {
        carLit = b;
        float to = on ? 1f : 0f;
        if (lightAnim != null) lightAnim.cancel();
        lightAnim = android.animation.ValueAnimator.ofFloat(lit, to);
        lightAnim.setDuration(350);
        lightAnim.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(android.animation.ValueAnimator a) {
                lit = (Float) a.getAnimatedValue();
                invalidate();
            }
        });
        lightAnim.start();
    }

    void setCarFilter(android.graphics.ColorFilter f) {
        carFilter = f;
        invalidate();
    }

    private android.graphics.ColorFilter carFilter;

    private void drawCarBitmap(int alpha) {
        p.setColorFilter(carFilter);
        p.setAlpha(alpha);
        cv.drawBitmap(car, null, rf, p);
        if (carLit != null && lit > 0f) {
            p.setAlpha((int) (alpha * lit));
            cv.drawBitmap(carLit, null, rf, p);
        }
        p.setColorFilter(null);
        p.setAlpha(alpha);
    }

    void setCar(Bitmap b, String name) {
        car = b;
        carName = name;
        wake();
    }

    void setShortcut(int i, String label, Drawable icon) {
        labels[i] = label;
        icons[i] = icon;
        wake();
    }

    void setLayout(int l) {
        layout = l == 0 ? 0 : 1;
        startEnter();
    }

    void onFix(double lat, double lon, float bearing, int kmh) {
        if (!hasFix) {
            lat0 = lat;
            lon0 = lon;
            hasFix = true;
            trailN = 0;
        }
        float x = (float) ((lon - lon0) * Math.cos(Math.toRadians(lat0)) * 111320.0);
        float y = (float) ((lat - lat0) * 110540.0);
        curX = x;
        curY = y;
        if (bearing >= 0f && kmh > 3) mapHead = bearing;
        if (trailN > 0 && Math.hypot(x - trailX[trailN - 1], y - trailY[trailN - 1]) > 300) trailN = 0;
        if (trailN == 0 || Math.hypot(x - trailX[trailN - 1], y - trailY[trailN - 1]) > 12) {
            if (trailN == trailX.length) {
                System.arraycopy(trailX, 100, trailX, 0, trailN - 100);
                System.arraycopy(trailY, 100, trailY, 0, trailN - 100);
                trailN -= 100;
            }
            trailX[trailN] = x;
            trailY[trailN] = y;
            trailN++;
        }
        wake();
    }

    void startEnter() {
        intro = 0f;
        wake();
    }

    @Override
    protected void onWindowVisibilityChanged(int v) {
        super.onWindowVisibilityChanged(v);
        windowVisible = v == View.VISIBLE;
        if (windowVisible) wake();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(ticker);
        running = false;
    }

    private boolean step(float dt) {
        float[] tg = {ramFree / 100f, hasAlt ? Math.min(1f, Math.max(0, alt) / 500f) : 0f,
                heading >= 0 ? heading / 360f : 0f, Math.min(1f, avgSpeed / 120f)};
        if (light) {
            intro = 1f;
            sportT = sport ? 1f : 0f;
            dispSpeed = speed;
            pressAmt = pressing ? 1f : 0f;
            System.arraycopy(tg, 0, dispG, 0, 4);
            mapHeadDisp = mapHead;
            return false;
        }
        boolean moving = false;
        if (intro < 1f) {
            intro = Math.min(1f, intro + dt / 1.2f);
            moving = true;
        }
        float d = speed - dispSpeed;
        if (Math.abs(d) > 0.4f) {
            dispSpeed += d * Math.min(1f, dt * 7f);
            moving = true;
        } else {
            dispSpeed = speed;
        }
        float target = sport ? 1f : 0f;
        if (sportT != target) {
            sportT = sport ? Math.min(1f, sportT + dt / 0.75f) : Math.max(0f, sportT - dt / 0.6f);
            moving = true;
        }
        float pt = pressing ? 1f : 0f;
        if (pressAmt != pt) {
            float dd = pt - pressAmt;
            pressAmt += Math.signum(dd) * Math.min(Math.abs(dd), dt * 10f);
            moving = true;
        }
        for (int i = 0; i < 4; i++) {
            float dd = tg[i] - dispG[i];
            if (Math.abs(dd) > 0.004f) {
                dispG[i] += dd * Math.min(1f, dt * 6f);
                moving = true;
            } else {
                dispG[i] = tg[i];
            }
        }
        phase += dt;
        if (layout == 1) {
            roadOff = (roadOff + dt * (0.35f + dispSpeed / 45f)) % 1f;
            float hd = ((mapHead - mapHeadDisp + 540f) % 360f) - 180f;
            mapHeadDisp += hd * Math.min(1f, dt * 4f);
        }
        if (sportT > 0f) {
            for (int i = 0; i < sx.length; i++) {
                sx[i] -= (0.25f + dispSpeed / 70f) * dt;
                if (sx[i] < -0.3f) {
                    sx[i] = 1.05f;
                    sy[i] = 0.15f + rnd.nextFloat() * 0.6f;
                }
            }
            moving = true;
        }
        return moving;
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
        sportGlow = new RadialGradient(w / 2f, h * 0.5f, Math.max(w, h) * 0.7f, 0x00FF2D3D, 0x66FF2D3D, Shader.TileMode.CLAMP);
        panelL = new LinearGradient(X(3), Y(26), X(52), Y(68), clear | 0x33000000, 0x08FFFFFF, Shader.TileMode.CLAMP);
        panelR = new LinearGradient(X(175), Y(26), X(126), Y(68), clear | 0x33000000, 0x08FFFFFF, Shader.TileMode.CLAMP);
        btnShader = new LinearGradient(X(8), 0, X(43), 0, 0xFFFF3B4A, 0xFFB5001F, Shader.TileMode.CLAMP);
        skyShader = new LinearGradient(0, Y(57.7f), 0, Y(78.6f), 0xFF0B1630, 0xFF16264A, Shader.TileMode.CLAMP);
        roadShader = new LinearGradient(0, Y(63f), 0, Y(78.6f), 0xFF0E1424, 0xFF1A2338, Shader.TileMode.CLAMP);
        discShader = new RadialGradient(0, 0, 20.5f * u, clear | 0x99000000, clear, Shader.TileMode.CLAMP);
        SweepGradient sg = new SweepGradient(X(94.6f), Y(37.3f), new int[]{0xFF2F7BFF, 0xFF8A5CFF, 0xFFFF2D3D, 0xFFFF2D3D}, new float[]{0f, 0.35f, 0.75f, 1f});
        Matrix gm = new Matrix();
        gm.setRotate(135f, X(94.6f), Y(37.3f));
        sg.setLocalMatrix(gm);
        gaugeSweep = sg;
    }

    // ---------- easing ----------
    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    private static float outCubic(float x) {
        float k = 1f - clamp01(x);
        return 1f - k * k * k;
    }

    private static float outBack(float x) {
        float k = clamp01(x) - 1f;
        return 1f + 2.4f * k * k * k + 1.4f * k * k;
    }

    /** fracao restante (1 -> 0) da entrada de um bloco */
    private float blk(float delay, float dur) {
        return 1f - outCubic((intro - delay) / dur);
    }

    private float sportE() {
        return sportT * sportT * (3f - 2f * sportT);
    }

    // ---------- desenho ----------
    @Override
    protected void onDraw(Canvas c) {
        post(new Runnable() {
            public void run() {
                checkMap();
            }
        });
        cv = c;
        c.drawRect(0, 0, getWidth(), getHeight(), bg);
        float se = sportE();
        if (se > 0.01f) {
            p.setStyle(Paint.Style.FILL);
            p.setShader(sportGlow);
            p.setAlpha((int) (255 * se));
            c.drawRect(0, 0, getWidth(), getHeight(), p);
            p.setShader(null);
            p.setAlpha(255);
        }
        if (layout == 1) {
            drawModernCards(se);
            drawSport();
            drawModernChrome();
        } else {
            drawCar(se);
            drawPanels(se);
            drawSport();
            drawTop();
            drawShortcuts();
            drawMini();
        }
        if (intro < 1f) {
            p.setStyle(Paint.Style.FILL);
            p.setShader(null);
            p.setColor(0xFF0A1018);
            p.setAlpha((int) (255 * (1f - clamp01(intro / 0.35f))));
            c.drawRect(0, 0, getWidth(), getHeight(), p);
            p.setAlpha(255);
        }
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

    private void drawCar(float se) {
        carRect.set(X(55), Y(24), X(123), Y(72));
        float ce = outCubic((intro - 0.05f) / 0.7f);
        float bob = light ? 0f : (float) Math.sin(phase * 1.3f) * 0.45f * u;
        float dim = 1f - 0.8f * se;
        p.setStyle(Paint.Style.FILL);
        p.setShader(glow);
        int ga = light ? 255 : (int) (200 + 55 * Math.sin(phase * 0.9f));
        p.setAlpha((int) (ga * (1f - 0.6f * se)));
        cv.drawCircle(X(89), Y(52), 38 * u, p);
        p.setShader(line);
        p.setAlpha(255);
        cv.drawRect(X(55), Y(70.8f), X(123), Y(71.6f), p);
        p.setShader(null);
        if (car != null && ce > 0f) {
            float wv = 76 * u;
            float hv = wv * car.getHeight() / car.getWidth();
            float cx = X(89) + (1f - ce) * (-10 * u);
            float bottom = Y(70.5f) + bob;
            rf.set(cx - wv / 2, bottom - hv, cx + wv / 2, bottom);
            cv.save();
            if (se > 0f) {
                float sc = 1f - 0.12f * se;
                cv.scale(sc, sc, cx, bottom - hv / 2);
            }
            p.setColor(Color.WHITE);
            drawCarBitmap((int) (255 * ce * dim));
            if (plateBmp != null && plateQuad != null) {
                for (int k = 0; k < 4; k++) {
                    plateDst[2 * k] = rf.left + plateQuad[2 * k] * rf.width();
                    plateDst[2 * k + 1] = rf.top + plateQuad[2 * k + 1] * rf.height();
                }
                if (plateM.setPolyToPoly(plateSrc, 0, plateDst, 0, 4)) cv.drawBitmap(plateBmp, plateM, p);
            }
            p.setAlpha(255);
            cv.restore();
        }
        if (se < 0.3f) txt(carName, 89, 74.5f, 2.4f, MUTED, Paint.Align.CENTER, norm);
        if (layout == 0) {
            lampRect.setEmpty();
            if (carLit != null && se < 0.3f) {
                lampRect.set(X(112), Y(64), X(123), Y(69));
                p.setStyle(Paint.Style.FILL);
                p.setColor(lit > 0.5f ? accent : 0xFF121E33);
                cv.drawRoundRect(lampRect, 2f * u, 2f * u, p);
                txt("Far\u00f3is", 117.5f, 67.4f, 2f, 0xFFFFFFFF, Paint.Align.CENTER, bold);
            }
        }
    }

    void setPlate(String text, boolean dark, float[] quad) {
        plateQuad = quad;
        if (text == null || text.length() == 0) {
            plateBmp = null;
        } else {
            plateBmp = PlateArt.render(text, dark, 360);
            int w = plateBmp.getWidth(), h = plateBmp.getHeight();
            plateSrc[0] = 0; plateSrc[1] = 0; plateSrc[2] = w; plateSrc[3] = 0;
            plateSrc[4] = w; plateSrc[5] = h; plateSrc[6] = 0; plateSrc[7] = h;
        }
        wake();
    }

    private void drawPanels(float se) {
        if (se >= 0.99f) return;
        float dxl = -blk(0.12f, 0.55f) * 45 * u - se * 50 * u;
        float dxr = blk(0.12f, 0.55f) * 45 * u + se * 50 * u;
        int edge = (accent & 0x00FFFFFF) | 0x66000000;

        // velocidade (esquerda)
        cv.save();
        cv.translate(dxl, 0);
        path.reset();
        path.moveTo(X(3), Y(26));
        path.lineTo(X(52), Y(26));
        path.lineTo(X(47), Y(68));
        path.lineTo(X(3), Y(68));
        path.close();
        p.setStyle(Paint.Style.FILL);
        p.setShader(panelL);
        cv.drawPath(path, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(0.22f * u);
        p.setColor(edge);
        cv.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(accent);
        cv.drawRect(X(3), Y(26), X(3.8f), Y(68), p);
        txt("VELOCIDADE", 8, 33, 2.1f, MUTED, Paint.Align.LEFT, norm);
        String s = String.valueOf(Math.round(dispSpeed));
        txt(s, 8, 52, 22, Color.WHITE, Paint.Align.LEFT, bold);
        float wv = p.measureText(s) / u;
        txt("km/h", 8 + wv + 2, 52, 4.5f, MUTED, Paint.Align.LEFT, norm);
        int filled = Math.min(24, Math.round(dispSpeed / 180f * 24));
        for (int i = 0; i < 24; i++) {
            p.setColor(i < filled ? accent : TRACK);
            rf.set(X(8 + i * 1.75f), Y(56.6f), X(8 + i * 1.75f + 1.35f), Y(58.8f));
            cv.drawRoundRect(rf, 0.3f * u, 0.3f * u, p);
        }
        drawSportButton();
        cv.restore();

        // viagem (direita)
        cv.save();
        cv.translate(dxr, 0);
        path.reset();
        path.moveTo(X(131), Y(26));
        path.lineTo(X(175), Y(26));
        path.lineTo(X(175), Y(68));
        path.lineTo(X(126), Y(68));
        path.close();
        p.setStyle(Paint.Style.FILL);
        p.setShader(panelR);
        cv.drawPath(path, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(0.22f * u);
        p.setColor(edge);
        cv.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(accent);
        cv.drawRect(X(174.2f), Y(26), X(175), Y(68), p);
        txt("DIST\u00c2NCIA DA VIAGEM", 170, 33, 2.1f, MUTED, Paint.Align.RIGHT, norm);
        valueUnit(String.format(Locale.US, "%.1f", tripKm).replace('.', ','), "km", 170, 44);
        txt("VELOCIDADE M\u00c1XIMA", 170, 53, 2.1f, MUTED, Paint.Align.RIGHT, norm);
        valueUnit(String.valueOf(maxSpeed), "km/h", 170, 63);
        cv.restore();
    }

    private void drawSportButton() {
        float x1 = 8f, y1 = 61.4f, x2 = 43f, y2 = 67.2f;
        sportRect.set(X(x1 - 1f), Y(y1 - 1.2f), X(x2 + 1f), Y(y2 + 1f));
        float pulse = light ? 0.6f : 0.5f + 0.5f * (float) Math.sin(phase * 3f);
        // brilho pulsante atras do botao
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        p.setColor(0xFFFF2D3D);
        p.setAlpha((int) (35 + 55 * pulse));
        rg.set(X(x1) - 0.8f * u, Y(y1) - 0.8f * u, X(x2) + 0.8f * u, Y(y2) + 0.8f * u);
        cv.drawRoundRect(rg, 2.2f * u, 2.2f * u, p);
        p.setAlpha(255);
        // corpo do botao
        rf.set(X(x1), Y(y1), X(x2), Y(y2));
        p.setShader(btnShader);
        cv.drawRoundRect(rf, 1.8f * u, 1.8f * u, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(0.22f * u);
        p.setColor(0x66FFFFFF);
        cv.drawRoundRect(rf, 1.8f * u, 1.8f * u, p);
        // icone de velocimetro
        float ix = x1 + 4.2f, iy = y2 - 1.5f, ir = 2.3f;
        rg.set(X(ix - ir), Y(iy - ir), X(ix + ir), Y(iy + ir));
        p.setStrokeWidth(0.5f * u);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(Color.WHITE);
        cv.drawArc(rg, 180, 180, false, p);
        cv.drawLine(X(ix), Y(iy), X(ix + 1.5f), Y(iy - 1.3f), p);
        p.setStyle(Paint.Style.FILL);
        cv.drawCircle(X(ix), Y(iy), 0.45f * u, p);
        txt("MODO ESPORTIVO", x1 + 4f + (x2 - x1 - 4f) / 2f, (y1 + y2) / 2f + 0.95f, 2.5f, Color.WHITE, Paint.Align.CENTER, bold);
    }

    private void valueUnit(String value, String unit, float rightX, float baseY) {
        txt(unit, rightX, baseY, 3.6f, MUTED, Paint.Align.RIGHT, norm);
        float uw = p.measureText(unit) / u;
        txt(value, rightX - uw - 1.5f, baseY, 9.5f, Color.WHITE, Paint.Align.RIGHT, bold);
    }

    private int hotColor() {
        return mix(0xFFFF2D3D, accent, clamp01(dispSpeed / 150f));
    }

    private void drawSport() {
        float t = sportT;
        if (t <= 0.001f) return;
        float s = outBack(t);
        float cx = 89f, cy = 49.5f, R = 25f * s;
        int hot = hotColor();
        // linhas de velocidade
        if (!light) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(0.3f * u);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setShader(null);
            for (int i = 0; i < sx.length; i++) {
                float a = (0.08f + clamp01(dispSpeed / 100f) * 0.5f) * t * (0.4f + 0.6f * sl[i]);
                p.setColor(hot);
                p.setAlpha((int) (255 * a));
                float x = sx[i] * getWidth(), y = sy[i] * getHeight();
                float len = (0.05f + sl[i] * 0.12f) * (1f + dispSpeed / 40f) * getWidth();
                cv.drawLine(x, y, x + len, y, p);
            }
            p.setAlpha(255);
        }
        // luzes de troca de marcha (RPM)
        float rp = clamp01(rpm / 7000f);
        boolean flash = rp > 0.93f && ((int) (phase * 12f)) % 2 == 0;
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        for (int i = 0; i < 24; i++) {
            boolean on = i < Math.round(rp * 24f);
            int col = i < 12 ? 0xFF2FD37A : (i < 19 ? 0xFFFFB020 : 0xFFFF2D3D);
            if (flash) col = 0xFFFF2D3D;
            p.setColor(on || flash ? col : 0xFF1C2A40);
            p.setAlpha((int) (255 * t));
            rf.set(X(59 + i * 2.5f), Y(21.2f), X(59 + i * 2.5f + 2.05f), Y(23f));
            cv.drawRoundRect(rf, 0.4f * u, 0.4f * u, p);
        }
        p.setAlpha(255);
        // brilho
        for (int k = 3; k >= 1; k--) {
            p.setColor(hot);
            p.setAlpha((int) (20 * t * (4 - k)));
            cv.drawCircle(X(cx), Y(cy), (R + k * 3f * s) * u, p);
        }
        p.setAlpha(255);
        // trilho e progresso
        float frac = clamp01(dispSpeed / 180f);
        rf.set(X(cx - R + 0.9f), Y(cy - R + 0.9f), X(cx + R - 0.9f), Y(cy + R - 0.9f));
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.7f * u);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(TRACK);
        cv.drawArc(rf, 135, 270, false, p);
        if (frac > 0.005f) {
            p.setColor(hot);
            cv.drawArc(rf, 135, 270 * frac, false, p);
        }
        // marcas e numeros
        for (int i = 0; i <= 36; i++) {
            boolean major = i % 4 == 0;
            double a = Math.toRadians(135 + i * 7.5);
            float c = (float) Math.cos(a), sn = (float) Math.sin(a);
            float r1 = R - 3.4f, r2 = R - (major ? 6.4f : 5f);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(0.35f * u);
            p.setStrokeCap(Paint.Cap.BUTT);
            p.setColor(i * 5 <= dispSpeed ? hot : 0xFF2A3A55);
            cv.drawLine(X(cx + c * r1), Y(cy + sn * r1), X(cx + c * r2), Y(cy + sn * r2), p);
            if (major) {
                txt(String.valueOf(i * 5), cx + c * (R - 10f), cy + sn * (R - 10f) + 0.7f, 2f, MUTED, Paint.Align.CENTER, norm);
            }
        }
        // centro
        String g = gear <= 0 ? "N" : String.valueOf(gear);
        txt("MODO ESPORTIVO", cx, cy - 13f * s, 2.3f, hot, Paint.Align.CENTER, bold);
        txt(String.valueOf(Math.round(dispSpeed)), cx, cy + 6f * s, 20f * s, Color.WHITE, Paint.Align.CENTER, bold);
        txt("km/h", cx, cy + 11.2f * s, 3.3f * s, MUTED, Paint.Align.CENTER, norm);
        txt(rpm + " RPM    MARCHA " + g, cx, cy + 15.8f * s, 2.4f * s, hot, Paint.Align.CENTER, bold);
        String st = "M\u00c1X " + maxSpeed + "    VIAGEM " + String.format(Locale.US, "%.1f", tripKm).replace('.', ',') + " km";
        txt(st, cx, cy + 19.8f * s, 2.1f * s, MUTED, Paint.Align.CENTER, norm);
        txt(sportInfo, cx, cy + 23f * s, 1.8f * s, hot, Paint.Align.CENTER, norm);
        txt("toque para sair", cx, cy + 25.6f * s, 1.5f * s, 0xFF4F5F76, Paint.Align.CENTER, norm);
        gaugeRect.set(X(cx - R), Y(cy - R), X(cx + R), Y(cy + R));
        drawSportControls();
    }

    private void drawSportControls() {
        float e = sportE();
        // pedal ACELERAR (direita)
        cv.save();
        cv.translate((1f - e) * 40f * u, 0);
        float cx = 152f, cy = 50f, r = revPressed ? 10.3f : 9.5f;
        revRect.set(X(cx - 11.5f), Y(cy - 11.5f), X(cx + 11.5f), Y(cy + 11.5f));
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        p.setColor(0xFFFF2D3D);
        p.setAlpha(revPressed ? 120 : 45);
        cv.drawCircle(X(cx), Y(cy), (r + 2.4f) * u, p);
        p.setAlpha(255);
        p.setColor(revPressed ? 0xFFFF4D5C : 0xFFC4122A);
        cv.drawCircle(X(cx), Y(cy), r * u, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(0.3f * u);
        p.setColor(0x88FFFFFF);
        cv.drawCircle(X(cx), Y(cy), r * u, p);
        txt("ACELERAR", cx, cy + 0.6f, 2.7f, Color.WHITE, Paint.Align.CENTER, bold);
        txt("segure", cx, cy + 4f, 1.7f, 0xFFFFC6CB, Paint.Align.CENTER, norm);
        txt("para testar o som", cx, cy + 15.5f, 1.6f, 0xFF4F5F76, Paint.Align.CENTER, norm);
        cv.restore();
        // perfil do motor (esquerda)
        cv.save();
        cv.translate(-(1f - e) * 40f * u, 0);
        float lx = layout == 1 ? 31f : 25f;
        profileRect.set(X(lx - 16f), Y(44), X(lx + 16f), Y(56));
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF142033);
        cv.drawRoundRect(profileRect, 1.8f * u, 1.8f * u, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(0.25f * u);
        p.setColor(accent);
        cv.drawRoundRect(profileRect, 1.8f * u, 1.8f * u, p);
        txt("MOTOR", lx, 48.4f, 1.7f, MUTED, Paint.Align.CENTER, norm);
        txt(engineName, lx, 53.2f, 2.9f, Color.WHITE, Paint.Align.CENTER, bold);
        txt("toque para trocar", lx, 59.6f, 1.5f, 0xFF4F5F76, Paint.Align.CENTER, norm);
        cv.restore();
    }

    private void drawTop() {
        float dy = -blk(0f, 0.5f) * 14 * u;
        cv.save();
        cv.translate(0, dy);
        gauge(36, 9, 5, dispG[0], ramFree + "%", "RAM LIVRE");
        gauge(49, 9, 5, dispG[1], hasAlt ? String.valueOf(alt) : "-", "ALTITUDE");
        boolean hd = heading >= 0;
        gauge(129, 9, 5, dispG[2], hd ? CARD[Math.round(heading / 45f) % 8] : "-", "RUMO");
        gauge(142, 9, 5, dispG[3], avgSpeed > 0 ? String.valueOf(avgSpeed) : "-", "M\u00c9DIA");

        txt(clock, 89, 12.5f, 10.5f, Color.WHITE, Paint.Align.CENTER, bold);
        txt(date, 89, 18.5f, 2.8f, MUTED, Paint.Align.CENTER, norm);

        gpsRect.set(X(3), Y(3), X(27), Y(12));
        button(3, 3, 27, 12, gpsOn ? "Desativar GPS" : "Ativar GPS", false);
        txt(gpsText, 3, 16, 2.1f, MUTED, Paint.Align.LEFT, norm);

        switchRect.set(X(108), Y(3), X(122), Y(12));
        button(108, 3, 122, 12, "\u21c4 Visual", false);

        setRect.set(X(152), Y(3), X(175), Y(12));
        button(152, 3, 175, 12, "Ajustes", false);
        cv.restore();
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
        float dy = blk(0.3f, 0.5f) * 14 * u;
        float bw = 27, gap = 1.5f, skew = 3, y1 = 77, y2 = 87;
        float startX = (178 - (6 * bw + 5 * gap)) / 2f;
        int soft = mix(accent, 0xFF0B1220, 0.38f);
        cv.save();
        cv.translate(0, dy);
        for (int i = 0; i <= SLOTS; i++) {
            float x = startX + i * (bw + gap);
            float cy = (y1 + y2) / 2f;
            slotRect[i].set(X(x), Y(y1), X(x + bw), Y(y2));
            float press = i == pressIdx ? pressAmt : 0f;
            cv.save();
            if (press > 0f) {
                float sc = 1f - 0.05f * press;
                cv.scale(sc, sc, X(x + bw / 2), Y(cy));
            }
            path.reset();
            path.moveTo(X(x + skew), Y(y1));
            path.lineTo(X(x + bw), Y(y1));
            path.lineTo(X(x + bw - skew), Y(y2));
            path.lineTo(X(x), Y(y2));
            path.close();
            p.setStyle(Paint.Style.FILL);
            p.setShader(null);
            int col = i == SLOTS ? accent : soft;
            if (press > 0f) col = mix(0xFFFFFFFF, col, 0.2f * press);
            p.setColor(col);
            cv.drawPath(path, p);
            if (i == SLOTS) {
                p.setColor(Color.WHITE);
                float[] d = {-1.7f, 1.7f};
                for (float dx : d) {
                    for (float dd : d) {
                        rf.set(X(x + bw / 2 + dx - 1.2f), Y(cy + dd - 1.2f), X(x + bw / 2 + dx + 1.2f), Y(cy + dd + 1.2f));
                        cv.drawRoundRect(rf, 0.5f * u, 0.5f * u, p);
                    }
                }
            } else {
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
            cv.restore();
        }
        cv.restore();
    }

    private static int mix(int a, int b, float t) {
        int r = (int) (Color.red(a) * t + Color.red(b) * (1 - t));
        int g = (int) (Color.green(a) * t + Color.green(b) * (1 - t));
        int bl = (int) (Color.blue(a) * t + Color.blue(b) * (1 - t));
        return Color.rgb(r, g, bl);
    }

    // ---------- mini player ----------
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
        float dy = blk(0.4f, 0.5f) * 14 * u;
        float x1 = 4.25f, x2 = 173.75f, y1 = 89.5f, y2 = 98.5f;
        miniRect.set(X(x1), Y(y1), X(x2), Y(y2));
        cv.save();
        cv.translate(0, dy);
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        p.setColor(0x14FFFFFF);
        rf.set(X(x1), Y(y1), X(x2), Y(y2));
        cv.drawRoundRect(rf, 1.6f * u, 1.6f * u, p);
        rf.set(X(x1 + 2), Y(y1 + 0.3f), X(x2 - 2), Y(y1 + 0.8f));
        p.setColor(TRACK);
        cv.drawRect(rf, p);
        rf.set(X(x1 + 2), Y(y1 + 0.3f), X(x1 + 2) + (X(x2 - 2) - X(x1 + 2)) * clamp01(nowProgress), Y(y1 + 0.8f));
        p.setColor(accent);
        cv.drawRect(rf, p);
        float as = 6f * u;
        float ax = X(6.5f), ay = Y(91.4f);
        rf.set(ax, ay, ax + as, ay + as);
        if (nowArt != null) {
            p.setColor(Color.WHITE);
            cv.drawBitmap(nowArt, null, rf, p);
        } else {
            p.setColor(0xFF142033);
            cv.drawRoundRect(rf, 0.8f * u, 0.8f * u, p);
            p.setColor(accent);
            cv.drawCircle(rf.centerX(), rf.centerY(), 1.3f * u, p);
        }
        txt(fit(nowTitle, 3.1f, bold, 118), 15, 94.7f, 3.1f, Color.WHITE, Paint.Align.LEFT, bold);
        txt(fit(nowArtist, 2.3f, norm, 118), 15, 97.3f, 2.3f, MUTED, Paint.Align.LEFT, norm);
        float cy = 94.2f;
        float[] cxs = {148f, 157.5f, 167f};
        float[] rs = {3.0f, 3.9f, 3.0f};
        for (int i = 0; i < 3; i++) {
            p.setStyle(Paint.Style.FILL);
            p.setShader(null);
            p.setColor(i == 1 ? accent : 0xFF142033);
            cv.drawCircle(X(cxs[i]), Y(cy), rs[i] * u, p);
        }
        glyph(0, cxs[0], cy, rs[0]);
        glyph(nowPlaying ? 3 : 2, cxs[1], cy, rs[1]);
        glyph(1, cxs[2], cy, rs[2]);
        cv.restore();
        prevRect.set(X(cxs[0] - 4.2f), Y(y1), X(cxs[0] + 4.2f), Y(y2));
        playRect.set(X(cxs[1] - 4.6f), Y(y1), X(cxs[1] + 4.6f), Y(y2));
        nextRect.set(X(cxs[2] - 4.2f), Y(y1), X(cxs[2] + 4.2f), Y(y2));
    }

    // ================= interface moderna =================
    private void card(float x, float y, float w, float h) {
        rf.set(X(x), Y(y), X(x + w), Y(y + h));
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xE00F1A2C);
        cv.drawRoundRect(rf, 3.3f * u, 3.3f * u, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(0.16f * u);
        p.setColor(0xFF1F2E49);
        cv.drawRoundRect(rf, 3.3f * u, 3.3f * u, p);
        p.setStyle(Paint.Style.FILL);
    }

    private void chip(float x, float y, String text) {
        p.setTypeface(bold);
        p.setTextSize(1.5f * u);
        float w = Math.max(9.4f, p.measureText(text) / u + 2.6f);
        rf.set(X(x), Y(y), X(x + w), Y(y + 2.9f));
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF121E33);
        cv.drawRoundRect(rf, 1.45f * u, 1.45f * u, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(0.14f * u);
        p.setColor(0xFF22304A);
        cv.drawRoundRect(rf, 1.45f * u, 1.45f * u, p);
        txt(text, x + w / 2f, y + 2.0f, 1.5f, 0xFFDCE6F5, Paint.Align.CENTER, bold);
    }

    private void icon(int kind, float cx, float cy, float s, int color) {
        p.setShader(null);
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(s * 0.2f);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        switch (kind) {
            case 0:
                path.reset();
                path.moveTo(cx - s, cy + 0.1f * s);
                path.lineTo(cx, cy - 0.9f * s);
                path.lineTo(cx + s, cy + 0.1f * s);
                cv.drawPath(path, p);
                path.reset();
                path.moveTo(cx - 0.7f * s, cy - 0.1f * s);
                path.lineTo(cx - 0.7f * s, cy + 0.9f * s);
                path.lineTo(cx + 0.7f * s, cy + 0.9f * s);
                path.lineTo(cx + 0.7f * s, cy - 0.1f * s);
                cv.drawPath(path, p);
                break;
            case 1:
                cv.drawLine(cx - 0.3f * s, cy + 0.7f * s, cx - 0.3f * s, cy - 0.8f * s, p);
                cv.drawLine(cx - 0.3f * s, cy - 0.8f * s, cx + 0.8f * s, cy - 1.0f * s, p);
                cv.drawLine(cx + 0.8f * s, cy - 1.0f * s, cx + 0.8f * s, cy + 0.4f * s, p);
                p.setStyle(Paint.Style.FILL);
                cv.drawCircle(cx - 0.6f * s, cy + 0.7f * s, 0.38f * s, p);
                cv.drawCircle(cx + 0.5f * s, cy + 0.4f * s, 0.38f * s, p);
                break;
            case 2:
                path.reset();
                path.moveTo(cx - s, cy + 0.35f * s);
                path.lineTo(cx - 0.75f * s, cy - 0.35f * s);
                path.quadTo(cx - 0.65f * s, cy - 0.65f * s, cx - 0.3f * s, cy - 0.65f * s);
                path.lineTo(cx + 0.3f * s, cy - 0.65f * s);
                path.quadTo(cx + 0.65f * s, cy - 0.65f * s, cx + 0.75f * s, cy - 0.35f * s);
                path.lineTo(cx + s, cy + 0.35f * s);
                path.close();
                cv.drawPath(path, p);
                p.setStyle(Paint.Style.FILL);
                cv.drawCircle(cx - 0.5f * s, cy + 0.5f * s, 0.24f * s, p);
                cv.drawCircle(cx + 0.5f * s, cy + 0.5f * s, 0.24f * s, p);
                break;
            case 3:
                p.setStyle(Paint.Style.FILL);
                float[] d = {-1f, 0.15f};
                for (float dx : d) {
                    for (float dy : d) {
                        rf.set(cx + dx * s, cy + dy * s, cx + (dx + 0.85f) * s, cy + (dy + 0.85f) * s);
                        cv.drawRoundRect(rf, 0.22f * s, 0.22f * s, p);
                    }
                }
                break;
            case 4:
                path.reset();
                path.moveTo(cx - 0.8f * s, cy + 0.9f * s);
                path.lineTo(cx + 0.1f * s, cy - 1.0f * s);
                path.lineTo(cx + 0.8f * s, cy + 0.9f * s);
                path.lineTo(cx, cy + 0.45f * s);
                path.close();
                cv.drawPath(path, p);
                break;
            default:
                cv.drawCircle(cx, cy, 0.5f * s, p);
                for (int k = 0; k < 8; k++) {
                    double a = Math.toRadians(k * 45);
                    cv.drawLine(cx + (float) Math.cos(a) * 0.78f * s, cy + (float) Math.sin(a) * 0.78f * s,
                            cx + (float) Math.cos(a) * 1.1f * s, cy + (float) Math.sin(a) * 1.1f * s, p);
                }
        }
        p.setStyle(Paint.Style.FILL);
    }

    private void drawModernChrome() {
        float dxr = -blk(0f, 0.5f) * 16 * u;
        float dyt = -blk(0f, 0.5f) * 14 * u;
        // trilho lateral
        cv.save();
        cv.translate(dxr, 0);
        rf.set(X(2.5f), Y(2.5f), X(13.1f), Y(97.5f));
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xF00D1626);
        cv.drawRoundRect(rf, 4.2f * u, 4.2f * u, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(0.16f * u);
        p.setColor(0xFF1F2E49);
        cv.drawRoundRect(rf, 4.2f * u, 4.2f * u, p);
        // logo (velocimetro)
        rf.set(X(7.8f - 2.5f), Y(8.6f - 2.5f), X(7.8f + 2.5f), Y(8.6f + 2.5f));
        p.setStrokeWidth(0.8f * u);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(0xFF1B2A47);
        cv.drawArc(rf, 135, 270, false, p);
        p.setShader(gaugeSweep);
        cv.drawArc(rf, 135, 200, false, p);
        p.setShader(null);
        p.setColor(Color.WHITE);
        cv.drawLine(X(7.8f), Y(8.6f), X(9.2f), Y(7.7f), p);
        p.setStyle(Paint.Style.FILL);
        String[] names = {"In\u00edcio", "M\u00fasica", "Garagem", "Apps", "Navega\u00e7\u00e3o", "Ajustes"};
        float[] ys = {20.9f, 32.9f, 44.9f, 56.9f, 68.9f, 90.1f};
        for (int k = 0; k < 6; k++) {
            boolean act = k == 0;
            p.setColor(act ? accent : 0xFF121E33);
            cv.drawCircle(X(7.8f), Y(ys[k]), 3.75f * u, p);
            icon(k, X(7.8f), Y(ys[k]), 1.6f * u, act ? Color.WHITE : 0xFF9FB0C8);
            txt(names[k], 7.8f, ys[k] + 6.0f, 1.45f, act ? Color.WHITE : 0xFF7D8DA6, Paint.Align.CENTER, norm);
            railRect[k].set(X(2.8f), Y(ys[k] - 4.2f), X(12.8f), Y(ys[k] + 7.2f));
        }
        cv.restore();
        // relogio e GPS
        cv.save();
        cv.translate(0, dyt);
        txt(clock, 16.7f, 9.2f, 6.4f, Color.WHITE, Paint.Align.LEFT, bold);
        txt(date, 17f, 12.4f, 2.1f, MUTED, Paint.Align.LEFT, norm);
        rf.set(X(146.3f), Y(5.3f), X(175.5f), Y(10.6f));
        gpsRect.set(rf);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF0F1A2C);
        cv.drawRoundRect(rf, 2.65f * u, 2.65f * u, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(0.16f * u);
        p.setColor(0xFF1F2E49);
        cv.drawRoundRect(rf, 2.65f * u, 2.65f * u, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(gpsOn ? 0xFF2FD37A : 0xFF8091A8);
        cv.drawCircle(X(149.5f), Y(7.95f), 0.85f * u, p);
        txt(gpsOn ? "GPS ativo" : "GPS desligado", 151.6f, 8.6f, 1.95f, 0xFFDCE6F5, Paint.Align.LEFT, bold);
        txt(gpsText.length() > 22 ? "" : "", 170f, 8.6f, 1.7f, MUTED, Paint.Align.RIGHT, norm);
        switchRect.set(X(116), Y(5.3f), X(143), Y(10.6f));
        p.setStyle(Paint.Style.FILL);
        p.setColor(accent);
        cv.drawRoundRect(switchRect, 2.65f * u, 2.65f * u, p);
        txt("\u21c4 Cl\u00e1ssica", 129.5f, 8.6f, 1.95f, Color.WHITE, Paint.Align.CENTER, bold);
        cv.restore();
    }

    private void drawModernCards(float se) {
        if (se >= 0.99f) return;
        // carro
        cv.save();
        cv.translate(-se * 70f * u, blk(0.12f, 0.55f) * 22f * u);
        drawModernCarCard();
        cv.restore();
        // velocimetro
        cv.save();
        cv.translate(0, blk(0.18f, 0.55f) * 22f * u - se * 70f * u);
        drawModernSpeedCard();
        cv.restore();
        // mapa
        cv.save();
        cv.translate(se * 70f * u + blk(0.24f, 0.55f) * 30f * u, 0);
        drawModernMapCard();
        cv.restore();
        // estrada
        cv.save();
        cv.translate(0, blk(0.3f, 0.55f) * 22f * u + se * 40f * u);
        card(16.4f, 57.7f, 106.7f, 20.9f);
        drawRoad(16.4f, 57.7f, 106.7f, 20.9f);
        cv.restore();
        // musica
        cv.save();
        cv.translate(0, blk(0.36f, 0.55f) * 22f * u + se * 40f * u);
        drawModernMusicCard();
        cv.restore();
        // atalhos
        cv.save();
        cv.translate(0, blk(0.42f, 0.55f) * 22f * u + se * 30f * u);
        drawModernShortcuts();
        cv.restore();
    }

    private void drawModernCarCard() {
        float x = 16.4f, y = 13.9f, w = 47.3f, h = 41.7f;
        card(x, y, w, h);
        carRect.set(X(x), Y(y), X(x + w), Y(y + h));
        txt(carName, x + 3.3f, y + 4.7f, 2.4f, Color.WHITE, Paint.Align.LEFT, bold);
        txt("Toque para abrir a garagem", x + 3.3f, y + 7.3f, 1.55f, MUTED, Paint.Align.LEFT, norm);
        float cxp = x + 3.3f;
        chip(cxp, y + 9.6f, "RAM " + ramFree + "%");
        chip(cxp + 10.6f, y + 9.6f, hasAlt ? "ALT " + alt + " m" : "ALT -");
        chip(cxp + 21.2f, y + 9.6f, heading >= 0 ? "RUMO " + CARD[Math.round(heading / 45f) % 8] : "RUMO -");
        float ccx = x + w / 2f, ccy = 49.4f;
        // disco luminoso
        cv.save();
        cv.translate(X(ccx), Y(ccy));
        cv.scale(1f, 0.17f);
        p.setStyle(Paint.Style.FILL);
        p.setShader(discShader);
        cv.drawCircle(0, 0, 20.5f * u, p);
        p.setShader(null);
        cv.restore();
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        rf.set(X(ccx - 19.5f), Y(ccy - 3.3f), X(ccx + 19.5f), Y(ccy + 3.3f));
        p.setStrokeWidth(0.28f * u);
        p.setColor((accent & 0x00FFFFFF) | 0xB4000000);
        cv.drawOval(rf, p);
        rf.set(X(ccx - 16.5f), Y(ccy - 2.7f), X(ccx + 16.5f), Y(ccy + 2.7f));
        p.setStrokeWidth(0.2f * u);
        p.setColor((accent & 0x00FFFFFF) | 0x55000000);
        cv.drawOval(rf, p);
        rf.set(X(ccx - 19.5f), Y(ccy - 3.3f), X(ccx + 19.5f), Y(ccy + 3.3f));
        p.setStrokeWidth(0.5f * u);
        p.setColor(0xFFFFFFFF);
        p.setAlpha(190);
        cv.drawArc(rf, (phase * 70f) % 360f, 60f, false, p);
        p.setAlpha(255);
        p.setStyle(Paint.Style.FILL);
        // carro
        float ce = outCubic((intro - 0.1f) / 0.7f);
        if (car != null && ce > 0f) {
            float wv = 41f * u;
            float hv = wv * car.getHeight() / car.getWidth();
            float bob = light ? 0f : (float) Math.sin(phase * 1.3f) * 0.35f * u;
            float cxx = X(ccx) + (1f - ce) * (-8 * u);
            float bottom = Y(48.8f) + bob;
            rf.set(cxx - wv / 2f, bottom - hv, cxx + wv / 2f, bottom);
            p.setColor(Color.WHITE);
            drawCarBitmap((int) (255 * ce));
            if (plateBmp != null && plateQuad != null) {
                for (int k = 0; k < 4; k++) {
                    plateDst[2 * k] = rf.left + plateQuad[2 * k] * rf.width();
                    plateDst[2 * k + 1] = rf.top + plateQuad[2 * k + 1] * rf.height();
                }
                if (plateM.setPolyToPoly(plateSrc, 0, plateDst, 0, 4)) cv.drawBitmap(plateBmp, plateM, p);
            }
            p.setAlpha(255);
        }
        lampRect.setEmpty();
        if (carLit != null) {
            lampRect.set(X(x + w - 25.4f), Y(y + 2.6f), X(x + w - 14.4f), Y(y + 6.2f));
            p.setColor(lit > 0.5f ? accent : 0xFF121E33);
            cv.drawRoundRect(lampRect, 1.8f * u, 1.8f * u, p);
            txt("Far\u00f3is", x + w - 19.9f, y + 5.2f, 1.45f, 0xFFFFFFFF, Paint.Align.CENTER, bold);
        }
        // selo da garagem
        rf.set(X(x + w - 13.4f), Y(y + 2.6f), X(x + w - 2.6f), Y(y + 6.2f));
        p.setColor(0xFF121E33);
        cv.drawRoundRect(rf, 1.8f * u, 1.8f * u, p);
        icon(2, X(x + w - 10.6f), Y(y + 4.4f), 0.95f * u, accent);
        txt("Garagem", x + w - 7.2f, y + 5.2f, 1.45f, 0xFFDCE6F5, Paint.Align.CENTER, bold);
    }

    private void drawModernSpeedCard() {
        float x = 66.1f, y = 13.9f, w = 57f, h = 41.7f;
        card(x, y, w, h);
        float cx = 94.6f, cy = 37.3f, R = 16.4f;
        rf.set(X(cx - R), Y(cy - R), X(cx + R), Y(cy + R));
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(2.7f * u);
        p.setShader(null);
        p.setColor(0xFF17243E);
        cv.drawArc(rf, 135, 270, false, p);
        float frac = clamp01(dispSpeed / 180f);
        if (frac > 0.004f) {
            p.setShader(gaugeSweep);
            cv.drawArc(rf, 135, 270 * frac, false, p);
            p.setShader(null);
        }
        for (int i = 0; i <= 36; i++) {
            boolean major = i % 4 == 0;
            double a = Math.toRadians(135 + i * 7.5);
            float c = (float) Math.cos(a), sn = (float) Math.sin(a);
            float r1 = R - 2.9f, r2 = R - (major ? 4.6f : 4.0f);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(0.22f * u);
            p.setStrokeCap(Paint.Cap.BUTT);
            p.setColor(0xFF34476E);
            cv.drawLine(X(cx + c * r1), Y(cy + sn * r1), X(cx + c * r2), Y(cy + sn * r2), p);
            if (major) {
                txt(String.valueOf(i * 5), cx + c * (R - 7.2f), cy + sn * (R - 7.2f) + 0.55f, 1.45f, MUTED, Paint.Align.CENTER, norm);
            }
        }
        txt(String.valueOf(Math.round(dispSpeed)), cx, cy + 3.2f, 10.3f, Color.WHITE, Paint.Align.CENTER, bold);
        txt("km/h", cx, cy + 6.6f, 2.0f, MUTED, Paint.Align.CENTER, norm);
        txt("VIAGEM", x + 3.4f, y + 4.9f, 1.55f, MUTED, Paint.Align.LEFT, norm);
        txt(String.format(Locale.US, "%.1f", tripKm).replace('.', ',') + " km", x + 3.4f, y + 8.5f, 3.1f, Color.WHITE, Paint.Align.LEFT, bold);
        txt("M\u00c1XIMA", x + w - 3.4f, y + 4.9f, 1.55f, MUTED, Paint.Align.RIGHT, norm);
        txt(maxSpeed + " km/h", x + w - 3.4f, y + 8.5f, 3.1f, Color.WHITE, Paint.Align.RIGHT, bold);
        // botao do modo esportivo
        float bx1 = 96f, by1 = 48.1f, bx2 = 121.4f, by2 = 53.6f;
        sportRect.set(X(bx1 - 1f), Y(by1 - 1f), X(bx2 + 1f), Y(by2 + 1f));
        float pulse = light ? 0.6f : 0.5f + 0.5f * (float) Math.sin(phase * 3f);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFFF2D3D);
        p.setAlpha((int) (35 + 55 * pulse));
        rg.set(X(bx1) - 0.7f * u, Y(by1) - 0.7f * u, X(bx2) + 0.7f * u, Y(by2) + 0.7f * u);
        cv.drawRoundRect(rg, 3.2f * u, 3.2f * u, p);
        p.setAlpha(255);
        rf.set(X(bx1), Y(by1), X(bx2), Y(by2));
        p.setShader(new LinearGradient(X(bx1), 0, X(bx2), 0, 0xFFFF3B4A, 0xFFB5001F, Shader.TileMode.CLAMP));
        cv.drawRoundRect(rf, 2.75f * u, 2.75f * u, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(0.2f * u);
        p.setColor(0x66FFFFFF);
        cv.drawRoundRect(rf, 2.75f * u, 2.75f * u, p);
        rg.set(X(bx1 + 1.8f), Y(by2 - 3.7f), X(bx1 + 4.6f), Y(by2 - 0.9f));
        p.setStrokeWidth(0.45f * u);
        p.setColor(Color.WHITE);
        cv.drawArc(rg, 180, 180, false, p);
        cv.drawLine(X(bx1 + 3.2f), Y(by2 - 2.3f), X(bx1 + 4.1f), Y(by2 - 3.2f), p);
        p.setStyle(Paint.Style.FILL);
        txt("MODO ESPORTIVO", bx1 + 4.6f + (bx2 - bx1 - 4.6f) / 2f, (by1 + by2) / 2f + 0.8f, 2.05f, Color.WHITE, Paint.Align.CENTER, bold);
    }

    private void drawModernMapCard() {
        float x = 125.4f, y = 13.9f, w = 50.1f, h = 41.7f;
        card(x, y, w, h);
        mapRect.set(X(x), Y(y), X(x + w), Y(y + h));
        cv.save();
        rf.set(X(x), Y(y), X(x + w), Y(y + h));
        path.reset();
        path.addRoundRect(rf, 3.3f * u, 3.3f * u, Path.Direction.CW);
        cv.clipPath(path);
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF0B1322);
        cv.drawRect(rf, p);
        float mcx = X(x + w / 2f), mcy = Y(y + h * 0.62f);
        float sc = u / 14f;
        cv.save();
        cv.translate(mcx, mcy);
        if (hasFix) cv.rotate(-mapHeadDisp);
        float step = 120f;
        float range = 900f;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.BUTT);
        int gx0 = (int) Math.floor((curX - range) / step);
        for (int gi = gx0; gi * step < curX + range; gi++) {
            float sx = (gi * step - curX) * sc;
            p.setStrokeWidth((((gi % 3) + 3) % 3 == 0 ? 0.5f : 0.22f) * u);
            p.setColor(0xFF16233A);
            cv.drawLine(sx, -range * sc, sx, range * sc, p);
        }
        int gy0 = (int) Math.floor((curY - range) / step);
        for (int gi = gy0; gi * step < curY + range; gi++) {
            float sy = -(gi * step - curY) * sc;
            p.setStrokeWidth((((gi % 3) + 3) % 3 == 0 ? 0.5f : 0.22f) * u);
            p.setColor(0xFF16233A);
            cv.drawLine(-range * sc, sy, range * sc, sy, p);
        }
        if (hasFix && trailN > 1) {
            path.reset();
            path.moveTo((trailX[0] - curX) * sc, -(trailY[0] - curY) * sc);
            for (int i = 1; i < trailN; i++) path.lineTo((trailX[i] - curX) * sc, -(trailY[i] - curY) * sc);
            path.lineTo(0, 0);
            p.setStrokeWidth(0.8f * u);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setColor(accent);
            cv.drawPath(path, p);
        }
        cv.restore();
        // seta do carro
        p.setStyle(Paint.Style.FILL);
        p.setColor((accent & 0x00FFFFFF) | 0x30000000);
        cv.drawCircle(mcx, mcy, 3.6f * u, p);
        p.setColor(Color.WHITE);
        path.reset();
        path.moveTo(mcx, mcy - 2.0f * u);
        path.lineTo(mcx + 1.3f * u, mcy + 1.6f * u);
        path.lineTo(mcx, mcy + 0.9f * u);
        path.lineTo(mcx - 1.3f * u, mcy + 1.6f * u);
        path.close();
        cv.drawPath(path, p);
        cv.restore();
        txt("Mini mapa", x + 2.6f, y + 4.9f, 1.9f, Color.WHITE, Paint.Align.LEFT, bold);
        if (!hasFix) txt("Aguardando sinal do GPS...", x + w / 2f, y + 17f, 1.8f, MUTED, Paint.Align.CENTER, norm);
        // bussola
        float bx = x + w - 5.1f, by = y + 5.1f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF121E33);
        cv.drawCircle(X(bx), Y(by), 2.9f * u, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(0.16f * u);
        p.setColor(0xFF22304A);
        cv.drawCircle(X(bx), Y(by), 2.9f * u, p);
        p.setStyle(Paint.Style.FILL);
        double na = Math.toRadians(-mapHeadDisp - 90);
        txt("N", bx + (float) Math.cos(na) * 1.5f, by + (float) Math.sin(na) * 1.5f + 0.55f, 1.5f, Color.WHITE, Paint.Align.CENTER, bold);
        // faixa inferior
        rf.set(X(x + 2.6f), Y(y + h - 5.4f), X(x + w - 2.6f), Y(y + h - 1.6f));
        p.setColor(0xEB0F1A2C);
        cv.drawRoundRect(rf, 1.9f * u, 1.9f * u, p);
        String hd = heading >= 0 ? "Rumo " + heading + "\u00b0" : "Rumo -";
        txt(hd + "   \u2022   toque para abrir a navega\u00e7\u00e3o", x + w / 2f, y + h - 2.9f, 1.55f, 0xFFDCE6F5, Paint.Align.CENTER, norm);
    }

    private void drawRoad(float x, float y, float w, float h) {
        cv.save();
        rf.set(X(x), Y(y), X(x + w), Y(y + h));
        path.reset();
        path.addRoundRect(rf, 3.3f * u, 3.3f * u, Path.Direction.CW);
        cv.clipPath(path);
        p.setStyle(Paint.Style.FILL);
        p.setShader(skyShader);
        cv.drawRect(rf, p);
        p.setShader(null);
        // estrelas
        p.setColor(Color.WHITE);
        for (int i = 0; i < starX.length; i++) {
            p.setAlpha((int) (255 * starA[i]));
            cv.drawCircle(X(x + starX[i] * w), Y(y + 0.5f + starY[i] * 6f), 0.09f * u + (i % 3) * 0.03f * u, p);
        }
        p.setAlpha(255);
        float cx = x + w / 2f, hz = y + 5.2f, bot = y + h;
        // colinas
        p.setColor(0xFF0A1224);
        path.reset();
        path.moveTo(X(x), Y(bot));
        path.lineTo(X(x), Y(hz + 1.6f));
        path.lineTo(X(x + 14f), Y(hz + 1.4f));
        path.lineTo(X(x + 24f), Y(hz - 1.3f));
        path.lineTo(X(x + 36f), Y(hz - 3.0f));
        path.lineTo(X(cx - 9f), Y(hz - 0.2f));
        path.lineTo(X(cx + 9f), Y(hz - 0.2f));
        path.lineTo(X(x + w - 36f), Y(hz - 3.0f));
        path.lineTo(X(x + w - 24f), Y(hz - 1.3f));
        path.lineTo(X(x + w - 14f), Y(hz + 1.4f));
        path.lineTo(X(x + w), Y(hz + 1.6f));
        path.lineTo(X(x + w), Y(bot));
        path.close();
        cv.drawPath(path, p);
        // pista
        p.setShader(roadShader);
        path.reset();
        path.moveTo(X(cx - 3.4f), Y(hz));
        path.lineTo(X(cx + 3.4f), Y(hz));
        path.lineTo(X(cx + 32f), Y(bot));
        path.lineTo(X(cx - 32f), Y(bot));
        path.close();
        cv.drawPath(path, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(0.6f * u);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor((accent & 0x00FFFFFF) | 0x8C000000);
        cv.drawLine(X(cx - 3.4f), Y(hz), X(cx - 32f), Y(bot), p);
        cv.drawLine(X(cx + 3.4f), Y(hz), X(cx + 32f), Y(bot), p);
        p.setStyle(Paint.Style.FILL);
        // faixas e refletores em movimento
        int n = 8;
        for (int k = 0; k < n; k++) {
            float t0 = (k + roadOff) / n;
            float t1 = t0 + 0.055f;
            float ya = hz + (bot - hz) * t0 * t0, yb = hz + (bot - hz) * Math.min(1f, t1) * Math.min(1f, t1);
            float wa = 0.12f + 0.75f * t0, wb = 0.12f + 0.75f * Math.min(1f, t1);
            p.setColor(0xFFDCE6F5);
            p.setAlpha((int) (60 + 195 * Math.min(1f, t0 * 1.6f)));
            path.reset();
            path.moveTo(X(cx - wa), Y(ya));
            path.lineTo(X(cx + wa), Y(ya));
            path.lineTo(X(cx + wb), Y(yb));
            path.lineTo(X(cx - wb), Y(yb));
            path.close();
            cv.drawPath(path, p);
            float tt = (k + roadOff + 0.5f) / n;
            if (tt < 1f) {
                float yy = hz + (bot - hz) * tt * tt;
                float off = 3.4f + (32f - 3.4f) * tt + 1.0f + 2.6f * tt;
                p.setColor(accent);
                p.setAlpha((int) (60 + 195 * Math.min(1f, tt * 1.4f)));
                cv.drawCircle(X(cx - off), Y(yy), (0.1f + 0.45f * tt) * u, p);
                cv.drawCircle(X(cx + off), Y(yy), (0.1f + 0.45f * tt) * u, p);
            }
        }
        p.setAlpha(255);
        // carro visto de tras
        float sway = light ? 0f : (float) Math.sin(phase * 0.8f) * 1.4f;
        float k = 0.108f * u;
        cv.save();
        cv.translate(X(cx - 5.4f + sway), Y(bot - 9.6f));
        cv.scale(k, k);
        p.setColor(0x66000000);
        rf.set(-4f, 50f, 104f, 62f);
        cv.drawOval(rf, p);
        p.setColor(0xFF1B2436);
        rf.set(5f, 28f, 95f, 52f);
        cv.drawRoundRect(rf, 9f, 9f, p);
        p.setColor(0xFF141B2B);
        path.reset();
        path.moveTo(20f, 28f);
        path.lineTo(30f, 6f);
        path.lineTo(70f, 6f);
        path.lineTo(80f, 28f);
        path.close();
        cv.drawPath(path, p);
        p.setColor(0xFF070B14);
        path.reset();
        path.moveTo(26f, 26f);
        path.lineTo(33f, 11f);
        path.lineTo(67f, 11f);
        path.lineTo(74f, 26f);
        path.close();
        cv.drawPath(path, p);
        p.setColor(0x55FF2D3D);
        rf.set(3f, 30f, 36f, 44f);
        cv.drawRoundRect(rf, 6f, 6f, p);
        rf.set(64f, 30f, 97f, 44f);
        cv.drawRoundRect(rf, 6f, 6f, p);
        p.setColor(0xFFFF2D3D);
        rf.set(8f, 33f, 32f, 40f);
        cv.drawRoundRect(rf, 3f, 3f, p);
        rf.set(68f, 33f, 92f, 40f);
        cv.drawRoundRect(rf, 3f, 3f, p);
        p.setColor(0xFFEEEEEE);
        rf.set(40f, 40f, 60f, 48f);
        cv.drawRoundRect(rf, 1.5f, 1.5f, p);
        p.setColor(0xFF05080C);
        rf.set(12f, 50f, 28f, 58f);
        cv.drawRoundRect(rf, 2f, 2f, p);
        rf.set(72f, 50f, 88f, 58f);
        cv.drawRoundRect(rf, 2f, 2f, p);
        cv.restore();
        cv.restore();
        txt("Estrada", x + 2.6f, y + 4.9f, 2.0f, Color.WHITE, Paint.Align.LEFT, bold);
        txt("anima\u00e7\u00e3o sem fim, segue a sua velocidade", x + 2.6f, y + 7.4f, 1.45f, MUTED, Paint.Align.LEFT, norm);
    }

    private void drawModernMusicCard() {
        float x = 125.4f, y = 57.7f, w = 50.1f, h = 20.9f;
        card(x, y, w, h);
        miniRect.set(X(x), Y(y), X(x + w), Y(y + h));
        rf.set(X(128.2f), Y(60.5f), X(143.5f), Y(75.8f));
        if (nowArt != null) {
            cv.save();
            path.reset();
            path.addRoundRect(rf, 2.4f * u, 2.4f * u, Path.Direction.CW);
            cv.clipPath(path);
            p.setColor(Color.WHITE);
            cv.drawBitmap(nowArt, null, rf, p);
            cv.restore();
        } else {
            p.setStyle(Paint.Style.FILL);
            p.setShader(null);
            p.setColor(mix(accent, 0xFF0B1220, 0.55f));
            cv.drawRoundRect(rf, 2.4f * u, 2.4f * u, p);
            p.setColor((Color.WHITE & 0x00FFFFFF) | 0x33000000);
            cv.drawCircle(rf.centerX(), rf.centerY(), 3.7f * u, p);
            p.setColor(Color.WHITE);
            cv.drawCircle(rf.centerX(), rf.centerY(), 1.25f * u, p);
        }
        txt(fit(nowTitle, 2.2f, bold, 27), 145.7f, 64.4f, 2.2f, Color.WHITE, Paint.Align.LEFT, bold);
        txt(fit(nowArtist, 1.7f, norm, 27), 145.7f, 67.2f, 1.7f, MUTED, Paint.Align.LEFT, norm);
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        rf.set(X(145.7f), Y(69.1f), X(172.2f), Y(69.95f));
        p.setColor(0xFF22304A);
        cv.drawRoundRect(rf, 0.43f * u, 0.43f * u, p);
        float fx = X(145.7f) + (X(172.2f) - X(145.7f)) * clamp01(nowProgress);
        rf.set(X(145.7f), Y(69.1f), fx, Y(69.95f));
        p.setColor(accent);
        cv.drawRoundRect(rf, 0.43f * u, 0.43f * u, p);
        p.setColor(Color.WHITE);
        cv.drawCircle(fx, Y(69.5f), 0.95f * u, p);
        float cy = 73.8f;
        float[] cxs = {148.5f, 158.9f, 169.4f};
        float[] rs = {1.95f, 2.65f, 1.95f};
        for (int i = 0; i < 3; i++) {
            p.setColor(i == 1 ? accent : 0xFF121E33);
            cv.drawCircle(X(cxs[i]), Y(cy), rs[i] * u, p);
        }
        glyph(0, cxs[0], cy, rs[0]);
        glyph(nowPlaying ? 3 : 2, cxs[1], cy, rs[1]);
        glyph(1, cxs[2], cy, rs[2]);
        prevRect.set(X(cxs[0] - 3f), Y(70.5f), X(cxs[0] + 3f), Y(77.5f));
        playRect.set(X(cxs[1] - 3.4f), Y(70.5f), X(cxs[1] + 3.4f), Y(77.5f));
        nextRect.set(X(cxs[2] - 3f), Y(70.5f), X(cxs[2] + 3f), Y(77.5f));
    }

    private void drawModernShortcuts() {
        float y1 = 81.1f, h = 13.9f, tw = 24.9f, gap = 1.95f, x0 = 16.4f;
        for (int i = 0; i <= SLOTS; i++) {
            float x = x0 + i * (tw + gap);
            slotRect[i].set(X(x), Y(y1), X(x + tw), Y(y1 + h));
            float press = i == pressIdx ? pressAmt : 0f;
            cv.save();
            if (press > 0f) {
                float sc = 1f - 0.05f * press;
                cv.scale(sc, sc, X(x + tw / 2f), Y(y1 + h / 2f));
            }
            rf.set(X(x), Y(y1), X(x + tw), Y(y1 + h));
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            p.setColor(press > 0f ? mix(0xFFFFFFFF, 0xFF0F1A2C, 0.12f * press) : 0xE00F1A2C);
            cv.drawRoundRect(rf, 3.3f * u, 3.3f * u, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(0.16f * u);
            p.setColor(i == SLOTS ? accent : 0xFF1F2E49);
            cv.drawRoundRect(rf, 3.3f * u, 3.3f * u, p);
            p.setStyle(Paint.Style.FILL);
            float icx = x + tw / 2f, icy = y1 + 5.4f;
            if (i == SLOTS) {
                icon(3, X(icx), Y(icy), 1.9f * u, accent);
                txt("Todos os apps", icx, y1 + 11.4f, 1.95f, 0xFFDCE6F5, Paint.Align.CENTER, bold);
            } else if (icons[i] != null) {
                icons[i].setBounds((int) X(icx - 3.1f), (int) Y(icy - 3.1f), (int) X(icx + 3.1f), (int) Y(icy + 3.1f));
                icons[i].draw(cv);
                txt(fit(labels[i], 1.95f, bold, tw - 3f), icx, y1 + 11.4f, 1.95f, 0xFFDCE6F5, Paint.Align.CENTER, bold);
            } else {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(0.28f * u);
                p.setColor(0xFF2A3C5F);
                cv.drawCircle(X(icx), Y(icy), 2.7f * u, p);
                p.setStyle(Paint.Style.FILL);
                txt("+", icx, icy + 1.3f, 3.6f, MUTED, Paint.Align.CENTER, norm);
                txt("+ Atalho", icx, y1 + 11.4f, 1.95f, MUTED, Paint.Align.CENTER, bold);
            }
            cv.restore();
        }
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
                if (sport && sportT > 0.5f && revRect.contains(downX, downY)) {
                    revPressed = true;
                    if (listener != null) listener.onRev(true);
                    wake();
                    return true;
                }
                int i = hitSlot(downX, downY);
                pressIdx = i;
                pressing = i >= 0;
                wake();
                if (i >= 0 && i < SLOTS) handler.postDelayed(longPress, 650);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (Math.abs(e.getX() - downX) > 24 || Math.abs(e.getY() - downY) > 24) {
                    handler.removeCallbacks(longPress);
                    pressing = false;
                    wake();
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (revPressed) {
                    revPressed = false;
                    if (listener != null) listener.onRev(false);
                    wake();
                    return true;
                }
                handler.removeCallbacks(longPress);
                pressing = false;
                wake();
                if (!longFired) click(e.getX(), e.getY());
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (revPressed) {
                    revPressed = false;
                    if (listener != null) listener.onRev(false);
                    wake();
                    return true;
                }
                handler.removeCallbacks(longPress);
                pressing = false;
                wake();
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    private void click(float x, float y) {
        if (sport && sportT > 0.5f && gaugeRect.contains(x, y)) {
            setSport(false);
            return;
        }
        if (sport && sportT > 0.5f && profileRect.contains(x, y)) {
            if (listener != null) listener.onEngineProfile();
            return;
        }
        if (!sport && sportT < 0.5f && sportRect.contains(x, y)) {
            setSport(true);
            return;
        }
        if (listener == null) return;
        if (!sport && lampRect.contains(x, y)) {
            listener.onLamp();
            return;
        }
        if (!sport && switchRect.contains(x, y)) {
            listener.onToggleLayout();
            return;
        }
        if (layout == 1) {
            for (int k = 0; k < 6; k++) {
                if (railRect[k].contains(x, y)) {
                    if (k == 1) listener.onMusic();
                    else if (k == 2) listener.onCar();
                    else if (k == 3) listener.onApps();
                    else if (k == 4) listener.onNav();
                    else if (k == 5) listener.onSettings();
                    return;
                }
            }
            if (!sport && mapRect.contains(x, y)) {
                listener.onNav();
                return;
            }
        }
        int i = hitSlot(x, y);
        if (i >= 0 && i < SLOTS) listener.onShortcut(i, false);
        else if (i == SLOTS) listener.onApps();
        else if (setRect.contains(x, y)) listener.onSettings();
        else if (gpsRect.contains(x, y)) listener.onGps();
        else if (playRect.contains(x, y)) listener.onPlayPause();
        else if (prevRect.contains(x, y)) listener.onPrev();
        else if (nextRect.contains(x, y)) listener.onNext();
        else if (miniRect.contains(x, y)) listener.onMusic();
        else if (!sport && carRect.contains(x, y)) listener.onCar();
    }
}
