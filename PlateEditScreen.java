package br.com.painel;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Tela para posicionar a placa sobre o carro: arraste os 4 cantos (ou a placa inteira). */
class PlateEditScreen extends FrameLayout {

    interface Host {
        void onPlateSave(float[] quad);
        void onPlateCancel();
        void onPlateReset();
    }

    private final Editor ed;
    private final Host host;

    PlateEditScreen(Context c, Host h) {
        super(c);
        host = h;
        setBackgroundColor(0xF20A1018);
        setClickable(true);
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(12), dp(20), dp(12));
        addView(col, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        TextView t = new TextView(c);
        t.setText("Posicionar a placa: arraste os 4 cantos sobre o para-choque (ou arraste a placa toda)");
        t.setTextColor(Color.WHITE);
        t.setTextSize(17);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        col.addView(t);
        ed = new Editor(c);
        LinearLayout.LayoutParams el = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        el.topMargin = dp(8);
        el.bottomMargin = dp(8);
        col.addView(ed, el);
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER);
        row.addView(btn(c, "Salvar", true, new Runnable() {
            @Override
            public void run() {
                host.onPlateSave(ed.q.clone());
            }
        }));
        row.addView(btn(c, "Restaurar padr\u00e3o", false, new Runnable() {
            @Override
            public void run() {
                host.onPlateReset();
            }
        }));
        row.addView(btn(c, "Cancelar", false, new Runnable() {
            @Override
            public void run() {
                host.onPlateCancel();
            }
        }));
        col.addView(row);
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private TextView btn(Context c, String s, boolean primary, final Runnable r) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextColor(Color.WHITE);
        t.setTextSize(15);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(22), dp(10), dp(22), dp(10));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(22));
        g.setColor(primary ? 0xFF2F7BFF : 0xFF142033);
        if (!primary) g.setStroke(dp(1), 0xFF22304A);
        t.setBackgroundDrawable(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(6);
        lp.rightMargin = dp(6);
        t.setLayoutParams(lp);
        t.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                r.run();
            }
        });
        return t;
    }

    void open(Bitmap car, Bitmap plate, float[] quad) {
        ed.car = car;
        ed.plate = plate;
        ed.q = quad.clone();
        ed.invalidate();
    }

    void setQuad(float[] q) {
        ed.q = q.clone();
        ed.invalidate();
    }

    private class Editor extends View {
        Bitmap car, plate;
        float[] q = new float[8];
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Matrix m = new Matrix();
        private final Path path = new Path();
        private float left, top, sc;
        private int drag = -1;
        private float lastX, lastY;

        Editor(Context c) {
            super(c);
            p.setFilterBitmap(true);
        }

        private float px(int i) {
            return left + q[2 * i] * car.getWidth() * sc;
        }

        private float py(int i) {
            return top + q[2 * i + 1] * car.getHeight() * sc;
        }

        @Override
        protected void onDraw(Canvas c) {
            if (car == null) return;
            sc = Math.min(getWidth() / (float) car.getWidth(), getHeight() / (float) car.getHeight());
            left = (getWidth() - car.getWidth() * sc) / 2f;
            top = (getHeight() - car.getHeight() * sc) / 2f;
            m.reset();
            m.postScale(sc, sc);
            m.postTranslate(left, top);
            c.drawBitmap(car, m, p);
            if (plate != null) {
                float[] src = {0, 0, plate.getWidth(), 0, plate.getWidth(), plate.getHeight(), 0, plate.getHeight()};
                float[] dst = new float[8];
                for (int i = 0; i < 4; i++) {
                    dst[2 * i] = px(i);
                    dst[2 * i + 1] = py(i);
                }
                Matrix pm = new Matrix();
                if (pm.setPolyToPoly(src, 0, dst, 0, 4)) c.drawBitmap(plate, pm, p);
            }
            float d = getResources().getDisplayMetrics().density;
            path.reset();
            path.moveTo(px(0), py(0));
            for (int i = 1; i < 4; i++) path.lineTo(px(i), py(i));
            path.close();
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2 * d);
            p.setColor(0xFF2F7BFF);
            c.drawPath(path, p);
            for (int i = 0; i < 4; i++) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(Color.WHITE);
                c.drawCircle(px(i), py(i), 11 * d, p);
                p.setColor(0xFF2F7BFF);
                c.drawCircle(px(i), py(i), 6 * d, p);
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (car == null) return false;
            float d = getResources().getDisplayMetrics().density;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    drag = -1;
                    float best = 40 * d;
                    for (int i = 0; i < 4; i++) {
                        float dd = (float) Math.hypot(e.getX() - px(i), e.getY() - py(i));
                        if (dd < best) {
                            best = dd;
                            drag = i;
                        }
                    }
                    if (drag < 0) drag = 4;
                    lastX = e.getX();
                    lastY = e.getY();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = (e.getX() - lastX) / (car.getWidth() * sc);
                    float dy = (e.getY() - lastY) / (car.getHeight() * sc);
                    lastX = e.getX();
                    lastY = e.getY();
                    if (drag >= 0 && drag < 4) {
                        q[2 * drag] = Math.max(0f, Math.min(1f, q[2 * drag] + dx));
                        q[2 * drag + 1] = Math.max(0f, Math.min(1f, q[2 * drag + 1] + dy));
                    } else if (drag == 4) {
                        for (int i = 0; i < 4; i++) {
                            q[2 * i] = Math.max(0f, Math.min(1f, q[2 * i] + dx));
                            q[2 * i + 1] = Math.max(0f, Math.min(1f, q[2 * i + 1] + dy));
                        }
                    }
                    invalidate();
                    return true;
                default:
                    return true;
            }
        }
    }
}
