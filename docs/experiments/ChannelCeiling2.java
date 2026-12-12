import com.liuyao.demo.physics.Coin;
import com.liuyao.demo.physics.Engine;
import com.liuyao.demo.physics.Params;
import com.liuyao.demo.physics.Quat;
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
 * 通道天花板随**摇动幅度**的变化。
 *
 * 把每条真实轨迹按 s 缩小（只缩动态分量，不动重力），然后跑两遍：
 * 三枚铜钱初态全简朝上 vs 全繁朝上。两个分布的总变差就是
 * 「握持 -> 朝向 -> 卦」这条通道在该幅度下的上界。
 *
 * EXP-001 只在 s=1 测过（TVD=0.073）。低能量下初态应当更重要。
 */
public final class ChannelCeiling2 {

    private static final int WIN = 160;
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
        if (files.isEmpty()) {
            System.out.println("没找到轨迹：" + traces);
            return;
        }

        System.out.printf("%n=== 通道天花板 vs 幅度 · %d 条真实轨迹 ===%n", files.size());
        System.out.println("缩放s | 全简阳比 | 全繁阳比 | 差      | TVD");
        System.out.println("------+----------+----------+---------+------");

        float[] scales = {1.00f, 0.85f, 0.70f, 0.55f, 0.45f, 0.35f, 0.25f};
        for (float sc : scales) {
            int[] cj = new int[4];
            int[] cf = new int[4];
            int n = 0;
            for (Path f : files) {
                Trace tr = scale(TraceCodec.INSTANCE.decode(Files.readAllBytes(f)), sc);
                long seed = f.getFileName().toString().hashCode() * 2654435761L + n;
                cj[run(tr, seed, true) - 6]++;
                cf[run(tr, seed, false) - 6]++;
                n++;
            }
            double y1 = (cj[1] + cj[3]) / (double) n;
            double y2 = (cf[1] + cf[3]) / (double) n;
            System.out.printf("%5.2f | %8.3f | %8.3f | %+7.3f | %.3f%n", sc, y1, y2, y2 - y1, tv(cj, cf, n));
        }
    }

    private static double tv(int[] a, int[] b, int n) {
        double s = 0;
        for (int i = 0; i < 4; i++) s += Math.abs(a[i] - b[i]);
        return s / (2.0 * n);
    }

    private static int run(Trace tr, long seed, boolean jian) {
        SessionState st = RandomInitial.INSTANCE.sample(seed, params);
        Quat q = jian ? new Quat(1f, 0f, 0f, 0f) : new Quat(0f, 1f, 0f, 0f);
        for (Coin c : st.getCoins()) c.setQ(q);
        ThrowResult r = Engine.INSTANCE.simulate(tr, st, params, 0L);
        return r.getOutcome();
    }

    private static Trace scale(Trace tr, float s) {
        return new Trace(tr.getT0Ns(), tr.getShakeEndUs(), tr.getFlags(),
                scaleA(tr.getAccel(), s), scaleG(tr.getGyro(), s));
    }

    private static SensorStream scaleA(SensorStream st, float s) {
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
