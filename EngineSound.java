package br.com.painel;

import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Process;
import android.os.SystemClock;

import java.util.Random;

/**
 * Motor virtual: calcula rotacao e marcha e, se nao estiver mudo, sintetiza o som esportivo em tempo real.
 * Fonte da rotacao: OBD2 (real) quando disponivel; senao, simulada a partir da velocidade do GPS.
 */
final class EngineSound {
    private static final int RATE = 22050;
    private static final int BLOCK = 512;
    private static final int CYL = 4;
    private static final float IDLE = 850f;
    // rpm por km/h em cada marcha (1a ... 5a)
    private static final float[] K = {150f, 88f, 60f, 45f, 36f};

    private final float[] sin = new float[2048];
    private final Random rnd = new Random();
    private volatile boolean running, fadeOut, muted;
    private volatile float volume = 0.5f;
    private volatile float gpsKmh;
    private volatile float obdRpm, obdThrottle;
    private volatile long obdAt;
    volatile boolean usingObd;
    volatile int rpmNow = 0, gearNow = 0;

    EngineSound() {
        for (int i = 0; i < sin.length; i++) sin[i] = (float) Math.sin(2 * Math.PI * i / sin.length);
    }

    void setVolume(float v) {
        volume = v;
    }

    void setMuted(boolean m) {
        muted = m;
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

    private float sn(float ph) {
        return sin[(int) ((ph - (int) ph) * 2048f) & 2047];
    }

    private static float clamp(float v, float a, float b) {
        return v < a ? a : (v > b ? b : v);
    }

    private AudioTrack newTrack() {
        try {
            int min = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
            AudioTrack at = new AudioTrack(AudioManager.STREAM_MUSIC, RATE, AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, Math.max(min, BLOCK * 8), AudioTrack.MODE_STREAM);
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
        float phase = 0f, phase2 = 0f, rpm = IDLE, vSm = 0f, vPrev = 0f, accSm = 0f, thrSm = 0f, lastThr = 0f;
        float noiseLp = 0f, popEnv = 0f, shiftDip = 0f, gain = 0f;
        int gear = 1;
        while (running) {
            if (!muted && at == null) at = newTrack();
            if (muted && at != null) {
                try {
                    at.stop();
                    at.release();
                } catch (Exception ignored) {
                }
                at = null;
                gain = 0f;
            }
            float targetRpm, throttle;
            boolean fresh = SystemClock.uptimeMillis() - obdAt < 1500;
            usingObd = fresh;
            vSm += (gpsKmh - vSm) * Math.min(1f, dt * 3f);
            float acc = (vSm - vPrev) / dt;
            vPrev = vSm;
            accSm += (acc - accSm) * Math.min(1f, dt * 4f);
            if (fresh) {
                targetRpm = Math.max(IDLE * 0.8f, obdRpm);
                throttle = clamp(obdThrottle / 100f, 0f, 1f);
                gearNow = estimateGear(obdRpm, vSm);
            } else {
                float rr = Math.max(IDLE, vSm * K[gear - 1]);
                if (rr > 5800f && gear < 5) {
                    gear++;
                    shiftDip = 1f;
                } else if (gear > 1 && vSm * K[gear - 2] < 4300f && rr < 1900f) {
                    gear--;
                    shiftDip = 0.6f;
                }
                targetRpm = Math.max(IDLE, vSm * K[gear - 1]);
                throttle = vSm < 1f ? 0.05f : clamp(0.22f + accSm / 9f, 0.05f, 1f);
                gearNow = vSm < 2f ? 0 : gear;
            }
            float d = targetRpm - rpm;
            rpm += clamp(d, -3500f * dt, 6000f * dt);
            shiftDip = Math.max(0f, shiftDip - dt * 4f);
            float rpmEff = rpm * (1f - 0.12f * shiftDip);
            rpmNow = (int) rpmEff;
            thrSm += (throttle - thrSm) * Math.min(1f, dt * 10f);

            if (at == null) {
                if (fadeOut) break;
                try {
                    Thread.sleep(23);
                } catch (InterruptedException e) {
                    break;
                }
                continue;
            }

            float dThr = thrSm - lastThr;
            lastThr = thrSm;
            if (dThr < -0.02f && rpm > 2800f && rnd.nextFloat() < 0.5f) popEnv = 1f;
            else if (thrSm < 0.12f && rpm > 3200f && rnd.nextFloat() < 0.04f) popEnv = 0.7f;

            float inc = (rpmEff / 60f) * (CYL / 2f) / RATE;
            float vol = volume * (0.10f + 0.90f * thrSm) * (0.55f + 0.45f * Math.min(1f, rpmEff / 6500f));
            if (fadeOut) vol = 0f;
            float drive = 1.8f + 2.2f * thrSm;
            for (int i = 0; i < BLOCK; i++) {
                phase += inc;
                if (phase >= 1f) phase -= 1f;
                phase2 += inc * 0.5f;
                if (phase2 >= 1f) phase2 -= 1f;
                float s = sn(phase) + 0.6f * sn(phase * 2f) + 0.45f * sn(phase * 3f) + 0.3f * sn(phase * 4f)
                        + 0.22f * sn(phase * 5f) + 0.15f * sn(phase * 6f) + 0.1f * sn(phase * 8f) + 0.5f * sn(phase2);
                float n = rnd.nextFloat() * 2f - 1f;
                noiseLp += (n - noiseLp) * 0.18f;
                s += noiseLp * (0.25f + 0.7f * thrSm);
                s *= 0.35f * drive;
                s = s / (1f + Math.abs(s));
                if (popEnv > 0.001f) {
                    s += (rnd.nextFloat() * 2f - 1f) * popEnv * 0.9f;
                    popEnv *= 0.9985f;
                }
                gain += (vol - gain) * 0.0008f;
                float o = clamp(s * gain, -1f, 1f);
                chunk[i] = (short) (o * 28000f);
            }
            try {
                at.write(chunk, 0, BLOCK);
            } catch (Exception e) {
                break;
            }
            if (fadeOut && gain < 0.01f) break;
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
