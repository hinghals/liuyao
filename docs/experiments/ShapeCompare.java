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

/** 三种容器对比：朝向分布、沉降、**币币最近中心距**。 */
public final class ShapeCompare {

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
        System.out.println(" 容器      n枚  立着%  平躺%  中位  超时  **最近中心距(mm)**  收尾中位步");
        System.out.println("-----------------------------------------------------------------------");
        for (String shape : new String[] { "BOX", "SHELL", "SPHERE" }) {
            run(shape, files, nSeeds);
        }
        System.out.printf("%n（两枚币互不重叠要求中心距 ≥ 2r − slop = %.2f mm）%n",
                (base.getGeometry().getR() * 2 - base.getSolver().getSlop()) * 1000);
    }

    private static void run(String shape, List<Path> files, int nSeeds) throws Exception {
        Params p = withShape(shape);
        List<Float> vals = new ArrayList<>();
        List<Integer> tails = new ArrayList<>();
        int timeout = 0;
        double minDist = 1e9;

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
                var cs = r.getFinalState().getCoins();
                for (Coin c : cs) vals.add(Math.abs(dot(axisOf(c), up)));
                for (int a = 0; a < cs.size(); a++) {
                    for (int b = a + 1; b < cs.size(); b++) {
                        double dx = cs.get(a).getP().getX() - cs.get(b).getP().getX();
                        double dy = cs.get(a).getP().getY() - cs.get(b).getP().getY();
                        double dz = cs.get(a).getP().getZ() - cs.get(b).getP().getZ();
                        double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                        if (d < minDist) minDist = d;
                    }
                }
            }
        }
        vals.sort(null);
        tails.sort(null);
        int n = vals.size();
        long standing = vals.stream().filter(v -> v < 0.1f).count();
        long flat = vals.stream().filter(v -> v >= 0.9f).count();
        System.out.printf(" %-7s %4d %5.1f%% %5.1f%% %.3f %4d   %8.2f%s   %s%n",
                shape, n, 100.0 * standing / n, 100.0 * flat / n, vals.get(n / 2), timeout,
                minDist * 1000,
                minDist * 1000 < (p.getGeometry().getR() * 2 - p.getSolver().getSlop()) * 1000 ? " ✗" : " ✓",
                tails.isEmpty() ? "-" : String.valueOf(tails.get(tails.size() / 2)));
    }

    private static Params withShape(String name) throws Exception {
        var g = base.getGeometry();
        Class<?> cs = Class.forName("com.liuyao.demo.physics.ContainerShape");
        @SuppressWarnings({ "unchecked", "rawtypes" })
        Object shape = Enum.valueOf((Class<Enum>) cs, name);
        Object g2 = null;
        for (Constructor<?> c : g.getClass().getDeclaredConstructors()) {
            if (c.getParameterCount() != 9) continue;
            c.setAccessible(true);
            g2 = c.newInstance(g.getR(), g.getH(), g.getHoleSide(), g.getM(),
                    g.getLx(), g.getLy(), g.getLz(), shape, g.getBoxOrigin());
            break;
        }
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
