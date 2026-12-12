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
 * 币币碰撞到底是"圆盘"还是"球"？
 *
 * 构造：一枚平躺（B），一枚立起（A，轴沿 x）放在它正上方，然后自由落体。
 *
 *   - 若按**圆盘**：A 的边缘可以贴到 B 的上表面，A 的中心高 ≈ h + h/2 = 3 mm
 *   - 若按**胶囊（球半径 r）**：两轴最近距离被钳在 2r = 22 mm，
 *     A 的中心高 ≈ 22 mm（悬在半空）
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

        // B：平躺
        Coin b = new Coin(new Vec3(cx, cy, h / 2f), new Quat(1f, 0f, 0f, 0f), new Vec3(0f, 0f, 0f), new Vec3(0f, 0f, 0f));
        // A：立起（轴沿 x，即绕 y 轴转 90°），放在 B 的正上方
        Coin a = new Coin(new Vec3(cx, cy, 20e-3f), new Quat(0.7071068f, 0f, 0.7071068f, 0f), new Vec3(0f, 0f, 0f), new Vec3(0f, 0f, 0f));

        SessionState st = new SessionState(List.of(a, b));
        ThrowResult res = Engine.INSTANCE.simulate(still(3_000_000), st, params, 1L);

        Coin fa = res.getFinalState().getCoins().get(0);
        Coin fb = res.getFinalState().getCoins().get(1);
        float dz = fa.getP().getZ() - fb.getP().getZ();

        System.out.printf("末态 A（立）z = %6.2f mm%n", fa.getP().getZ() * 1000);
        System.out.printf("末态 B（平）z = %6.2f mm%n", fb.getP().getZ() * 1000);
        System.out.printf("中心高差 dz  = %6.2f mm%n%n", dz * 1000);
        System.out.printf("圆盘预期 ≈ %.1f mm   （B 顶面 + A 半厚）%n", (h + h / 2f) * 1000);
        System.out.printf("球预期   ≈ %.1f mm   （2r，两轴距离被钳住）%n", 2 * r * 1000);
        System.out.printf("实测     = %.1f mm%n", dz * 1000);
        System.out.printf("平躺吗：A 的体轴 z 分量 = %.3f（±1 = 平躺）%n",
                axisZ(fa));
        System.out.printf("卦象 = %d%n", res.getOutcome());
    }

    private static float axisZ(Coin c) {
        Quat q = c.getQ();
        // rotate(q, (0,0,1)) 的 z 分量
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
