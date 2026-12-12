import com.liuyao.demo.physics.Engine;
import com.liuyao.demo.physics.Faces;
import com.liuyao.demo.physics.Params;
import com.liuyao.demo.physics.SessionState;
import com.liuyao.demo.physics.ThrowResult;
import com.liuyao.demo.trace.SensorStream;
import com.liuyao.demo.trace.Trace;

import java.lang.reflect.Constructor;
import java.util.List;

/**
 * 握持通道的决定性检验：同一个摇动幅度、不同「安」阶段倾斜，比较平稳段分布。
 *
 * 前 BURN 投丢弃（去掉从固定初态出发的瞬态），只统计后段。
 */
public final class GripTest {

    private static final int RATE_US = 2_500;
    private static final int SETTLE_US = 800_000;
    private static final int SHAKE_US = 1_200_000;
    private static final int TAIL_US = 400_000;
    private static final float G = Engine.GRAVITY;

    public static void main(String[] args) throws Exception {
        Params params = defaultParams();
        float amp = args.length > 0 ? Float.parseFloat(args[0]) : 1.15f;
        int n = args.length > 1 ? Integer.parseInt(args[1]) : 1000;
        int burn = n / 5;
        float[] tilts = {-0.5f, 0f, 0.5f};

        System.out.printf("%n=== 握持通道 · amp=%.2f · n=%d · 丢弃前 %d 投 ===%n", amp, n, burn);
        System.out.println("tilt/g | 6/7/8/9 (平稳段)     | chi2vs1:1 | p_coin | p_line | rho1   | H6");

        int[][] all = new int[tilts.length][];
        for (int t = 0; t < tilts.length; t++) {
            Run r = run(amp, tilts[t], n, burn, params);
            all[t] = r.counts;
            System.out.printf("%+6.2f | %4d %4d %4d %4d | %9.2f | %6.3f | %6.3f | %6s | %5.3f%n",
                    tilts[t], r.counts[0], r.counts[1], r.counts[2], r.counts[3],
                    chi2(r.counts), r.pCoin, r.pLine,
                    r.frozen ? "  --  " : String.format("%+.3f", r.rho1), r.h6);
        }

        System.out.println();
        System.out.println("=== 两两卡方（平稳段）===");
        for (int i = 0; i < tilts.length; i++) {
            for (int j = i + 1; j < tilts.length; j++) {
                System.out.printf("  tilt %+.2f vs %+.2f :  chi2=%.2f  (df=3, 5%% 临界 7.815)%n",
                        tilts[i], tilts[j], chi2Pair(all[i], all[j]));
            }
        }
    }

    private static final class Run {
        int[] counts = new int[4];
        float pCoin, pLine, rho1, h6;
        boolean frozen;
    }

    private static Run run(float amp, float tiltX, int n, int burn, Params params) {
        Trace tr = trace(amp, tiltX);
        int keep = n - burn;
        int[] outcomes = new int[keep];
        int[][] faces = new int[keep][3];

        SessionState st = SessionState.Companion.threeCoinsAtRest(params);
        for (int i = 0; i < n; i++) {
            ThrowResult r = Engine.INSTANCE.simulate(tr, st, params, i);
            st = r.getFinalState();
            if (i < burn) continue;
            int k = i - burn;
            outcomes[k] = r.getOutcome();
            List<Integer> f = r.getFaces();
            for (int c = 0; c < 3; c++) faces[k][c] = f.get(c);
        }

        Run row = new Run();
        for (int o : outcomes) row.counts[o - 6]++;

        int coinFlips = 0;
        for (int c = 0; c < 3; c++)
            for (int i = 1; i < keep; i++) if (faces[i][c] != faces[i - 1][c]) coinFlips++;
        row.pCoin = keep > 1 ? (float) coinFlips / (3 * (keep - 1)) : 0f;

        int[] yang = new int[keep];
        for (int i = 0; i < keep; i++) yang[i] = Faces.INSTANCE.isYang(outcomes[i]) ? 1 : 0;
        int lineFlips = 0;
        for (int i = 1; i < keep; i++) if (yang[i] != yang[i - 1]) lineFlips++;
        row.pLine = keep > 1 ? (float) lineFlips / (keep - 1) : 0f;

        double mean = 0;
        for (int v : yang) mean += v;
        mean /= keep;
        double num = 0, den = 0;
        for (int i = 0; i < keep; i++) {
            double d = yang[i] - mean;
            den += d * d;
            if (i > 0) num += d * (yang[i - 1] - mean);
        }
        row.frozen = den <= 1e-12;
        row.rho1 = row.frozen ? 0f : (float) (num / den);
        row.h6 = 1f + 5f * entropy(row.pLine);
        return row;
    }

