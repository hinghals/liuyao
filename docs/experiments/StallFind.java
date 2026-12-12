import com.liuyao.demo.physics.CapturedMotion;
import com.liuyao.demo.physics.Coin;
import com.liuyao.demo.physics.Params;
import com.liuyao.demo.physics.Quat;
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
 * 找一投"停不下来"的，把它的每个量连同**总机械能**一起打出来。
 *
 * 分岔判据：
 *   E 恒定  ⟹ 无阻尼极限环，物理缺耗散
 *   E 增长  ⟹ 求解器注入能量
 */
public final class StallFind {

    private static Params p;
    private static final float G = 9.80665f;

    public static void main(String[] args) throws Exception {
        p = defaultParams();
        int maxPost = args.length > 0 ? Integer.parseInt(args[0]) : 50000;

        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.list(Path.of("docs", "data", "traces"))) {
            s.filter(x -> x.toString().endsWith(".lytr")).sorted().limit(12).forEach(files::add);
        }

        for (Path f : files) {
            Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(f));
            int shakeEnd = (int) (tr.getShakeEndUs() / 1e6f / p.getSolver().getDt());
            for (int i = 0; i < 8; i++) {
                long seed = 0x9E3779B97F4A7C15L * (i + 1) + f.getFileName().toString().hashCode();
                SessionState st = RandomInitial.INSTANCE.sample(seed, p);
                Stepper stepper = new Stepper(p, new CapturedMotion(tr, p), st);

                int hold = 0;
                boolean stalled = true;
                StringBuilder log = new StringBuilder();
                int nextPrint = 2000;

                for (int k = 0; k < shakeEnd + maxPost; k++) {
                    stepper.step();
                    if (k < shakeEnd) continue;
                    boolean slow = true;
                    for (Coin c : st.getCoins()) {
                        if (vel(c) >= p.getSettle().getEpsV() || spin(c) >= p.getSettle().getEpsW()) slow = false;
                    }
                    hold = slow ? hold + 1 : 0;
                    if (hold >= p.getSettle().getSettleSteps()) { stalled = false; break; }
                    int post = k - shakeEnd;
                    if (post >= nextPrint && post <= maxPost) {
                        log.append(String.format("    t=%5.1fs  E=%8.4fmJ  ", post / 2048.0, energy(st)));
                        for (int ci = 0; ci < 3; ci++) {
                            Coin c = st.getCoins().get(ci);
                            log.append(String.format("[v=%.4f w=%.4f z=%5.2f] ", vel(c), spin(c), c.getP().getZ() * 1000));
                        }
                        log.append('\n');
                        nextPrint += 8000;
                    }
                }
                if (stalled) {
                    System.out.printf("%n%s  seed#%d  摇 %d 步后 %d 步仍未停%n",
                            f.getFileName(), i, shakeEnd, maxPost);
                    System.out.print(log);
                    return;
                }
            }
        }
        System.out.println("没有找到卡住的样本");
    }

    private static double energy(SessionState st) {
        double m = p.getGeometry().getM();
        double r = p.getGeometry().getR(), h = p.getGeometry().getH();
        double ixx = m * (3 * r * r + h * h) / 12.0, izz = m * r * r / 2.0;
        double e = 0;
        for (Coin c : st.getCoins()) {
            double vx = c.getVx(), vy = c.getVy(), vz = c.getVz();
            double wx = c.getWx(), wy = c.getWy(), wz = c.getWz();
            e += 0.5 * m * (vx * vx + vy * vy + vz * vz) + m * G * c.getP().getZ();
            // 粗略：把 ω 当成体坐标（量级判断够用）
            e += 0.5 * (ixx * wx * wx + ixx * wy * wy + izz * wz * wz);
        }
        return e * 1000;
    }

    private static float vel(Coin c) {
        return (float) Math.sqrt(c.getVx() * c.getVx() + c.getVy() * c.getVy() + c.getVz() * c.getVz());
    }

    private static float spin(Coin c) {
        return (float) Math.sqrt(c.getWx() * c.getWx() + c.getWy() * c.getWy() + c.getWz() * c.getWz());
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
