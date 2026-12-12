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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * 睡眠窗口长度 vs "立着"的比例。
 *
 * 推导：倾斜 c = |轴·up| 的币，32 步内转过 Δθ = ½·(g·r·c/(√(1−c²)·(I/m)))·T²。
 * 令 Δθ = 2.9° 得 c ≈ 0.117——**c < 0.117 的币在倒下初期被判"没动"而冻住**。
 * 倒平要 264 步，窗口 32 步，短了 8 倍。
 *
 * 所以窗口必须长于倒伏时间。
 */
public final class WindowSweep {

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
        System.out.println(" 窗口步数   立着%   平躺%   中位   收尾中位步数   超时");
        System.out.println("-------------------------------------------------------");
        for (int win : new int[] { 32, 128, 256, 512, 1024 }) {
            run(win, files, nSeeds);
        }
    }

    private static void run(int win, List<Path> files, int nSeeds) throws Exception {
        Params p = withWindow(base, win);
        List<Float> vals = new ArrayList<>();
        List<Integer> tails = new ArrayList<>();
        int timeout = 0;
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
                }
            }
        }
        vals.sort(null);
        tails.sort(null);
        int n = vals.size();
        long standing = vals.stream().filter(v -> v < 0.1f).count();
        long flat = vals.stream().filter(v -> v >= 0.9f).count();
        System.out.printf(" %5d    %5.1f%%  %5.1f%%  %.3f   %8s       %d%n",
                win, 100.0 * standing / n, 100.0 * flat / n, vals.get(n / 2),
                tails.isEmpty() ? "-" : String.valueOf(tails.get(tails.size() / 2)), timeout);
    }

    private static Params withWindow(Params p, int win) throws Exception {
        var s = p.getSettle();
        var s2 = s.copy(s.getEpsV(), s.getEpsW(), win, s.getWakeSpeed(),
                s.getSleepMovePos(), s.getSleepMoveAngle(),
                s.getMaxPushSpeed(), s.getStaticFrictionRatio(), s.getSpinFrictionGain(), s.getRollDecel());
        return p.copy(p.getGeometry(), p.getMaterial(), p.getSolver(), s2, p.getLimits(),
                p.getConventions(), p.getDeviations());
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
