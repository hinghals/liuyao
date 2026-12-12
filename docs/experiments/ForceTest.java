import com.liuyao.demo.physics.Engine;
import com.liuyao.demo.physics.Params;
import com.liuyao.demo.physics.RandomInitial;
import com.liuyao.demo.physics.SessionState;
import com.liuyao.demo.physics.ThrowResult;
import com.liuyao.demo.trace.SensorStream;
import com.liuyao.demo.trace.Trace;
import com.liuyao.demo.trace.TraceCodec;

import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * 力 — 卦 的传递系数：加一个恒定的横向偏置力 ε·g，结果分布移动多少？
 *
 * 这是"意念作为一种力"的直接检验：如果 ε 小到某个量级就完全无效，
 * 那任何力型耦合都必须超过那个量级。
 *
 * 同时给出放大器设计里的 |∂g/∂ε| —— 力学耦合强度。
 */
public final class ForceTest {

    private static final int WIN = 160;
    private static final float G = 9.80665f;
    private static Params params;

    public static void main(String[] args) throws Exception {
        params = defaultParams();
        Path root = Path.of(args.length > 0 ? args[0]
                : System.getProperty("user.home") + "\\liuyao-data");
        Path traces = root.resolve("traces");

        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.list(traces)) {
            s.filter(x -> x.toString().endsWith(".lytr")).sorted().forEach(files::add);
        }
        if (files.isEmpty()) { System.out.println("没找到轨迹"); return; }

        System.out.printf("%n=== 力 -> 卦 传递系数 · %d 条轨迹 · 缩放 s=0.60 ===%n", files.size());
        System.out.println("每个样本 150 投。ε 是加在 f 上的横向恒定偏置（单位 g）");
        System.out.println();
        System.out.println("   eps(g) | 6/7/8/9          | 阳比   | 相对 eps=0");
        System.out.println("----------+------------------+--------+-----------");

        float[] eps = {0f, 0.002f, 0.01f, 0.05f, 0.2f, 0.5f};
        double base = Double.NaN;
        for (float e : eps) {
            int[] c = new int[4];
            int n = 0;
            for (Path f : files) {
                Trace tr = scale(TraceCodec.INSTANCE.decode(Files.readAllBytes(f)), 0.60f, e);
                long seed = f.getFileName().toString().hashCode() * 2654435761L + n;
                SessionState st = RandomInitial.INSTANCE.sample(seed, params);
                ThrowResult r = Engine.INSTANCE.simulate(tr, st, params, seed);
                c[r.getOutcome() - 6]++;
                n++;
            }
            double yang = (c[1] + c[3]) / (double) n;
            if (Double.isNaN(base)) base = yang;
            System.out.printf("  %7.3f | %4d %4d %4d %4d | %.3f  | %+.3f%n",
                    e, c[0], c[1], c[2], c[3], yang, yang - base);
        }
    }

    private static Trace scale(Trace tr, float s, float epsG) {
        return new Trace(tr.getT0Ns(), tr.getShakeEndUs(), tr.getFlags(),
                scaleA(tr.getAccel(), s, epsG), scaleG(tr.getGyro(), s));
    }

    /** 缩动态分量；同时给 x 轴加一个恒定偏置（等价于把重力方向斜一个角）。 */
    private static SensorStream scaleA(SensorStream st, float s, float epsG) {
        int n = st.getSize();
        float[] out = new float[n * 3];
        float[] xyz = st.getXyz();
        double[] acc = new double[3];
        for (int i = 0; i < n; i++) {
            for (int k = 0; k < 3; k++) acc[k] += xyz[i * 3 + k];
            if (i >= WIN) for (int k = 0; k < 3; k++) acc[k] -= xyz[(i - WIN) * 3 + k];
            int len = Math.min(i + 1, WIN);
            for (int k = 0; k < 3; k++) {
                float lp = (float) (acc[k] / len);
                float v = xyz[i * 3 + k];
                out[i * 3 + k] = lp + s * (v - lp);
            }
            out[i * 3] += epsG * G;   // 恒定横向力
        }
        return new SensorStream(st.getTUs().clone(), out);
    }

    private static SensorStream scaleG(SensorStream st, float s) {
        float[] out = new float[st.getXyz().length];
        for (int i = 0; i < out.length; i++) out[i] = st.getXyz()[i] * s;
        return new SensorStream(st.getTUs().clone(), out);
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
