import com.liuyao.demo.physics.Engine;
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
 * 单爻边际到底偏多少。
 *
 * 模型声称 `P(简) = ½` **精确**成立（中面对称）。但实现里有三处破坏对称：
 * ① float32 舍入（~1e-7）；② 顺序冲量求解器换序即换解；③ 三点流形的方位角集合
 * 在 θ↦−θ 下不封闭。混沌会把 ① ② 放大成每条轨迹 O(1) 的差异——所以**逐条配对**
 * 必然失败（实测 ~60%）。
 *
 * 但"逐条配对失败"不等于"边际有偏"。本工具测后者：
 * 大量 (轨迹, 种子) 组合下的阳比，看它离 ½ 有多远。
 *
 * 用法：MarginalTest [轨迹数] [每轨迹种子数]
 */
public final class MarginalTest {

    private static Params params;

    public static void main(String[] args) throws Exception {
        params = defaultParams();
        int nTraces = args.length > 0 ? Integer.parseInt(args[0]) : 40;
        int nSeeds = args.length > 1 ? Integer.parseInt(args[1]) : 300;

        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.list(Path.of("docs", "data", "traces"))) {
            s.filter(x -> x.toString().endsWith(".lytr")).sorted().limit(nTraces).forEach(files::add);
        }

        long[] c = new long[4];   // 6 / 7 / 8 / 9
        long n = 0;
        long t0 = System.currentTimeMillis();

        for (Path f : files) {
            Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(f));
            for (int k = 0; k < nSeeds; k++) {
                long seed = 0x5DEECE66DL * (k + 1) + f.getFileName().toString().hashCode();
                SessionState st = RandomInitial.INSTANCE.sample(seed, params);
                int y = Engine.INSTANCE.simulate(tr, st, params, seed).getOutcome();
                c[y - 6]++;
                n++;
            }
            System.out.printf("  %s  已完成 %d%n", f.getFileName(), n);
        }

        double yang = (c[1] + c[3]) / (double) n;
        double se = Math.sqrt(0.25 / n);
        System.out.println();
        System.out.printf("n = %d 爻  用时 %d s%n", n, (System.currentTimeMillis() - t0) / 1000);
        System.out.printf("6=%d 7=%d 8=%d 9=%d%n", c[0], c[1], c[2], c[3]);
        System.out.printf("阳比 = %.4f   se = %.4f%n", yang, se);
        System.out.printf("与 ½ 的偏差 = %+.4f  (%.2f σ)%n", yang - 0.5, (yang - 0.5) / se);
        System.out.printf("95%% 置信区间 = [%.4f, %.4f]%n", yang - 1.96 * se, yang + 1.96 * se);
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
