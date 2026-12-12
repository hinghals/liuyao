import com.liuyao.demo.physics.CapturedMotion;
import com.liuyao.demo.physics.Params;
import com.liuyao.demo.physics.RandomInitial;
import com.liuyao.demo.physics.SessionState;
import com.liuyao.demo.physics.Stepper;
import com.liuyao.demo.trace.Trace;
import com.liuyao.demo.trace.TraceCodec;

import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * 三枚币到底撞了几次？
 *
 * 之前我把 `φ ≈ 0`（三币面朝哪边不相关）读成了"币几乎不碰"——
 * **那是两回事**：碰撞传递动量，不必然让两枚币同面。
 * 所以碰撞频率必须直接数，不能从 φ 推。
 *
 * 数的是 `ContactGenerator.coinContacts`：每生成一个币币接触 +1（每步每对最多 1）。
 */
public final class CollisionRate {

    private static Params p;

    public static void main(String[] args) throws Exception {
        p = defaultParams();
        int nTraces = args.length > 0 ? Integer.parseInt(args[0]) : 8;

        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.list(Path.of("docs", "data", "traces"))) {
            s.filter(x -> x.toString().endsWith(".lytr")).sorted().limit(nTraces).forEach(files::add);
        }

        Vec3Holder acc = new Vec3Holder();
        for (Path f : files) {
            Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(f));
            long seed = f.getFileName().toString().hashCode();
            SessionState st = RandomInitial.INSTANCE.sample(seed, p);
            Stepper stepper = new Stepper(p, new CapturedMotion(tr, p), st);

            int steps = 0;
            int shakeEnd = (int) (tr.getShakeEndUs() / 1e6f / p.getSolver().getDt());
            for (int k = 0; k < 20000; k++) {
                stepper.step();
                steps++;
                if (k > shakeEnd && st.getCoins().stream().allMatch(c ->
                        Math.sqrt(c.getVx() * c.getVx() + c.getVy() * c.getVy() + c.getVz() * c.getVz()) < 0.01f
                        && Math.sqrt(c.getWx() * c.getWx() + c.getWy() * c.getWy() + c.getWz() * c.getWz()) < 0.5f)
                        && k > shakeEnd + 32) {
                    break;
                }
            }
            long cc = stepper.getCoinContacts();
            acc.add(steps, cc, shakeEnd);
            System.out.printf("  %s  步数 %5d（摇 %5d）  币币接触 %6d  (%.2f 次/步)%n",
                    f.getFileName(), steps, shakeEnd, cc, (double) cc / steps);
        }

        System.out.println();
        System.out.printf("合计 %d 条轨迹%n", files.size());
        System.out.printf("  平均步数 %.0f   平均币币接触 %.0f   平均 %.3f 次/步%n",
                (double) acc.steps / files.size(), (double) acc.cc / files.size(),
                (double) acc.cc / acc.steps);
        System.out.println();
        System.out.println("判读：");
        System.out.println("  ≥ 0.3 次/步  ⟹ 每 3 步就有一对币接触，碰撞很频繁");
        System.out.println("  ≈ 0.05 次/步 ⟹ 每 20 步一次，偏稀疏");
        System.out.println("  每步有 3 对币可撞，所以上限是 3.0");
    }

    private static final class Vec3Holder {
        long steps, cc;
        void add(long s, long c, long shake) { steps += s; cc += c; }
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
