package br.com.painel;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.os.SystemClock;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** Leitura de rotacao (RPM) e acelerador por adaptador OBD2 Bluetooth (ELM327 classico), com deteccao automatica. */
final class ObdClient {

    interface Listener {
        void onObd(int rpm, int throttlePct);
        void onStatus(String s);
    }

    private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private static final String[] NAMES = {"obd", "elm", "v-link", "vlink", "vgate", "veepeak", "konnwei", "icar", "scan", "diag"};

    private final Listener l;
    private volatile boolean running;
    private Thread thread;
    private BluetoothSocket sock;
    private InputStream in;
    private OutputStream out;

    ObdClient(Context c, Listener l) {
        this.l = l;
    }

    synchronized void start() {
        if (running) return;
        running = true;
        thread = new Thread(new Runnable() {
            @Override
            public void run() {
                loop();
            }
        }, "obd");
        thread.start();
    }

    synchronized void stop() {
        running = false;
        close();
        if (thread != null) thread.interrupt();
    }

    private void close() {
        try {
            if (sock != null) sock.close();
        } catch (Exception ignored) {
        }
        sock = null;
    }

    private void pause(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            // fim
        }
    }

    private static boolean looksObd(String n) {
        String s = n.toLowerCase(Locale.ROOT);
        for (String k : NAMES) {
            if (s.contains(k)) return true;
        }
        return false;
    }

    private void loop() {
        while (running) {
            BluetoothAdapter ad = BluetoothAdapter.getDefaultAdapter();
            if (ad == null) {
                l.onStatus("Sem Bluetooth - RPM simulado pelo GPS");
                pause(10000);
                continue;
            }
            if (!ad.isEnabled()) {
                l.onStatus("Bluetooth desligado - RPM simulado pelo GPS");
                pause(8000);
                continue;
            }
            BluetoothDevice dev = null;
            try {
                Set<BluetoothDevice> bonded = ad.getBondedDevices();
                if (bonded != null) {
                    for (BluetoothDevice d : bonded) {
                        String n = d.getName();
                        if (n != null && looksObd(n)) {
                            dev = d;
                            break;
                        }
                    }
                }
            } catch (SecurityException e) {
                l.onStatus("Permita o Bluetooth - RPM simulado pelo GPS");
                pause(10000);
                continue;
            }
            if (dev == null) {
                l.onStatus("OBD2 n\u00e3o encontrado - RPM simulado pelo GPS");
                pause(8000);
                continue;
            }
            l.onStatus("Conectando ao OBD2...");
            try {
                connect(ad, dev);
                init();
                poll();
            } catch (Exception e) {
                if (running) l.onStatus("OBD2 sem resposta - RPM simulado pelo GPS");
            } finally {
                close();
            }
            pause(4000);
        }
    }

    private void connect(BluetoothAdapter ad, BluetoothDevice dev) throws IOException {
        ad.cancelDiscovery();
        try {
            sock = dev.createRfcommSocketToServiceRecord(SPP);
            sock.connect();
        } catch (IOException e) {
            close();
            try {
                sock = (BluetoothSocket) dev.getClass().getMethod("createRfcommSocket", int.class).invoke(dev, 1);
                sock.connect();
            } catch (Exception e2) {
                throw new IOException("falha ao conectar");
            }
        }
        in = sock.getInputStream();
        out = sock.getOutputStream();
    }

    private void init() throws IOException {
        send("ATZ", 3000);
        send("ATE0", 1000);
        send("ATL0", 1000);
        send("ATS0", 1000);
        send("ATSP0", 1000);
        String r = send("0100", 9000);
        if (r.contains("UNABLE") || r.contains("ERROR")) throw new IOException("sem protocolo");
    }

    private void poll() throws IOException {
        int fails = 0, rpm = 0, thr = 0;
        l.onStatus("OBD2 conectado - rota\u00e7\u00e3o real");
        while (running) {
            String r = send("010C", 1500);
            int i = r.indexOf("410C");
            if (i >= 0 && r.length() >= i + 8) {
                try {
                    rpm = Integer.parseInt(r.substring(i + 4, i + 8), 16) / 4;
                    fails = 0;
                } catch (NumberFormatException e) {
                    fails++;
                }
            } else {
                fails++;
            }
            String t = send("0111", 1500);
            int j = t.indexOf("4111");
            if (j >= 0 && t.length() >= j + 6) {
                try {
                    thr = Integer.parseInt(t.substring(j + 4, j + 6), 16) * 100 / 255;
                } catch (NumberFormatException ignored) {
                }
            }
            if (fails > 5) throw new IOException("sem dados");
            if (fails == 0) l.onObd(rpm, thr);
        }
    }

    private String send(String cmd, int timeout) throws IOException {
        while (in.available() > 0) in.read();
        out.write((cmd + "\r").getBytes());
        out.flush();
        StringBuilder sb = new StringBuilder();
        long end = SystemClock.uptimeMillis() + timeout;
        while (SystemClock.uptimeMillis() < end && running) {
            if (in.available() > 0) {
                int b = in.read();
                if (b == '>') break;
                if (b >= 0) sb.append((char) b);
            } else {
                pause(8);
            }
        }
        return sb.toString().replace("\r", "").replace("\n", "").replace(" ", "").toUpperCase(Locale.ROOT);
    }
}
