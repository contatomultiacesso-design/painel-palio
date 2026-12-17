package br.com.painel;

import android.Manifest;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity implements HomeView.Listener, LocationListener {

    private static final int REQ_LOC = 10;
    private static final String[] DEF_PKG = {"com.waze", "com.google.android.apps.maps",
            "com.spotify.music", "com.google.android.apps.youtube.music", ""};
    private static final String[] DEF_NAME = {"Waze", "Google Maps", "Spotify", "YouTube Music", ""};
    private static final String[] DEF_URL = {"https://waze.com/ul", "https://maps.google.com",
            "https://open.spotify.com", "https://music.youtube.com", ""};

    static class AppEntry {
        String label, pkg, cls;
        ResolveInfo ri;
        Drawable icon;
    }

    private SharedPreferences prefs;
    private FrameLayout root;
    private HomeView home;
    private LinearLayout drawer;
    private TextView drawerTitle;
    private GridView grid;
    private final List<AppEntry> apps = new ArrayList<AppEntry>();
    private AppsAdapter adapter;
    private final Handler handler = new Handler();
    private LocationManager lm;
    private boolean gpsOn, gpsWanted = true;
    private Location last;
    private float tripKm;
    private int maxSpeed;
    private long sumSpeed;
    private int nSpeed;
    private int pickSlot = -1;
    private int theme;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            updateClock();
            updateRam();
            handler.postDelayed(this, 5000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        prefs = getSharedPreferences("painel", MODE_PRIVATE);
        theme = prefs.getInt("theme", 0);
        gpsWanted = prefs.getBoolean("gps", true);

        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF0A1018);
        home = new HomeView(this);
        home.listener = this;
        home.setTheme(theme);
        root.addView(home, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        buildDrawer();
        setContentView(root);

        loadCar();
        refreshShortcuts();
        loadAppsAsync();
        updateClock();
        updateRam();
        home.startEnter();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshShortcuts();
        handler.removeCallbacks(tick);
        handler.post(tick);
        if (gpsWanted) {
            if (hasLoc()) startGps();
            else askLoc();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
        pauseGps();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        closeDrawer();
    }

    @Override
    public void onBackPressed() {
        if (drawer.getVisibility() == View.VISIBLE) closeDrawer();
        // como e a tela inicial, o botao voltar nao fecha o painel
    }

    // ---------- carro e relogio ----------
    private void loadCar() {
        int id = getResources().getIdentifier("car_palio", "drawable", getPackageName());
        if (id == 0) return;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap bmp = BitmapFactory.decodeResource(getResources(), id, o);
        home.setCar(bmp, "Palio Attractive 2013");
    }

    private void updateClock() {
        Date now = new Date();
        Locale br = new Locale("pt", "BR");
        String c = new SimpleDateFormat("HH:mm", br).format(now);
        String d = new SimpleDateFormat("EEEE, d 'de' MMMM", br).format(now);
        if (d.length() > 0) d = Character.toUpperCase(d.charAt(0)) + d.substring(1);
        if (!c.equals(home.clock) || !d.equals(home.date)) {
            home.clock = c;
            home.date = d;
            home.invalidate();
        }
    }

    private void updateRam() {
        try {
            ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            int pct = (int) (100L * mi.availMem / Math.max(1L, mi.totalMem));
            if (pct != home.ramFree) {
                home.ramFree = pct;
                home.invalidate();
            }
        } catch (Exception ignored) {
        }
    }

    // ---------- GPS ----------
    private boolean hasLoc() {
        return Build.VERSION.SDK_INT < 23
                || checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void askLoc() {
        if (Build.VERSION.SDK_INT >= 23) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, REQ_LOC);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code == REQ_LOC) {
            if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) {
                if (gpsWanted) startGps();
            } else {
                home.gpsText = "Permita a localiza\u00e7\u00e3o";
                home.invalidate();
            }
        }
    }

    private void startGps() {
        if (gpsOn || !hasLoc()) return;
        try {
            lm = (LocationManager) getSystemService(LOCATION_SERVICE);
            if (!lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                home.gpsText = "GPS do aparelho desligado";
                home.invalidate();
                return;
            }
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, this);
            gpsOn = true;
            home.gpsOn = true;
            home.gpsText = "Procurando sinal...";
        } catch (SecurityException e) {
            home.gpsText = "Permita a localiza\u00e7\u00e3o";
        } catch (IllegalArgumentException e) {
            home.gpsText = "Sem GPS neste aparelho";
        }
        home.invalidate();
    }

    private void pauseGps() {
        if (lm != null) {
            try {
                lm.removeUpdates(this);
            } catch (SecurityException ignored) {
            }
        }
        gpsOn = false;
        home.gpsOn = false;
        home.speed = 0;
        last = null;
    }

    @Override
    public void onLocationChanged(Location loc) {
        int s = loc.hasSpeed() ? Math.round(loc.getSpeed() * 3.6f) : 0;
        if (s < 3) s = 0;
        home.speed = s;
        if (s > maxSpeed) maxSpeed = s;
        if (s > 0) {
            sumSpeed += s;
            nSpeed++;
            home.avgSpeed = (int) (sumSpeed / nSpeed);
        }
        if (last == null) {
            last = loc;
        } else if (loc.getAccuracy() < 40 && s > 0) {
            float d = last.distanceTo(loc);
            if (d > 10) {
                tripKm += d / 1000f;
                last = loc;
            }
        }
        home.maxSpeed = maxSpeed;
        home.tripKm = tripKm;
        home.hasAlt = loc.hasAltitude();
        home.alt = (int) loc.getAltitude();
        if (loc.hasBearing() && s > 0) home.heading = (int) loc.getBearing();
        home.gpsText = "GPS ativo";
        home.invalidate();
    }

    @Override
    public void onProviderEnabled(String provider) {
    }

    @Override
    public void onProviderDisabled(String provider) {
        home.gpsText = "GPS do aparelho desligado";
        home.invalidate();
    }

    @Override
    public void onStatusChanged(String provider, int status, Bundle extras) {
    }

    // ---------- atalhos ----------
    private String slotPkg(int i) {
        return prefs.getString("slot" + i, DEF_PKG[i]);
    }

    private void refreshShortcuts() {
        PackageManager pm = getPackageManager();
        for (int i = 0; i < HomeView.SLOTS; i++) {
            String pkg = slotPkg(i);
            String label = null;
            Drawable ic = null;
            if (pkg != null && pkg.length() > 0) {
                try {
                    ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                    label = pm.getApplicationLabel(ai).toString();
                    ic = pm.getApplicationIcon(ai);
                } catch (PackageManager.NameNotFoundException e) {
                    label = pkg.equals(DEF_PKG[i]) ? DEF_NAME[i] : pkg;
                }
            }
            home.setShortcut(i, label, ic);
        }
    }

    @Override
    public void onShortcut(int i, boolean longPress) {
        if (longPress) {
            pickSlot = i;
            openDrawer("Escolha o app para este atalho");
            return;
        }
        String pkg = slotPkg(i);
        if (pkg == null || pkg.length() == 0) {
            pickSlot = i;
            openDrawer("Escolha o app para este atalho");
            return;
        }
        Intent li = getPackageManager().getLaunchIntentForPackage(pkg);
        if (li != null) {
            li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                startActivity(li);
            } catch (Exception e) {
                toast("N\u00e3o foi poss\u00edvel abrir");
            }
        } else if (pkg.equals(DEF_PKG[i]) && DEF_URL[i].length() > 0) {
            openUrl(DEF_URL[i]);
        } else {
            toast("App n\u00e3o instalado");
        }
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (ActivityNotFoundException e) {
            toast("Nenhum navegador encontrado");
        }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onApps() {
        pickSlot = -1;
        openDrawer("Todos os apps");
    }

    @Override
    public void onGps() {
        if (gpsOn) {
            gpsWanted = false;
            pauseGps();
            home.gpsText = "GPS desligado";
        } else {
            gpsWanted = true;
            if (hasLoc()) startGps();
            else askLoc();
        }
        prefs.edit().putBoolean("gps", gpsWanted).apply();
        home.invalidate();
    }

    // ---------- ajustes ----------
    @Override
    public void onSettings() {
        String[] items = {"Mudar tema (agora: " + Theme.NAMES[theme] + ")",
                "Definir como tela inicial",
                "Configura\u00e7\u00f5es do Android",
                "Gerenciar apps (limpeza)",
                "Zerar viagem",
                "Sobre"};
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Ajustes")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        settingsAction(which);
                    }
                }).show();
    }

    private void settingsAction(int which) {
        try {
            switch (which) {
                case 0:
                    theme = (theme + 1) % Theme.NAMES.length;
                    prefs.edit().putInt("theme", theme).apply();
                    home.setTheme(theme);
                    break;
                case 1:
                    Intent h = new Intent(Intent.ACTION_MAIN);
                    h.addCategory(Intent.CATEGORY_HOME);
                    h.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(h);
                    break;
                case 2:
                    startActivity(new Intent(Settings.ACTION_SETTINGS));
                    break;
                case 3:
                    startActivity(new Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS));
                    break;
                case 4:
                    tripKm = 0;
                    maxSpeed = 0;
                    sumSpeed = 0;
                    nSpeed = 0;
                    last = null;
                    home.tripKm = 0;
                    home.maxSpeed = 0;
                    home.avgSpeed = 0;
                    home.invalidate();
                    break;
                default:
                    toast("Painel Palio - launcher leve para a central");
            }
        } catch (Exception e) {
            toast("N\u00e3o dispon\u00edvel nesta central");
        }
    }

    // ---------- lista de apps ----------
    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void buildDrawer() {
        drawer = new LinearLayout(this);
        drawer.setOrientation(LinearLayout.VERTICAL);
        drawer.setBackgroundColor(0xF20A1018);
        drawer.setPadding(dp(24), dp(14), dp(24), dp(10));
        drawer.setVisibility(View.GONE);
        drawer.setClickable(true);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        drawerTitle = new TextView(this);
        drawerTitle.setTextColor(Color.WHITE);
        drawerTitle.setTextSize(22);
        drawerTitle.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(drawerTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button close = new Button(this);
        close.setText("Fechar");
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeDrawer();
            }
        });
        head.addView(close);
        drawer.addView(head);

        adapter = new AppsAdapter();
        grid = new GridView(this);
        grid.setNumColumns(6);
        grid.setVerticalSpacing(dp(6));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setAdapter(adapter);
        grid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> a, View v, int pos, long id) {
                appClicked(apps.get(pos));
            }
        });
        grid.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(AdapterView<?> a, View v, int pos, long id) {
                if (pickSlot >= 0) return false;
                try {
                    startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + apps.get(pos).pkg)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Exception e) {
                    toast("N\u00e3o dispon\u00edvel");
                }
                return true;
            }
        });
        drawer.addView(grid, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(drawer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void openDrawer(String title) {
        drawerTitle.setText(pickSlot >= 0 ? title : title + "  (toque longo: informa\u00e7\u00f5es do app)");
        drawer.setVisibility(View.VISIBLE);
        loadAppsAsync();
    }

    private void closeDrawer() {
        drawer.setVisibility(View.GONE);
        pickSlot = -1;
    }

    private void appClicked(AppEntry a) {
        if (pickSlot >= 0) {
            prefs.edit().putString("slot" + pickSlot, a.pkg).apply();
            pickSlot = -1;
            refreshShortcuts();
            closeDrawer();
            toast("Atalho atualizado");
            return;
        }
        Intent li = new Intent(Intent.ACTION_MAIN);
        li.addCategory(Intent.CATEGORY_LAUNCHER);
        li.setClassName(a.pkg, a.cls);
        li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            startActivity(li);
            closeDrawer();
        } catch (Exception e) {
            toast("N\u00e3o foi poss\u00edvel abrir");
        }
    }

    private void loadAppsAsync() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                PackageManager pm = getPackageManager();
                Intent i = new Intent(Intent.ACTION_MAIN, null);
                i.addCategory(Intent.CATEGORY_LAUNCHER);
                List<ResolveInfo> l = pm.queryIntentActivities(i, 0);
                final List<AppEntry> out = new ArrayList<AppEntry>();
                for (ResolveInfo r : l) {
                    AppEntry a = new AppEntry();
                    a.label = String.valueOf(r.loadLabel(pm));
                    a.pkg = r.activityInfo.packageName;
                    a.cls = r.activityInfo.name;
                    a.ri = r;
                    out.add(a);
                }
                Collections.sort(out, new Comparator<AppEntry>() {
                    @Override
                    public int compare(AppEntry x, AppEntry y) {
                        return String.CASE_INSENSITIVE_ORDER.compare(x.label, y.label);
                    }
                });
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        apps.clear();
                        apps.addAll(out);
                        adapter.notifyDataSetChanged();
                    }
                });
            }
        }).start();
    }

    private class AppsAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return apps.size();
        }

        @Override
        public Object getItem(int i) {
            return apps.get(i);
        }

        @Override
        public long getItemId(int i) {
            return i;
        }

        @Override
        public View getView(int i, View v, ViewGroup parent) {
            if (v == null) {
                LinearLayout cell = new LinearLayout(MainActivity.this);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER);
                cell.setPadding(dp(4), dp(8), dp(4), dp(8));
                ImageView iv = new ImageView(MainActivity.this);
                cell.addView(iv, new LinearLayout.LayoutParams(dp(52), dp(52)));
                TextView tv = new TextView(MainActivity.this);
                tv.setTextColor(Color.WHITE);
                tv.setTextSize(13);
                tv.setGravity(Gravity.CENTER);
                tv.setSingleLine(true);
                tv.setEllipsize(TextUtils.TruncateAt.END);
                cell.addView(tv);
                cell.setTag(new View[]{iv, tv});
                v = cell;
            }
            View[] t = (View[]) v.getTag();
            AppEntry a = apps.get(i);
            if (a.icon == null) a.icon = a.ri.loadIcon(getPackageManager());
            ((ImageView) t[0]).setImageDrawable(a.icon);
            ((TextView) t[1]).setText(a.label);
            return v;
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacks(tick);
        pauseGps();
    }
}
