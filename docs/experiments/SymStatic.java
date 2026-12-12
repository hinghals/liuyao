import com.liuyao.demo.physics.Coin;
import com.liuyao.demo.physics.Engine;
import com.liuyao.demo.physics.Faces;
import com.liuyao.demo.physics.Params;
import com.liuyao.demo.physics.Quat;
import com.liuyao.demo.physics.RandomInitial;
import com.liuyao.demo.physics.SessionState;
import com.liuyao.demo.physics.ThrowResult;
import com.liuyao.demo.physics.Vec3;
import com.liuyao.demo.trace.SensorStream;
import com.liuyao.demo.trace.Trace;

import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.List;

/**
 * 在**最简情形**上测对称性：静止重力、零陀螺、无摇动。
 *
 * 这样没有任何用户输入，唯一的变量就是初态。若这里都不满足
 * `y(S·x₀) = ¬y(x₀)`，那问题在接触/求解器本身，与摇动无关。
 *
 * 分三组：1 枚、3 枚分离、3 枚重叠。
 */
public final class SymStatic {

    private static Params params;
    private static final float G = 9.80665f;

    public static void main(String[] args) throws Exception {
        params = defaultParams();

        System.out.println();
        System.out.println("=== 静止重力下的对称性（无摇动、零陀螺）===");
        System.out.println();

        for (int coins : new int[] { 1, 3 }) {
            int n = 0, fail = 0;
            List<String> bad = new ArrayList<>();
            for (int k = 0; k < 40; k++) {
                long seed = 900000L + k;
                Trace tr = still(2_000_000);

                SessionState a = take(RandomInitial.INSTANCE.sample(seed, params), coins);
                SessionState b = take(RandomInitial.INSTANCE.sample(seed, params), coins);
                for (Coin c : b.getCoins()) c.setQ(mirror(c.getQ()));

                int ya = Engine.INSTANCE.simulate(tr, a, params, seed).getOutcome();
                int yb = Engine.INSTANCE.simulate(tr, b, params, seed).getOutcome();
                n++;
                if (yb != flip(ya)) {
                    fail++;
                    if (bad.size() < 3) bad.add("seed " + seed + ": " + ya + " → " + yb + "（期望 " + flip(ya) + "）");
                }
            }
            System.out.printf("  %d 枚币：样本 %d  违反 %d%n", coins, n, fail);
            for (String s : bad) System.out.println("      " + s);
        }
    }

    /** 只取前 k 枚，并把它们摆到互不重叠的位置。 */
    private static SessionState take(SessionState s, int k) {
        List<Coin> out = new ArrayList<>();
        float[] xs = { 0.020f, 0.045f, 0.033f };
        float[] ys = { 0.020f, 0.020f, 0.045f };
        for (int i = 0; i < k; i++) {
            Coin c = s.getCoins().get(i);
            out.add(new Coin(new Vec3(xs[i], ys[i], c.getP().getZ()), c.getQ(), c.getV(), c.getW()));
        }
        return new SessionState(out);
    }

    /** 人造轨迹：f = (0,0,g) 恒定，陀螺全零。 */
    private static Trace still(int endUs) {
        int n = 800;                       // 2 s @ 400 Hz
        int[] tus = new int[n];
        float[] acc = new float[n * 3];
        float[] gyr = new float[n * 3];
        for (int i = 0; i < n; i++) {
            tus[i] = (int) (i * 2_500L);
            acc[i * 3 + 2] = G;
        }
        return new Trace(0L, endUs, 0, new SensorStream(tus, acc), new SensorStream(tus, gyr));
    }

    private static int flip(int y) {
        return switch (y) { case 6 -> 9; case 9 -> 6; case 7 -> 8; case 8 -> 7; default -> -1; };
    }

    private static Quat mirror(Quat q) {
        float w = q.getW(), x = q.getX(), y = q.getY(), z = q.getZ();
        return new Quat(-x, w, z, -y);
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
