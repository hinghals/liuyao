import com.liuyao.demo.physics.Engine;
import com.liuyao.demo.physics.Faces;
import com.liuyao.demo.physics.Params;
import com.liuyao.demo.physics.SessionState;
import com.liuyao.demo.physics.ThrowResult;
import com.liuyao.demo.trace.Manifest;
import com.liuyao.demo.trace.SensorStream;
import com.liuyao.demo.trace.StoredTrace;
import com.liuyao.demo.trace.Trace;
import com.liuyao.demo.trace.TraceCodec;

import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;

/**
 * 真机夹具的定标 + 长链 A8 统计。
 *
 * n=0 时只打印定标（加速度与陀螺的 RMS/峰值），不做仿真。
 */
public final class RealChain {

    private static final float G = Engine.GRAVITY;
    private static final int CUT_US = 3_000_000;

    public static void main(String[] args) throws Exception {
        Params params = defaultParams();
        int n = args.length > 0 ? Integer.parseInt(args[0]) : 0;
        int burn = n / 5;

        Path dir = Path.of("core/build/resources/test/fixtures");
        List<StoredTrace> entries = Manifest.INSTANCE.decode(
                Files.readAllBytes(dir.resolve("manifest.json")));
        entries.sort(Comparator.comparing(StoredTrace::getId));

        System.out.println();
        System.out.println("=== 真机夹具定标（摇动段，截到 3 s）===");
        System.out.println("id            | 原始s | 截后s | 采样Hz | 横RMS/g | 竖峰/g | 陀RMS rad/s | 陀峰 rad/s | 陀峰/竖峰");

        for (StoredTrace e : entries) {
            Trace full = TraceCodec.INSTANCE.decode(Files.readAllBytes(dir.resolve(e.getFile())));
            float durFull = lastT(full.getAccel());
            Trace tr = truncate(full, CUT_US);
            Stats s = stats(tr);
            float rate = medianRate(tr.getAccel());
            System.out.printf("%-13s | %5.2f | %5.2f | %6.1f | %7.3f | %6.2f | %11.3f | %10.3f | %8.3f%n",
                    e.getId().substring(0, 12), durFull, lastT(tr.getAccel()), rate,
                    s.latRms, s.vPeak, s.gyroRms, s.gyroPeak, s.gyroPeak / s.vPeak);
        }

        if (n <= 0) return;

        System.out.println();
        System.out.printf("=== 长链 A8 · n=%d · 丢弃前 %d 投 ===%n", n, burn);
        System.out.println("id            | 6/7/8/9 (平稳段)     | chi2vs1:1 | p_coin | p_line | rho1   | H6    | EDGE% | TIMEOUT%");

        for (StoredTrace e : entries) {
            Trace tr = truncate(TraceCodec.INSTANCE.decode(
                    Files.readAllBytes(dir.resolve(e.getFile()))), CUT_US);
            run(e.getId(), tr, params, n, burn);
        }
    }

