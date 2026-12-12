import com.liuyao.demo.physics.CapturedMotion;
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
 * 卡住的那一投，**总机械能**是守恒还是在涨。
 *
 * 这是决定修法的分岔点：
 *   守恒   ⟹ 无阻尼极限环，物理里缺耗散，补耗散
 *   增长   ⟹ 求解器每步注入能量，修求解器
 *
 * 沉降段容器静止（f≈g、Ω≈0），所以容器系近似惯性系，
 * 能量 E = Σ(½m|v|² + ½ωᵀIω + m g z) 有意义。
 */
public final class EnergyDiag {

    private static Params p;
    private static final float G = 9.80665f;

    public static void main(String[] args) throws Exception {
        p = defaultParams();
        int maxSteps = args.length > 0 ? Integer.parseInt(args[0]) : 40000;
        int traceIdx = args.length > 1 ? Integer.parseInt(args[1]) : 0;
        int seedIdx = args.length > 2 ? Integer.parseInt(args[2]) : 2;

        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.list(Path.of("docs", "data", "traces"))) {
            s.filter(x -> x.toString().endsWith(".lytr")).sorted().limit(8).forEach(files::add);
        }
        Path f = files.get(traceIdx);
        Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(f));
        long seed = 0x9E3779B97F4A7C15L * (seedIdx + 1) + f.getFileName().toString().hashCode();
        SessionState st = RandomInitial.INSTANCE.sample(seed, p);
        Stepper stepper = new Stepper(p, new CapturedMotion(tr, p), st);
        int shakeEnd = (int) (tr.getShakeEndUs() / 1e6f / p.getSolver().getDt());

        System.out.printf("%n%s  seed#%d   摇动 %d 步%n%n", f.getFileName(), seedIdx, shakeEnd);
        System.out.println("    k      E_total(mJ)     KE_trans   KE_rot    PE      Σ|ω|     Σ|v|");

        double first = Double.NaN, last = Double.NaN;
        for (int k = 0; k < maxSteps; k++) {
            stepper.step();
            if (k < shakeEnd) continue;
            if ((k - shakeEnd) % 3000 != 0) continue;

            double keT = 0, keR = 0, pe = 0, sw = 0, sv = 0;
            for (Coin c : st.getCoins()) {
                double m = p.getGeometry().getM();
                double vx = c.getVx(), vy = c.getVy(), vz = c.getVz();
                double wx = c.getWx(), wy = c.getWy(), wz = c.getWz();
                keT += 0.5 * m * (vx * vx + vy * vy + vz * vz);
                keR += 0.5 * inertiaQuadric(c, wx, wy, wz);
                pe += m * G * c.getP().getZ();
                sw += Math.sqrt(wx * wx + wy * wy + wz * wz);
                sv += Math.sqrt(vx * vx + vy * vy + vz * vz);
            }
            double e = keT + keR + pe;
            if (Double.isNaN(first)) first = e;
            last = e;
            System.out.printf(" %6d   %10.4f   %8.4f  %8.4f  %8.4f  %7.3f  %7.4f%n",
                    k, e * 1000, keT * 1000, keR * 1000, pe * 1000, sw, sv);
        }

        System.out.printf("%n从第一个采样到最后一个：E 变化 %+.4f mJ%n", (last - first) * 1000);
        System.out.println("（若持续为正 ⟹ 能量在被注入；若在 0 附近抖动 ⟹ 无阻尼极限环）");
    }

    /** ωᵀIω，I 为体坐标惯量（对角）。用圆盘近似 I_xx = m(3r²+h²)/12 —— 诊断够用。 */
    private static double inertiaQuadric(Coin c, double wx, double wy, double wz) {
        Quat q = c.getQ();
        double[] wb = rotateInv(q, wx, wy, wz);
        double m = p.getGeometry().getM();
        double r = p.getGeometry().getR(), h = p.getGeometry().getH();
        double ixx = m * (3 * r * r + h * h) / 12.0;
        double izz = m * r * r / 2.0;
        return ixx * wb[0] * wb[0] + ixx * wb[1] * wb[1] + izz * wb[2] * wb[2];
    }

    private static double[] rotateInv(Quat q, double vx, double vy, double vz) {
        double ux = -q.getX(), uy = -q.getY(), uz = -q.getZ(), w = q.getW();
        double tx = 2 * (uy * vz - uz * vy);
        double ty = 2 * (uz * vx - ux * vz);
        double tz = 2 * (ux * vy - uy * vx);
        return new double[] {
                vx + tx * w + (uy * tz - uz * ty),
                vy + ty * w + (uz * tx - ux * tz),
                vz + tz * w + (ux * ty - uy * tx),
        };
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
