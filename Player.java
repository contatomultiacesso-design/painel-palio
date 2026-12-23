package br.com.painel;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Player unico do app: fila, audio focus, botoes do volante (MediaSession) e capa do album. */
final class Player implements MediaPlayer.OnCompletionListener, MediaPlayer.OnErrorListener,
        AudioManager.OnAudioFocusChangeListener {

    interface Listener {
        void onPlayerChanged();
    }

    private static Player inst;

    static Player get(Context c) {
        if (inst == null) inst = new Player(c.getApplicationContext());
        return inst;
    }

    final List<Track> library = new ArrayList<Track>();
    final List<Track> queue = new ArrayList<Track>();
    int index = -1;
    boolean shuffle, repeatOne, playing;
    Bitmap art;

    private final Context ctx;
    private final AudioManager am;
    private final SharedPreferences prefs;
    private final List<Listener> ls = new ArrayList<Listener>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Random rnd = new Random();
    private MediaPlayer mp;
    private MediaSession session;
    private boolean prepared, resumeOnFocus;
    private int errors;

    private Player(Context c) {
        ctx = c;
        am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        prefs = c.getSharedPreferences("painel", Context.MODE_PRIVATE);
        try {
            session = new MediaSession(c, "PainelPalio");
            session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
            session.setCallback(new MediaSession.Callback() {
                @Override
                public void onPlayFromMediaId(String id, android.os.Bundle extras) {
                    int cut = id.lastIndexOf('\n');
                    if (cut < 0) return;
                    List<Track> q = filter(library, id.substring(0, cut));
                    for (int k = 0; k < q.size(); k++) {
                        if (q.get(k).uri.equals(id.substring(cut + 1))) {
                            setQueue(q, k);
                            return;
                        }
                    }
                }

                @Override
                public void onPlayFromSearch(String query, android.os.Bundle extras) {
                    String s = query == null ? "" : query.toLowerCase();
                    for (Track t : library) {
                        if ((t.title + " " + t.artist).toLowerCase().contains(s)) {
                            setQueue(library, library.indexOf(t));
                            return;
                        }
                    }
                }

                @Override
                public void onSeekTo(long pos) {
                    seekTo((int) pos);
                }

                @Override
                public void onPlay() {
                    if (!playing) toggle();
                }

                @Override
                public void onPause() {
                    if (playing) toggle();
                }

                @Override
                public void onSkipToNext() {
                    next();
                }

                @Override
                public void onSkipToPrevious() {
                    prev();
                }
            });
        } catch (Exception e) {
            session = null;
        }
    }

    MediaSession.Token token() {
        return session == null ? null : session.getSessionToken();
    }

    /** lista escolhida no carro: "all", "f:pasta" ou "a:artista" */
    static List<Track> filter(List<Track> lib, String id) {
        List<Track> out = new ArrayList<Track>();
        for (Track t : lib) {
            if (id.equals("all") || id.equals("f:" + t.folder) || id.equals("a:" + t.artist)) out.add(t);
        }
        return out;
    }

    void addListener(Listener l) {
        if (!ls.contains(l)) ls.add(l);
    }

    void removeListener(Listener l) {
        ls.remove(l);
    }

    private void fire() {
        for (Listener l : new ArrayList<Listener>(ls)) l.onPlayerChanged();
    }

    Track current() {
        return index >= 0 && index < queue.size() ? queue.get(index) : null;
    }

    void setLibrary(List<Track> l) {
        library.clear();
        library.addAll(l);
        if (queue.isEmpty() && !library.isEmpty()) {
            queue.addAll(library);
            String u = prefs.getString("lastUri", null);
            index = 0;
            if (u != null) {
                for (int k = 0; k < queue.size(); k++) {
                    if (u.equals(queue.get(k).uri)) {
                        index = k;
                        break;
                    }
                }
            }
            loadArt(queue.get(index));
        }
        fire();
    }

    void setQueue(List<Track> q, int start) {
        queue.clear();
        queue.addAll(q);
        play(start);
    }

    void play(int i) {
        if (i < 0 || i >= queue.size()) return;
        index = i;
        Track t = queue.get(i);
        release();
        art = null;
        try {
            mp = new MediaPlayer();
            mp.setAudioStreamType(AudioManager.STREAM_MUSIC);
            mp.setWakeMode(ctx, PowerManager.PARTIAL_WAKE_LOCK);
            mp.setOnCompletionListener(this);
            mp.setOnErrorListener(this);
            mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override
                public void onPrepared(MediaPlayer m) {
                    prepared = true;
                    errors = 0;
                    if (focus()) {
                        m.start();
                        playing = true;
                    }
                    updateSession();
                    fire();
                }
            });
            mp.setDataSource(ctx, Uri.parse(t.uri));
            mp.prepareAsync();
        } catch (Exception e) {
            onError(null, 0, 0);
            return;
        }
        prefs.edit().putString("lastUri", t.uri).apply();
        loadArt(t);
        fire();
    }

    void toggle() {
        if (mp == null || !prepared) {
            if (mp == null && current() != null) play(index);
            return;
        }
        if (playing) {
            mp.pause();
            playing = false;
        } else if (focus()) {
            mp.start();
            playing = true;
        }
        updateSession();
        fire();
    }

    void next() {
        if (queue.isEmpty()) return;
        int n = (index + 1) % queue.size();
        if (shuffle && queue.size() > 1) {
            do {
                n = rnd.nextInt(queue.size());
            } while (n == index);
        }
        play(n);
    }

    void prev() {
        if (queue.isEmpty()) return;
        if (position() > 3000) {
            seekTo(0);
            return;
        }
        play((index - 1 + queue.size()) % queue.size());
    }

    void seekTo(int ms) {
        if (mp != null && prepared) {
            mp.seekTo(ms);
            updateSession();
        }
    }

    int position() {
        try {
            return mp != null && prepared ? mp.getCurrentPosition() : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    int duration() {
        try {
            if (mp != null && prepared) return mp.getDuration();
        } catch (Exception ignored) {
        }
        Track t = current();
        return t != null ? t.durationMs : 0;
    }

    private boolean focus() {
        return am.requestAudioFocus(this, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
                == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
    }

    private void release() {
        if (mp != null) {
            try {
                mp.release();
            } catch (Exception ignored) {
            }
            mp = null;
        }
        prepared = false;
        playing = false;
    }

    @Override
    public void onCompletion(MediaPlayer m) {
        if (repeatOne) {
            m.seekTo(0);
            m.start();
        } else {
            next();
        }
    }

    @Override
    public boolean onError(MediaPlayer m, int what, int extra) {
        errors++;
        playing = false;
        if (errors <= Math.min(queue.size(), 5)) {
            main.postDelayed(new Runnable() {
                @Override
                public void run() {
                    next();
                }
            }, 300);
        } else {
            release();
            fire();
        }
        return true;
    }

    @Override
    public void onAudioFocusChange(int change) {
        switch (change) {
            case AudioManager.AUDIOFOCUS_LOSS:
                if (playing && mp != null) mp.pause();
                playing = false;
                resumeOnFocus = false;
                break;
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT:
                if (playing && mp != null) {
                    mp.pause();
                    playing = false;
                    resumeOnFocus = true;
                }
                break;
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK:
                if (mp != null) mp.setVolume(0.25f, 0.25f);
                break;
            case AudioManager.AUDIOFOCUS_GAIN:
                if (mp != null) mp.setVolume(1f, 1f);
                if (resumeOnFocus && mp != null && prepared) {
                    mp.start();
                    playing = true;
                    resumeOnFocus = false;
                }
                break;
            default:
                break;
        }
        updateSession();
        fire();
    }

    private void updateSession() {
        if (session == null) return;
        try {
            long actions = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                    | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                    | PlaybackState.ACTION_SEEK_TO | PlaybackState.ACTION_PLAY_FROM_MEDIA_ID
                    | PlaybackState.ACTION_PLAY_FROM_SEARCH;
            session.setPlaybackState(new PlaybackState.Builder().setActions(actions)
                    .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, position(), 1f)
                    .build());
            Track t = current();
            if (t != null) {
                session.setMetadata(new MediaMetadata.Builder()
                        .putString(MediaMetadata.METADATA_KEY_TITLE, t.title)
                        .putString(MediaMetadata.METADATA_KEY_ARTIST, t.artist)
                        .putLong(MediaMetadata.METADATA_KEY_DURATION, duration())
                        .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art).build());
            }
            session.setActive(true);
        } catch (Exception ignored) {
        }
    }

    // ---------- capa ----------
    private void loadArt(final Track t) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                final Bitmap b = decodeArt(t);
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (current() == t) {
                            art = b;
                            updateSession();
                            fire();
                        }
                    }
                });
            }
        }).start();
    }

    private Bitmap decodeArt(Track t) {
        try {
            MediaMetadataRetriever r = new MediaMetadataRetriever();
            try {
                r.setDataSource(ctx, Uri.parse(t.uri));
                byte[] b = r.getEmbeddedPicture();
                if (b != null) return scaled(b);
            } finally {
                r.release();
            }
        } catch (Exception ignored) {
        }
        try {
            if (t.albumId > 0) {
                InputStream in = ctx.getContentResolver()
                        .openInputStream(Uri.parse("content://media/external/audio/albumart/" + t.albumId));
                if (in != null) {
                    try {
                        return BitmapFactory.decodeStream(in);
                    } finally {
                        in.close();
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private Bitmap scaled(byte[] b) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(b, 0, b.length, o);
        int s = 1;
        while (o.outWidth / s > 600) s *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = s;
        return BitmapFactory.decodeByteArray(b, 0, b.length, o2);
    }
}
