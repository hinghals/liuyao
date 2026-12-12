import com.liuyao.demo.physics.CapturedMotion;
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
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** 龟壳容器：立着比例、沉降、有没有漏出穹顶。 */
public final class ShellTest {

    private static Params base;

    public static void main(String[] args) throws Exception {
        base = defaultParams();
        int nTraces = args.length > 0 ? Integer.parseInt(args[0]) : 6;
        int nSeeds = args.length > 1 ? Integer.parseInt(args[1]) : 6;

        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.list(Path.of("docs", "data", "traces"))) {
            s.filter(x -> x.toString().endsWith(".lytr")).sorted().limit(nTraces).forEach(files::add);
        }

        System.out.println();
        System.out.println(" 容器     n枚   立着%   平躺%   中位   超时   **漏出穹顶**   收尾中位步");
        System.out.println("---------------------------------------------------------------------------");
        run("长方体", withShell(false), files, nSeeds);
        run("**龟壳**", withShell(true), files, nSeeds);
    }

    private static void run(String tag, Params p, List<Path> files, int nSeeds) throws Exception {
        List<Float> vals = new ArrayList<>();
        List<Integer> tails = new ArrayList<>();
        int timeout = 0, escaped = 0;
        double worstGap = 0;

        for (Path f : files) {
            Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(f));
            int shakeEnd = (int) (tr.getShakeEndUs() / 1e6f / p.getSolver().getDt());
            Vec3 up = upOf(new CapturedMotion(tr, p).at(Math.min(shakeEnd + 2000, 100000)).getF());
            for (int i = 0; i < nSeeds; i++) {
                long seed = 0x9E3779B97F4A7C15L * (i + 1) + f.getFileName().toString().hashCode();
                SessionState st = RandomInitial.INSTANCE.sample(seed, p);
                ThrowResult r = Engine.INSTANCE.simulate(tr, st, p, seed);
                if (r.getBranches() != 0) timeout++;
                else tails.add(r.getTauSteps() - shakeEnd);
                for (Coin c : r.getFinalState().getCoins()) {
                    vals.add(Math.abs(dot(axisOf(c), up)));
                    if (p.getGeometry().getShell()) {
                        double g = domeGap(p, c.getP().getX(), c.getP().getY(), c.getP().getZ());
                        if (g < -p.getSolver().getSlop() * 20) escaped++;
                        if (g < worstGap) worstGap = g;
                    }
                }
            }
        }
        vals.sort(null);
        tails.sort(null);
        int n = vals.size();
        long standing = vals.stream().filter(v -> v < 0.1f).count();
        long flat = vals.stream().filter(v -> v >= 0.9f).count();
        System.out.printf(" %-7s %4d  %5.1f%%  %5.1f%%  %.3f  %4d   %s   %s%n",
                tag, n, 100.0 * standing / n, 100.0 * flat / n, vals.get(n / 2), timeout,
                p.getGeometry().getShell()
                        ? String.format("%d 枚 (最差 %.1f mm)", escaped, worstGap * 1000)
                        : "-",
                tails.isEmpty() ? "-" : String.valueOf(tails.get(tails.size() / 2)));
    }

    /** 与 DomeSurface 相同的公式：正值在腔内。 */
    private static double domeGap(Params p, double x, double y, double z) {
        double r0 = 0.5 * p.getGeometry().getLx();
        double lz = p.getGeometry().getLz();
        double cx = 0.5 * p.getGeometry().getLx(), cy = 0.5 * p.getGeometry().getLy();
        double zz = Math.max(0, Math.min(lz, z));
        double t = Math.max(0, 1 - zz / lz);
        double rz = r0 * Math.sqrt(t);
        double t2 = Math.max(1e-4, t);
        double dz = -r0 / (2 * lz * Math.sqrt(t2));
        return (rz - Math.hypot(x - cx, y - cy)) / Math.sqrt(1 + dz * dz);
    }

    private static Params withShell(boolean shell) throws Exception {
        var g = base.getGeometry();
        Object g2 = null;
        for (Constructor<?> c : g.getClass().getDeclaredConstructors()) {
            if (c.getParameterCount() != 9) continue;
            c.setAccessible(true);
            g2 = c.newInstance(g.getR(), g.getH(), g.getHoleSide(), g.getM(),
                    g.getLx(), g.getLy(), g.getLz(), shell, g.getBoxOrigin());
            break;
        }
        if (g2 == null) throw new IllegalStateException("找不到 GeometryConfig 的 9 参构造器");
        for (Method m : Params.class.getMethods()) {
            if (!m.getName().equals("copy") || m.getParameterCount() != 7) continue;
            return (Params) m.invoke(base, g2, base.getMaterial(), base.getSolver(), base.getSettle(),
                    base.getLimits(), base.getConventions(), base.getDeviations());
        }
        throw new IllegalStateException("找不到 Params.copy");
    }

    private static Vec3 upOf(Vec3 f) {
        double m = Math.sqrt(f.getX() * f.getX() + f.getY() * f.getY() + f.getZ() * f.getZ());
        return new Vec3((float) (-f.getX() / m), (float) (-f.getY() / m), (float) (-f.getZ() / m));
    }

    private static Vec3 axisOf(Coin c) {
        Quat q = c.getQ();
        float x = q.getX(), y = q.getY(), z = q.getZ(), w = q.getW();
        return new Vec3(2f * (x * z + y * w), 2f * (y * z - x * w), 1f - 2f * (x * x + y * y));
    }

    private static float dot(Vec3 a, Vec3 b) {
        return a.getX() * b.getX() + a.getY() * b.getY() + a.getZ() * b.getZ();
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
