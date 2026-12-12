import com.liuyao.demo.physics.Engine;
import com.liuyao.demo.physics.Params;
import com.liuyao.demo.physics.RandomInitial;
import com.liuyao.demo.physics.SessionState;
import com.liuyao.demo.physics.SolverConfig;
import com.liuyao.demo.trace.Trace;
import com.liuyao.demo.trace.TraceCodec;

import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * 边际偏差对**求解器迭代次数 K** 的灵敏度。
 *
 * K 是顺序冲量里那个"破坏对称"的算法参数：K 越大越接近精确解，
 * K 越小则处理次序的影响越大。所以 K ↦ 偏差 的曲线直接回答：
 *
 *     这个模型有多脆？能不能为性能降 K？
 *
 * 用法：KSweep K 轨迹数 种子数
 */
public final class KSweep {

    private static Params base;

    public static void main(String[] args) throws Exception {
        base = defaultParams();
        int k = args.length > 0 ? Integer.parseInt(args[0]) : 8;
        int nTraces = args.length > 1 ? Integer.parseInt(args[1]) : 5;
        int nSeeds = args.length > 2 ? Integer.parseInt(args[2]) : 200;

        Params p = withIterations(base, k);

        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.list(Path.of("docs", "data", "traces"))) {
            s.filter(x -> x.toString().endsWith(".lytr")).sorted().limit(nTraces).forEach(files::add);
        }

        long[] c = new long[4];
        long n = 0;
        for (Path f : files) {
            Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(f));
            for (int i = 0; i < nSeeds; i++) {
                long seed = 0x5DEECE66DL * (i + 1) + f.getFileName().toString().hashCode();
                SessionState st = RandomInitial.INSTANCE.sample(seed, p);
                int y = Engine.INSTANCE.simulate(tr, st, p, seed).getOutcome();
                c[y - 6]++;
                n++;
            }
        }

        double yang = (c[1] + c[3]) / (double) n;
        double se = Math.sqrt(0.25 / n);
        double[] exp = { 0.125, 0.375, 0.375, 0.125 };
        double chi = 0;
        for (int i = 0; i < 4; i++) {
            double e = exp[i] * n;
            chi += (c[i] - e) * (c[i] - e) / e;
        }
        System.out.printf("K=%2d  n=%5d  阳比=%.4f (±%.4f, %+.2fσ)  chi2=%6.2f  [%d %d %d %d]%n",
                k, n, yang, se, (yang - 0.5) / se, chi, c[0], c[1], c[2], c[3]);
    }

    private static Params withIterations(Params p, int k) {
        SolverConfig s = p.getSolver();
        SolverConfig s2 = new SolverConfig(s.getDt(), k, s.getCfmEps(), s.getBaumgarte(),
                s.getSlop(), s.getMargin(), s.getVRef());
        return new Params(p.getGeometry(), p.getMaterial(), s2, p.getSettle(),
                p.getLimits(), p.getConventions(), p.getDeviations());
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
