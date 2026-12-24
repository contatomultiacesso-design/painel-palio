package br.com.painel;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Estudio: carro no centro, farois, filtros e seletor de modelos. */
class GarageScreen extends FrameLayout {

    interface Host {
        void onGarageClose();
        void onGarageSelect(String id);
        void onGarageAdd();
        void onGarageSpin();
        void onGarageEdit(String id);
        void onLights(int mode);
        void onFilter(int filter);
        int lightsMode();
        int filter();
        boolean lite();
        String activeId();
    }

    private final Garage garage;
    private final Host host;
    private int accent = Theme.ACCENT[0];
    private final FrameLayout stage;
    private final ImageView off, on;
    private final LinearLayout cars, chips;
    private final ObjectAnimator breath;
    private ObjectAnimator fade;
    private String shown;
    private final Shadow shadow;

    GarageScreen(Context c, Garage g, Host h) {
        super(c);
        garage = g;
        host = h;
        setClickable(true);
        setBackgroundDrawable(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF05080F, 0xFF101A2E, 0xFF05080F}));
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(10), dp(16), dp(10));
        addView(root, new LayoutParams(-1, -1));

        LinearLayout head = new LinearLayout(c);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(text("Garagem", 22), new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(pill("+ Imagem", false, v -> host.onGarageAdd()));
        head.addView(pill("Giro 360", false, v -> host.onGarageSpin()));
        head.addView(pill("\u2715", false, v -> host.onGarageClose()));
        root.addView(head);

        stage = new FrameLayout(c);
        off = new ImageView(c);
        on = new ImageView(c);
        off.setScaleType(ImageView.ScaleType.FIT_CENTER);
        on.setScaleType(ImageView.ScaleType.FIT_CENTER);
        shadow = new Shadow(c);
        FrameLayout body = new FrameLayout(c);
        body.addView(off, new LayoutParams(-1, -1));
        body.addView(on, new LayoutParams(-1, -1));
        stage.addView(shadow, new LayoutParams(-1, -1));
        stage.addView(body, new LayoutParams(-1, -1));
        stage.setOnClickListener(v -> toggle());
        root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
        breath = ObjectAnimator.ofFloat(body, "translationY", -dp(2), dp(2));
        breath.setDuration(2200);
        breath.setRepeatCount(ValueAnimator.INFINITE);
        breath.setRepeatMode(ValueAnimator.REVERSE);

        chips = new LinearLayout(c);
        chips.setGravity(Gravity.CENTER);
        HorizontalScrollView a = new HorizontalScrollView(c);
        a.setFillViewport(true);
        a.addView(chips);
        root.addView(a);
        cars = new LinearLayout(c);
        HorizontalScrollView b = new HorizontalScrollView(c);
        b.addView(cars);
        root.addView(b);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView text(String s, int size) {
        TextView t = new TextView(getContext());
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(Color.WHITE);
        return t;
    }

    private GradientDrawable box(boolean active) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(active ? (accent & 0x00FFFFFF) | 0x55000000 : 0xFF121B2E);
        g.setCornerRadius(dp(18));
        g.setStroke(dp(1), active ? accent : 0xFF25334F);
        return g;
    }

    private TextView pill(String s, boolean active, OnClickListener l) {
        TextView t = text(s, 14);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(14), dp(8), dp(14), dp(8));
        t.setBackgroundDrawable(box(active));
        t.setOnClickListener(l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.setMargins(dp(4), dp(3), dp(4), dp(3));
        t.setLayoutParams(p);
        return t;
    }

    private boolean studio() {
        return host.activeId().startsWith(Studio.PREFIX);
    }

    private void toggle() {
        if (!studio()) return;
        host.onLights(Studio.lightsOn(host.lightsMode()) ? 2 : 1);
        lights(true);
        buildChips();
    }

    private void lights(boolean animate) {
        float to = Studio.lightsOn(host.lightsMode()) ? 1f : 0f;
        if (fade != null) fade.cancel();
        if (animate) {
            fade = ObjectAnimator.ofFloat(on, "alpha", on.getAlpha(), to);
            fade.setDuration(350);
            fade.start();
        } else {
            on.setAlpha(to);
        }
    }

    private void buildChips() {
        chips.removeAllViews();
        if (studio()) {
            chips.addView(pill("Far\u00f3is", Studio.lightsOn(host.lightsMode()), v -> toggle()));
            chips.addView(pill("Auto (noite)", host.lightsMode() == 0, v -> {
                host.onLights(0);
                lights(true);
                buildChips();
            }));
        }
        for (int i = 0; i < Studio.FILTERS.length; i++) {
            final int k = i;
            chips.addView(pill(Studio.FILTERS[i], host.filter() == i, v -> {
                host.onFilter(k);
                tint();
                buildChips();
            }));
        }
    }

    private void tint() {
        off.setColorFilter(Studio.filter(host.filter()));
        on.setColorFilter(Studio.filter(host.filter()));
    }

    private void showCar() {
        final String id = host.activeId();
        if (id.equals(shown)) return;
        shown = id;
        off.setImageDrawable(null);
        shadow.set(null, null);
        on.setImageDrawable(null);
        new Thread(() -> {
            final Bitmap a, b;
            if (id.startsWith(Studio.PREFIX)) {
                a = Studio.load(getContext(), id.substring(2), false, 1440);
                Bitmap acesa = Studio.load(getContext(), id.substring(2), true, 1440);
                b = acesa != null ? acesa : a;
            } else {
                a = plain(id);
                b = null;
            }
            final float[] base = wheels(a);
            post(() -> {
                if (!id.equals(shown)) return;
                off.setImageBitmap(a);
                shadow.set(a, base);
                on.setImageBitmap(b);
                lights(false);
                tint();
            });
        }).start();
    }

    /** acha onde o desenho do carro comeca e termina: {esquerda, direita, base}, de 0 a 1 */
    private static float[] wheels(Bitmap b) {
        if (b == null || !b.hasAlpha()) return null; // foto com fundo nao leva sombra
        int w = b.getWidth(), h = b.getHeight(), left = w, right = 0, bottom = 0;
        for (int y = 0; y < h; y += 3) {
            for (int x = 0; x < w; x += 3) {
                if ((b.getPixel(x, y) >>> 24) > 128) {
                    left = Math.min(left, x);
                    right = Math.max(right, x);
                    bottom = y;
                }
            }
        }
        return right > left ? new float[]{(float) left / w, (float) right / w, (float) bottom / h} : null;
    }

    /** sombra oval suave, parada no chao enquanto o carro respira */
    private static class Shadow extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Bitmap car;
        private float[] base;

        Shadow(Context c) {
            super(c);
            p.setShader(new RadialGradient(0, 0, 1, new int[]{0xCC000000, 0x77000000, 0x00000000},
                    new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        }

        void set(Bitmap b, float[] f) {
            car = b;
            base = f;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            if (car == null || base == null) return;
            float s = Math.min((float) getWidth() / car.getWidth(), (float) getHeight() / car.getHeight());
            float w = car.getWidth() * s, h = car.getHeight() * s;
            float x = (getWidth() - w) / 2, y = (getHeight() - h) / 2;
            float half = (base[1] - base[0]) * w * 0.52f;
            c.translate(x + (base[0] + base[1]) / 2 * w, y + base[2] * h - h * 0.015f);
            c.scale(half, half * 0.13f);
            c.drawCircle(0, 0, 1, p);
        }
    }

    private Bitmap plain(String id) {
        if (Garage.BUILTIN.equals(id)) {
            int r = getResources().getIdentifier("car_palio", "drawable", getContext().getPackageName());
            return r == 0 ? null : BitmapFactory.decodeResource(getResources(), r);
        }
        return BitmapFactory.decodeFile(garage.file(id).getPath());
    }

    private void addCar(final String id, String name) {
        TextView t = pill(name, id.equals(host.activeId()), v -> {
            host.onGarageSelect(id);
            refresh();
        });
        t.setMinWidth(dp(110));
        if (!id.startsWith(Studio.PREFIX) && !Garage.BUILTIN.equals(id)) {
            t.setOnLongClickListener(v -> {
                host.onGarageEdit(id);
                return true;
            });
        }
        cars.addView(t);
    }

    void setAccent(int a) {
        accent = a;
    }

    void onShown() {
        refresh();
    }

    void refresh() {
        cars.removeAllViews();
        for (String m : Studio.models(getContext())) addCar(Studio.PREFIX + m, Studio.name(m));
        addCar(Garage.BUILTIN, Garage.BUILTIN_NAME);
        for (Garage.Car c : garage.cars()) addCar(c.id, c.name);
        buildChips();
        showCar();
    }

    void forget(String id) {
        if (id.equals(shown)) shown = null;
    }

    @Override
    protected void onVisibilityChanged(View v, int visibility) {
        super.onVisibilityChanged(v, visibility);
        if (breath == null) return;
        if (isShown() && !host.lite()) breath.start();
        else breath.cancel();
    }
}
