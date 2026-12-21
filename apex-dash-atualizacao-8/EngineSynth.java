package br.com.painel;

import java.util.Random;

/**
 * Sintetizador de motor esportivo (sem dependencias do Android, para poder ser testado no computador).
 * Pulsos de cada cilindro -> ressonancias do escapamento -> rugido de aspiracao -> turbo, estalos e "psshh".
 */
final class EngineSynth {
    static final String[] NAMES = {"4 cil. turbo", "V6 esportivo", "V8"};
    private static final int TABLE = 1024;

    private final int rate;
    private final Random rnd = new Random(7);
    private final float[] pulse = new float[TABLE];
    private float[] cylAmp = {1f};
    private int cyl = 4;
    private float jitter = 0.06f, popRate = 7f, turboAmt = 1f, noiseAmt = 0.6f, drive = 2.2f, level = 1f;
    private final float[][] bq = new float[4][5];
    private final float[][] st = new float[4][4];
    private final float[] wgt = new float[3];

    private float phase, rpmCur = 850f, boost, whistlePh, thrPrev, thumpPh, lpPop, lpBlow;
    private float popEnv, thump, blowEnv;
    private int cylIdx;
    private float amp = 1f;
    private int profile = -1;

    EngineSynth(int rate) {
        this.rate = rate;
        setProfile(0);
    }

    private static float clamp(float v, float a, float b) {
        return v < a ? a : (v > b ? b : v);
    }

    private void band(int k, float f, float q) {
        double w0 = 2 * Math.PI * f / rate;
        double alpha = Math.sin(w0) / (2 * q);
        double a0 = 1 + alpha;
        bq[k][0] = (float) (alpha / a0);
        bq[k][1] = 0f;
        bq[k][2] = (float) (-alpha / a0);
        bq[k][3] = (float) (-2 * Math.cos(w0) / a0);
        bq[k][4] = (float) ((1 - alpha) / a0);
    }

    private float filt(int k, float x) {
        float[] c = bq[k], s = st[k];
        float y = c[0] * x + c[1] * s[0] + c[2] * s[1] - c[3] * s[2] - c[4] * s[3];
        s[1] = s[0];
        s[0] = x;
        s[3] = s[2];
        s[2] = y;
        return y;
    }

    void setProfile(int p) {
        p = Math.max(0, Math.min(NAMES.length - 1, p));
        if (p == profile) return;
        profile = p;
        float shape;
        switch (p) {
            case 1:
                cyl = 6; shape = 4f; jitter = 0.05f; popRate = 5f; turboAmt = 0f; noiseAmt = 0.26f; drive = 2.0f; level = 1.0f;
                cylAmp = new float[]{1f, 0.95f, 1.05f, 0.97f, 1.02f, 0.93f};
                band(0, 130, 2.0f); band(1, 340, 3.2f); band(2, 900, 3.0f);
                wgt[0] = 0.9f; wgt[1] = 0.9f; wgt[2] = 0.7f;
                break;
            case 2:
                cyl = 8; shape = 3.5f; jitter = 0.08f; popRate = 9f; turboAmt = 0f; noiseAmt = 0.24f; drive = 2.6f; level = 1.1f;
                cylAmp = new float[]{1f, 0.7f, 0.95f, 0.75f, 1f, 0.7f, 0.95f, 0.75f};
                band(0, 95, 2.0f); band(1, 260, 3.0f); band(2, 700, 2.8f);
                wgt[0] = 1.3f; wgt[1] = 0.9f; wgt[2] = 0.6f;
                break;
            default:
                cyl = 4; shape = 5f; jitter = 0.06f; popRate = 7f; turboAmt = 1f; noiseAmt = 0.28f; drive = 2.2f; level = 1.0f;
                cylAmp = new float[]{1f, 0.92f, 1.06f, 0.96f};
                band(0, 160, 2.2f); band(1, 420, 3.5f); band(2, 1150, 3.0f);
                wgt[0] = 0.9f; wgt[1] = 1.0f; wgt[2] = 0.6f;
        }
        band(3, 1400, 1.2f);
        double mean = 0;
        for (int i = 0; i < TABLE; i++) {
            pulse[i] = (float) Math.pow(1.0 - (double) i / TABLE, shape);
            mean += pulse[i];
        }
        mean /= TABLE;
        for (int i = 0; i < TABLE; i++) pulse[i] -= (float) mean;
        for (float[] s : st) {
            s[0] = s[1] = s[2] = s[3] = 0f;
        }
        cylIdx = 0;
    }

