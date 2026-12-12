import com.liuyao.demo.physics.Engine;
import com.liuyao.demo.physics.Params;
import com.liuyao.demo.physics.RandomInitial;
import com.liuyao.demo.physics.SessionState;
import com.liuyao.demo.trace.Trace;
import com.liuyao.demo.trace.TraceCodec;

import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * 三枚铜钱的**爻内相关**：胶囊近似会不会把互撞耦合弄没了？
 *
 * 对称性保证单爻边际 ½，但**不保证三枚独立**——独立性来自"三枚真的会撞"。
 * 如果币币按半径 11 mm 的球处理（StackTest 已证），碰撞会大幅变少，
 * 三枚会接近独立。
 *
 * 测：2×2×2 八格计数 + 两两 φ 系数 + 卡方。
 */
public final class CoinCorr {

    private static Params params;

    public static void main(String[] args) throws Exception {
        params = defaultParams();
        int nTraces = args.length > 0 ? Integer.parseInt(args[0]) : 10;
        int nSeeds = args.length > 1 ? Integer.parseInt(args[1]) : 300;

        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.list(Path.of("docs", "data", "traces"))) {
            s.filter(x -> x.toString().endsWith(".lytr")).sorted().limit(nTraces).forEach(files::add);
        }

        int[][] t = new int[8][1];   // 八格，bit 位 = 三枚币的 ±1
        long n = 0;
        for (Path f : files) {
            Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(f));
            for (int i = 0; i < nSeeds; i++) {
                long seed = 0x5DEECE66DL * (i + 1) + f.getFileName().toString().hashCode();
                SessionState st = RandomInitial.INSTANCE.sample(seed, params);
                List<Integer> faces = Engine.INSTANCE.simulate(tr, st, params, seed).getFaces();
                int k = 0;
                for (int c = 0; c < 3; c++) if (faces.get(c) > 0) k |= 1 << c;
                t[k][0]++;
                n++;
            }
        }

        System.out.printf("%n=== 爻内三币的 2×2×2 表 · %d 投 ===%n%n", n);
        String[] names = { "---", "--+", "-+-", "-++", "+--", "+-+", "++-", "+++" };
        for (int k = 0; k < 8; k++) {
            System.out.printf("  %s : %5d   (%.4f)   期望 %.1f%n",
                    names[k], t[k][0], t[k][0] / (double) n, n / 8.0);
        }

        // 独立时每格 n/8
        double chi = 0;
        for (int k = 0; k < 8; k++) {
            double e = n / 8.0;
            chi += (t[k][0] - e) * (t[k][0] - e) / e;
        }
        System.out.printf("%n联合独立 χ² = %.2f  (df=7, 临界 14.07)  %s%n",
                chi, chi > 14.07 ? "← 显著相关" : "← 不显著");

        // 两两 φ
        int[][] pair = { { 0, 1 }, { 0, 2 }, { 1, 2 } };
        for (int[] pr : pair) {
            int a = pr[0], b = pr[1];
            int n11 = 0, n10 = 0, n01 = 0, n00 = 0;
            for (int k = 0; k < 8; k++) {
                int va = (k >> a) & 1, vb = (k >> b) & 1;
                if (va == 1 && vb == 1) n11 += t[k][0];
                else if (va == 1) n10 += t[k][0];
                else if (vb == 1) n01 += t[k][0];
                else n00 += t[k][0];
            }
            double phi = (n11 * (double) n00 - n10 * (double) n01)
                    / Math.sqrt((double) (n11 + n10) * (n01 + n00) * (n11 + n01) * (n10 + n00));
            System.out.printf("  币%d-币%d  φ = %+.4f   (se ≈ %.4f)%n", a, b, phi, 1.0 / Math.sqrt(n));
        }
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
