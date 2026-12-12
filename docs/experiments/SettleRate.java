import com.liuyao.demo.physics.Branch;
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
 * 沉降到底有多慢、有多少次停不下来。
 *
 * 症状：手机上第 6 爻卡住。台账显示前 5 爻的 tau_steps 是 7128–13953，
 * 而改动前是 6175 左右——**沉降变慢了 1.2–2.3 倍**。
 */
public final class SettleRate {

    private static Params p;

    public static void main(String[] args) throws Exception {
        p = defaultParams();
        int nTraces = args.length > 0 ? Integer.parseInt(args[0]) : 5;
        int nSeeds = args.length > 1 ? Integer.parseInt(args[1]) : 20;

        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.list(Path.of("docs", "data", "traces"))) {
            s.filter(x -> x.toString().endsWith(".lytr")).sorted().limit(nTraces).forEach(files::add);
        }

        List<Integer> taus = new ArrayList<>();
        int timeout = 0, edge = 0, ok = 0;
        for (Path f : files) {
            Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(f));
            for (int i = 0; i < nSeeds; i++) {
                long seed = 0x9E3779B97F4A7C15L * (i + 1) + f.getFileName().toString().hashCode();
                SessionState st = RandomInitial.INSTANCE.sample(seed, p);
                ThrowResult r = Engine.INSTANCE.simulate(tr, st, p, seed);
                int b = r.getBranches();
                if ((b & Branch.TIMEOUT) != 0) timeout++;
                else if ((b & Branch.EDGE) != 0) edge++;
                else { ok++; taus.add(r.getTauSteps()); }
            }
        }
        taus.sort(null);
        int n = ok + timeout + edge;

        System.out.println();
        System.out.printf("=== 沉降统计 · %d 条轨迹 × %d 个种子 = %d 投 ===%n%n", nTraces, nSeeds, n);
        System.out.printf("正常停 %d (%.1f%%)   EDGE %d   超时 %d (%.1f%%)%n%n",
                ok, 100.0 * ok / n, edge, timeout, 100.0 * timeout / n);
        if (!taus.isEmpty()) {
            System.out.printf("tau_steps  中位 %d   90分位 %d   最大 %d%n",
                    taus.get(taus.size() / 2), taus.get((int) (taus.size() * 0.9)), taus.get(taus.size() - 1));
            System.out.printf("换算时间   中位 %.1f s   最大 %.1f s   （dt = 1/2048）%n",
                    taus.get(taus.size() / 2) / 2048.0, taus.get(taus.size() - 1) / 2048.0);
        }
        System.out.printf("%nmaxSteps = %d  ⟹ 单爻最坏要等 %.0f s 才超时%n",
                p.getLimits().getMaxSteps(), p.getLimits().getMaxSteps() / 2048.0);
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
