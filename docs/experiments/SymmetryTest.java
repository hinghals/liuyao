import com.liuyao.demo.physics.Coin;
import com.liuyao.demo.physics.Engine;
import com.liuyao.demo.physics.Params;
import com.liuyao.demo.physics.Quat;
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
 * 对称性检验：把初态绕一条水平直径转 π，结果是否**逐位翻转**？
 *
 * 这是整个模型"边际恒为 ½"的唯一支柱。定理要求
 *
 *     F(S·x, u) = S·F(x, u)      且      J(S·x) = ¬J(x)
 *
 * 所以对任意初态和任意轨迹，都必须有 `flip(y(S·x₀)) == y(x₀)`。
 * 只要有一条违反，对称性就在实现里被破坏了，而"精确 1:3:3:1"就退化成"近似"。
 *
 * 同时测两个轴（x 和 y）：盒子是立方体，两个方向应当同样成立。
 * 若一个成立一个不成立，说明有轴向依赖的不对称——那是真正的缺陷。
 */
public final class SymmetryTest {

    private static Params params;

    public static void main(String[] args) throws Exception {
        params = defaultParams();
        Path traces = Path.of(args.length > 0 ? args[0]
                : System.getProperty("user.home") + "\\liuyao-data").resolve("traces");
        int limit = args.length > 1 ? Integer.parseInt(args[1]) : 150;

        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.list(traces)) {
            s.filter(x -> x.toString().endsWith(".lytr")).sorted().limit(limit).forEach(files::add);
        }
        if (files.isEmpty()) { System.out.println("没找到轨迹：" + traces); return; }

        System.out.printf("%n=== 对称性检验 · %d 条真实轨迹 ===%n", files.size());
        System.out.println("对每条轨迹：用同一个种子跑原始态与 S·态，检查结果是否恰好互补");
        System.out.println();

        // S = 绕体/容器 x 轴转 π；T = 绕 y 轴转 π
        float[][] axes = { {1, 0}, {0, 1} };
        String[] names = { "S (绕 x 轴 π)", "T (绕 y 轴 π)" };

        for (int a = 0; a < axes.length; a++) {
            int total = 0, viol = 0, edge = 0;
            List<String> bad = new ArrayList<>();
            for (Path f : files) {
                Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(f));
                long seed = f.getFileName().toString().hashCode();

                SessionState s0 = RandomInitial.INSTANCE.sample(seed, params);
                int y0 = Engine.INSTANCE.simulate(tr, s0, params, seed).getOutcome();

                SessionState s1 = RandomInitial.INSTANCE.sample(seed, params);
                for (Coin c : s1.getCoins()) {
                    c.setQ(mirror(c.getQ(), axes[a][0] > 0));
                }
                int y1 = Engine.INSTANCE.simulate(tr, s1, params, seed).getOutcome();

                total++;
                if (y1 != flip(y0)) {
                    viol++;
                    if (bad.size() < 5) bad.add(f.getFileName() + " y=" + y0 + " flipped→" + y1 + " 期望 " + flip(y0));
                }
            }
            System.out.printf("%s%n", names[a]);
            System.out.printf("  样本 %d   违反 %d   (%.2f%%)%n", total, viol, 100.0 * viol / total);
            for (String b : bad) System.out.println("    " + b);
            System.out.println();
        }
    }

    /** 6↔9，7↔8：绕水平直径转 π 把每一爻翻成它的对偶。 */
    private static int flip(int y) {
        return switch (y) {
            case 6 -> 9;
            case 9 -> 6;
            case 7 -> 8;
            case 8 -> 7;
            default -> -1;
        };
    }

    /**
     * **必须右乘**（体坐标系里转），不是左乘。
     *
     * 标签是挂在**体轴**上的：`d = (R e_z)·û`。要让它翻号，需要 `R e_z → −R e_z`，
     * 即 `R → R·S_body`。若用 `S⊗R`（容器系里转），体轴变成 `(a,−b,−c)`，那**不是**反向——
     * 这一条搞错会让检验率变成 ~2/3，看起来像"对称性坏了"，其实是测错了变换。
     *
     * S_body = 绕体 x 轴 π = (0,1,0,0) ⟹ q⊗S = (−qx, qw, qz, −qy)
     * T_body = 绕体 y 轴 π = (0,0,1,0) ⟹ q⊗T = (−qy, −qz, qw, qx)
     */
    private static Quat mirror(Quat q, boolean aboutX) {
        float w = q.getW(), x = q.getX(), y = q.getY(), z = q.getZ();
        return aboutX
                ? new Quat(-x, w, z, -y)
                : new Quat(-y, -z, w, x);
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
