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
 * 决定性实验：**把睡眠关掉**，看"立着"的比例会不会消失。
 *
 * 若关掉后立着从 9.2% 掉到接近 0 ⟹ 立着是被睡眠冻住的，不是物理产生的。
 *
 * 关法：把姿态窗口的容差设为 0 ⟹ 姿态永远"变了" ⟹ 永不入睡。
 */
public final class NoSleep {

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
        System.out.println(" 配置                 n 投   |轴·up|<0.1（立着）   0.9-1.0（平躺）   中位");
        System.out.println("--------------------------------------------------------------------------------");
        run("睡眠开（现状）", base, files, nSeeds);
        run("**睡眠关**", withNoSleep(base), files, nSeeds);
    }

    private static void run(String tag, Params p, List<Path> files, int nSeeds) throws Exception {
        List<Float> vals = new ArrayList<>();
        for (Path f : files) {
            Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(f));
            int shakeEnd = (int) (tr.getShakeEndUs() / 1e6f / p.getSolver().getDt());
            Vec3 up = upOf(new CapturedMotion(tr, p).at(Math.min(shakeEnd + 2000, 100000)).getF());
            for (int i = 0; i < nSeeds; i++) {
                long seed = 0x9E3779B97F4A7C15L * (i + 1) + f.getFileName().toString().hashCode();
                SessionState st = RandomInitial.INSTANCE.sample(seed, p);
                ThrowResult r = Engine.INSTANCE.simulate(tr, st, p, seed);
                for (Coin c : r.getFinalState().getCoins()) {
                    vals.add(Math.abs(dot(axisOf(c), up)));
                }
            }
        }
        vals.sort(null);
        int n = vals.size();
        long standing = vals.stream().filter(v -> v < 0.1f).count();
        long flat = vals.stream().filter(v -> v >= 0.9f).count();
        System.out.printf(" %-16s %4d   %5.1f%%              %5.1f%%           %.3f%n",
                tag, n, 100.0 * standing / n, 100.0 * flat / n, vals.get(n / 2));
    }

    private static Params withNoSleep(Params p) throws Exception {
        var s = p.getSettle();
        // 正确顺序：epsV, epsW, settleSteps, wakeSpeed, sleepMovePos, sleepMoveAngle,
        //           maxPushSpeed, staticFrictionRatio, spinFrictionGain, rollDecel
        var s2 = s.copy(
                s.getEpsV(), s.getEpsW(), s.getSettleSteps(), s.getWakeSpeed(),
                0f, 0f,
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
