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
 * 摇动**时长**扫描：比幅度更关键的变量。
 *
 * 真机夹具的摇动都是 3 s 长，rho1 ≈ 0；合成 1.2 s 在同样横向 RMS 下 rho1 ≈ +0.16。
 * 差别在混合时间，不在能量。这个工具把时长单独拉出来。
 */
public final class DurationTest {

    private static final int RATE_US = 2_500;
    private static final int SETTLE_US = 800_000;
    private static final int TAIL_US = 400_000;
    private static final float G = Engine.GRAVITY;

    public static void main(String[] args) throws Exception {
        Params params = defaultParams();
        int n = args.length > 0 ? Integer.parseInt(args[0]) : 400;
        float gyroScale = args.length > 1 ? Float.parseFloat(args[1]) : 3f;

        float[] amps = {1.30f, 1.50f, 2.00f};
        int[] shakeMs = {200, 400, 800, 1600, 3000};

        sweep(amps[0], shakeMs[0], 8, gyroScale, params); // 预热

        System.out.printf("%n=== 摇动时长扫描 · n=%d · 陀螺×%.1f ===%n", n, gyroScale);
        System.out.println("amp | 摇动s | p_coin | p_line | rho1   | H6    | 6/7/8/9         | chi2   | EDGE%");
        System.out.println("----+-------+--------+--------+--------+-------+-----------------+--------+------");

        for (float amp : amps) {
            for (int ms : shakeMs) {
                R r = sweep(amp, ms, n, gyroScale, params);
                System.out.printf("%4.2f | %5.1f | %6.3f | %6.3f | %6s | %5.3f | %4d %4d %4d %4d | %6.2f | %4.1f%n",
                        amp, ms / 1000.0, r.pCoin, r.pLine,
                        r.frozen ? "  --  " : String.format("%+.3f", r.rho1),
                        r.h6, r.counts[0], r.counts[1], r.counts[2], r.counts[3],
                        chi2(r.counts), 100.0 * r.edge / n);
            }
            System.out.println("----+-------+--------+--------+--------+-------+-----------------+--------+------");
        }
    }

    private static final class R {
        int[] counts = new int[4];
        float pCoin, pLine, rho1, h6;
        int edge;
        boolean frozen;
    }

    private static R sweep(float amp, int shakeMs, int n, float gyroScale, Params params) {
        Trace tr = trace(amp, shakeMs, gyroScale);
        int[][] faces = new int[n][3];
        int[] yang = new int[n];
        R row = new R();

        SessionState st = SessionState.Companion.threeCoinsAtRest(params);
        for (int i = 0; i < n; i++) {
            ThrowResult r = Engine.INSTANCE.simulate(tr, st, params, i);
            st = r.getFinalState();
            row.counts[r.getOutcome() - 6]++;
            yang[i] = Faces.INSTANCE.isYang(r.getOutcome()) ? 1 : 0;
            List<Integer> f = r.getFaces();
            for (int c = 0; c < 3; c++) faces[i][c] = f.get(c);
            if ((r.getBranches() & 1) != 0) row.edge++;
        }

        int coinFlips = 0;
        for (int c = 0; c < 3; c++)
            for (int i = 1; i < n; i++) if (faces[i][c] != faces[i - 1][c]) coinFlips++;
        row.pCoin = n > 1 ? (float) coinFlips / (3 * (n - 1)) : 0f;

        int lineFlips = 0;
        for (int i = 1; i < n; i++) if (yang[i] != yang[i - 1]) lineFlips++;
        row.pLine = n > 1 ? (float) lineFlips / (n - 1) : 0f;

        double mean = 0;
        for (int v : yang) mean += v;
        mean /= n;
        double num = 0, den = 0;
        for (int i = 0; i < n; i++) {
            double d = yang[i] - mean;
            den += d * d;
            if (i > 0) num += d * (yang[i - 1] - mean);
        }
        row.frozen = den <= 1e-12;
        row.rho1 = row.frozen ? 0f : (float) (num / den);
        row.h6 = 1f + 5f * entropy(row.pLine);
        return row;
    }

    private static Trace trace(float amp, int shakeMs, float gyroScale) {
        int shakeUs = shakeMs * 1000;
        float freq = 3f;
        int totalUs = SETTLE_US + shakeUs + TAIL_US;
        int n = totalUs / RATE_US + 1;
        int[] tUs = new int[n];
        float[] accel = new float[n * 3];
        float[] gyro = new float[n * 3];

        double w = 2.0 * Math.PI * freq;
        float gyroAmp = Math.min(amp * gyroScale, 25f);

        for (int i = 0; i < n; i++) {
            int t = i * RATE_US;
            tUs[i] = t;
            boolean inShake = t >= SETTLE_US && t < SETTLE_US + shakeUs;
            double tau = (t - SETTLE_US) / 1e6;

            float fx, fy, fz, wx, wy, wz;
            if (inShake) {
                // 起止各 60 ms 渐入渐出，避免阶跃
                double env = Math.min(1.0, Math.min(tau / 0.06, (shakeUs / 1e6 - tau) / 0.06));
                env = Math.max(0, env);
                fx = (float) (env * amp * G * Math.sin(w * tau));
                fy = (float) (env * 0.6 * amp * G * Math.sin(2 * w * tau + 1.1));
                fz = (float) (G * (1 + env * 0.8 * amp * Math.sin(w * tau + 2.3)));
                wx = (float) (env * gyroAmp * Math.sin(2 * w * tau));
                wy = (float) (env * 0.7 * gyroAmp * Math.sin(3 * w * tau + 0.6));
                wz = (float) (env * 0.5 * gyroAmp * Math.sin(w * tau + 2.0));
            } else {
                fx = 0; fy = 0; fz = G;
                wx = 0; wy = 0; wz = 0;
            }
            int b = i * 3;
            accel[b] = fx; accel[b + 1] = fy; accel[b + 2] = fz;
            gyro[b] = wx; gyro[b + 1] = wy; gyro[b + 2] = wz;
        }
        return new Trace(1_700_000_000_000_000_000L, SETTLE_US + shakeUs, 0,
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
