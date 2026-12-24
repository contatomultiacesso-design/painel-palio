package br.com.painel;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;

import org.maplibre.android.MapLibre;
import org.maplibre.android.camera.CameraPosition;
import org.maplibre.android.camera.CameraUpdateFactory;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.MapLibreMapOptions;
import org.maplibre.android.maps.MapView;
import org.maplibre.android.maps.OnMapReadyCallback;
import org.maplibre.android.maps.Style;
import org.maplibre.android.offline.OfflineManager;


/** Mapa da tela inicial. */
class MapPanel extends FrameLayout {
    interface Host { void onMapExpand(boolean expanded); }

    private static final String DAY = "https://tiles.openfreemap.org/styles/liberty";
    private static final String NIGHT = "https://tiles.openfreemap.org/styles/dark";

    private final Host host;
    private final MapView view;
    private MapLibreMap map;
    private final TextView arrow, info, mode, expand;
    private final LinearLayout top;
    private final EditText query;
    private boolean follow = true, tilt = true, night, expanded;
    private double lat, lon;
    private float bearing;
    private boolean hasFix;

    /** MapLibre precisa de OpenGL ES 3.0 */
    static boolean supported(Context c) {
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        return am.getDeviceConfigurationInfo().reqGlEsVersion >= 0x30000;
    }

    MapPanel(Context c, Host h) {
        super(c);
        host = h;
        MapLibre.getInstance(c);
        OfflineManager.getInstance(c).setMaximumAmbientCacheSize(50L * 1024 * 1024, null);
        MapLibreMapOptions o = MapLibreMapOptions.createFromAttributes(c);
        o.textureMode(true);
        o.setPrefetchesTiles(false);
        view = new MapView(c, o);
        view.onCreate((Bundle) null);
        view.setMaximumFps(30);
        addView(view, new LayoutParams(-1, -1));
        night = true;

        arrow = new TextView(c);
        arrow.setText("\u25b2");
        arrow.setTextSize(26);
        arrow.setTextColor(0xFF2F80FF);
        arrow.setShadowLayer(8, 0, 0, Color.WHITE);
        addView(arrow, new LayoutParams(-2, -2, Gravity.CENTER));

        LinearLayout side = new LinearLayout(c);
        side.setOrientation(LinearLayout.VERTICAL);
        side.addView(button("+", v -> zoom(1)));
        side.addView(button("\u2212", v -> zoom(-1)));
        side.addView(button("\u25ce", v -> { follow = true; arrow.setVisibility(VISIBLE); camera(true); }));
        mode = button("2D", v -> { tilt = !tilt; ((TextView) v).setText(tilt ? "2D" : "3D"); camera(true); });
        side.addView(mode);
        side.addView(button("\u263c", v -> { night = !night; if (map != null) loadStyle(); }));
        addView(side, new LayoutParams(-2, -2, Gravity.END | Gravity.CENTER_VERTICAL));

        top = new LinearLayout(c);
        expand = button("\ud83d\udd0d", v -> setExpanded(!expanded));
        top.addView(expand);
        query = new EditText(c);
        query.setHint("Buscar no Waze/Maps");
        query.setSingleLine(true);
        query.setTextColor(Color.WHITE);
        query.setHintTextColor(0xFFAAB4C4);
        query.setBackground(round());
        query.setPadding(dp(12), 0, dp(12), 0);
        query.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        query.setVisibility(GONE);
        query.setOnEditorActionListener((v, a, e) -> { search(); return true; });
        top.addView(query, new LinearLayout.LayoutParams(dp(280), dp(44)));
        LinearLayout column = new LinearLayout(c);
        column.setOrientation(LinearLayout.VERTICAL);
        column.addView(top);
        addView(column, new LayoutParams(-2, -2, Gravity.START | Gravity.TOP));

        LinearLayout bottom = new LinearLayout(c);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        info = new TextView(c);
        info.setTextColor(Color.WHITE);
        info.setTextSize(13);
        info.setBackground(round());
        info.setPadding(dp(8), dp(4), dp(8), dp(4));
        info.setText("\u00a9 OpenStreetMap \u00b7 OpenFreeMap");
        bottom.addView(info);
        addView(bottom, new LayoutParams(-2, -2, Gravity.START | Gravity.BOTTOM));

        view.getMapAsync(new OnMapReadyCallback() {
            @Override
            public void onMapReady(MapLibreMap m) {
                map = m;
                m.getUiSettings().setLogoEnabled(false);
                m.getUiSettings().setAttributionEnabled(false);
                m.getUiSettings().setCompassEnabled(false);
                m.addOnCameraMoveStartedListener(reason -> {
                    if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) {
                        follow = false;
                        arrow.setVisibility(GONE);
                    }
                });
                m.addOnMapClickListener(point -> {
                    if (!expanded) setExpanded(true);
                    return true;
                });
                loadStyle();
                camera(false);
            }
        });
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private GradientDrawable round() {
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xD9101A2E);
        g.setCornerRadius(dp(10));
        return g;
    }

    private TextView button(String s, OnClickListener l) {
        TextView t = new TextView(getContext());
        t.setText(s);
        t.setTextSize(18);
        t.setTextColor(Color.WHITE);
        t.setGravity(Gravity.CENTER);
        t.setBackground(round());
        t.setOnClickListener(l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(44), dp(44));
        p.setMargins(dp(4), dp(3), dp(4), dp(3));
        t.setLayoutParams(p);
        return t;
    }

    private void loadStyle() {
        map.setStyle(new Style.Builder().fromUri(night ? NIGHT : DAY), style -> { });
    }

    private void zoom(int d) {
        if (map != null) map.animateCamera(CameraUpdateFactory.zoomBy(d));
    }

    private void camera(boolean animate) {
        if (map == null || !hasFix || !follow) return;
        double z = map.getCameraPosition().zoom;
        CameraPosition p = new CameraPosition.Builder().target(new LatLng(lat, lon))
                .zoom(z < 10 ? 16 : z).bearing(bearing).tilt(tilt ? 50 : 0).build();
        if (animate) map.animateCamera(CameraUpdateFactory.newCameraPosition(p), 700);
        else map.moveCamera(CameraUpdateFactory.newCameraPosition(p));
    }

    void onFix(double la, double lo, float b) {
        lat = la;
        lon = lo;
        if (b >= 0) bearing = b;
        boolean first = !hasFix;
        hasFix = true;
        camera(!first);
    }

    void setExpanded(boolean on) {
        expanded = on;
        expand.setText(on ? "\u2715" : "\ud83d\udd0d");
        query.setVisibility(on ? VISIBLE : GONE);
        if (!on) {
            keyboardOff();
        }
        host.onMapExpand(on);
    }

    boolean isExpanded() { return expanded; }

    private void keyboardOff() {
        InputMethodManager im = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        im.hideSoftInputFromWindow(getWindowToken(), 0);
    }

    /** a busca vai para o Waze/Maps, que conhece muito mais lugares */
    private void search() {
        String q = query.getText().toString().trim();
        if (q.isEmpty()) return;
        keyboardOff();
        try {
            getContext().startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(q)))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            info.setText("Nenhum app de navega\u00e7\u00e3o instalado");
        }
    }

    void start() { view.onStart(); }
    void resume() { view.onResume(); }
    void pause() { view.onPause(); }
    void stop() { view.onStop(); }
    void lowMemory() { view.onLowMemory(); }
    void destroy() { view.onDestroy(); }
}
