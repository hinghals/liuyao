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
 * 末态接触：币是**贴着墙停的**，还是**悬着**？
 *
 * 只有完整引擎（`Engine.simulate` 带真实轨迹）才有意义——
 * `Stepper(f)` 吃的是恒定比力，用它测墙接触等于什么都没测。
 */
public final class FinalGap {

    private static Params p;

    public static void main(String[] args) throws Exception {
        p = defaultParams();
        int nTraces = args.length > 0 ? Integer.parseInt(args[0]) : 40;

        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.list(Path.of("docs", "data", "traces"))) {
            s.filter(x -> x.toString().endsWith(".lytr")).sorted().limit(nTraces).forEach(files::add);
        }

        Vec3[] nn = { new Vec3(0, 0, 1), new Vec3(0, 0, -1), new Vec3(1, 0, 0),
                new Vec3(-1, 0, 0), new Vec3(0, 1, 0), new Vec3(0, -1, 0) };
        float[] dd = { 0f, -p.getGeometry().getLz(), 0f, -p.getGeometry().getLx(), 0f, -p.getGeometry().getLy() };

        List<Float> gaps = new ArrayList<>();
        float worstGap = 1e9f; String worstDesc = ""; int worstPlane = -1;
        int flat = 0, edge = 0;

        for (Path f : files) {
            Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(f));
            long seed = f.getFileName().toString().hashCode();
            SessionState st = RandomInitial.INSTANCE.sample(seed, p);
            ThrowResult r = Engine.INSTANCE.simulate(tr, st, p, seed);
            for (Coin c : r.getFinalState().getCoins()) {
                float g = 1e9f;
                for (int i = 0; i < 6; i++) {
                    Vec3 dir = new Vec3(-nn[i].getX(), -nn[i].getY(), -nn[i].getZ());
                    Vec3 sup = support(c, dir);
                    float gap = nn[i].getX() * sup.getX() + nn[i].getY() * sup.getY()
                            + nn[i].getZ() * sup.getZ() - dd[i];
                    if (gap < g) { g = gap; worstPlane = i; }
                }
                gaps.add(g);
                float az = Math.abs(1f - 2f * (c.getQ().getX() * c.getQ().getX()
                        + c.getQ().getY() * c.getQ().getY()));
                if (az > 0.9f) flat++; else edge++;
                if (g < worstGap) {
                    worstGap = g;
                    worstDesc = String.format(
                            "%s  币: pos=(%.2f, %.2f, %.2f) mm  体轴 z=%+.3f  最近面 %s  间隙 %.4f mm",
                            f.getFileName(), c.getP().getX() * 1000, c.getP().getY() * 1000,
                            c.getP().getZ() * 1000, az,
                            planeName(worstPlane), g * 1000);
                }
            }
        }

        gaps.sort(null);
        int n = gaps.size();
        System.out.println();
        System.out.printf("=== 末态接触间隙 · %d 条轨迹 × 3 枚币 = %d 个样本 ===%n%n", nTraces, n);
        System.out.printf("平躺 %d   立/斜 %d%n%n", flat, edge);
        System.out.printf("中位数  %.4f mm%n", gaps.get(n / 2) * 1000);
        System.out.printf("90 分位 %.4f mm%n", gaps.get((int) (n * 0.9)) * 1000);
        System.out.printf("最大值  %.4f mm%n", gaps.get(n - 1) * 1000);
        System.out.printf("最小值  %.4f mm%n", gaps.get(0) * 1000);
        long near = gaps.stream().filter(g -> g < 0.2e-3f).count();
        System.out.printf("%n间隙 < 0.2 mm 的样本：%d / %d (%.1f%%)%n",
                near, n, 100.0 * near / n);
        System.out.println();
        System.out.println(worstDesc);
        System.out.println();
        System.out.println(near * 2 > n
                ? "✔ 多数币是**贴着**墙停的（间隙≈0），墙接触没有悬空"
                : "✘ 多数币悬空——墙接触有问题");
    }

    private static String planeName(int i) {
        return switch (i) {
            case 0 -> "地板(+z)";
            case 1 -> "顶盖(−z)";
            case 2 -> "+x 墙";
            case 3 -> "−x 墙";
            case 4 -> "+y 墙";
            default -> "−y 墙";
        };
    }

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
        return new Vec3(v.getX() + tx * w + (uy * tz - uz * ty),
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
