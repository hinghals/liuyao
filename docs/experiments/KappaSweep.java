import com.liuyao.demo.physics.Engine;
import com.liuyao.demo.physics.Faces;
import com.liuyao.demo.physics.Params;
import com.liuyao.demo.physics.SessionState;
import com.liuyao.demo.physics.ThrowResult;
import com.liuyao.demo.trace.SensorStream;
import com.liuyao.demo.trace.Trace;

import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.List;

/**
 * κ 曲线扫描（离线驱动，绕过 Gradle）。
 *
 * 不改生产代码：用 Engine.simulate(trace, state, ...) 手动把上一投的 finalState
 * 喂给下一投，这就是 A8。轨迹是合成正弦，因为要扫幅度，真机夹具只有固定 7 条。
 *
 * 用法： java -cp ... KappaSweep [n] [tiltX]
 */
public final class KappaSweep {

    private static final int RATE_US = 2_500;
    private static final int SETTLE_US = 800_000;
    private static final int SHAKE_US = 1_200_000;
    private static final int TAIL_US = 400_000;
    private static final float G = Engine.GRAVITY;

    private static Params params;
    private static float tiltX = 0f;
    private static float gyroScale = 3f;

    public static void main(String[] args) throws Exception {
        params = defaultParams();
        int n = args.length > 0 ? Integer.parseInt(args[0]) : 300;
        tiltX = args.length > 1 ? Float.parseFloat(args[1]) : 0f;
        gyroScale = args.length > 2 ? Float.parseFloat(args[2]) : 3f;

        float[] amps = {0.50f, 0.80f, 1.00f, 1.15f, 1.30f, 1.50f, 1.80f, 2.20f, 3.00f, 5.00f};

        sweep(amps[0], 8); // JIT 预热

        System.out.println();
        System.out.printf("=== κ 扫描 · A8 串联链 · n=%d · 安倾斜=%.2f g · 陀螺×%.1f ===%n", n, tiltX, gyroScale);
        System.out.println("amp(g) | 6/7/8/9             | chi2    | p_coin | p_line | rho1   | H6    | 阳比前/后  | EDGE% | K 分布 0..5");
        System.out.println("-------+---------------------+---------+--------+--------+--------+-------+-----------+-------+----------------");

        long t0 = System.nanoTime();
        List<Row> rows = new ArrayList<>();
        for (float amp : amps) {
            Row r = sweep(amp, n);
            rows.add(r);
            System.out.printf("%6.2f | %4d %4d %4d %4d | %7.2f | %6.3f | %6.3f | %6s | %5.3f | %s | %5.1f | %s%n",
                    amp, r.counts[0], r.counts[1], r.counts[2], r.counts[3],
                    r.chi2, r.pCoin, r.pLine,
                    r.frozen ? "  --  " : String.format("%+.3f", r.rho1),
                    r.h6, r.drift, 100.0 * r.edge / n, kString(r.kHist, r.windows));
        }

        System.out.printf("%n用时 %.1f s%n", (System.nanoTime() - t0) / 1e9);

        // ---- κ6：以「六爻窗口里的翻转次数 K」为统计量，估意图占比 ----
        System.out.println();
        System.out.println("=== κ6 = I(amp-class ; K) / H(K)，K = 六爻窗口内阴阳翻转次数 ===");
        int[][] pairs = {{4, 8}, {5, 8}, {4, 5}, {3, 6}};
        for (int[] pr : pairs) {
            Row a = rows.get(pr[0]);
            Row b = rows.get(pr[1]);
            double mi = mutualInfo(a.kHist, a.windows, b.kHist, b.windows);
            double h = entropyOfPooled(a.kHist, a.windows, b.kHist, b.windows);
            System.out.printf("  amp %.2f vs %.2f :  I=%.4f bit  H(K)=%.3f bit  kappa6=%.4f%n",
                    amps[pr[0]], amps[pr[1]], mi, h, h > 0 ? mi / h : 0);
        }
        System.out.println();
        System.out.println("p_coin = 单枚铜钱相邻两投翻面频率（三枚平均）");
        System.out.println("rho1   = 阴阳序列滞后 1 自相关，理论 1-2*p_line");
        System.out.println("EDGE%  = |体轴·上| < 1e-3 的比例（生产版会作废整卦）");
        System.out.println("κ6 是下界：K 是六爻的压缩，真实 κ6 ≥ 表中值");
    }

    // ------------------------------------------------------------------ 扫描

    private static final class Row {
        int[] counts = new int[4];
        int[] kHist = new int[6];
        int windows;
        double chi2;
        float pCoin, pLine, rho1, h6;
        String drift;
        int distinct, edge, timeout, sat;
        boolean frozen;
    }

