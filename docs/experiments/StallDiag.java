import com.liuyao.demo.physics.CapturedMotion;
import com.liuyao.demo.physics.Coin;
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
 * 卡住的那一投，币到底在动什么。
 *
 * 停止条件：全部币 |v| < epsV 且 |ω| < epsW 连续 settleSteps 步。
 * 这里把这个条件拆开逐项打印，看是哪一项一直过不去。
 */
public final class StallDiag {

    private static Params p;

    public static void main(String[] args) throws Exception {
        p = defaultParams();
        int maxSteps = args.length > 0 ? Integer.parseInt(args[0]) : 60000;

        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.list(Path.of("docs", "data", "traces"))) {
            s.filter(x -> x.toString().endsWith(".lytr")).sorted().limit(4).forEach(files::add);
        }

        for (Path f : files) {
            Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(f));
            for (int i = 0; i < 8; i++) {
                long seed = 0x9E3779B97F4A7C15L * (i + 1) + f.getFileName().toString().hashCode();
                SessionState st = RandomInitial.INSTANCE.sample(seed, p);
                Stepper stepper = new Stepper(p, new CapturedMotion(tr, p), st);
                int shakeEnd = (int) (tr.getShakeEndUs() / 1e6f / p.getSolver().getDt());

                int hold = 0, settledAt = -1;
                StringBuilder log = new StringBuilder();
                int nextPrint = shakeEnd + 2000;

                for (int k = 0; k < maxSteps; k++) {
                    stepper.step();
                    if (k < shakeEnd) continue;
                    boolean allSlow = true;
                    for (Coin c : st.getCoins()) {
                        if (vel(c) >= p.getSettle().getEpsV() || spin(c) >= p.getSettle().getEpsW()) allSlow = false;
                    }
                    hold = allSlow ? hold + 1 : 0;
                    if (hold >= p.getSettle().getSettleSteps() && settledAt < 0) { settledAt = k; break; }
                    if (k >= nextPrint && settledAt < 0) {
                        log.append("    k=").append(k).append("  ");
                        for (int ci = 0; ci < 3; ci++) {
                            Coin c = st.getCoins().get(ci);
                            log.append(String.format("[v=%.4f w=%.4f z=%.1f] ", vel(c), spin(c), c.getP().getZ() * 1000));
                        }
                        log.append('\n');
                        nextPrint += 5000;
                    }
                }
                if (settledAt < 0) {
                    System.out.printf("%s  seed#%d  未停（%d 步 = %.1f s）%n",
                            f.getFileName(), i, maxSteps, maxSteps / 2048.0);
                    System.out.print(log);
                    System.out.println();
                    System.out.println("    阈值: epsV = " + p.getSettle().getEpsV()
                            + " m/s,  epsW = " + p.getSettle().getEpsW() + " rad/s");
                    return;
                }
            }
        }
        System.out.println("这批里没有卡住的（都在 " + maxSteps + " 步内停了）");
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
