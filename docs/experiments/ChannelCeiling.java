import com.liuyao.demo.physics.Coin;
import com.liuyao.demo.physics.Engine;
import com.liuyao.demo.physics.Params;
import com.liuyao.demo.physics.RandomInitial;
import com.liuyao.demo.physics.Quat;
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
 * 通道天花板：如果「安」阶段能把铜钱翻面，结果会被改变多少？
 *
 * 把录制到的每条真实摇动跑两遍，只改**初态朝向**（全简朝上 vs 全繁朝上），
 * 其余（位置、轨迹）完全一致。两个分布的差，就是「握持 -> 朝向」这条通道的上界。
 *
 * 这个数决定值不值得改接触几何去做「临界静止态」。
 */
public final class ChannelCeiling {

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

        int[] cJian = new int[4];
        int[] cFan = new int[4];
        int n = 0;
        for (Path f : files) {
            Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(f));
            long seed = f.getFileName().toString().hashCode() * 2654435761L + n;
            cJian[run(tr, seed, true) - 6]++;
            cFan[run(tr, seed, false) - 6]++;
            n++;
        }

        System.out.println();
        System.out.printf("=== 通道天花板 · %d 条真实轨迹 ===%n", n);
        System.out.println("初态朝向 | 6/7/8/9             | 阳比");
        System.out.println("---------+---------------------+------");
        report("全简朝上", cJian, n);
        report("全繁朝上", cFan, n);
        double y1 = (cJian[1] + cJian[3]) / (double) n;
        double y2 = (cFan[1] + cFan[3]) / (double) n;
        System.out.printf("%n阳比差 = %+.3f   （握持 -> 朝向 这条通道的上界）%n", y2 - y1);
        System.out.printf("两分布总变差 = %.3f%n", tv(cJian, cFan, n));
    }

    private static void report(String name, int[] c, int n) {
        double yang = (c[1] + c[3]) / (double) n;
        System.out.printf("%-8s | %4d %4d %4d %4d | %.3f%n", name, c[0], c[1], c[2], c[3], yang);
    }

    private static double tv(int[] a, int[] b, int n) {
        double s = 0;
        for (int i = 0; i < 4; i++) s += Math.abs(a[i] - b[i]);
        return s / (2.0 * n);
    }

    /** jian=true 全简朝上（体 +z 向上）；false 全繁朝上（绕 x 转 180 deg）。 */
    private static int run(Trace tr, long seed, boolean jian) {
        SessionState st = RandomInitial.INSTANCE.sample(seed, params);
        Quat q = jian ? new Quat(1f, 0f, 0f, 0f) : new Quat(0f, 1f, 0f, 0f);
        for (Coin c : st.getCoins()) {
            c.setQ(q);
        }
        ThrowResult r = Engine.INSTANCE.simulate(tr, st, params, 0L);
        return r.getOutcome();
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
