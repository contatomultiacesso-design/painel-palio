package br.com.painel;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/** Guarda os carros do usuario (imagem PNG + nome) na pasta privada do app. */
final class Garage {
    static final String BUILTIN = "builtin";
    static final String BUILTIN_NAME = "Palio Attractive 2013";

    static final class Car {
        String id, name;
    }

    private final File dir;
    private final File index;

    Garage(Context c) {
        dir = new File(c.getFilesDir(), "garage");
        dir.mkdirs();
        index = new File(dir, "index.json");
    }

    File file(String id) {
        return new File(dir, id + ".png");
    }

    List<Car> cars() {
        List<Car> out = new ArrayList<Car>();
        try {
            if (!index.exists()) return out;
            FileInputStream in = new FileInputStream(index);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
            JSONArray a = new JSONArray(new String(bo.toByteArray(), "UTF-8"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Car c = new Car();
                c.id = o.getString("id");
                c.name = o.getString("name");
                out.add(c);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private void save(List<Car> l) {
        try {
            JSONArray a = new JSONArray();
            for (Car c : l) {
                JSONObject o = new JSONObject();
                o.put("id", c.id);
                o.put("name", c.name);
                a.put(o);
            }
            FileOutputStream fo = new FileOutputStream(index);
            fo.write(a.toString().getBytes("UTF-8"));
            fo.close();
        } catch (Exception ignored) {
        }
    }

    String nameOf(String id) {
        if (BUILTIN.equals(id)) return BUILTIN_NAME;
        for (Car c : cars()) {
            if (c.id.equals(id)) return c.name;
        }
        return "Meu carro";
    }

    String add(String name) {
        List<Car> l = cars();
        Car c = new Car();
        c.id = "c" + System.currentTimeMillis();
        c.name = name;
        l.add(c);
        save(l);
        return c.id;
    }

    void rename(String id, String name) {
        List<Car> l = cars();
        for (Car c : l) {
            if (c.id.equals(id)) c.name = name;
        }
        save(l);
    }

    void delete(String id) {
        List<Car> l = cars();
        for (int i = l.size() - 1; i >= 0; i--) {
            if (l.get(i).id.equals(id)) l.remove(i);
        }
        save(l);
        file(id).delete();
    }
}
