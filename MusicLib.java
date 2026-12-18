package br.com.painel;

import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Carrega todas as musicas: biblioteca do Android (MediaStore) + varredura de pen drives. */
final class MusicLib {

    interface Callback {
        void onLoaded(List<Track> tracks);
    }

    private static final String[] EXT = {".mp3", ".m4a", ".aac", ".flac", ".ogg", ".wav", ".opus", ".wma"};
    private static boolean loading;

    private MusicLib() {
    }

    static void load(final Context ctx, final Callback cb) {
        if (loading) return;
        loading = true;
        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<Track> out = new ArrayList<Track>();
                Set<String> seen = new HashSet<String>();
                try {
                    query(ctx, out, seen);
                } catch (Exception ignored) {
                }
                try {
                    scanRemovable(out, seen);
                } catch (Exception ignored) {
                }
                Collections.sort(out, new Comparator<Track>() {
                    @Override
                    public int compare(Track a, Track b) {
                        return String.CASE_INSENSITIVE_ORDER.compare(a.title, b.title);
                    }
                });
                new Handler(Looper.getMainLooper()).post(new Runnable() {
                    @Override
                    public void run() {
                        loading = false;
                        cb.onLoaded(out);
                    }
                });
            }
        }).start();
    }

    private static void query(Context ctx, List<Track> out, Set<String> seen) {
        String[] proj = {MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.DATA};
        Cursor c = ctx.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, proj,
                MediaStore.Audio.Media.IS_MUSIC + " != 0", null, null);
        if (c == null) return;
        try {
            while (c.moveToNext()) {
                Track t = new Track();
                t.id = c.getLong(0);
                String ti = c.getString(1);
                t.title = ti == null ? "Sem t\u00edtulo" : ti;
                String ar = c.getString(2);
                if (ar != null && !ar.equals("<unknown>")) t.artist = ar;
                String al = c.getString(3);
                t.album = al == null || al.equals("<unknown>") ? "" : al;
                t.albumId = c.getLong(4);
                t.durationMs = c.getInt(5);
                t.path = c.getString(6);
                t.uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, t.id).toString();
                if (t.path != null) {
                    int i = t.path.lastIndexOf('/');
                    if (i > 0) t.folder = t.path.substring(0, i);
                    File f = new File(t.path);
                    seen.add(f.getName().toLowerCase(Locale.ROOT) + ":" + f.length());
                }
                out.add(t);
            }
        } finally {
            c.close();
        }
    }

    private static void scanRemovable(List<Track> out, Set<String> seen) {
        List<File> roots = new ArrayList<File>();
        File[] st = new File("/storage").listFiles();
        if (st != null) {
            for (File f : st) {
                String n = f.getName().toLowerCase(Locale.ROOT);
                if (n.equals("emulated") || n.equals("self") || n.startsWith("sdcard0")) continue;
                if (f.isDirectory()) roots.add(f);
            }
        }
        File[] mn = new File("/mnt").listFiles();
        if (mn != null) {
            for (File f : mn) {
                String n = f.getName().toLowerCase(Locale.ROOT);
                if (!f.isDirectory()) continue;
                if (n.equals("media_rw")) {
                    File[] sub = f.listFiles();
                    if (sub != null) roots.addAll(Arrays.asList(sub));
                } else if (n.contains("usb") || n.contains("udisk") || n.contains("extsd") || n.equals("sdcard2")) {
                    roots.add(f);
                }
            }
        }
        int[] budget = {20000};
        for (File r : roots) walk(r, 0, out, seen, budget);
    }

    private static void walk(File dir, int depth, List<Track> out, Set<String> seen, int[] budget) {
        if (depth > 8 || budget[0] <= 0) return;
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (budget[0] <= 0) return;
            String n = f.getName();
            if (n.startsWith(".")) continue;
            if (f.isDirectory()) {
                if (!n.equalsIgnoreCase("Android") && !n.equalsIgnoreCase("LOST.DIR")) {
                    walk(f, depth + 1, out, seen, budget);
                }
                continue;
            }
            String low = n.toLowerCase(Locale.ROOT);
            boolean ok = false;
            for (String e : EXT) {
                if (low.endsWith(e)) {
                    ok = true;
                    break;
                }
            }
            if (!ok) continue;
            budget[0]--;
            if (!seen.add(low + ":" + f.length())) continue;
            Track t = new Track();
            t.path = f.getAbsolutePath();
            t.uri = Uri.fromFile(f).toString();
            t.folder = f.getParent() == null ? "Sem pasta" : f.getParent();
            String base = n.substring(0, n.lastIndexOf('.')).replace('_', ' ');
            int d = base.indexOf(" - ");
            if (d > 0) {
                t.artist = base.substring(0, d).trim();
                t.title = base.substring(d + 3).trim();
            } else {
                t.title = base;
            }
            out.add(t);
        }
    }
}
