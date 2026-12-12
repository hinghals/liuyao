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
 * 改 `margin` 会翻转多少卦？
 *
 * `margin` 只是"什么时候开始考虑接触"的数值阈值，理论上不该改变物理。
 * 但如果它小于 `max(v·dt)`，最快的撞击会被漏掉一步——那时它就**不是**数值参数了，
 * 而成了一个隐式的物理参数。
 *
 * 本工具对同一批 (轨迹, 种子) 用两个 margin 各跑一遍，数翻转率。
 * 翻转率高 ⟹ margin 在起作用 ⟹ 1 mm 偏小。
 */
public final class MarginFlip {

    private static Params base;

    public static void main(String[] args) throws Exception {
        base = defaultParams();
        int nTraces = args.length > 0 ? Integer.parseInt(args[0]) : 10;
        int nSeeds = args.length > 1 ? Integer.parseInt(args[1]) : 100;

        float[] margins = { 0.5e-3f, 1.0e-3f, 2.0e-3f, 3.0e-3f };

        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.list(Path.of("docs", "data", "traces"))) {
            s.filter(x -> x.toString().endsWith(".lytr")).sorted().limit(nTraces).forEach(files::add);
        }

        // 基准：默认 margin。每换一个 margin 就重跑同一批，数翻转。
        int total = 0;
        int[] flips = new int[margins.length];
        int[][] tab = new int[margins.length][4];

        for (Path f : files) {
            Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(f));
            for (int i = 0; i < nSeeds; i++) {
                long seed = 0x5DEECE66DL * (i + 1) + f.getFileName().toString().hashCode();
                int y0 = -1;
                for (int m = 0; m < margins.length; m++) {
                    Params p = withMargin(base, margins[m]);
                    SessionState st = RandomInitial.INSTANCE.sample(seed, p);
                    int y = Engine.INSTANCE.simulate(tr, st, p, seed).getOutcome();
                    tab[m][y - 6]++;
                    if (m == 0) y0 = y;
                    else if (y != y0) flips[m]++;
                }
                total++;
            }
        }

        System.out.printf("%n基准 = margin %.1f mm，共 %d 投%n%n", margins[0] * 1000, total);
        System.out.println(" margin | 与基准不同的卦 | 翻转率  | 阳比   | 6/7/8/9");
        System.out.println("--------+----------------+---------+--------+------------------");
        for (int m = 0; m < margins.length; m++) {
            double yang = (tab[m][1] + tab[m][3]) / (double) total;
            System.out.printf(" %4.1fmm | %14d | %6.2f%% | %.4f | %d %d %d %d%n",
                    margins[m] * 1000, flips[m], 100.0 * flips[m] / total, yang,
                    tab[m][0], tab[m][1], tab[m][2], tab[m][3]);
        }
    }

    private static Params withMargin(Params p, float margin) {
        SolverConfig s = p.getSolver();
        SolverConfig s2 = new SolverConfig(s.getDt(), s.getIterations(), s.getCfmEps(),
                s.getBaumgarte(), s.getSlop(), margin, s.getVRef());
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
