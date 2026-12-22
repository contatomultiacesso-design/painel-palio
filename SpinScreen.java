package br.com.painel;

import android.content.Context;
import android.graphics.*;
import android.view.MotionEvent;
import android.view.View;
import java.io.File;
import java.util.*;

/** Giro 360 com fotos tiradas ao redor do carro. Arraste para girar. */
class SpinScreen extends View {
    interface Host { void onSpinClose(); void onSpinPick(); }

    private final Host host;
    private final List<Bitmap> frames = new ArrayList<Bitmap>();
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF close = new RectF(), pick = new RectF(), dst = new RectF();
    private float pos, lastX;
    private boolean touching, moved;
    private int generation;

    SpinScreen(Context c, Host h) { super(c); host = h; setClickable(true); }

    void load(final File dir) {
        frames.clear();
        pos = 0;
        final int gen = ++generation;
        invalidate();
        new Thread(new Runnable() {
            public void run() {
                File[] files = dir.listFiles();
                if (files == null) return;
                Arrays.sort(files);
                for (File f : files) {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inPreferredConfig = Bitmap.Config.RGB_565;
                    final Bitmap b;
                    try {
                        b = BitmapFactory.decodeFile(f.getPath(), o);
                    } catch (OutOfMemoryError e) {
                        return; // central sem memoria: gira com as fotos ja carregadas
                    }
                    if (b != null) post(new Runnable() {
                        public void run() { if (gen == generation) { frames.add(b); invalidate(); } }
                    });
                }
            }
        }).start();
    }

    void release() { generation++; frames.clear(); }

    private void button(Canvas c, RectF r, String s, float u) {
        p.setColor(0xFF1B2A47);
        c.drawRoundRect(r, 2 * u, 2 * u, p);
        p.setColor(Color.WHITE);
        p.setTextSize(3.2f * u);
        c.drawText(s, r.centerX(), r.centerY() + 1.1f * u, p);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), u = Math.min(w / 160f, h / 90f);
        c.drawColor(0xFF070B12);
        p.setTextAlign(Paint.Align.CENTER);
        if (frames.isEmpty()) {
            p.setColor(Color.WHITE);
            p.setTextSize(3.4f * u);
            c.drawText("Tire de 24 a 36 fotos dando uma volta no carro,", w / 2, h / 2 - 3 * u, p);
            c.drawText("depois toque em Escolher fotos e marque todas.", w / 2, h / 2 + 3 * u, p);
        } else {
            int n = frames.size();
            Bitmap b = frames.get(((int) Math.floor(pos) % n + n) % n);
            float s = Math.min(w / b.getWidth(), h * 0.76f / b.getHeight());
            float bw = b.getWidth() * s, bh = b.getHeight() * s;
            dst.set((w - bw) / 2, (h - bh) / 2, (w + bw) / 2, (h + bh) / 2);
            c.drawBitmap(b, null, dst, p);
            p.setColor(0xFF8091A8);
            p.setTextSize(2.8f * u);
            c.drawText("Arraste para girar  \u2022  " + n + " fotos", w / 2, h - 3 * u, p);
        }
        close.set(w - 30 * u, 3 * u, w - 3 * u, 11 * u);
        pick.set(3 * u, 3 * u, 40 * u, 11 * u);
        button(c, close, "Fechar", u);
        button(c, pick, "Escolher fotos", u);
        // gira sozinho enquanto ninguem arrasta
        if (frames.size() > 1 && !touching && !moved && isShown()) {
            pos += 0.12f;
            postInvalidateDelayed(16);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        if (e.getAction() == MotionEvent.ACTION_DOWN) {
            if (close.contains(x, y)) host.onSpinClose();
            else if (pick.contains(x, y)) host.onSpinPick();
            else { touching = true; lastX = x; }
        } else if (e.getAction() == MotionEvent.ACTION_MOVE && touching && !frames.isEmpty()) {
            float step = getWidth() / (float) (frames.size() * 1.5f);
            pos += (x - lastX) / step;
            lastX = x;
            moved = true;
            invalidate();
        } else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) {
            touching = false;
        }
        return true;
    }

    void restartAuto() { moved = false; touching = false; invalidate(); }
}
