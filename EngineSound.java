package br.com.painel;

import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Process;
import android.os.SystemClock;

/**
 * Motor virtual: calcula rotacao e marcha e, se nao estiver mudo, toca o som esportivo sintetizado.
 * Fonte da rotacao: OBD2 (real) quando disponivel; senao, simulada pelo GPS com marchas virtuais.
 * Com o carro parado (sem OBD2), o botao "acelerar" da tela faz o motor subir de giro.
 */
final class EngineSound {
    private static final int RATE = 44100;
    private static final int BLOCK = 512;
    private static final float IDLE = 850f;
    private static final float[] K = {150f, 88f, 60f, 45f, 36f};

    private final EngineSynth synth = new EngineSynth(RATE);
    private volatile boolean running, fadeOut, muted, rev;
    private volatile float volume = 0.5f;
    private volatile float gpsKmh;
    private volatile float obdRpm, obdThrottle;
    private volatile long obdAt;
    private volatile int profile;
    volatile boolean usingObd;
    volatile int rpmNow = 0, gearNow = 0;

    void setVolume(float v) {
        volume = v;
    }

    void setMuted(boolean m) {
        muted = m;
    }

    void setRev(boolean r) {
        rev = r;
    }

    void setProfile(int p) {
        profile = p;
    }

    void setGpsSpeed(float kmh) {
        gpsKmh = kmh;
    }

    void setObd(int rpm, int throttlePct) {
        obdRpm = rpm;
        obdThrottle = throttlePct;
        obdAt = SystemClock.uptimeMillis();
    }

    synchronized void start() {
        if (running) {
            fadeOut = false;
            return;
        }
        running = true;
        fadeOut = false;
        new Thread(new Runnable() {
            @Override
            public void run() {
                loop();
            }
        }, "engine-sound").start();
    }

    synchronized void stop() {
        fadeOut = true;
    }

    private static float clamp(float v, float a, float b) {
        return v < a ? a : (v > b ? b : v);
    }

    private AudioTrack newTrack() {
        try {
            int min = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
            AudioTrack at = new AudioTrack(AudioManager.STREAM_MUSIC, RATE, AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, Math.max(min, BLOCK * 6), AudioTrack.MODE_STREAM);
            at.play();
            return at;
        } catch (Exception e) {
            return null;
        }
    }

    private static int estimateGear(float rpm, float kmh) {
        if (kmh < 3f) return 0;
        float ratio = rpm / kmh;
        int best = 1;
        float bd = 1e9f;
        for (int g = 0; g < K.length; g++) {
            float d = Math.abs(ratio - K[g]);
            if (d < bd) {
                bd = d;
                best = g + 1;
            }
        }
        return best;
    }

    private void loop() {
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO);
        } catch (Exception ignored) {
        }
        AudioTrack at = null;
        short[] chunk = new short[BLOCK];
        final float dt = BLOCK / (float) RATE;
        float rpm = IDLE, vSm = 0f, vPrev = 0f, accSm = 0f, thrSm = 0f, shiftDip = 0f, vol = 0f;
        int gear = 1, applied = -1;
        while (running) {
            if (profile != applied) {
                applied = profile;
                synth.setProfile(applied);
            }
            if (!muted && at == null) at = newTrack();
            if (muted && at != null) {
                try {
                    at.stop();
                    at.release();
                } catch (Exception ignored) {
                }
                at = null;
                vol = 0f;
            }
            boolean fresh = SystemClock.uptimeMillis() - obdAt < 1500;
            usingObd = fresh;
            vSm += (gpsKmh - vSm) * Math.min(1f, dt * 3f);
            float acc = (vSm - vPrev) / dt;
            vPrev = vSm;
            accSm += (acc - accSm) * Math.min(1f, dt * 4f);
            float targetRpm, throttle, upRate = 6000f;
            boolean shift = false;
            if (fresh) {
                targetRpm = Math.max(IDLE * 0.8f, obdRpm);
                throttle = clamp(obdThrottle / 100f, 0f, 1f);
                gearNow = estimateGear(obdRpm, vSm);
            } else if (vSm < 2f) {
                // parado: o botao "acelerar" da tela faz o motor subir de giro
                gear = 1;
                targetRpm = IDLE + (rev ? 5700f : 0f);
                throttle = rev ? 1f : 0.05f;
                upRate = rev ? 9000f : 6000f;
                gearNow = 0;
            } else {
                float rr = Math.max(IDLE, vSm * K[gear - 1]);
                if (rr > 5800f && gear < 5) {
                    gear++;
                    shiftDip = 1f;
                    shift = true;
                } else if (gear > 1 && vSm * K[gear - 2] < 4300f && rr < 1900f) {
                    gear--;
                    shiftDip = 0.6f;
                }
                targetRpm = Math.max(IDLE, vSm * K[gear - 1]);
                throttle = clamp(0.22f + accSm / 9f, 0.05f, 1f);
                gearNow = gear;
            }
            float d = targetRpm - rpm;
            rpm += clamp(d, -4000f * dt, upRate * dt);
            shiftDip = Math.max(0f, shiftDip - dt * 4f);
            float rpmEff = rpm * (1f - 0.12f * shiftDip);
            rpmNow = (int) rpmEff;
            thrSm += (throttle - thrSm) * Math.min(1f, dt * 14f);

            if (at == null) {
                if (fadeOut) break;
                try {
                    Thread.sleep(11);
                } catch (InterruptedException e) {
                    break;
                }
                continue;
            }
            vol += ((fadeOut ? 0f : volume) - vol) * 0.3f;
            synth.render(chunk, BLOCK, rpmEff, thrSm, vol, shift);
            try {
                at.write(chunk, 0, BLOCK);
            } catch (Exception e) {
                break;
            }
            if (fadeOut && vol < 0.01f) break;
        }
        running = false;
        rpmNow = 0;
        gearNow = 0;
        if (at != null) {
            try {
                at.stop();
                at.release();
            } catch (Exception ignored) {
            }
        }
    }
}
