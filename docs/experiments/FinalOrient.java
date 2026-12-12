import com.liuyao.demo.physics.CapturedMotion;
import com.liuyao.demo.physics.Coin;
import com.liuyao.demo.physics.Engine;
import com.liuyao.demo.physics.Params;
import com.liuyao.demo.physics.Quat;
import com.liuyao.demo.physics.RandomInitial;
import com.liuyao.demo.physics.SessionState;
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
 * 末态朝向：币的体轴与**真实竖直**（= −f/|f|，由轨迹实测）的夹角。
 *
 * 1.00 = 平躺（轴与竖直平行）   0.00 = 完全立着（轴水平）
 *
 * 之前两次都量错了：第一次轴公式漏了 qy²，第二次用了容器 z 轴当竖直——
 * 而这批轨迹里 `up` 与容器 z 轴差 137°–178°。
 */
public final class FinalOrient {

    private static Params p;

    public static void main(String[] args) throws Exception {
        p = defaultParams();
        int nTraces = args.length > 0 ? Integer.parseInt(args[0]) : 8;
        int nSeeds = args.length > 1 ? Integer.parseInt(args[1]) : 10;

        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.list(Path.of("docs", "data", "traces"))) {
            s.filter(x -> x.toString().endsWith(".lytr")).sorted().limit(nTraces).forEach(files::add);
        }

        List<Float> vals = new ArrayList<>();
        int[] buckets = new int[10];
        int edgeFlag = 0, total = 0;

        for (Path f : files) {
            Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(f));
            int shakeEnd = (int) (tr.getShakeEndUs() / 1e6f / p.getSolver().getDt());
            Vec3 up = upOf(new CapturedMotion(tr, p).at(Math.min(shakeEnd + 2000, 100000)).getF());
            for (int i = 0; i < nSeeds; i++) {
                long seed = 0x9E3779B97F4A7C15L * (i + 1) + f.getFileName().toString().hashCode();
                SessionState st = RandomInitial.INSTANCE.sample(seed, p);
                ThrowResult r = Engine.INSTANCE.simulate(tr, st, p, seed);
                total++;
                if ((r.getBranches() & 4) != 0) edgeFlag++;
                for (Coin c : r.getFinalState().getCoins()) {
                    float a = Math.abs(dot(axisOf(c), up));
                    vals.add(a);
                    buckets[Math.min(9, (int) (a * 10f))]++;
                }
            }
        }

        vals.sort(null);
        int n = vals.size();
        System.out.println();
        System.out.println("=== 末态朝向（对真实竖直 up = −f/|f|）===");
        System.out.printf(" %d 投 %d 枚币，EDGE 分支 %d 投%n", total, n, edgeFlag);
        System.out.printf(" |轴·up| 中位 %.3f   5 分位 %.3f   最小 %.4f   最大 %.4f%n%n",
                vals.get(n / 2), vals.get((int) (n * 0.05)), vals.get(0), vals.get(n - 1));
        String[] labels = { "0.0–0.1 立着", "0.1–0.2", "0.2–0.3", "0.3–0.4", "0.4–0.5",
                "0.5–0.6", "0.6–0.7", "0.7–0.8", "0.8–0.9", "0.9–1.0 平躺" };
        for (int i = 0; i < 10; i++) {
            System.out.printf("   %-14s %4d  (%5.1f%%)%n", labels[i], buckets[i], 100.0 * buckets[i] / n);
        }
        long standing = 0;
        for (float v : vals) if (v < 0.1f) standing++;
        System.out.printf("%n立着（< 0.1，即距竖直 > 84°）= %d / %d (%.1f%%)%n", standing, n, 100.0 * standing / n);
    }

    private static Vec3 upOf(Vec3 f) {
        double m = Math.sqrt(f.getX() * f.getX() + f.getY() * f.getY() + f.getZ() * f.getZ());
        return new Vec3((float) (-f.getX() / m), (float) (-f.getY() / m), (float) (-f.getZ() / m));
    }

    /** rotate(q, e_z) = (2(qxqz+qyqw), 2(qyqz−qxqw), 1−2(qx²+qy²))。 */
    private static Vec3 axisOf(Coin c) {
        Quat q = c.getQ();
        float x = q.getX(), y = q.getY(), z = q.getZ(), w = q.getW();
        return new Vec3(2f * (x * z + y * w), 2f * (y * z - x * w), 1f - 2f * (x * x + y * y));
    }

    private static float dot(Vec3 a, Vec3 b) {
        return a.getX() * b.getX() + a.getY() * b.getY() + a.getZ() * b.getZ();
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
