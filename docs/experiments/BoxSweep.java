import com.liuyao.demo.physics.Engine;
import com.liuyao.demo.physics.GeometryConfig;
import com.liuyao.demo.physics.Params;
import com.liuyao.demo.physics.RandomInitial;
import com.liuyao.demo.physics.SessionState;
import com.liuyao.demo.trace.Trace;
import com.liuyao.demo.trace.TraceCodec;

import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * 盒子缩小到"双手合握"的量级，三枚币会不会真的开始相关？
 *
 * 背景：66 mm 盒子里三币的 φ ≈ 0.013（n=3000 测不出来）。
 * 而双手摇铜钱几乎 100% 互撞——手是会收缩的夹钳，不是刚体盒。
 * 先看**只缩盒子**（仍是刚体）能补多少。
 *
 * 用法：BoxSweep 轨迹数 每轨迹种子数
 */
public final class BoxSweep {

    private static Params base;

    public static void main(String[] args) throws Exception {
        base = defaultParams();
        int nTraces = args.length > 0 ? Integer.parseInt(args[0]) : 6;
        int nSeeds = args.length > 1 ? Integer.parseInt(args[1]) : 300;

        float[] sizes = { 0.040f, 0.050f, 0.066f };

        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.list(Path.of("docs", "data", "traces"))) {
            s.filter(x -> x.toString().endsWith(".lytr")).sorted().limit(nTraces).forEach(files::add);
        }

        System.out.println();
        System.out.println(" 盒边长 |    n | 阳比   | 联合χ²  | φ(0,1)  φ(0,2)  φ(1,2)  | 币占体积");
        System.out.println("--------+------+--------+---------+-------------------------+----------");
        for (float L : sizes) {
            Params p = withBox(base, L);
            long[] c = new long[8];
            long n = 0;
            double s01 = 0, s02 = 0, s12 = 0;
            for (Path f : files) {
                Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(f));
                for (int i = 0; i < nSeeds; i++) {
                    long seed = 0x5DEECE66DL * (i + 1) + f.getFileName().toString().hashCode();
                    SessionState st = RandomInitial.INSTANCE.sample(seed, p);
                    List<Integer> faces = Engine.INSTANCE.simulate(tr, st, p, seed).getFaces();
                    int k = 0;
                    for (int q = 0; q < 3; q++) if (faces.get(q) > 0) k |= 1 << q;
                    c[k]++;
                    n++;
                    s01 += sgn(k, 0) * sgn(k, 1);
                    s02 += sgn(k, 0) * sgn(k, 2);
                    s12 += sgn(k, 1) * sgn(k, 2);
                }
            }
            double chi = 0;
            for (int k = 0; k < 8; k++) {
                double e = n / 8.0;
                chi += (c[k] - e) * (c[k] - e) / e;
            }
            double yang = 0;
            for (int k = 0; k < 8; k++) {
                int ones = Integer.bitCount(k);
                // 阳 = 7 或 9：k=3 是 9，k=2 是 8（阴），k=1 是 7，k=0 是 6
                if (ones == 3 || ones == 1) yang += c[k];
            }
            double r = p.getGeometry().getR(), h = p.getGeometry().getH();
            double vol = (4.0 / 3.0) * Math.PI * Math.pow(Math.sqrt(r * r + h * h / 4), 3) * 3;
            double frac = vol / Math.pow(L, 3);
            System.out.printf(" %4.0fmm | %4d | %.4f | %7.2f | %+.3f  %+.3f  %+.3f  | %5.1f%%%n",
                    L * 1000, n, yang / n, chi, s01 / n, s02 / n, s12 / n, 100 * frac);
        }
        System.out.printf("%n（χ² 临界：df=7 时 14.07；φ 的 se ≈ %.3f）%n",
                1.0 / Math.sqrt((double) nTraces * nSeeds));
    }

    private static int sgn(int k, int bit) {
        return ((k >> bit) & 1) == 1 ? 1 : -1;
    }

    private static Params withBox(Params p, float L) {
        GeometryConfig g = p.getGeometry();
        GeometryConfig g2 = new GeometryConfig(g.getR(), g.getH(), g.getHoleSide(), g.getM(),
                L, L, L, new com.liuyao.demo.physics.Vec3(L / 2f, L / 2f, L / 2f));
        return new Params(g2, p.getMaterial(), p.getSolver(), p.getSettle(), p.getLimits(),
                p.getConventions(), p.getDeviations());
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
