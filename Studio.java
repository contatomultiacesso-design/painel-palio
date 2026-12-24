package br.com.painel;

import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/** Carros fotorrealistas: pares <modelo>_apagado e <modelo>_aceso dentro de assets/studio. */
final class Studio {
    static final String PREFIX = "s:";
    static final String[] FILTERS = {"Original", "Noite", "Azul", "Quente", "Neon"};
    private static final String[] EXT = {".png", ".webp", ".jpg", ".jpeg"};

    private static String file(Context c, String base) {
        try {
            for (String f : c.getAssets().list("studio")) {
                for (String e : EXT) if (f.equalsIgnoreCase(base + e)) return "studio/" + f;
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    static List<String> models(Context c) {
        List<String> out = new ArrayList<String>();
        try {
            for (String f : c.getAssets().list("studio")) {
                int cut = f.toLowerCase().lastIndexOf("_apagado.");
                if (cut > 0) out.add(f.substring(0, cut));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    static String name(String model) {
        String s = model.replace('_', ' ').replace('-', ' ');
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** reduz a imagem conforme a tela e a memoria, para nao estourar em central fraca */
    static Bitmap load(Context c, String model, boolean lit, int max) {
        String path = file(c, model + (lit ? "_aceso" : "_apagado"));
        if (path == null) return null;
        try {
            ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            if (mi.totalMem < 3L * 1024 * 1024 * 1024) max = Math.min(max, 1024);
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            InputStream in = c.getAssets().open(path);
            BitmapFactory.decodeStream(in, null, o);
            in.close();
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = 1;
            while (o.outWidth / o2.inSampleSize > max * 3 / 2) o2.inSampleSize *= 2;
            in = c.getAssets().open(path);
            Bitmap b = BitmapFactory.decodeStream(in, null, o2);
            in.close();
            return b;
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }

    /** modo: 0 automatico (noite), 1 aceso, 2 apagado */
    static boolean lightsOn(int mode) {
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        return mode == 1 || (mode == 0 && (h >= 18 || h < 6));
    }

    static ColorMatrixColorFilter filter(int i) {
        float[][] k = {null, {.6f, .65f, .8f}, {.75f, .9f, 1.2f}, {1.15f, 1f, .8f}, {1.1f, .75f, 1.25f}};
        if (i <= 0 || i >= k.length) return null;
        ColorMatrix m = new ColorMatrix();
        m.setScale(k[i][0], k[i][1], k[i][2], 1f);
        return new ColorMatrixColorFilter(m);
    }
}
