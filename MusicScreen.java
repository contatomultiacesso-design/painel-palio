package br.com.painel;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Tela de musica: tocando agora + biblioteca (musicas, pastas, artistas), no mesmo estilo do painel. */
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
    private int theme;
    private int accent = Theme.ACCENT[0];
    private int mode;
    private String group;
    private final List<Row> rows = new ArrayList<Row>();
    private final List<Track> viewTracks = new ArrayList<Track>();
    private ListView list;
    private RowAdapter adapter;
    private TextView status, crumb, title, artist, tcur, tdur, backBtn, shufBtn, repBtn, reBtn, clBtn;
    private final TextView[] tabs = new TextView[3];
    private RoundImageView artView;
    private SeekView seek;
    private IconButton btnPrev, btnPlay, btnNext;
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
        setClickable(true);
        build(c);
        setTheme(0);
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

    private GradientDrawable round(int color, int radiusDp, int strokeColor) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        if (strokeColor != 0) g.setStroke(dp(1), strokeColor);
        return g;
    }

    private TextView pill(Context c, String s) {
        TextView t = tv(c, s, 14, Color.WHITE, true);
        t.setGravity(Gravity.CENTER);
        int pv = getResources().getConfiguration().screenHeightDp < 520 ? 5 : 9;
        t.setPadding(dp(16), dp(pv), dp(16), dp(pv));
        t.setBackgroundDrawable(round(0xFF142033, 20, 0xFF22304A));
        return t;
    }

    private static void on(View v, final Runnable r) {
        v.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                r.run();
            }
        });
    }

    private LinearLayout.LayoutParams lp(int w, int hh) {
        return new LinearLayout.LayoutParams(w, hh);
    }

    private void build(final Context c) {
        LinearLayout rootV = new LinearLayout(c);
        rootV.setOrientation(LinearLayout.VERTICAL);
        rootV.setPadding(dp(22), dp(14), dp(22), dp(12));
        addView(rootV, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // topo
        LinearLayout head = new LinearLayout(c);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(tv(c, "M\u00fasica", 24, Color.WHITE, true), lp(0, ViewGroup.LayoutParams.WRAP_CONTENT));
        ((LinearLayout.LayoutParams) head.getChildAt(0).getLayoutParams()).weight = 1f;
        status = tv(c, "", 14, MUTED, false);
        status.setPadding(0, 0, dp(12), 0);
        head.addView(status);
        reBtn = pill(c, "Atualizar");
        on(reBtn, new Runnable() {
            @Override
            public void run() {
                host.onRescan();
            }
        });
        head.addView(reBtn);
        clBtn = pill(c, "Fechar");
        LinearLayout.LayoutParams cl = lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cl.leftMargin = dp(8);
        on(clBtn, new Runnable() {
            @Override
            public void run() {
                host.onCloseMusic();
            }
        });
        head.addView(clBtn, cl);
        rootV.addView(head);

        LinearLayout body = new LinearLayout(c);
        LinearLayout.LayoutParams bl = lp(ViewGroup.LayoutParams.MATCH_PARENT, 0);
        bl.weight = 1f;
        bl.topMargin = dp(10);
        rootV.addView(body, bl);

        // cartao "tocando agora"
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(14), dp(8), dp(14), dp(8));
        card.setBackgroundDrawable(round(0x14FFFFFF, 24, 0x22FFFFFF));
        LinearLayout.LayoutParams cardLp = lp(0, ViewGroup.LayoutParams.MATCH_PARENT);
        cardLp.weight = 0.9f;
        body.addView(card, cardLp);

        artView = new RoundImageView(c, dp(22));
        artView.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams al = lp(ViewGroup.LayoutParams.MATCH_PARENT, 0);
        al.weight = 1f;
        card.addView(artView, al);
        final boolean compact = getResources().getConfiguration().screenHeightDp < 520;
        title = tv(c, "Nenhuma m\u00fasica", 21, Color.WHITE, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tl = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tl.topMargin = dp(4);
        card.addView(title, tl);
        artist = tv(c, "", 15, MUTED, false);
        artist.setSingleLine(true);
        artist.setEllipsize(TextUtils.TruncateAt.END);
        artist.setGravity(Gravity.CENTER);
        card.addView(artist, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout sr = new LinearLayout(c);
        sr.setGravity(Gravity.CENTER_VERTICAL);
        tcur = tv(c, "0:00", 12, MUTED, false);
        tdur = tv(c, "0:00", 12, MUTED, false);
        seek = new SeekView(c);
        seek.listener = new SeekView.Listener() {
            @Override
            public void onSeek(float f) {
                pl.seekTo((int) (pl.duration() * f));
            }

            @Override
            public void onDrag(float f) {
                tcur.setText(fmt((int) (pl.duration() * f)));
            }
        };
        sr.addView(tcur);
        LinearLayout.LayoutParams sl = lp(0, dp(34));
        sl.weight = 1f;
        sr.addView(seek, sl);
        sr.addView(tdur);
        LinearLayout.LayoutParams srl = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srl.topMargin = 0;
        card.addView(sr, srl);

        LinearLayout ctl = new LinearLayout(c);
        ctl.setGravity(Gravity.CENTER);
        btnPrev = new IconButton(c, IconButton.PREV);
        btnPlay = new IconButton(c, IconButton.PLAY);
        btnNext = new IconButton(c, IconButton.NEXT);
        LinearLayout.LayoutParams small = lp(dp(compact ? 44 : 52), dp(compact ? 44 : 52));
        small.setMargins(dp(8), 0, dp(8), 0);
        LinearLayout.LayoutParams big = lp(dp(compact ? 52 : 68), dp(compact ? 52 : 68));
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
        card.addView(ctl);

        LinearLayout pills = new LinearLayout(c);
        pills.setGravity(Gravity.CENTER);
        shufBtn = pill(c, "Aleat\u00f3rio");
        repBtn = pill(c, "Repetir");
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
        LinearLayout.LayoutParams rp = lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.leftMargin = dp(8);
        pills.addView(repBtn, rp);
        LinearLayout.LayoutParams pl2 = lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pl2.topMargin = dp(4);
        card.addView(pills, pl2);

        // lado direito: abas + lista
        LinearLayout right = new LinearLayout(c);
        right.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rl = lp(0, ViewGroup.LayoutParams.MATCH_PARENT);
        rl.weight = 1.25f;
        rl.leftMargin = dp(16);
        body.addView(right, rl);

        LinearLayout seg = new LinearLayout(c);
        seg.setPadding(dp(4), dp(4), dp(4), dp(4));
        seg.setBackgroundDrawable(round(0xFF101A2B, 22, 0xFF22304A));
        String[] names = {"M\u00fasicas", "Pastas", "Artistas"};
        for (int i = 0; i < 3; i++) {
            final int m = i;
            tabs[i] = tv(c, names[i], 15, Color.WHITE, true);
            tabs[i].setGravity(Gravity.CENTER);
            tabs[i].setPadding(0, dp(9), 0, dp(9));
            on(tabs[i], new Runnable() {
                @Override
                public void run() {
                    mode = m;
                    group = null;
                    refresh();
                }
            });
            LinearLayout.LayoutParams tp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
            tp.weight = 1f;
            seg.addView(tabs[i], tp);
        }
        right.addView(seg, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout cr = new LinearLayout(c);
        cr.setGravity(Gravity.CENTER_VERTICAL);
        backBtn = pill(c, "Voltar");
        backBtn.setVisibility(GONE);
        on(backBtn, new Runnable() {
            @Override
            public void run() {
                group = null;
                refresh();
            }
        });
        cr.addView(backBtn);
        crumb = tv(c, "", 15, MUTED, false);
        crumb.setPadding(dp(4), 0, 0, 0);
        cr.addView(crumb);
        LinearLayout.LayoutParams crl = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        crl.topMargin = dp(8);
        crl.bottomMargin = dp(4);
        right.addView(cr, crl);

        list = new ListView(c);
        list.setDivider(new ColorDrawable(Color.TRANSPARENT));
        list.setDividerHeight(dp(6));
        list.setSelector(new ColorDrawable(Color.TRANSPARENT));
        list.setVerticalScrollBarEnabled(false);
        adapter = new RowAdapter(c);
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> a, View v, int pos, long id) {
                rowClicked(rows.get(pos));
            }
        });
        LinearLayout.LayoutParams ll = lp(ViewGroup.LayoutParams.MATCH_PARENT, 0);
        ll.weight = 1f;
        right.addView(list, ll);
    }

    // ---------- API ----------
    void setTheme(int t) {
        theme = Math.abs(t) % Theme.NAMES.length;
        accent = Theme.ACCENT[theme];
        GradientDrawable bg = new GradientDrawable();
        bg.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        bg.setGradientRadius(dp(760));
        bg.setGradientCenter(0.5f, 0.4f);
        bg.setColors(new int[]{(Theme.BG_CENTER[theme] & 0x00FFFFFF) | 0xFA000000, (Theme.BG_EDGE[theme] & 0x00FFFFFF) | 0xFA000000});
        setBackgroundDrawable(bg);
        btnPlay.setBg(accent);
        seek.setAccent(accent);
        artView.setAccent(accent);
        styleTabs();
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
    private void styleTabs() {
        for (int i = 0; i < 3; i++) {
            tabs[i].setBackgroundDrawable(i == mode ? round(accent, 18, 0) : round(0, 18, 0));
            tabs[i].setTextColor(i == mode ? Color.WHITE : MUTED);
        }
    }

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
        styleTabs();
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
        shufBtn.setBackgroundDrawable(round(pl.shuffle ? accent : 0xFF142033, 20, pl.shuffle ? 0 : 0xFF22304A));
        repBtn.setBackgroundDrawable(round(pl.repeatOne ? accent : 0xFF142033, 20, pl.repeatOne ? 0 : 0xFF22304A));
        updateProgress();
    }

    private void updateProgress() {
        if (seek.isDragging()) return;
        int d = pl.duration();
        int p = pl.position();
        seek.setProgress(d > 0 ? p / (float) d : 0f);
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
                cell.setGravity(Gravity.CENTER_VERTICAL);
                cell.setMinimumHeight(dp(60));
                View bar = new View(c);
                cell.addView(bar, lp(dp(4), dp(34)));
                LinearLayout col = new LinearLayout(c);
                col.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams cl = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
                cl.weight = 1f;
                cl.leftMargin = dp(12);
                TextView a = tv(c, "", 17, Color.WHITE, false);
                a.setSingleLine(true);
                a.setEllipsize(TextUtils.TruncateAt.END);
                TextView b = tv(c, "", 12, MUTED, false);
                b.setSingleLine(true);
                b.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(a);
                col.addView(b);
                cell.addView(col, cl);
                TextView d = tv(c, "", 13, MUTED, false);
                d.setPadding(dp(10), 0, dp(14), 0);
                cell.addView(d);
                cell.setTag(new View[]{bar, a, b, d});
                v = cell;
            }
            View[] t = (View[]) v.getTag();
            Row r = rows.get(i);
            boolean cur = r.track != null && r.track == pl.current();
            v.setBackgroundDrawable(round(cur ? ((accent & 0x00FFFFFF) | 0x33000000) : 0x0FFFFFFF, 14, 0));
            t[0].setBackgroundDrawable(round(cur ? accent : 0, 2, 0));
            ((TextView) t[1]).setText(r.text);
            ((TextView) t[1]).setTextColor(cur ? accent : Color.WHITE);
            ((TextView) t[1]).setTypeface(cur ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            ((TextView) t[2]).setText(r.sub);
            ((TextView) t[3]).setText(r.track != null && r.track.durationMs > 0 ? fmt(r.track.durationMs) : (r.group != null ? ">" : ""));
            return v;
        }
    }
}