    private static void run(String id, Trace tr, Params params, int n, int burn) {
        int keep = n - burn;
        int[] counts = new int[4];
        int[][] faces = new int[keep][3];
        int[] yang = new int[keep];
        int edge = 0, timeout = 0;

        SessionState st = SessionState.Companion.threeCoinsAtRest(params);
        for (int i = 0; i < n; i++) {
            ThrowResult r = Engine.INSTANCE.simulate(tr, st, params, i);
            st = r.getFinalState();
            if ((r.getBranches() & 1) != 0) edge++;
            if ((r.getBranches() & 2) != 0) timeout++;
            if (i < burn) continue;
            int k = i - burn;
            counts[r.getOutcome() - 6]++;
            yang[k] = Faces.INSTANCE.isYang(r.getOutcome()) ? 1 : 0;
            List<Integer> f = r.getFaces();
            for (int c = 0; c < 3; c++) faces[k][c] = f.get(c);
        }

        int coinFlips = 0;
        for (int c = 0; c < 3; c++)
            for (int i = 1; i < keep; i++) if (faces[i][c] != faces[i - 1][c]) coinFlips++;
        float pCoin = keep > 1 ? (float) coinFlips / (3 * (keep - 1)) : 0f;

        int lineFlips = 0;
        for (int i = 1; i < keep; i++) if (yang[i] != yang[i - 1]) lineFlips++;
        float pLine = keep > 1 ? (float) lineFlips / (keep - 1) : 0f;

        double mean = 0;
        for (int v : yang) mean += v;
        mean /= keep;
        double num = 0, den = 0;
        for (int i = 0; i < keep; i++) {
            double d = yang[i] - mean;
            den += d * d;
            if (i > 0) num += d * (yang[i - 1] - mean);
        }
        String rho = den <= 1e-12 ? "  --  " : String.format("%+.3f", num / den);
        float h6 = 1f + 5f * entropy(pLine);

        System.out.printf("%-13s | %4d %4d %4d %4d | %9.2f | %6.3f | %6.3f | %6s | %5.3f | %5.1f | %8.1f%n",
                id.substring(0, 12), counts[0], counts[1], counts[2], counts[3],
                chi2(counts), pCoin, pLine, rho, h6,
                100.0 * edge / n, 100.0 * timeout / n);
    }

    // ------------------------------------------------------------------ 定标

    private static final class Stats {
        double latRms, vPeak, gyroRms, gyroPeak;
    }

    private static Stats stats(Trace t) {
        Stats s = new Stats();
        double lat2 = 0, gy2 = 0;
        int k = 0;
        int[] tus = t.getAccel().getTUs();
        float[] a = t.getAccel().getXyz();
        float[] g = t.getGyro().getXyz();
        int gn = t.getGyro().getSize();
        for (int i = 0; i < tus.length; i++) {
            if (tus[i] > t.getShakeEndUs()) break;
            float fx = a[i * 3], fy = a[i * 3 + 1], fz = a[i * 3 + 2];
            lat2 += fx * fx + fy * fy;
            s.vPeak = Math.max(s.vPeak, Math.abs(fz) / G);
            if (i < gn) {
                float wx = g[i * 3], wy = g[i * 3 + 1], wz = g[i * 3 + 2];
                gy2 += wx * wx + wy * wy + wz * wz;
                s.gyroPeak = Math.max(s.gyroPeak, Math.sqrt(wx * wx + wy * wy + wz * wz));
            }
            k++;
        }
        s.latRms = k > 0 ? Math.sqrt(lat2 / k) / G : 0;
        s.gyroRms = k > 0 ? Math.sqrt(gy2 / k) : 0;
        return s;
    }

    private static float lastT(SensorStream s) {
        return s.getSize() == 0 ? 0 : s.getTUs()[s.getSize() - 1] / 1e6f;
    }

    private static float medianRate(SensorStream s) {
        if (s.getSize() < 2) return 0;
        int[] t = s.getTUs();
        int span = t[t.length - 1] - t[0];
        return span > 0 ? (t.length - 1) * 1e6f / span : 0;
    }

    private static Trace truncate(Trace t, int cutUs) {
        return new Trace(t.getT0Ns(), Math.min(t.getShakeEndUs(), cutUs), t.getFlags(),
                cut(t.getAccel(), cutUs), cut(t.getGyro(), cutUs));
    }

    private static SensorStream cut(SensorStream s, int cutUs) {
        int keep = 0;
        while (keep < s.getSize() && s.getTUs()[keep] <= cutUs) keep++;
        int[] tus = new int[keep];
        float[] xyz = new float[keep * 3];
        System.arraycopy(s.getTUs(), 0, tus, 0, keep);
        System.arraycopy(s.getXyz(), 0, xyz, 0, keep * 3);
        return new SensorStream(tus, xyz);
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
