package br.com.painel;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Handler;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Tela de musica: biblioteca (musicas, pastas, artistas) e tocando agora. */
class MusicScreen extends FrameLayout implements Player.Listener {

    interface Host {
        void onCloseMusic();
        void onRescan();
    }

    private static class Row {
        String text, sub, group;
        Track track;
    }

    private static final int MUTED = 0xFF8091A8;

    private final Player pl;
    private final Host host;
    private int accent = Theme.ACCENT[0];
    private int mode;
    private String group;
    private final List<Row> rows = new ArrayList<Row>();
    private final List<Track> viewTracks = new ArrayList<Track>();
    private ListView list;
    private RowAdapter adapter;
    private TextView status, crumb, title, artist, tcur, tdur;
    private ImageView artView;
    private SeekBar seek;
    private IconButton btnPrev, btnPlay, btnNext;
    private final Button[] tabs = new Button[3];
    private Button shufBtn, repBtn, backBtn;
    private boolean dragging;
    private final Handler h = new Handler();
    private final Runnable prog = new Runnable() {
        @Override
        public void run() {
            if (getVisibility() == VISIBLE) updateProgress();
            h.postDelayed(this, 500);
        }
    };

    MusicScreen(Context c, Player player, Host host) {
        super(c);
        this.pl = player;
        this.host = host;
        setBackgroundColor(0xF20A1018);
        setClickable(true);
        build(c);
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private TextView tv(Context c, String s, int sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private Button btn(Context c, String s) {
        Button b = new Button(c);
        b.setText(s);
        b.setTextColor(Color.WHITE);
        return b;
    }

    private static void on(View v, final Runnable r) {
        v.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                r.run();
            }
        });
    }

    private void build(Context c) {
        LinearLayout rootV = new LinearLayout(c);
        rootV.setOrientation(LinearLayout.VERTICAL);
        rootV.setPadding(dp(22), dp(12), dp(22), dp(10));
        addView(rootV, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout head = new LinearLayout(c);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(tv(c, "M\u00fasica", 22, Color.WHITE, true), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        status = tv(c, "", 14, MUTED, false);
        head.addView(status);
        Button re = btn(c, "Atualizar");
        on(re, new Runnable() {
            @Override
            public void run() {
                host.onRescan();
            }
        });
        head.addView(re);
        Button cl = btn(c, "Fechar");
        on(cl, new Runnable() {
            @Override
            public void run() {
                host.onCloseMusic();
            }
        });
        head.addView(cl);
        rootV.addView(head);

        LinearLayout tr = new LinearLayout(c);
        String[] names = {"M\u00fasicas", "Pastas", "Artistas"};
        for (int i = 0; i < 3; i++) {
            final int m = i;
            tabs[i] = btn(c, names[i]);
            on(tabs[i], new Runnable() {
                @Override
                public void run() {
                    mode = m;
                    group = null;
                    refresh();
                }
            });
            tr.addView(tabs[i]);
        }
        rootV.addView(tr);

        LinearLayout body = new LinearLayout(c);
        rootV.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout left = new LinearLayout(c);
        left.setOrientation(LinearLayout.VERTICAL);
        body.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.35f));
        LinearLayout cr = new LinearLayout(c);
        cr.setGravity(Gravity.CENTER_VERTICAL);
        backBtn = btn(c, "Voltar");
        backBtn.setVisibility(GONE);
        on(backBtn, new Runnable() {
            @Override
            public void run() {
                group = null;
                refresh();
            }
        });
        cr.addView(backBtn);
        crumb = tv(c, "", 16, MUTED, false);
        crumb.setPadding(dp(8), 0, 0, 0);
        cr.addView(crumb);
        left.addView(cr);
        list = new ListView(c);
        adapter = new RowAdapter(c);
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> a, View v, int pos, long id) {
                rowClicked(rows.get(pos));
            }
        });
        left.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout right = new LinearLayout(c);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.CENTER_HORIZONTAL);
        right.setPadding(dp(16), dp(6), 0, 0);
        body.addView(right, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        artView = new ImageView(c);
        artView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        artView.setBackgroundColor(0xFF142033);
        right.addView(artView, new LinearLayout.LayoutParams(dp(170), dp(170)));
        title = tv(c, "Nenhuma m\u00fasica", 20, Color.WHITE, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setGravity(Gravity.CENTER);
        right.addView(title, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        artist = tv(c, "", 14, MUTED, false);
        artist.setSingleLine(true);
        artist.setEllipsize(TextUtils.TruncateAt.END);
        artist.setGravity(Gravity.CENTER);
        right.addView(artist, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout sr = new LinearLayout(c);
        sr.setGravity(Gravity.CENTER_VERTICAL);
        tcur = tv(c, "0:00", 13, MUTED, false);
        tdur = tv(c, "0:00", 13, MUTED, false);
        seek = new SeekBar(c);
        seek.setMax(1000);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean user) {
                if (user) tcur.setText(fmt((int) ((long) pl.duration() * p / 1000)));
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
                dragging = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                dragging = false;
                pl.seekTo((int) ((long) pl.duration() * s.getProgress() / 1000));
            }
        });
        sr.addView(tcur);
        sr.addView(seek, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        sr.addView(tdur);
        right.addView(sr, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout ctl = new LinearLayout(c);
        ctl.setGravity(Gravity.CENTER);
        btnPrev = new IconButton(c, IconButton.PREV);
        btnPlay = new IconButton(c, IconButton.PLAY);
        btnNext = new IconButton(c, IconButton.NEXT);
        LinearLayout.LayoutParams small = new LinearLayout.LayoutParams(dp(54), dp(54));
        small.setMargins(dp(8), 0, dp(8), 0);
        LinearLayout.LayoutParams big = new LinearLayout.LayoutParams(dp(70), dp(70));
        big.setMargins(dp(8), 0, dp(8), 0);
        ctl.addView(btnPrev, small);
        ctl.addView(btnPlay, big);
        ctl.addView(btnNext, small);
        on(btnPrev, new Runnable() {
            @Override
            public void run() {
                pl.prev();
            }
        });
        on(btnPlay, new Runnable() {
            @Override
            public void run() {
                pl.toggle();
            }
        });
        on(btnNext, new Runnable() {
            @Override
            public void run() {
                pl.next();
            }
        });
        right.addView(ctl);

        LinearLayout pills = new LinearLayout(c);
        pills.setGravity(Gravity.CENTER);
        shufBtn = btn(c, "Aleat\u00f3rio");
        repBtn = btn(c, "Repetir");
        on(shufBtn, new Runnable() {
            @Override
            public void run() {
                pl.shuffle = !pl.shuffle;
                updateNow();
            }
        });
        on(repBtn, new Runnable() {
            @Override
            public void run() {
                pl.repeatOne = !pl.repeatOne;
                updateNow();
            }
        });
        pills.addView(shufBtn);
        pills.addView(repBtn);
        right.addView(pills);
    }

    // ---------- API ----------
    void setAccent(int a) {
        accent = a;
        btnPlay.setBg(a);
        adapter.notifyDataSetChanged();
        updateNow();
    }

    void setStatus(String s) {
        status.setText(s);
    }

    void onLibraryChanged() {
        refresh();
    }

    void onShown() {
        refresh();
        updateNow();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        pl.addListener(this);
        h.post(prog);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        pl.removeListener(this);
        h.removeCallbacks(prog);
    }

    @Override
    public void onPlayerChanged() {
        updateNow();
        adapter.notifyDataSetChanged();
    }

    // ---------- logica ----------
    private static String folderName(String path) {
        int i = path.lastIndexOf('/');
        return i >= 0 && i < path.length() - 1 ? path.substring(i + 1) : path;
    }

    private static String fmt(int ms) {
        int s = Math.max(0, ms / 1000);
        return (s / 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60);
    }

    private void addTrackRow(Track t) {
        Row r = new Row();
        r.track = t;
        r.text = t.title;
        r.sub = t.artist + (t.album.length() > 0 ? "  \u2022  " + t.album : "");
        rows.add(r);
        viewTracks.add(t);
    }

    private void refresh() {
        rows.clear();
        viewTracks.clear();
        List<Track> lib = pl.library;
        backBtn.setVisibility(group == null ? GONE : VISIBLE);
        for (int i = 0; i < 3; i++) tabs[i].setAlpha(i == mode ? 1f : 0.55f);
        if (mode == 0) {
            crumb.setText(lib.size() + " m\u00fasicas");
            for (Track t : lib) addTrackRow(t);
        } else {
            boolean folders = mode == 1;
            if (group == null) {
                crumb.setText(folders ? "Pastas" : "Artistas");
                Map<String, Integer> m = new TreeMap<String, Integer>(String.CASE_INSENSITIVE_ORDER);
                for (Track t : lib) {
                    String k = folders ? t.folder : t.artist;
                    Integer n = m.get(k);
                    m.put(k, n == null ? 1 : n + 1);
                }
                for (Map.Entry<String, Integer> e : m.entrySet()) {
                    Row r = new Row();
                    r.group = e.getKey();
                    r.text = folders ? folderName(e.getKey()) : e.getKey();
                    r.sub = e.getValue() + " m\u00fasicas" + (folders ? "  \u2022  " + e.getKey() : "");
                    rows.add(r);
                }
            } else {
                crumb.setText(folders ? folderName(group) : group);
                for (Track t : lib) {
                    String k = folders ? t.folder : t.artist;
                    if (k.equalsIgnoreCase(group)) addTrackRow(t);
                }
            }
        }
        adapter.notifyDataSetChanged();
    }

    private void rowClicked(Row r) {
        if (r.track != null) {
            pl.setQueue(viewTracks, viewTracks.indexOf(r.track));
        } else if (r.group != null) {
            group = r.group;
            refresh();
            list.setSelection(0);
        }
    }

    private void updateNow() {
        Track t = pl.current();
        title.setText(t != null ? t.title : "Nenhuma m\u00fasica");
        artist.setText(t != null ? t.artist : "");
        if (pl.art != null) artView.setImageBitmap(pl.art);
        else artView.setImageDrawable(null);
        btnPlay.setType(pl.playing ? IconButton.PAUSE : IconButton.PLAY);
        btnPlay.setBg(accent);
        shufBtn.setAlpha(pl.shuffle ? 1f : 0.5f);
        repBtn.setAlpha(pl.repeatOne ? 1f : 0.5f);
        shufBtn.setText(pl.shuffle ? "Aleat\u00f3rio: sim" : "Aleat\u00f3rio");
        repBtn.setText(pl.repeatOne ? "Repetir: sim" : "Repetir");
        updateProgress();
    }

    private void updateProgress() {
        if (dragging) return;
        int d = pl.duration();
        int p = pl.position();
        seek.setProgress(d > 0 ? (int) (1000L * p / d) : 0);
        tcur.setText(fmt(p));
        tdur.setText(fmt(d));
    }

    private class RowAdapter extends BaseAdapter {
        private final Context c;

        RowAdapter(Context c) {
            this.c = c;
        }

        @Override
        public int getCount() {
            return rows.size();
        }

        @Override
        public Object getItem(int i) {
            return rows.get(i);
        }

        @Override
        public long getItemId(int i) {
            return i;
        }

        @Override
        public View getView(int i, View v, ViewGroup parent) {
            if (v == null) {
                LinearLayout cell = new LinearLayout(c);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setPadding(dp(12), dp(8), dp(12), dp(8));
                cell.setMinimumHeight(dp(58));
                cell.setGravity(Gravity.CENTER_VERTICAL);
                TextView a = tv(c, "", 18, Color.WHITE, false);
                a.setSingleLine(true);
                a.setEllipsize(TextUtils.TruncateAt.END);
                TextView b = tv(c, "", 13, MUTED, false);
                b.setSingleLine(true);
                b.setEllipsize(TextUtils.TruncateAt.END);
                cell.addView(a);
                cell.addView(b);
                cell.setTag(new TextView[]{a, b});
                v = cell;
            }
            TextView[] t = (TextView[]) v.getTag();
            Row r = rows.get(i);
            boolean cur = r.track != null && r.track == pl.current();
            t[0].setText(r.text);
            t[0].setTextColor(cur ? accent : Color.WHITE);
            t[0].setTypeface(cur ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            t[1].setText(r.sub);
            return v;
        }
    }
}
