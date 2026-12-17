package br.com.painel;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.provider.Settings;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.app.ActivityCompat;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.common.util.concurrent.ListenableFuture;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity implements LocationListener {
    private static final int REQ = 70;
    private static final String[] USB_ROOTS = {
        "/storage/usbcard1", "/storage/usbcard2", "/mnt/media_rw",
        "/storage/usbotg", "/storage"
    };
    private final Handler handler = new Handler();
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final List<File> tracks = new ArrayList<>();
    private ExoPlayer player;
    private MediaController controller;
    private ListenableFuture<MediaController> controllerFuture;
    private RecyclerView list;
    private TextView clock, speed, trip, stats, nowPlaying;
    private LocationManager locationManager;
    private Location previous;
    private float tripKm;
    private int maxSpeed;
    private float speedSum;
    private int speedSamples;
    private boolean lightMode;
    private int themeIndex;
    private int playlistIndex = -1;

    private final Runnable clockTick = new Runnable() {
        @Override public void run() {
            clock.setText(new SimpleDateFormat("HH:mm  |  EEEE, dd/MM", new Locale("pt","BR")).format(new Date()));
            handler.postDelayed(this, 1000);
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        setContentView(R.layout.activity_main);
        bindViews();
        lightMode = getPreferences(0).getBoolean("light", false);
        themeIndex = getPreferences(0).getInt("theme", 0);
        applyTheme();
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(new TrackAdapter());
        connectPlayer();
        requestPermissionsIfNeeded();
        scanUsb();
        handler.post(clockTick);
        startGpsIfAllowed();
        findViewById(R.id.btnWaze).setOnClickListener(v -> launch("com.waze"));
        findViewById(R.id.btnMaps).setOnClickListener(v -> launch("com.google.android.apps.maps"));
        findViewById(R.id.btnSpotify).setOnClickListener(v -> launch("com.spotify.music"));
        findViewById(R.id.btnYtMusic).setOnClickListener(v -> launch("com.google.android.apps.youtube.music"));
        findViewById(R.id.btnFullscreen).setOnClickListener(v -> immersive());
        findViewById(R.id.btnTheme).setOnClickListener(v -> { themeIndex=(themeIndex+1)%4; getPreferences(0).edit().putInt("theme",themeIndex).apply(); applyTheme(); });
        findViewById(R.id.btnLight).setOnClickListener(v -> { lightMode=!lightMode; getPreferences(0).edit().putBoolean("light",lightMode).apply(); applyTheme(); });
        findViewById(R.id.btnScan).setOnClickListener(v -> scanUsb());
    }

    private void bindViews() {
        clock=findViewById(R.id.clock); speed=findViewById(R.id.speed);
        trip=findViewById(R.id.trip); stats=findViewById(R.id.stats);
        nowPlaying=findViewById(R.id.nowPlaying); list=findViewById(R.id.musicList);
    }

    private void connectPlayer() {
        SessionToken token = new SessionToken(this, new android.content.ComponentName(this, MusicPlaybackService.class));
        controllerFuture = new MediaController.Builder(this, token).buildAsync();
        controllerFuture.addListener(() -> {
            try {
                controller=controllerFuture.get();
                controller.addListener(new Player.Listener() {
                    @Override public void onMediaMetadataChanged(androidx.media3.common.MediaMetadata metadata) {
                        nowPlaying.setText(metadata.title == null ? "Reproduzindo" : metadata.title.toString());
                    }
                });
            } catch (Exception e) { toast("Não foi possível iniciar o player"); }
        }, command -> handler.post(command));
    }

    private void requestPermissionsIfNeeded() {
        List<String> ask=new ArrayList<>();
        if (Build.VERSION.SDK_INT>=23 && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED)
            ask.add(Manifest.permission.ACCESS_FINE_LOCATION);
        if (Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
            ask.add(Manifest.permission.POST_NOTIFICATIONS);
        if (Build.VERSION.SDK_INT<=32 && checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)!=PackageManager.PERMISSION_GRANTED)
            ask.add(Manifest.permission.READ_EXTERNAL_STORAGE);
        if (!ask.isEmpty()) ActivityCompat.requestPermissions(this, ask.toArray(new String[0]), REQ);
        if (Build.VERSION.SDK_INT>=30 && !Environment.isExternalStorageManager()) {
            // Acesso amplo é opcional; em Android 13 o seletor de arquivos do sistema é preferível.
        }
    }

    private void scanUsb() {
        nowPlaying.setText("Procurando músicas no USB…");
        io.execute(() -> {
            List<File> found=new ArrayList<>();
            for (String path:USB_ROOTS) {
                File root=new File(path);
                if (root.exists() && root.isDirectory()) collectAudio(root,found,0);
            }
            Collections.sort(found,(a,b)->a.getParent().compareToIgnoreCase(b.getParent()));
            runOnUiThread(() -> {
                tracks.clear(); tracks.addAll(found);
                list.getAdapter().notifyDataSetChanged();
                stats.setText(found.size()+" músicas encontradas • USB");
                if (found.isEmpty()) nowPlaying.setText("Conecte um USB ou conceda acesso aos arquivos");
            });
        });
    }

    private void collectAudio(File dir,List<File> out,int depth) {
        if (depth>7 || out.size()>2000) return;
        File[] children=dir.listFiles();
        if (children==null) return;
        for(File f:children) {
            if (f.isDirectory()) {
                String n=f.getName();
                if (!n.startsWith(".") && !n.equalsIgnoreCase("Android")) collectAudio(f,out,depth+1);
            } else if (f.isFile() && f.length()>0) {
                String n=f.getName().toLowerCase(Locale.ROOT);
                if(n.endsWith(".mp3")||n.endsWith(".m4a")||n.endsWith(".aac")||n.endsWith(".ogg")||n.endsWith(".flac")||n.endsWith(".wav"))
                    out.add(f);
            }
        }
    }

    private void play(int index) {
        if(controller==null || index<0 || index>=tracks.size()) return;
        playlistIndex=index;
        List<MediaItem> items=new ArrayList<>();
        for(File f:tracks) items.add(MediaItem.fromUri(Uri.fromFile(f)));
        controller.setMediaItems(items,index,0);
        controller.prepare(); controller.play();
        nowPlaying.setText(tracks.get(index).getName());
    }

    private void startGpsIfAllowed() {
        if(ActivityCompat.checkSelfPermission(this,Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED) return;
        try {
            locationManager=(LocationManager)getSystemService(LOCATION_SERVICE);
            locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER,1000,1,this);
        } catch(Exception e) { stats.setText("GPS indisponível"); }
    }

    @Override public void onLocationChanged(@NonNull Location loc) {
        int kmh=loc.hasSpeed()?Math.round(loc.getSpeed()*3.6f):0;
        speed.setText(String.valueOf(kmh));
        if(kmh>maxSpeed) maxSpeed=kmh;
        if(kmh>0){speedSum+=kmh;speedSamples++;}
        if(previous!=null && loc.getAccuracy()<50 && kmh>0) {
            float d=previous.distanceTo(loc);
            if(d>3 && d<100) tripKm+=d/1000f;
        }
        previous=loc;
        float avg=speedSamples==0?0:speedSum/speedSamples;
        String altitude=loc.hasAltitude()?String.format(Locale.US,"%.0f m",loc.getAltitude()):"—";
        String bearing=loc.hasBearing()?String.format(Locale.US,"%.0f°",loc.getBearing()):"—";
        stats.setText(String.format(Locale.getDefault(),"Máx %d km/h  •  Média %.0f km/h  •  Alt. %s  •  Rumo %s",maxSpeed,avg,altitude,bearing));
        trip.setText(String.format(Locale.getDefault(),"%.1f km",tripKm));
    }

    private void launch(String pkg) {
        Intent i=getPackageManager().getLaunchIntentForPackage(pkg);
        if(i==null){toast("Aplicativo não instalado: "+pkg);return;}
        try{startActivity(i);}catch(Exception e){toast("Não foi possível abrir o aplicativo");}
    }

    private void applyTheme() {
        int[] bg={0xFF080E18,0xFF170B0B,0xFF171108,0xFF071710};
        int[] accent={0xFF36A3FF,0xFFFF5555,0xFFFFB347,0xFF37C987};
        View root=findViewById(R.id.rootPanel);
        if(root!=null) root.setBackgroundColor(bg[themeIndex]);
        if(lightMode && root!=null) root.setAlpha(0.97f);
        if(root!=null) root.setLayerType(lightMode?View.LAYER_TYPE_SOFTWARE:View.LAYER_TYPE_HARDWARE,null);
    }

    private void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(5894|1024|512|4096);
    }
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}

    @Override public void onRequestPermissionsResult(int requestCode,@NonNull String[] permissions,@NonNull int[] results) {
        super.onRequestPermissionsResult(requestCode,permissions,results);
        if(requestCode==REQ) startGpsIfAllowed();
    }
    @Override protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if(locationManager!=null) locationManager.removeUpdates(this);
        if(controllerFuture!=null) MediaController.releaseFuture(controllerFuture);
        io.shutdownNow();
        super.onDestroy();
    }
    @Override public void onProviderEnabled(@NonNull String provider){}
    @Override public void onProviderDisabled(@NonNull String provider){}
    @Override public void onStatusChanged(String provider,int status,Bundle extras){}

    private class TrackAdapter extends RecyclerView.Adapter<TrackHolder> {
        @NonNull @Override public TrackHolder onCreateViewHolder(@NonNull android.view.ViewGroup p,int v) {
            TextView t=new TextView(p.getContext()); t.setPadding(16,12,16,12); t.setTextColor(0xFFFFFFFF); t.setTextSize(15);
            return new TrackHolder(t);
        }
        @Override public void onBindViewHolder(@NonNull TrackHolder h,int pos) {
            File f=tracks.get(pos);
            ((TextView)h.itemView).setText(f.getParentFile().getName()+"  /  "+f.getName());
            h.itemView.setOnClickListener(v->play(h.getBindingAdapterPosition()));
        }
        @Override public int getItemCount(){return tracks.size();}
    }
    private static class TrackHolder extends RecyclerView.ViewHolder { TrackHolder(View v){super(v);} }
}