    /** gera n amostras; rpm/acelerador sao alvos do bloco; shift = acabou de trocar de marcha */
    void render(short[] out, int n, float rpmTarget, float thr, float vol, boolean shift) {
        if (shift && thr > 0.5f) popEnv = Math.max(popEnv, 0.8f);
        float boostTarget = turboAmt * thr * clamp((rpmTarget - 2200f) / 3500f, 0f, 1f);
        boost += (boostTarget - boost) * (boostTarget > boost ? 0.04f : 0.07f);
        float dThr = thr - thrPrev;
        thrPrev = thr;
        if (turboAmt > 0f && dThr < -0.25f && boost > 0.35f) blowEnv = 0.9f * boost;
        if (thr < 0.12f && rpmTarget > 3000f && rnd.nextFloat() < popRate * n / rate) {
            popEnv = 0.55f + 0.45f * rnd.nextFloat();
            thump = 0.8f;
            thumpPh = 0f;
        }
        final float popDecay = (float) Math.exp(-1.0 / (0.035 * rate));
        final float thumpDecay = (float) Math.exp(-1.0 / (0.05 * rate));
        final float blowDecay = (float) Math.exp(-1.0 / (0.28 * rate));
        final float firingPerRpm = cyl / 2f / 60f;
        final float lvl = (0.62f + 0.38f * thr) * (0.65f + 0.35f * Math.min(1f, rpmTarget / 6500f));
        final float dr = 1.2f + drive * thr;
        for (int i = 0; i < n; i++) {
            rpmCur += (rpmTarget - rpmCur) * 0.0025f;
            phase += rpmCur * firingPerRpm / rate;
            if (phase >= 1f) {
                phase -= 1f;
                cylIdx = (cylIdx + 1) % cyl;
                amp = cylAmp[cylIdx % cylAmp.length] * (1f + jitter * (rnd.nextFloat() * 2f - 1f));
            }
            float x = pulse[(int) (phase * TABLE) & (TABLE - 1)] * amp;
            float e = 0.35f * x;
            for (int k = 0; k < 3; k++) e += wgt[k] * filt(k, x);
            float nz = rnd.nextFloat() * 2f - 1f;
            float roar = filt(3, nz) * noiseAmt * thr * (0.3f + rpmCur / 7000f);
            float s = (e * 1.6f + roar) * lvl * level;
            s = s * dr;
            s = s / (1f + Math.abs(s));
            if (popEnv > 0.002f) {
                lpPop += (nz - lpPop) * 0.25f;
                s += lpPop * popEnv * 1.1f;
                popEnv *= popDecay;
            }
            if (thump > 0.002f) {
                thumpPh += (float) (2 * Math.PI * 95 / rate);
                s += (float) Math.sin(thumpPh) * thump * 0.5f;
                thump *= thumpDecay;
            }
            if (blowEnv > 0.002f) {
                lpBlow += (nz - lpBlow) * 0.2f;
                s += (nz - lpBlow) * blowEnv * 0.5f;
                blowEnv *= blowDecay;
            }
            if (boost > 0.02f) {
                whistlePh += (float) (2 * Math.PI * (2800 + 5500 * boost) / rate);
                s += (float) Math.sin(whistlePh) * 0.045f * boost * (0.5f + 0.5f * thr);
            }
            s = s * vol;
            out[i] = (short) (clamp(s, -1f, 1f) * 30000f);
        }
    }
}
