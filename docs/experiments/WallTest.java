import com.liuyao.demo.physics.Coin;
import com.liuyao.demo.physics.Params;
import com.liuyao.demo.physics.Quat;
import com.liuyao.demo.physics.RandomInitial;
import com.liuyao.demo.physics.SessionState;
import com.liuyao.demo.physics.Stepper;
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
 * 铜钱 vs 容器：墙接触准不准。
 *
 * 两条判据：
 *   ① **穿模深度**——每一步每枚币对六个面算支撑点的有符号距离，看会不会陷进去
 *   ② **币有没有真的碰到墙**——不然①是空的
 */
public final class WallTest {

    private static Params p;

    public static void main(String[] args) throws Exception {
        p = defaultParams();
        int nTraces = args.length > 0 ? Integer.parseInt(args[0]) : 4;
        int maxSteps = args.length > 1 ? Integer.parseInt(args[1]) : 3000;

        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.list(Path.of("docs", "data", "traces"))) {
            s.filter(x -> x.toString().endsWith(".lytr")).sorted().limit(nTraces).forEach(files::add);
        }

        Vec3[] nn = {
                new Vec3(0, 0, 1), new Vec3(0, 0, -1),
                new Vec3(1, 0, 0), new Vec3(-1, 0, 0),
                new Vec3(0, 1, 0), new Vec3(0, -1, 0),
        };
        float[] dd = {
                0f, -p.getGeometry().getLz(), 0f,
                -p.getGeometry().getLx(), 0f, -p.getGeometry().getLy(),
        };

        double minGap = 1e9;
        double worst = 0;
        long samples = 0, withinMargin = 0, penetrating = 0;
        String worstCase = "";

        for (Path f : files) {
            Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(f));
            long seed = f.getFileName().toString().hashCode();
            SessionState st = RandomInitial.INSTANCE.sample(seed, p);
            Stepper stepper = new Stepper(p, new Vec3(0f, 0f, 0f), st);

            for (int k = 0; k < maxSteps; k++) {
                stepper.step();
                for (Coin c : st.getCoins()) {
                    for (int i = 0; i < 6; i++) {
                        Vec3 dir = new Vec3(-nn[i].getX(), -nn[i].getY(), -nn[i].getZ());
                        Vec3 sup = support(c, dir);
                        float gap = nn[i].getX() * sup.getX() + nn[i].getY() * sup.getY()
                                + nn[i].getZ() * sup.getZ() - dd[i];
                        samples++;
                        if (gap < minGap) minGap = gap;
                        if (gap < p.getSolver().getMargin()) withinMargin++;
                        if (gap < -p.getSolver().getSlop()) penetrating++;
                        if (gap < worst) {
                            worst = gap;
                            worstCase = f.getFileName() + " 步 " + k + " 面 " + i;
                        }
                    }
                }
            }

            // 末态：每枚币离它最近的那个面的间隙（判断是"贴地"还是"悬着"）
            StringBuilder sb = new StringBuilder();
            for (int ci = 0; ci < st.getCoins().size(); ci++) {
                Coin c = st.getCoins().get(ci);
                float g = 1e9f;
                for (int i = 0; i < 6; i++) {
                    Vec3 dir = new Vec3(-nn[i].getX(), -nn[i].getY(), -nn[i].getZ());
                    Vec3 sup = support(c, dir);
                    float gap = nn[i].getX() * sup.getX() + nn[i].getY() * sup.getY()
                            + nn[i].getZ() * sup.getZ() - dd[i];
                    if (gap < g) g = gap;
                }
                sb.append(String.format("  币%d 末态最小间隙 %.4f mm  (z=%.3f mm)%n",
                        ci, g * 1000, c.getP().getZ() * 1000));
            }
            System.out.print(sb);
        }

        System.out.println();
        System.out.printf("=== 铜钱 vs 容器 · %d 条轨迹 × %d 步 ===%n%n", files.size(), maxSteps);
        System.out.printf("margin = %.2f mm   slop = %.3f mm%n%n",
                p.getSolver().getMargin() * 1000, p.getSolver().getSlop() * 1000);
        System.out.printf("样本 %d%n", samples);
        System.out.printf("  接近过墙（gap < margin）：%d  (%.3f%%)%n",
                withinMargin, 100.0 * withinMargin / samples);
        System.out.printf("  超过 slop 的真穿透       ：%d  (%.4f%%)%n",
                penetrating, 100.0 * penetrating / samples);
        System.out.printf("  全局最小间隙 = %.4f mm%n", minGap * 1000);
        System.out.printf("  最深穿透     = %.4f mm   %s%n", -worst * 1000, worstCase);
        System.out.println();
        System.out.println(withinMargin == 0
                ? "✘ 币从未接近墙 —— 本次测试是空的，不能作为证据"
                : (-worst <= p.getSolver().getSlop() * 1.5
                        ? "✔ 币确实撞过墙，且没有超过 slop 的穿透"
                        : "✘ 明显穿模"));
    }

    /** 复刻 ContactGenerator.support：圆柱沿 dirWorld 的支撑点。 */
    private static Vec3 support(Coin c, Vec3 dirWorld) {
        float r = p.getGeometry().getR(), h = p.getGeometry().getH();
        Vec3 u = rotateInv(c.getQ(), dirWorld);
        float uxy = (float) Math.sqrt(u.getX() * u.getX() + u.getY() * u.getY());
        float z;
        if (Math.abs(u.getZ()) < 1e-4f) z = 0f;
        else z = u.getZ() >= 0f ? 0.5f * h : -0.5f * h;
        Vec3 local = uxy > 1e-6f
                ? new Vec3(r * u.getX() / uxy, r * u.getY() / uxy, z)
                : new Vec3(0f, 0f, z);
        Vec3 w = rotate(c.getQ(), local);
        return new Vec3(c.getP().getX() + w.getX(), c.getP().getY() + w.getY(), c.getP().getZ() + w.getZ());
    }

    private static Vec3 rotate(Quat q, Vec3 v) {
        float ux = q.getX(), uy = q.getY(), uz = q.getZ(), w = q.getW();
        float tx = 2f * (uy * v.getZ() - uz * v.getY());
        float ty = 2f * (uz * v.getX() - ux * v.getZ());
        float tz = 2f * (ux * v.getY() - uy * v.getX());
        return new Vec3(
                v.getX() + tx * w + (uy * tz - uz * ty),
                v.getY() + ty * w + (uz * tx - ux * tz),
                v.getZ() + tz * w + (ux * ty - uy * tx));
    }

    private static Vec3 rotateInv(Quat q, Vec3 v) {
        return rotate(new Quat(q.getW(), -q.getX(), -q.getY(), -q.getZ()), v);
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
