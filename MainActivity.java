package br.com.painel;

import android.Manifest;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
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
import android.text.InputFilter;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity implements HomeView.Listener, LocationListener, MusicScreen.Host, GarageScreen.Host, PlateEditScreen.Host, SpinScreen.Host, MapPanel.Host {
    private MapPanel mapPanel;
    private static final int REQ_SPIN = 4360;
    private SpinScreen spin;

    private static final int REQ_PERM = 10;
    private static final int REQ_IMG = 20;
    private static final String[] DEF_PKG = {"com.waze", "com.google.android.apps.maps",
            "com.spotify.music", "com.google.android.apps.youtube.music", ""};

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
    private MusicScreen music;
    private Player player;
    private final List<AppEntry> apps = new ArrayList<AppEntry>();
    private AppsAdapter adapter;
    private final Handler handler = new Handler();
    private LocationManager lm;
    private boolean gpsOn, gpsWanted = true, askedPerms;
    private Location last;
    private float tripKm;
    private int maxSpeed, nSpeed, theme, pickSlot = -1;
    private long sumSpeed, lastLoad;
    private BroadcastReceiver mediaRx;
    private boolean light, sportOn, soundOn = true, resumed;
    private int soundVol = 1;
    private EngineSound engine;
    private Garage garage;
    private GarageScreen garageScreen;
    private PlateEditScreen plateEdit;
    private Bitmap carBmp;
    private int engineProfile;
    private static final float[] QUAD_BUILTIN = {0.0909f, 0.6949f, 0.1909f, 0.7002f, 0.1900f, 0.7619f, 0.0918f, 0.7566f};
    private static final float[] QUAD_GENERIC = {0.10f, 0.70f, 0.28f, 0.70f, 0.28f, 0.77f, 0.10f, 0.77f};
    private ObdClient obd;
    private final Runnable sportTick = new Runnable() {
        @Override
        public void run() {
            home.rpm = engine.rpmNow;
            home.gear = engine.gearNow;
            handler.postDelayed(this, 80);
        }
    };
    private static final float[] VOLS = {0.25f, 0.5f, 0.8f};
    private static final String[] VOL_NAMES = {"Baixo", "M\u00e9dio", "Alto"};
    private static final String BT_PERM = "android.permission.BLUETOOTH_CONNECT";

    private final ObdClient.Listener obdListener = new ObdClient.Listener() {
        @Override
        public void onObd(int rpm, int throttlePct) {
            engine.setObd(rpm, throttlePct);
        }

        @Override
        public void onStatus(final String s) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    home.sportInfo = s;
                    home.refresh();
                }
            });
        }
    };

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            updateClock();
            updateRam();
            handler.postDelayed(this, 5000);
        }
    };

    private final Runnable progress = new Runnable() {
        @Override
        public void run() {
            if (player.playing) syncHome();
            handler.postDelayed(this, 1000);
        }
    };

    private final Runnable rescan = new Runnable() {
        @Override
        public void run() {
            loadLibrary();
        }
    };

    private final Player.Listener playerListener = new Player.Listener() {
        @Override
        public void onPlayerChanged() {
            syncHome();
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        prefs = getSharedPreferences("painel", MODE_PRIVATE);
        theme = prefs.getInt("theme", 0);
        gpsWanted = prefs.getBoolean("gps", true);
        light = prefs.getBoolean("light", false);
        soundOn = prefs.getBoolean("sound", true);
        soundVol = Math.max(0, Math.min(2, prefs.getInt("svol", 1)));
        engine = new EngineSound();
        engineProfile = Math.max(0, Math.min(EngineSynth.NAMES.length - 1, prefs.getInt("eprof", 0)));
        engine.setProfile(engineProfile);
        obd = new ObdClient(this, obdListener);
        player = Player.get(this);

        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF0A1018);
        home = new HomeView(this);
        home.listener = this;
        home.setTheme(theme);
        home.setLight(light);
        home.setLayout(prefs.getInt("layout", 1));
        home.engineName = EngineSynth.NAMES[engineProfile];
        root.addView(home, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (MapPanel.supported(this)) {
            mapPanel = new MapPanel(this, this);
            mapPanel.setVisibility(View.GONE);
            root.addView(mapPanel, new FrameLayout.LayoutParams(1, 1));
        }
        buildDrawer();
        music = new MusicScreen(this, player, this);
        music.setVisibility(View.GONE);
        music.setTheme(theme);
        root.addView(music, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        garage = new Garage(this);
        File oldCar = new File(getFilesDir(), "car.png");
        if (oldCar.exists() && garage.cars().isEmpty()) {
            String gid = garage.add("Meu carro");
            oldCar.renameTo(garage.file(gid));
            prefs.edit().putString("car", gid).apply();
        }
        garageScreen = new GarageScreen(this, garage, this);
        garageScreen.setVisibility(View.GONE);
        garageScreen.setAccent(Theme.ACCENT[theme]);
        root.addView(garageScreen, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        plateEdit = new PlateEditScreen(this, this);
        plateEdit.setVisibility(View.GONE);
        root.addView(plateEdit, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        spin = new SpinScreen(this, this);
        spin.setVisibility(View.GONE);
        root.addView(spin, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        if (!prefs.getBoolean("layoutChosen", false)) {
            prefs.edit().putBoolean("layoutChosen", true).apply();
            chooseLayout();
        }

        player.addListener(playerListener);
        mediaRx = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                handler.removeCallbacks(rescan);
                handler.postDelayed(rescan, 4000);
            }
        };
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_MEDIA_MOUNTED);
        f.addAction(Intent.ACTION_MEDIA_UNMOUNTED);
        f.addAction(Intent.ACTION_MEDIA_EJECT);
        f.addAction(Intent.ACTION_MEDIA_REMOVED);
        f.addAction(Intent.ACTION_MEDIA_SCANNER_FINISHED);
        f.addDataScheme("file");
        try {
            registerReceiver(mediaRx, f);
        } catch (Exception ignored) {
        }

        loadCar();
        refreshShortcuts();
        loadAppsAsync();
        updateClock();
        updateRam();
        syncHome();
        home.startEnter();
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        handler.removeCallbacks(nightCheck);
        handler.post(nightCheck);
        if (mapPanel != null) mapPanel.resume();
        updateEngine();
        refreshShortcuts();
        handler.removeCallbacks(tick);
        handler.post(tick);
        handler.removeCallbacks(progress);
        handler.post(progress);
        if (!askedPerms) {
            askedPerms = true;
            askPermissions();
        }
        if (gpsWanted && hasLoc()) startGps();
        if (lastLoad == 0 && granted(audioPerm())) loadLibrary();
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        handler.removeCallbacks(nightCheck);
        if (mapPanel != null) mapPanel.pause();
        updateEngine();
        handler.removeCallbacks(tick);
        handler.removeCallbacks(progress);
        pauseGps();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (mapPanel != null) mapPanel.destroy();
        handler.removeCallbacksAndMessages(null);
        player.removeListener(playerListener);
        engine.stop();
        obd.stop();
        pauseGps();
        try {
            unregisterReceiver(mediaRx);
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        closeDrawer();
        closeMusic();
        closeGarage();
        hideOverlay(plateEdit);
    }

    @Override
    public void onBackPressed() {
        if (mapPanel != null && mapPanel.isExpanded()) mapPanel.setExpanded(false);
        else if (spin.getVisibility() == View.VISIBLE) onSpinClose();
        else if (plateEdit.getVisibility() == View.VISIBLE) hideOverlay(plateEdit);
        else if (garageScreen.getVisibility() == View.VISIBLE) closeGarage();
        else if (music.getVisibility() == View.VISIBLE) closeMusic();
        else if (drawer.getVisibility() == View.VISIBLE) closeDrawer();
        // como e a tela inicial, o botao voltar nao fecha o painel
    }

    @Override
    public boolean onKeyDown(int k, KeyEvent e) {
        switch (k) {
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_HEADSETHOOK:
                player.toggle();
                return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY:
                if (!player.playing) player.toggle();
                return true;
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
                if (player.playing) player.toggle();
                return true;
            case KeyEvent.KEYCODE_MEDIA_NEXT:
                player.next();
                return true;
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
                player.prev();
                return true;
            default:
                return super.onKeyDown(k, e);
        }
    }

    // ---------- permissoes ----------
    private String audioPerm() {
        return Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_AUDIO"
                : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    private boolean granted(String perm) {
        return Build.VERSION.SDK_INT < 23 || checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean hasLoc() {
        return granted(Manifest.permission.ACCESS_FINE_LOCATION);
    }

    private void askPermissions() {
        if (Build.VERSION.SDK_INT < 23) return;
        List<String> need = new ArrayList<String>();
        if (!hasLoc()) need.add(Manifest.permission.ACCESS_FINE_LOCATION);
        if (!granted(audioPerm())) need.add(audioPerm());
        if (Build.VERSION.SDK_INT >= 31 && !granted(BT_PERM)) need.add(BT_PERM);
        if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), REQ_PERM);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code != REQ_PERM) return;
        for (int i = 0; i < perms.length; i++) {
            boolean ok = i < res.length && res[i] == PackageManager.PERMISSION_GRANTED;
            if (perms[i].equals(Manifest.permission.ACCESS_FINE_LOCATION)) {
                if (ok) {
                    if (gpsWanted) startGps();
                } else {
                    home.gpsText = "Permita a localiza\u00e7\u00e3o";
                    home.refresh();
                }
            } else if (perms[i].equals(BT_PERM)) {
                if (ok) updateEngine();
            } else if (perms[i].equals(audioPerm())) {
                if (ok) loadLibrary();
                else music.setStatus("Permita o acesso aos arquivos de m\u00fasica");
            }
        }
    }

    // ---------- carro, relogio, memoria ----------
    private Bitmap carLitBmp;
    private final Runnable nightCheck = new Runnable() {
        public void run() {
            home.setLit(carLitBmp, Studio.lightsOn(lightsMode()));
            handler.postDelayed(this, 60000);
        }
    };

    @Override
    public int lightsMode() {
        return prefs.getInt("lights", 0);
    }

    @Override
    public int filter() {
        return prefs.getInt("carFilter", 0);
    }

    @Override
    public boolean lite() {
        return prefs.getBoolean("light", false);
    }

    @Override
    public void onLights(int mode) {
        prefs.edit().putInt("lights", mode).apply();
        home.setLit(carLitBmp, Studio.lightsOn(mode));
    }

    @Override
    public void onLamp() {
        onLights(Studio.lightsOn(lightsMode()) ? 2 : 1);
    }

    @Override
    public void onFilter(int f) {
        prefs.edit().putInt("carFilter", f).apply();
        home.setCarFilter(Studio.filter(f));
    }

    private void loadCar() {
        Bitmap bmp = null;
        String name = Garage.BUILTIN_NAME;
        String id = prefs.getString("car", Garage.BUILTIN);
        if (!Garage.BUILTIN.equals(id)) {
            File f = garage.file(id);
            if (f.exists()) {
                bmp = BitmapFactory.decodeFile(f.getPath());
                name = garage.nameOf(id);
            }
        }
        Bitmap litBmp = null;
        if (id.startsWith(Studio.PREFIX)) {
            bmp = Studio.load(this, id.substring(2), false, 1024);
            litBmp = Studio.load(this, id.substring(2), true, 1024);
            if (litBmp == null) litBmp = bmp;
            if (bmp != null) name = Studio.name(id.substring(2));
        }
        if (bmp == null) {
            int rid = getResources().getIdentifier("car_palio", "drawable", getPackageName());
            if (rid != 0) {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inPreferredConfig = Bitmap.Config.ARGB_8888;
                bmp = BitmapFactory.decodeResource(getResources(), rid, o);
            }
        }
        carBmp = bmp;
        home.setCar(bmp, name);
        applyPlate();
        // nas fotos de estudio a placa so aparece se o usuario tiver posicionado
        if (id.startsWith(Studio.PREFIX) && !prefs.contains("pq_" + id)) home.setPlate("", false, null);
        carLitBmp = litBmp;
        home.setCarFilter(Studio.filter(filter()));
        home.setLit(litBmp, Studio.lightsOn(lightsMode()));
    }

    private float[] parseQuad(String t) {
        if (t == null) return null;
        String[] a = t.split(",");
        if (a.length != 8) return null;
        float[] q = new float[8];
        try {
            for (int i = 0; i < 8; i++) q[i] = Float.parseFloat(a[i]);
        } catch (NumberFormatException e) {
            return null;
        }
        return q;
    }

    private float[] quadFor(String id) {
        float[] q = parseQuad(prefs.getString("pq_" + id, null));
        if (q != null) return q;
        return (Garage.BUILTIN.equals(id) ? QUAD_BUILTIN : QUAD_GENERIC).clone();
    }

    private void applyPlate() {
        String id = prefs.getString("car", Garage.BUILTIN);
        home.setPlate(prefs.getString("plate", ""), prefs.getBoolean("plateDark", false), quadFor(id));
    }

    private void openPlateEditor() {
        String text = prefs.getString("plate", "");
        if (text.length() == 0) {
            toast("Digite a placa primeiro (Ajustes > Placa do carro)");
            return;
        }
        if (carBmp == null) return;
        closeDrawer();
        closeMusic();
        closeGarage();
        plateEdit.open(carBmp, PlateArt.render(text, prefs.getBoolean("plateDark", false), 360), quadFor(activeId()));
        showOverlay(plateEdit);
    }

    @Override
    public void onPlateSave(float[] q) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 8; i++) {
            if (i > 0) sb.append(',');
            sb.append(q[i]);
        }
        prefs.edit().putString("pq_" + activeId(), sb.toString()).apply();
        applyPlate();
        hideOverlay(plateEdit);
        toast("Placa posicionada");
    }

    @Override
    public void onPlateCancel() {
        hideOverlay(plateEdit);
    }

    @Override
    public void onPlateReset() {
        prefs.edit().remove("pq_" + activeId()).apply();
        plateEdit.setQuad(quadFor(activeId()));
        applyPlate();
    }

    @Override
    public void onRev(boolean down) {
        engine.setRev(down);
    }

    @Override
    public void onEngineProfile() {
        engineProfile = (engineProfile + 1) % EngineSynth.NAMES.length;
        prefs.edit().putInt("eprof", engineProfile).apply();
        engine.setProfile(engineProfile);
        home.engineName = EngineSynth.NAMES[engineProfile];
        home.refresh();
    }

    @Override
    public void onToggleLayout() {
        int l = prefs.getInt("layout", 1) == 1 ? 0 : 1;
        prefs.edit().putInt("layout", l).apply();
        home.setLayout(l);
    }

    @Override
    public void onMapBounds() {
        if (mapPanel == null || mapPanel.isExpanded()) return;
        android.graphics.Rect r = home.mapBounds();
        if (r == null) {
            mapPanel.setVisibility(View.GONE);
            return;
        }
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(r.width(), r.height());
        p.leftMargin = r.left;
        p.topMargin = r.top;
        mapPanel.setLayoutParams(p);
        mapPanel.setVisibility(View.VISIBLE);
    }

    @Override
    public void onMapExpand(boolean expanded) {
        if (expanded) mapPanel.setLayoutParams(new FrameLayout.LayoutParams(-1, -1));
        else onMapBounds();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (mapPanel != null) mapPanel.start();
    }

    @Override
    protected void onStop() {
        if (mapPanel != null) mapPanel.stop();
        super.onStop();
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        if (mapPanel != null) mapPanel.lowMemory();
    }

    private File spinDir() {
        File d = new File(getFilesDir(), "spin/" + activeId());
        d.mkdirs();
        return d;
    }

    @Override
    public void onGarageSpin() {
        showOverlay(spin);
        spin.restartAuto();
        spin.load(spinDir());
    }

    @Override
    public void onSpinClose() {
        spin.release();
        hideOverlay(spin);
    }

    @Override
    public void onSpinPick() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("image/*");
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try {
            startActivityForResult(i, REQ_SPIN);
        } catch (Exception e) {
            toast("A central n\u00e3o tem seletor de arquivos");
        }
    }

    private void importSpin(Intent data) {
        final List<Uri> uris = new java.util.ArrayList<Uri>();
        if (data.getClipData() != null) {
            for (int k = 0; k < data.getClipData().getItemCount() && k < 36; k++)
                uris.add(data.getClipData().getItemAt(k).getUri());
        }
        if (uris.size() < 8) {
            toast("Escolha pelo menos 8 fotos de uma vez");
            return;
        }
        // ordem pelo nome do arquivo = ordem em que as fotos foram tiradas
        java.util.Collections.sort(uris, new java.util.Comparator<Uri>() {
            public int compare(Uri a, Uri b) {
                return nameOf(a).compareTo(nameOf(b));
            }
        });
        toast("Preparando as fotos...");
        final File dir = spinDir();
        new Thread(new Runnable() {
            public void run() {
                File[] old = dir.listFiles();
                if (old != null) for (File f : old) f.delete();
                for (int k = 0; k < uris.size(); k++) {
                    try {
                        BitmapFactory.Options o = new BitmapFactory.Options();
                        o.inJustDecodeBounds = true;
                        InputStream in = getContentResolver().openInputStream(uris.get(k));
                        BitmapFactory.decodeStream(in, null, o);
                        in.close();
                        int s = 1;
                        while (o.outWidth / s > 1000) s *= 2;
                        BitmapFactory.Options o2 = new BitmapFactory.Options();
                        o2.inSampleSize = s;
                        in = getContentResolver().openInputStream(uris.get(k));
                        Bitmap b = BitmapFactory.decodeStream(in, null, o2);
                        in.close();
                        FileOutputStream fo = new FileOutputStream(new File(dir, String.format("%02d.jpg", k)));
                        b.compress(Bitmap.CompressFormat.JPEG, 85, fo);
                        fo.close();
                        b.recycle();
                    } catch (Exception ignored) {
                    }
                }
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (spin.getVisibility() == View.VISIBLE) {
                            spin.restartAuto();
                            spin.load(dir);
                        }
                    }
                });
            }
        }).start();
    }

    private String nameOf(Uri u) {
        try {
            android.database.Cursor c = getContentResolver().query(u,
                    new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null);
            try {
                if (c.moveToFirst()) return c.getString(0);
            } finally {
                c.close();
            }
        } catch (Exception ignored) {
        }
        return u.toString();
    }

    private void chooseLayout() {
        final int cur = prefs.getInt("layout", 1);
        String[] opts = {"Moderna: menu lateral, mini mapa e estrada animada", "Cl\u00e1ssica: o painel anterior"};
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Interface do painel")
                .setSingleChoiceItems(opts, cur == 0 ? 1 : 0, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        int l = which == 0 ? 1 : 0;
                        prefs.edit().putInt("layout", l).apply();
                        home.setLayout(l);
                        d.dismiss();
                    }
                })
                .setNegativeButton("Fechar", null)
                .show();
    }

    @Override
    public void onNav() {
        PackageManager pm = getPackageManager();
        for (int i = 0; i < 2; i++) {
            String pkg = slotPkg(i);
            Intent li = pkg == null || pkg.length() == 0 ? null : pm.getLaunchIntentForPackage(pkg);
            if (li != null) {
                li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    startActivity(li);
                } catch (Exception e) {
                    toast("N\u00e3o foi poss\u00edvel abrir");
                }
                return;
            }
        }
        onShortcut(0, false);
    }

    private void chooseHome() {
        try {
            startActivity(new Intent(Settings.ACTION_HOME_SETTINGS));
            return;
        } catch (Exception ignored) {
        }
        try {
            Intent h = new Intent(Intent.ACTION_MAIN);
            h.addCategory(Intent.CATEGORY_HOME);
            h.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(h);
            toast("Se aparecer a escolha, toque em Apex Dash e depois em Sempre");
        } catch (Exception e) {
            toast("N\u00e3o dispon\u00edvel nesta central");
        }
    }

    private boolean hasTransparency(Bitmap b) {
        if (!b.hasAlpha()) return false;
        int w = b.getWidth(), h = b.getHeight();
        return Color.alpha(b.getPixel(1, 1)) < 200 && Color.alpha(b.getPixel(w - 2, 1)) < 200
                && Color.alpha(b.getPixel(1, h - 2)) < 200;
    }

    private void importCar(Uri u) {
        try {
            InputStream in = getContentResolver().openInputStream(u);
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeStream(in, null, o);
            in.close();
            int s = 1;
            while (o.outWidth / s > 1400) s *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = s;
            in = getContentResolver().openInputStream(u);
            Bitmap b = BitmapFactory.decodeStream(in, null, o2);
            in.close();
            String id = garage.add("Meu carro");
            FileOutputStream fo = new FileOutputStream(garage.file(id));
            b.compress(Bitmap.CompressFormat.PNG, 100, fo);
            fo.close();
            if (!hasTransparency(b)) toast("Dica: use PNG sem fundo para o carro ficar melhor na tela");
            prefs.edit().putString("car", id).apply();
            loadCar();
            garageScreen.refresh();
            askCarName(id, "Meu carro");
        } catch (Exception e) {
            toast("N\u00e3o foi poss\u00edvel usar essa imagem");
        }
    }

    private void askCarName(final String id, String current) {
        final EditText et = new EditText(this);
        et.setText(current);
        et.setTextColor(Color.WHITE);
        et.setSingleLine(true);
        et.setFilters(new InputFilter[]{new InputFilter.LengthFilter(28)});
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Nome do carro")
                .setView(et)
                .setPositiveButton("Salvar", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        String v = et.getText().toString().trim();
                        if (v.length() == 0) v = "Meu carro";
                        garage.rename(id, v);
                        garageScreen.refresh();
                        loadCar();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_SPIN && res == RESULT_OK && data != null) importSpin(data);
        if (req == REQ_IMG && res == RESULT_OK && data != null && data.getData() != null) importCar(data.getData());
    }

    // ---------- garagem ----------
    private void openGarage() {
        closeDrawer();
        closeMusic();
        showOverlay(garageScreen);
        garageScreen.onShown();
    }

    private void closeGarage() {
        hideOverlay(garageScreen);
    }

    @Override
    public void onCar() {
        openGarage();
    }

    @Override
    public void onGarageClose() {
        closeGarage();
    }

    @Override
    public String activeId() {
        return prefs.getString("car", Garage.BUILTIN);
    }

    @Override
    public void onGarageSelect(String id) {
        prefs.edit().putString("car", id).apply();
        loadCar();
    }

    @Override
    public void onGarageAdd() {
        Intent g = new Intent(Intent.ACTION_GET_CONTENT);
        g.setType("image/*");
        try {
            startActivityForResult(Intent.createChooser(g, "Escolha a imagem do carro (PNG sem fundo)"), REQ_IMG);
        } catch (Exception e) {
            toast("Nenhum seletor de arquivos dispon\u00edvel");
        }
    }

    @Override
    public void onGarageEdit(final String id) {
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(garage.nameOf(id))
                .setItems(new String[]{"Renomear", "Excluir"}, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            askCarName(id, garage.nameOf(id));
                        } else {
                            confirmDelete(id);
                        }
                    }
                }).show();
    }

    private void confirmDelete(final String id) {
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Excluir " + garage.nameOf(id) + "?")
                .setPositiveButton("Excluir", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        garage.delete(id);
                        garageScreen.forget(id);
                        prefs.edit().remove("pq_" + id).apply();
                        if (id.equals(prefs.getString("car", Garage.BUILTIN))) {
                            prefs.edit().putString("car", Garage.BUILTIN).apply();
                            loadCar();
                        }
                        garageScreen.refresh();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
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
            home.refresh();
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
                home.refresh();
            }
        } catch (Exception ignored) {
        }
    }

    // ---------- GPS (funciona sem internet) ----------
    private void startGps() {
        if (gpsOn || !hasLoc()) return;
        try {
            lm = (LocationManager) getSystemService(LOCATION_SERVICE);
            if (!lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                home.gpsText = "GPS do aparelho desligado";
                home.refresh();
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
        home.refresh();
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
        if (engine != null) engine.setGpsSpeed(0f);
        last = null;
    }

    @Override
    public void onLocationChanged(Location loc) {
        int s = loc.hasSpeed() ? Math.round(loc.getSpeed() * 3.6f) : 0;
        if (s < 3) s = 0;
        engine.setGpsSpeed(s);
        home.onFix(loc.getLatitude(), loc.getLongitude(), loc.hasBearing() ? loc.getBearing() : -1f, s);
        home.speed = s;
        if (mapPanel != null) mapPanel.onFix(loc.getLatitude(), loc.getLongitude(), loc.hasBearing() && s > 0 ? loc.getBearing() : -1f);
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
        home.refresh();
    }

    @Override
    public void onProviderEnabled(String provider) {
    }

    @Override
    public void onProviderDisabled(String provider) {
        home.gpsText = "GPS do aparelho desligado";
        home.refresh();
    }

    @Override
    public void onStatusChanged(String provider, int status, Bundle extras) {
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
            else askPermissions();
        }
        prefs.edit().putBoolean("gps", gpsWanted).apply();
        home.refresh();
    }

    // ---------- musica ----------
    private void loadLibrary() {
        if (!granted(audioPerm())) return;
        music.setStatus("Carregando m\u00fasicas...");
        MusicLib.load(this, new MusicLib.Callback() {
            @Override
            public void onLoaded(List<Track> t) {
                lastLoad = System.currentTimeMillis();
                player.setLibrary(t);
                music.onLibraryChanged();
                music.setStatus(t.size() + " m\u00fasicas");
                syncHome();
            }
        });
    }

    private void syncHome() {
        Track t = player.current();
        if (t != null) {
            home.nowTitle = t.title;
            home.nowArtist = t.artist;
        } else {
            home.nowTitle = "M\u00fasica";
            home.nowArtist = lastLoad == 0 ? "Carregando m\u00fasicas..." : "Nenhuma m\u00fasica encontrada";
        }
        home.nowPlaying = player.playing;
        home.nowArt = player.art;
        int d = player.duration();
        home.nowProgress = d > 0 ? player.position() / (float) d : 0f;
        home.refresh();
    }

    private void openMusic() {
        closeDrawer();
        closeGarage();
        showOverlay(music);
        music.onShown();
    }

    private void closeMusic() {
        hideOverlay(music);
    }

    @Override
    public void onCloseMusic() {
        closeMusic();
    }

    @Override
    public void onRescan() {
        loadLibrary();
    }

    @Override
    public void onMusic() {
        openMusic();
    }

    @Override
    public void onPlayPause() {
        if (player.queue.isEmpty()) openMusic();
        else player.toggle();
    }

    @Override
    public void onNext() {
        player.next();
    }

    @Override
    public void onPrev() {
        player.prev();
    }

    // ---------- transicoes ----------
    private void showOverlay(View v) {
        home.setActive(false);
        v.animate().cancel();
        if (light) {
            v.setAlpha(1f);
            v.setTranslationY(0f);
            v.setVisibility(View.VISIBLE);
            return;
        }
        v.setAlpha(0f);
        v.setTranslationY(dp(36));
        v.setVisibility(View.VISIBLE);
        v.animate().alpha(1f).translationY(0f).setDuration(220).start();
    }

    private void hideOverlay(final View v) {
        if (v.getVisibility() != View.VISIBLE) return;
        v.animate().cancel();
        if (light) {
            v.setVisibility(View.GONE);
            afterOverlay();
            return;
        }
        v.animate().alpha(0f).translationY(dp(36)).setDuration(180).withEndAction(new Runnable() {
            @Override
            public void run() {
                v.setVisibility(View.GONE);
                v.setAlpha(1f);
                v.setTranslationY(0f);
                afterOverlay();
            }
        }).start();
    }

    private void afterOverlay() {
        if (drawer.getVisibility() != View.VISIBLE && music.getVisibility() != View.VISIBLE
                && garageScreen.getVisibility() != View.VISIBLE
                && plateEdit.getVisibility() != View.VISIBLE
                && spin.getVisibility() != View.VISIBLE) home.setActive(true);
    }

    @Override
    public void onSport(boolean on) {
        sportOn = on;
        updateEngine();
    }

    private void updateEngine() {
        boolean on = sportOn && resumed;
        handler.removeCallbacks(sportTick);
        if (on) {
            engine.setMuted(!soundOn);
            engine.setVolume(VOLS[soundVol]);
            engine.start();
            handler.post(sportTick);
            if (Build.VERSION.SDK_INT < 31 || granted(BT_PERM)) {
                obd.start();
            } else {
                home.sportInfo = "Permita o Bluetooth para usar o OBD2";
                askPermissions();
            }
        } else {
            engine.stop();
            obd.stop();
        }
        home.refresh();
    }

    private void askPlate() {
        final EditText et = new EditText(this);
        et.setText(prefs.getString("plate", ""));
        et.setTextColor(Color.WHITE);
        et.setSingleLine(true);
        et.setFilters(new InputFilter[]{new InputFilter.AllCaps(), new InputFilter.LengthFilter(7)});
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Placa Mercosul (ex.: ABC1D23). Vazio remove.")
                .setView(et)
                .setPositiveButton("Salvar", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        String v = et.getText().toString().trim();
                        prefs.edit().putString("plate", v).apply();
                        applyPlate();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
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
                    label = null;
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
        Intent li = pkg == null || pkg.length() == 0 ? null : getPackageManager().getLaunchIntentForPackage(pkg);
        if (li == null) {
            pickSlot = i;
            openDrawer("App n\u00e3o encontrado. Escolha qual app usar neste atalho");
            return;
        }
        li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(li);
        } catch (Exception e) {
            toast("N\u00e3o foi poss\u00edvel abrir");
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

    // ---------- ajustes ----------
    @Override
    public void onSettings() {
        String[] items = {"Mudar tema (agora: " + Theme.NAMES[theme] + ")",
                "Definir como tela inicial",
                "Atualizar m\u00fasicas",
                "Garagem de carros",
                "Usar o carro padr\u00e3o",
                "Gerenciar apps (limpeza)",
                "Configura\u00e7\u00f5es do Android",
                "Zerar viagem",
                "Modo leve (sem anima\u00e7\u00f5es): " + (light ? "sim" : "n\u00e3o"),
                "Som esportivo: " + (soundOn ? "sim" : "n\u00e3o"),
                "Volume do motor: " + VOL_NAMES[soundVol],
                "Parear adaptador OBD2 (Bluetooth)",
                "Placa do carro (texto)",
                "Posicionar placa no carro",
                "Estilo da placa: " + (prefs.getBoolean("plateDark", false) ? "preta" : "branca"),
                "Perfil do motor: " + EngineSynth.NAMES[engineProfile],
                "Interface do painel: " + (prefs.getInt("layout", 1) == 1 ? "Moderna" : "Cl\u00e1ssica"),
                "Sobre"};
        showSettingsPanel(items);
    }

    private android.graphics.drawable.GradientDrawable box(int color, int radius, int stroke) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(px(radius));
        if (stroke != 0) g.setStroke(px(1), stroke);
        return g;
    }

    private int px(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView label(String s, int size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    /** painel de ajustes em cartoes, agrupados por assunto */
    private android.app.Dialog settingsDialog;
    private android.widget.ScrollView settingsScroll;

    private void showSettingsPanel(String[] items) {
        // se ja esta aberto, so redesenha: sem piscar e sem perder a rolagem
        final boolean open = settingsDialog != null && settingsDialog.isShowing();
        final int scrollY = open ? settingsScroll.getScrollY() : 0;
        if (!open) settingsDialog = new android.app.Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        final android.app.Dialog d = settingsDialog;
        final int accent = Theme.ACCENT[theme];
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(0xFF070B14);
        page.setPadding(px(20), px(12), px(20), px(12));

        LinearLayout head = new LinearLayout(this);
        head.setGravity(android.view.Gravity.CENTER_VERTICAL);
        head.addView(label("Ajustes", 24, 0xFFFFFFFF), new LinearLayout.LayoutParams(0, -2, 1));
        TextView close = label("\u2715", 20, 0xFFFFFFFF);
        close.setGravity(android.view.Gravity.CENTER);
        close.setBackground(box(0xFF172238, 24, 0));
        close.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                d.dismiss();
            }
        });
        head.addView(close, new LinearLayout.LayoutParams(px(48), px(48)));
        page.addView(head);

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        String[] groups = {"Apar\u00eancia", "Carro e placa", "Som e motor", "Sistema"};
        int[][] ids = {{0, 16, 8}, {3, 4, 12, 13, 14}, {9, 10, 15, 11}, {1, 2, 7, 5, 6, 17}};
        for (int g = 0; g < groups.length; g++) {
            TextView title = label(groups[g], 14, accent);
            title.setPadding(px(6), px(12), 0, px(4));
            list.addView(title);
            LinearLayout row = null;
            for (int k = 0; k < ids[g].length; k++) {
                if (k % 3 == 0) {
                    row = new LinearLayout(this);
                    row.setWeightSum(3);
                    list.addView(row);
                }
                final int which = ids[g][k];
                String[] part = items[which].split(": | \\(agora: ", 2);
                LinearLayout card = new LinearLayout(this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setGravity(android.view.Gravity.CENTER_VERTICAL);
                card.setPadding(px(14), px(8), px(14), px(8));
                card.setBackground(box(0xFF121B2E, 16, (accent & 0x00FFFFFF) | 0x80000000));
                card.addView(label(part[0], 15, 0xFFFFFFFF));
                if (part.length > 1) card.addView(label(part[1].replace(")", ""), 13, accent));
                card.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        // opcoes de alternar ficam na tela; as outras fecham o painel
                        if (which == 0 || which == 8 || which == 9 || which == 10 || which == 14 || which == 15) {
                            settingsAction(which);
                            onSettings();
                        } else {
                            d.dismiss();
                            settingsAction(which);
                        }
                    }
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, px(72), 1);
                lp.setMargins(px(4), px(4), px(4), px(4));
                row.addView(card, lp);
            }
        }
        final android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(list);
        page.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        d.setContentView(page);
        settingsScroll = sv;
        if (open) {
            sv.post(new Runnable() {
                public void run() {
                    sv.scrollTo(0, scrollY);
                }
            });
        } else {
            d.show();
        }
    }

    private void settingsAction(int which) {
        try {
            switch (which) {
                case 0:
                    theme = (theme + 1) % Theme.NAMES.length;
                    prefs.edit().putInt("theme", theme).apply();
                    home.setTheme(theme);
                    music.setTheme(theme);
                    garageScreen.setAccent(Theme.ACCENT[theme]);
                    break;
                case 1:
                    chooseHome();
                    break;
                case 2:
                    loadLibrary();
                    break;
                case 3:
                    openGarage();
                    break;
                case 4:
                    prefs.edit().putString("car", Garage.BUILTIN).apply();
                    loadCar();
                    toast("Carro padr\u00e3o");
                    break;
                case 5:
                    startActivity(new Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS));
                    break;
                case 6:
                    startActivity(new Intent(Settings.ACTION_SETTINGS));
                    break;
                case 7:
                    tripKm = 0;
                    maxSpeed = 0;
                    sumSpeed = 0;
                    nSpeed = 0;
                    last = null;
                    home.tripKm = 0;
                    home.maxSpeed = 0;
                    home.avgSpeed = 0;
                    home.refresh();
                    break;
                case 8:
                    light = !light;
                    prefs.edit().putBoolean("light", light).apply();
                    home.setLight(light);
        home.setLayout(prefs.getInt("layout", 1));
        home.engineName = EngineSynth.NAMES[engineProfile];
                    toast(light ? "Modo leve ligado" : "Modo leve desligado");
                    break;
                case 9:
                    soundOn = !soundOn;
                    prefs.edit().putBoolean("sound", soundOn).apply();
                    updateEngine();
                    toast(soundOn ? "Som esportivo ligado" : "Som esportivo desligado");
                    break;
                case 10:
                    soundVol = (soundVol + 1) % 3;
                    prefs.edit().putInt("svol", soundVol).apply();
                    engine.setVolume(VOLS[soundVol]);
                    toast("Volume do motor: " + VOL_NAMES[soundVol]);
                    break;
                case 11:
                    toast("Pareie o adaptador (senha 1234 ou 0000); o app o detecta sozinho");
                    startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
                    break;
                case 12:
                    askPlate();
                    break;
                case 13:
                    openPlateEditor();
                    break;
                case 14:
                    prefs.edit().putBoolean("plateDark", !prefs.getBoolean("plateDark", false)).apply();
                    applyPlate();
                    break;
                case 15:
                    onEngineProfile();
                    toast("Motor: " + EngineSynth.NAMES[engineProfile]);
                    break;
                case 16:
                    chooseLayout();
                    break;
                default:
                    toast("Apex Dash - launcher esportivo para a central");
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
        drawer.addView(grid, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(drawer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void openDrawer(String title) {
        closeMusic();
        closeGarage();
        drawerTitle.setText(pickSlot >= 0 ? title : title + "  (toque longo: informa\u00e7\u00f5es do app)");
        showOverlay(drawer);
        loadAppsAsync();
    }

    private void closeDrawer() {
        hideOverlay(drawer);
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
}
