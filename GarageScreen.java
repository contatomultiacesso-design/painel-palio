package br.com.painel;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Tela da garagem: escolher, adicionar, renomear e excluir carros. */
class GarageScreen extends FrameLayout {

    interface Host {
        void onGarageClose();
        void onGarageSelect(String id);
        void onGarageAdd();
        void onGarageSpin();
        void onGarage3D();
        void onGarageEdit(String id);
        String activeId();
    }

    private static class Item {
        String id, name;
        boolean add;
    }

    private final Garage garage;
    private final Host host;
    private int accent = Theme.ACCENT[0];
    private final List<Item> items = new ArrayList<Item>();
    private final Map<String, Bitmap> thumbs = new HashMap<String, Bitmap>();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private ItemAdapter adapter;

    GarageScreen(Context c, Garage g, Host h) {
        super(c);
        garage = g;
        host = h;
        setBackgroundColor(0xF20A1018);
        setClickable(true);
        build(c);
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void build(Context c) {
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24), dp(14), dp(24), dp(10));
        addView(root, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout head = new LinearLayout(c);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(c);
        title.setText("Garagem");
        title.setTextColor(Color.WHITE);
        title.setTextSize(22);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button spin = new Button(c);
        spin.setText("Giro 360");
        spin.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.onGarageSpin();
            }
        });
        head.addView(spin);
        Button g3d = new Button(c);
        g3d.setText("Garagem 3D");
        g3d.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.onGarage3D();
            }
        });
        head.addView(g3d);
        Button close = new Button(c);
        close.setText("Fechar");
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.onGarageClose();
            }
        });
        head.addView(close);
        root.addView(head);

        TextView hint = new TextView(c);
        hint.setText("Toque para escolher o carro. Toque longo para renomear ou excluir. Use imagens PNG sem fundo.");
        hint.setTextColor(0xFF8091A8);
        hint.setTextSize(14);
        hint.setPadding(0, 0, 0, dp(8));
        root.addView(hint);

        adapter = new ItemAdapter(c);
        GridView grid = new GridView(c);
        grid.setNumColumns(4);
        grid.setVerticalSpacing(dp(12));
        grid.setHorizontalSpacing(dp(12));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setAdapter(adapter);
        grid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> a, View v, int pos, long id) {
                Item it = items.get(pos);
                if (it.add) host.onGarageAdd();
                else host.onGarageSelect(it.id);
            }
        });
        grid.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(AdapterView<?> a, View v, int pos, long id) {
                Item it = items.get(pos);
                if (it.add || Garage.BUILTIN.equals(it.id)) return false;
                host.onGarageEdit(it.id);
                return true;
            }
        });
        root.addView(grid, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
    }

    void setAccent(int a) {
        accent = a;
        adapter.notifyDataSetChanged();
    }

    void onShown() {
        refresh();
    }

    void refresh() {
        items.clear();
        Item b = new Item();
        b.id = Garage.BUILTIN;
        b.name = Garage.BUILTIN_NAME;
        items.add(b);
        for (Garage.Car c : garage.cars()) {
            Item it = new Item();
            it.id = c.id;
            it.name = c.name;
            items.add(it);
        }
        Item add = new Item();
        add.add = true;
        add.name = "Adicionar carro";
        items.add(add);
        adapter.notifyDataSetChanged();
        loadThumbs();
    }

    private void loadThumbs() {
        final List<String> need = new ArrayList<String>();
        for (Item it : items) {
            if (!it.add && !thumbs.containsKey(it.id)) need.add(it.id);
        }
        if (need.isEmpty()) return;
        new Thread(new Runnable() {
            @Override
            public void run() {
                for (final String id : need) {
                    final Bitmap bmp = decodeThumb(id);
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            if (bmp != null) thumbs.put(id, bmp);
                            adapter.notifyDataSetChanged();
                        }
                    });
                }
            }
        }).start();
    }

    /** descarta a miniatura de um carro (quando a imagem muda ou ele e excluido) */
    void forget(String id) {
        thumbs.remove(id);
    }

    private Bitmap decodeThumb(String id) {
        try {
            if (Garage.BUILTIN.equals(id)) {
                int rid = getResources().getIdentifier("car_palio", "drawable", getContext().getPackageName());
                if (rid == 0) return null;
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inSampleSize = 3;
                return BitmapFactory.decodeResource(getResources(), rid, o);
            }
            File f = garage.file(id);
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            int s = 1;
            while (o.outWidth / s > 480) s *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = s;
            return BitmapFactory.decodeFile(f.getPath(), o2);
        } catch (Exception e) {
            return null;
        }
    }

    private class ItemAdapter extends BaseAdapter {
        private final Context c;

        ItemAdapter(Context c) {
            this.c = c;
        }

        @Override
        public int getCount() {
            return items.size();
        }

        @Override
        public Object getItem(int i) {
            return items.get(i);
        }

        @Override
        public long getItemId(int i) {
            return i;
        }

        @Override
        public View getView(int i, View v, ViewGroup parent) {
            Item it = items.get(i);
            boolean active = !it.add && it.id.equals(host.activeId());
            LinearLayout cell = new LinearLayout(c);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            cell.setPadding(dp(8), dp(8), dp(8), dp(8));
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(14));
            bg.setColor(0xFF101A2B);
            bg.setStroke(dp(active ? 3 : 1), active ? accent : 0xFF22304A);
            cell.setBackgroundDrawable(bg);
            if (it.add) {
                TextView plus = new TextView(c);
                plus.setText("+");
                plus.setTextColor(accent);
                plus.setTextSize(44);
                plus.setGravity(Gravity.CENTER);
                cell.addView(plus, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(96)));
            } else {
                ImageView iv = new ImageView(c);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                Bitmap b = thumbs.get(it.id);
                if (b != null) iv.setImageBitmap(b);
                cell.addView(iv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(96)));
            }
            TextView tv = new TextView(c);
            tv.setText(it.name);
            tv.setTextColor(it.add ? accent : Color.WHITE);
            tv.setTextSize(14);
            tv.setGravity(Gravity.CENTER);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            cell.addView(tv);
            return cell;
        }
    }
}
