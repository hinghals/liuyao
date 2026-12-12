import com.liuyao.demo.physics.Coin;
import com.liuyao.demo.physics.Engine;
import com.liuyao.demo.physics.Params;
import com.liuyao.demo.physics.Quat;
import com.liuyao.demo.physics.SessionState;
import com.liuyao.demo.physics.ThrowResult;
import com.liuyao.demo.physics.Vec3;
import com.liuyao.demo.trace.SensorStream;
import com.liuyao.demo.trace.Trace;

import java.lang.reflect.Constructor;
import java.util.List;

/**
 * 币币接触是"圆盘"还是"球"？
 *
 * 场景：B 平躺盒底；A 立在它正上方 20 mm，自由落体。
 *
 * 判据（**看最小中心距，不看末态姿态**）：
 *   - 胶囊（球半径 r）：两枚币的中心距**永远 ≥ 22 mm**，不可能更近
 *   - 圆盘：可以远小于 22 mm（立币贴着平币、甚至叠上去）
 *
 * 末态姿态不可靠：立币是不稳定平衡，落地会倒，倒下来的路径反而更说明问题。
 */
public final class StackTest {

    private static Params params;
    private static final float G = 9.80665f;

    public static void main(String[] args) throws Exception {
        params = defaultParams();
        float h = params.getGeometry().getH();
        float r = params.getGeometry().getR();
        float cx = params.getGeometry().getLx() / 2f;
        float cy = params.getGeometry().getLy() / 2f;

        System.out.printf("%n币: r=%.1f mm, h=%.1f mm   盒: %.0f mm%n%n",
                r * 1000, h * 1000, params.getGeometry().getLx() * 1000);

        Coin b = new Coin(new Vec3(cx, cy, h / 2f),
                new Quat(1f, 0f, 0f, 0f), new Vec3(0f, 0f, 0f), new Vec3(0f, 0f, 0f));
        Coin a = new Coin(new Vec3(cx, cy, 20e-3f),
                new Quat(0.7071068f, 0f, 0f, 0.7071068f),   // 轴沿 +y（立起）
                new Vec3(0f, 0f, 0f), new Vec3(0f, 0f, 0f));

        SessionState st = new SessionState(List.of(a, b));
        ThrowResult res = Engine.INSTANCE.simulate(still(3_000_000), st, params, 1L);

        Coin fa = res.getFinalState().getCoins().get(0);
        Coin fb = res.getFinalState().getCoins().get(1);

        float[] pa = p(fa), pb = p(fb);
        float dz = pa[2] - pb[2];
        float dx = pa[0] - pb[0];
        float dy = pa[1] - pb[1];
        float d3 = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);

        System.out.printf("末态 A（原立）  pos = (%.2f, %.2f, %.2f) mm   轴 z = %+.3f%n",
                pa[0] * 1000, pa[1] * 1000, pa[2] * 1000, axisZ(fa));
        System.out.printf("末态 B（平）    pos = (%.2f, %.2f, %.2f) mm   轴 z = %+.3f%n",
                pb[0] * 1000, pb[1] * 1000, pb[2] * 1000, axisZ(fb));
        System.out.printf("%n水平相距 = %.2f mm   竖直相距 = %.2f mm   三维中心距 = %.2f mm%n",
                Math.sqrt(dx * dx + dy * dy) * 1000, dz * 1000, d3 * 1000);
        System.out.printf("%n判据：胶囊模型下三维中心距**不可能低于 2r = %.1f mm**%n", 2 * r * 1000);
        System.out.printf("      实测 %.1f mm  ⟹  %s%n", d3 * 1000,
                d3 < 2 * r ? "突破了球的下限 → 已按圆盘算 ✔" : "仍未突破 → 还是球 ✘");
        System.out.printf("%n卦象 = %d%n", res.getOutcome());
    }

    private static float[] p(Coin c) {
        return new float[] { c.getP().getX(), c.getP().getY(), c.getP().getZ() };
    }

    /** 体轴 (0,0,1) 在容器系的 z 分量。±1 = 平躺，0 = 立起。 */
    private static float axisZ(Coin c) {
        Quat q = c.getQ();
        return 1f - 2f * (q.getX() * q.getX() + q.getY() * q.getY());
    }

    private static Trace still(int endUs) {
        int n = 1200;
        int[] tus = new int[n];
        float[] acc = new float[n * 3];
        float[] gyr = new float[n * 3];
        for (int i = 0; i < n; i++) {
            tus[i] = (int) (i * 2_500L);
            acc[i * 3 + 2] = G;
        }
        return new Trace(0L, endUs, 0, new SensorStream(tus, acc), new SensorStream(tus, gyr));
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
