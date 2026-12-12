import com.liuyao.demo.physics.Engine;
import com.liuyao.demo.physics.Params;
import com.liuyao.demo.physics.RandomInitial;
import com.liuyao.demo.physics.SessionState;
import com.liuyao.demo.physics.ThrowResult;
import com.liuyao.demo.trace.Trace;
import com.liuyao.demo.trace.TraceCodec;

import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * 沉降步数：同一批 (轨迹, 种子) 在三种配置下的对比。
 *
 * 用法（每种配置跑一次，由外部设置 -Dliuyao.* 开关）：
 *   java -cp ... SettleProbe 5 10
 */
public final class SettleProbe {

    private static Params p;

    public static void main(String[] args) throws Exception {
        p = defaultParams();
        int nTraces = args.length > 0 ? Integer.parseInt(args[0]) : 5;
        int nSeeds = args.length > 1 ? Integer.parseInt(args[1]) : 10;

        String tag = "完整";
        if ("1".equals(System.getProperty("liuyao.nopatch"))) tag = "关掉墙补丁";
        if ("1".equals(System.getProperty("liuyao.nocoin"))) tag = "关掉币币";

        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.list(Path.of("docs", "data", "traces"))) {
            s.filter(x -> x.toString().endsWith(".lytr")).sorted().limit(nTraces).forEach(files::add);
        }

        List<Integer> taus = new ArrayList<>();
        for (Path f : files) {
            Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(f));
            for (int i = 0; i < nSeeds; i++) {
                long seed = 0x9E3779B97F4A7C15L * (i + 1) + f.getFileName().toString().hashCode();
                SessionState st = RandomInitial.INSTANCE.sample(seed, p);
                ThrowResult r = Engine.INSTANCE.simulate(tr, st, p, seed);
                if (r.getBranches() == 0) taus.add(r.getTauSteps());
            }
        }
        taus.sort(null);
        if (taus.isEmpty()) { System.out.printf("[%s] 无正常样本%n", tag); return; }
        System.out.printf("[%s] n=%d  中位 %5d   90分位 %5d   最大 %6d   最长 %.1f s%n",
                tag, taus.size(),
                taus.get(taus.size() / 2),
                taus.get((int) (taus.size() * 0.9)),
                taus.get(taus.size() - 1),
                taus.get(taus.size() - 1) / 2048.0);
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