    private static Row sweep(float amp, int n) {
        Trace tr = trace(amp);
        int[] outcomes = new int[n];
        int[][] faces = new int[n][3];
        int edge = 0, timeout = 0, sat = 0;

        SessionState st = SessionState.Companion.threeCoinsAtRest(params);
        for (int i = 0; i < n; i++) {
            ThrowResult r = Engine.INSTANCE.simulate(tr, st, params, i);
            st = r.getFinalState();
            outcomes[i] = r.getOutcome();
            List<Integer> f = r.getFaces();
            for (int c = 0; c < 3; c++) faces[i][c] = f.get(c);
            if ((r.getBranches() & 1) != 0) edge++;
            if ((r.getBranches() & 2) != 0) timeout++;
            if ((r.getBranches() & 4) != 0) sat++;
        }

        Row row = new Row();
        for (int o : outcomes) row.counts[o - 6]++;
        row.chi2 = chi2(row.counts);

        boolean[] seen = new boolean[4];
        for (int o : outcomes) seen[o - 6] = true;
        for (boolean b : seen) if (b) row.distinct++;

        int coinFlips = 0;
        for (int c = 0; c < 3; c++) {
            for (int i = 1; i < n; i++) if (faces[i][c] != faces[i - 1][c]) coinFlips++;
        }
        row.pCoin = n > 1 ? (float) coinFlips / (3 * (n - 1)) : 0f;

        int[] yang = new int[n];
        for (int i = 0; i < n; i++) yang[i] = Faces.INSTANCE.isYang(outcomes[i]) ? 1 : 0;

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

        // 六爻窗口（不重叠）内的翻面次数
        for (int w = 0; w + 6 <= n; w += 6) {
            int k = 0;
            for (int i = w + 1; i < w + 6; i++) if (yang[i] != yang[i - 1]) k++;
            row.kHist[k]++;
            row.windows++;
        }

        int third = Math.max(1, n / 3);
        int head = 0, tail = 0;
        for (int i = 0; i < third; i++) head += yang[i];
        for (int i = n - third; i < n; i++) tail += yang[i];
        row.drift = String.format("%.2f/%.2f", (float) head / third, (float) tail / third);
        row.edge = edge;
        row.timeout = timeout;
        row.sat = sat;
        return row;
    }

    private static String kString(int[] h, int total) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < h.length; i++) {
            sb.append(total > 0 ? Math.round(100f * h[i] / total) : 0);
            if (i < h.length - 1) sb.append(' ');
        }
        return sb.toString();
    }

    private static double mutualInfo(int[] a, int na, int[] b, int nb) {
        double n = na + nb;
        if (n <= 0) return 0;
        double mi = 0;
        for (int i = 0; i < 6; i++) {
            int pa = a[i], pb = b[i];
            int pooled = pa + pb;
            if (pooled == 0) continue;
            double pk = pooled / n;
            double pmA = (double) na / n;
            double pmB = (double) nb / n;
            if (pa > 0) mi += pmA * ((double) pa / na) * Math.log(((double) pa / na) / pk);
            if (pb > 0) mi += pmB * ((double) pb / nb) * Math.log(((double) pb / nb) / pk);
        }
        return mi / Math.log(2);
    }

    private static double entropyOfPooled(int[] a, int na, int[] b, int nb) {
        double n = na + nb;
        if (n <= 0) return 0;
        double h = 0;
        for (int i = 0; i < 6; i++) {
            int pooled = a[i] + b[i];
            if (pooled == 0) continue;
            double pk = pooled / n;
            h -= pk * Math.log(pk);
        }
        return h / Math.log(2);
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

    // -------------------------------------------------------------- 合成轨迹

    private static Trace trace(float amp) {
        float freq = 3f;
        int totalUs = SETTLE_US + SHAKE_US + TAIL_US;
        int n = totalUs / RATE_US + 1;
        int[] tUs = new int[n];
        float[] accel = new float[n * 3];
        float[] gyro = new float[n * 3];

        double w = 2.0 * Math.PI * freq;
        float gyroAmp = Math.min(amp * gyroScale, 25f);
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

        return new Trace(1_700_000_000_000_000_000L,
                SETTLE_US + SHAKE_US, 0,
                new SensorStream(tUs, accel),
                new SensorStream(tUs, gyro));
    }

    // ---------------------------------------------------------------- Params

    /** Kotlin 的默认参数构造器是 synthetic 的，javac 看不见，只能反射。 */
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
