import com.liuyao.demo.physics.CapturedMotion;
import com.liuyao.demo.physics.Coin;
import com.liuyao.demo.physics.Engine;
import com.liuyao.demo.physics.Params;
import com.liuyao.demo.physics.Quat;
import com.liuyao.demo.physics.RandomInitial;
import com.liuyao.demo.physics.SessionState;
import com.liuyao.demo.physics.Stepper;
import com.liuyao.demo.physics.ThrowResult;
import com.liuyao.demo.physics.Vec3;
import com.liuyao.demo.trace.Trace;
import com.liuyao.demo.trace.TraceCodec;

import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * 铜钱"立着"的频率是不是太高了。
 *
 * 度量：体轴 z 与容器竖直方向的夹角余弦 `|a·up|`
 *   1.00 = 平躺    0.00 = 完全立着（立在币缘上）
 *
 * 分三个问题：
 *   ① **末态**里有没有立着的（有 ⟹ 睡眠把不稳定平衡冻住了，严重错误）
 *   ② **摇动结束时**有多少立着（瞬时无所谓，会倒）
 *   ③ **整个收尾过程**里立着的时间占比
 */
public final class StandingDiag {

    private static Params p;

    public static void main(String[] args) throws Exception {
        p = defaultParams();
        int nTraces = args.length > 0 ? Integer.parseInt(args[0]) : 8;
        int nSeeds = args.length > 1 ? Integer.parseInt(args[1]) : 10;

        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.list(Path.of("docs", "data", "traces"))) {
            s.filter(x -> x.toString().endsWith(".lytr")).sorted().limit(nTraces).forEach(files::add);
        }

        List<Float> finals = new ArrayList<>();
        int edgeBranch = 0, total = 0;

        System.out.println();
        System.out.println("=== ① 末态朝向分布（1.00 = 平躺，0.00 = 立着）===");
        int[] buckets = new int[10];
        for (Path f : files) {
            Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(f));
            for (int i = 0; i < nSeeds; i++) {
                long seed = 0x9E3779B97F4A7C15L * (i + 1) + f.getFileName().toString().hashCode();
                SessionState st = RandomInitial.INSTANCE.sample(seed, p);
                ThrowResult r = Engine.INSTANCE.simulate(tr, st, p, seed);
                total++;
                if ((r.getBranches() & 4) != 0) edgeBranch++;
                for (Coin c : r.getFinalState().getCoins()) {
                    float a = axisUp(c);
                    finals.add(a);
                    buckets[Math.min(9, (int) (a * 10f))]++;
                }
            }
        }
        finals.sort(null);
        int n = finals.size();
        System.out.printf(" %d 投 %d 枚币，EDGE 分支标记 %d 投%n", total, n, edgeBranch);
        System.out.printf(" |a·up| 中位 %.3f   5 分位 %.3f   最小 %.4f%n",
                finals.get(n / 2), finals.get((int) (n * 0.05)), finals.get(0));
        String[] labels = { "0.0–0.1 完全立着", "0.1–0.2", "0.2–0.3", "0.3–0.4", "0.4–0.5",
                "0.5–0.6", "0.6–0.7", "0.7–0.8", "0.8–0.9", "0.9–1.0 接近平躺" };
        for (int i = 0; i < 10; i++) {
            System.out.printf("   %-18s %4d  (%5.1f%%)%n", labels[i], buckets[i], 100.0 * buckets[i] / n);
        }

        System.out.println();
        System.out.println("=== ①b 立着的币在什么位置（z 接近 11 mm = 立在底面上；更高 = 叠在别的币上）===");
        int shown = 0;
        for (Path f : files) {
            if (shown >= 12) break;
            Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(f));
            for (int i = 0; i < nSeeds && shown < 12; i++) {
                long seed = 0x9E3779B97F4A7C15L * (i + 1) + f.getFileName().toString().hashCode();
                SessionState st = RandomInitial.INSTANCE.sample(seed, p);
                ThrowResult r = Engine.INSTANCE.simulate(tr, st, p, seed);
                var coins = r.getFinalState().getCoins();
                for (int ci = 0; ci < coins.size(); ci++) {
                    Coin c = coins.get(ci);
                    if (axisUp(c) >= 0.1f) continue;
                    double dxWall = Math.min(c.getP().getX(), p.getGeometry().getLx() - c.getP().getX());
                    double dyWall = Math.min(c.getP().getY(), p.getGeometry().getLy() - c.getP().getY());
                    System.out.printf("  %s 币%d  pos=(%.1f, %.1f, %.1f) mm  a=%.4f  离墙 XY=%.1f/%.1f mm%s%n",
                            f.getFileName().toString().substring(0, 8), ci, c.getP().getX() * 1000, c.getP().getY() * 1000,
                            c.getP().getZ() * 1000, axisUp(c), dxWall * 1000, dyWall * 1000,
                            (c.getP().getZ() < 0.012f && dxWall > 0.012f && dyWall > 0.012f) ? "  ← **自由立在底面上**" : "");
                    shown++;
                    if (shown >= 12) break;
                }
            }
        }

        System.out.println();
        System.out.println("=== ② 摇动结束时 vs ③ 收尾过程中的立着占比 ===");
        System.out.println(" 轨迹             摇动步数  摇动末立着  摇动中立着%  收尾中立着%");
        for (Path f : files) {
            Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(f));
            int shakeEnd = (int) (tr.getShakeEndUs() / 1e6f / p.getSolver().getDt());
            long seed = 0x9E3779B97F4A7C15L + f.getFileName().toString().hashCode();
            SessionState st = RandomInitial.INSTANCE.sample(seed, p);
            Stepper stepper = new Stepper(p, new CapturedMotion(tr, p), st);
            int standAtEnd = 0, shakeStand = 0, shakeTot = 0, settleStand = 0, settleTot = 0;
            for (int k = 0; k < shakeEnd + 4000; k++) {
                stepper.step();
                for (Coin c : st.getCoins()) {
                    boolean standing = axisUp(c) < 0.3f;
                    if (k < shakeEnd) { shakeTot++; if (standing) shakeStand++; }
                    else { settleTot++; if (standing) settleStand++; }
                }
                if (k == shakeEnd - 1) {
                    for (Coin c : st.getCoins()) if (axisUp(c) < 0.3f) standAtEnd++;
                }
            }
            System.out.printf(" %s  %6d    %d/3      %5.1f%%      %5.1f%%%n",
                    f.getFileName(), shakeEnd, standAtEnd,
                    shakeTot == 0 ? 0 : 100.0 * shakeStand / shakeTot,
                    settleTot == 0 ? 0 : 100.0 * settleStand / settleTot);
        }
    }

    /** 体轴 (0,0,1) 在容器系里的竖直分量绝对值：rotate(q, e_z).z = 1 − 2(qx² + qy²)。 */
    private static float axisUp(Coin c) {
        Quat q = c.getQ();
        return Math.abs(1f - 2f * (q.getX() * q.getX() + q.getY() * q.getY()));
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