    private static Trace trace(float amp, float tiltX) {
        float freq = 3f;
        int totalUs = SETTLE_US + SHAKE_US + TAIL_US;
        int n = totalUs / RATE_US + 1;
        int[] tUs = new int[n];
        float[] accel = new float[n * 3];
        float[] gyro = new float[n * 3];

        double w = 2.0 * Math.PI * freq;
        float gyroAmp = Math.min(amp * 3f, 25f);
        float fzSettle = (float) (G / Math.sqrt(1 + tiltX * tiltX));
        float fxSettle = fzSettle * tiltX;

        for (int i = 0; i < n; i++) {
            int t = i * RATE_US;
            tUs[i] = t;
            boolean inShake = t >= SETTLE_US && t < SETTLE_US + SHAKE_US;
            double tau = (t - SETTLE_US) / 1e6;

            float fx, fy, fz, wx, wy, wz;
            if (inShake) {
                fx = (float) (amp * G * Math.sin(w * tau));
                fy = (float) (0.6 * amp * G * Math.sin(2 * w * tau + 1.1));
                fz = (float) (G * (1 + 0.8 * amp * Math.sin(w * tau + 2.3)));
                wx = (float) (gyroAmp * Math.sin(2 * w * tau));
                wy = (float) (0.7 * gyroAmp * Math.sin(3 * w * tau + 0.6));
                wz = (float) (0.5 * gyroAmp * Math.sin(w * tau + 2.0));
            } else {
                fx = fxSettle; fy = 0; fz = fzSettle;
                wx = 0; wy = 0; wz = 0;
            }
            int b = i * 3;
            accel[b] = fx; accel[b + 1] = fy; accel[b + 2] = fz;
            gyro[b] = wx; gyro[b + 1] = wy; gyro[b + 2] = wz;
        }
        return new Trace(1_700_000_000_000_000_000L, SETTLE_US + SHAKE_US, 0,
                new SensorStream(tUs, accel), new SensorStream(tUs, gyro));
    }

    private static float entropy(float p) {
        if (p <= 0f || p >= 1f) return 0f;
        double q = 1 - p;
        return (float) (-(p * Math.log(p) + q * Math.log(q)) / Math.log(2));
    }

    private static double chi2(int[] counts) {
        double total = 0;
        for (int c : counts) total += c;
        if (total <= 0) return 0;
        double[] e = {0.125, 0.375, 0.375, 0.125};
        double chi = 0;
        for (int i = 0; i < 4; i++) {
            double exp = e[i] * total;
            double d = counts[i] - exp;
            chi += d * d / exp;
        }
        return chi;
    }

    private static double chi2Pair(int[] a, int[] b) {
        double chi = 0;
        for (int i = 0; i < 4; i++) {
            double s = a[i] + b[i];
            if (s > 0) chi += (a[i] - b[i]) * (double) (a[i] - b[i]) / s;
        }
        return chi;
    }

    private static Params defaultParams() throws Exception {
        for (Constructor<?> c : Params.class.getDeclaredConstructors()) {
            if (c.getParameterCount() == 9) {
                c.setAccessible(true);
                return (Params) c.newInstance(null, null, null, null, null, null, null, 0x7F, null);
            }
        }
        throw new IllegalStateException("找不到 Params 的默认构造器");
    }
}
