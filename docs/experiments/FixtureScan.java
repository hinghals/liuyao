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

/** 真机夹具的 A8 链统计，用来给合成扫描定标。 */
public final class FixtureScan {

    private static final float G = Engine.GRAVITY;
    private static final int CUT_US = 3_000_000;

    public static void main(String[] args) throws Exception {
        Params params = defaultParams();
        int n = args.length > 0 ? Integer.parseInt(args[0]) : 60;

        Path dir = Path.of("core/build/resources/test/fixtures");
        byte[] manifestBytes = Files.readAllBytes(dir.resolve("manifest.json"));
        List<StoredTrace> entries = Manifest.INSTANCE.decode(manifestBytes);
        entries.sort(Comparator.comparing(StoredTrace::getId));

        System.out.println();
        System.out.printf("=== 真机夹具 · A8 串联链 · 每条 n=%d ===%n", n);
        System.out.println("id            | 时长s | 摇动s | 横RMS/g | 竖峰/g | p_coin | p_line | rho1   | H6    | 6/7/8/9         | chi2   | EDGE%");
        System.out.println("--------------+-------+-------+---------+--------+--------+--------+--------+-------+-----------------+--------+------");

        for (StoredTrace e : entries) {
            byte[] raw = Files.readAllBytes(dir.resolve(e.getFile()));
            Trace full = TraceCodec.INSTANCE.decode(raw);
            Trace tr = truncate(full, CUT_US);

            float durS = tr.getAccel().getSize() > 0
                    ? tr.getAccel().getTUs()[tr.getAccel().getSize() - 1] / 1e6f : 0;
            float shakeS = tr.getShakeEndUs() / 1e6f;

            // 摇动段的能量
            double lat2 = 0, vpeak = 0;
            int k = 0;
            int[] tus = tr.getAccel().getTUs();
            float[] xyz = tr.getAccel().getXyz();
            for (int i = 0; i < tus.length; i++) {
                if (tus[i] > tr.getShakeEndUs()) break;
                float fx = xyz[i * 3], fy = xyz[i * 3 + 1], fz = xyz[i * 3 + 2];
                lat2 += fx * fx + fy * fy;
                vpeak = Math.max(vpeak, Math.abs(fz) / G);
                k++;
            }
            double latRms = k > 0 ? Math.sqrt(lat2 / k) / G : 0;

            int[] counts = new int[4];
            int edge = 0, coinFlips = 0, lineFlips = 0;
            int[] yang = new int[n];
            int[][] faces = new int[n][3];

            SessionState st = SessionState.Companion.threeCoinsAtRest(params);
            for (int i = 0; i < n; i++) {
                ThrowResult r = Engine.INSTANCE.simulate(tr, st, params, i);
                st = r.getFinalState();
                counts[r.getOutcome() - 6]++;
                List<Integer> f = r.getFaces();
                for (int c = 0; c < 3; c++) faces[i][c] = f.get(c);
                if ((r.getBranches() & 1) != 0) edge++;
                yang[i] = Faces.INSTANCE.isYang(r.getOutcome()) ? 1 : 0;
                if (i > 0) {
                    for (int c = 0; c < 3; c++) if (faces[i][c] != faces[i - 1][c]) coinFlips++;
                    if (yang[i] != yang[i - 1]) lineFlips++;
                }
            }
            float pCoin = (float) coinFlips / (3 * (n - 1));
            float pLine = (float) lineFlips / (n - 1);

            double mean = 0;
            for (int v : yang) mean += v;
            mean /= n;
            double num = 0, den = 0;
            for (int i = 0; i < n; i++) {
                double d = yang[i] - mean;
                den += d * d;
                if (i > 0) num += d * (yang[i - 1] - mean);
            }
            String rho = den <= 1e-12 ? "  --  " : String.format("%+.3f", num / den);
            float h6 = 1f + 5f * entropy(pLine);

            System.out.printf("%-13s | %5.2f | %5.2f | %7.3f | %6.2f | %6.3f | %6.3f | %6s | %5.3f | %4d %4d %4d %4d | %6.2f | %4.1f%n",
                    e.getId().substring(0, Math.min(12, e.getId().length())),
                    durS, shakeS, latRms, vpeak, pCoin, pLine, rho, h6,
                    counts[0], counts[1], counts[2], counts[3], chi2(counts), 100.0 * edge / n);
        }
        System.out.println();
        System.out.println("横RMS/g = 摇动段 sqrt(fx^2+fy^2)/g 的均方根，与合成扫描的 amp 直接可比");
        System.out.println("竖峰/g  = 摇动段 |fz|/g 的最大值");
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
