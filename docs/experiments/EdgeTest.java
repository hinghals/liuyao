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
import java.util.ArrayList;
import java.util.List;

/**
 * 临界静止态的敏感性检验。
 *
 * 假设：铜钱平放时是**双稳态**读出（p 对能量是阶跃），所以没有模拟通道；
 * 若让它停成"将翻未翻"（立在棱上、重心最高），倒向哪边应随握持**连续**变化。
 *
 * 做法：不链式（每投从同一初态重来），扫「安」阶段倾角，看结果分布是否随倾角变化。
 * 两个初态对照：平放 vs 立边。
 */
public final class EdgeTest {

    private static final int RATE_US = 2_500;
    private static final int SETTLE_US = 800_000;
    private static final int SHAKE_US = 1_200_000;
    private static final int TAIL_US = 400_000;
    private static final float G = Engine.GRAVITY;

    public static void main(String[] args) throws Exception {
        Params params = defaultParams();
        int n = args.length > 0 ? Integer.parseInt(args[0]) : 120;
        float amp = args.length > 1 ? Float.parseFloat(args[1]) : 1.50f;

        float[] tilts = {-0.6f, -0.4f, -0.2f, 0f, 0.2f, 0.4f, 0.6f};
        String[] names = {"平放（双稳态）", "立边（临界）"};

        System.out.printf("%n=== 临界静止态敏感性 · n=%d · amp=%.2f ===", n, amp);
        System.out.println();
        for (int s = 0; s < 2; s++) {
            System.out.println();
            System.out.println("初态 = " + names[s]);
            System.out.println("tilt/g | 6/7/8/9             | 阳比  | chi2vs1:1 | EDGE%");
            double[] prev = null;
            double tv = 0;
            for (float tilt : tilts) {
                int[] r = run(s, amp, tilt, n, params);
                int total = 0;
                for (int i = 0; i < 4; i++) total += r[i];
                double yang = (r[1] + r[3]) / (double) total;
                System.out.printf("%+6.1f | %4d %4d %4d %4d | %5.2f | %9.2f | %4.1f%n",
                        tilt, r[0], r[1], r[2], r[3], yang, chi2(r), 100.0 * r[4] / total);
                double[] cur = {r[0] / (double) total, r[1] / (double) total,
                        r[2] / (double) total, r[3] / (double) total};
                if (prev != null) {
                    double d = 0;
                    for (int i = 0; i < 4; i++) d += Math.abs(cur[i] - prev[i]);
                    tv += d / 2;
                }
                prev = cur;
            }
            System.out.printf("  → 相邻倾角间分布总变差累计 = %.2f    （0 = 握持完全无效，越大 = 越有效）%n", tv);
        }
    }

    /** 返回 [6数,7数,8数,9数, EDGE次数]。 */
    private static int[] run(int stateKind, float amp, float tilt, int n, Params params) {
        Trace tr = trace(amp, tilt);
        SessionState init = stateKind == 0
                ? SessionState.Companion.threeCoinsAtRest(params)
                : edgeState(params);
        int[] counts = new int[5];
        for (int i = 0; i < n; i++) {
            ThrowResult r = Engine.INSTANCE.simulate(tr, init.copy(), params, i);
            counts[r.getOutcome() - 6]++;
            if ((r.getBranches() & 1) != 0) counts[4]++;
        }
        return counts;
    }

    /** 三枚立在棱上（体轴水平），重心高 r，倒向哪边未定。 */
    private static SessionState edgeState(Params params) {
        float r = params.getGeometry().getR();
        float lx = params.getGeometry().getLx();
        float ly = params.getGeometry().getLy();
        float y = ly / 2f;
        Vec3 zero = new Vec3(0f, 0f, 0f);
        // 体 +z 转到世界 +x：绕 y 轴 90°
        Quat q = new Quat(0.70710678f, 0f, 0.70710678f, 0f);
        List<Coin> coins = new ArrayList<>();
        float[] xs = {0.25f, 0.5f, 0.75f};
        for (float fx : xs) {
            coins.add(new Coin(new Vec3(lx * fx, y, r + 1e-4f), q, zero, zero));
        }
        return new SessionState(coins);
    }

    private static Trace trace(float amp, float tiltX) {
        float freq = 3f;
        int totalUs = SETTLE_US + SHAKE_US + TAIL_US;
        int n = totalUs / RATE_US + 1;
        int[] tUs = new int[n];
        float[] accel = new float[n * 3];
        float[] gyro = new float[n * 3];

        double w = 2.0 * Math.PI * freq;
        float gyroAmp = Math.min(amp * 3f, 25f);
        float fzSettle = (float) (G / Math.sqrt(1 + tiltX * tiltX));
        float fxSettle = fzSettle * tiltX;

        for (int i = 0; i < n; i++) {
            int t = i * RATE_US;
            tUs[i] = t;
            boolean inShake = t >= SETTLE_US && t < SETTLE_US + SHAKE_US;
            double tau = (t - SETTLE_US) / 1e6;

            float fx, fy, fz, wx, wy, wz;
            if (inShake) {
                fx = (float) (amp * G * Math.sin(w * tau));
                fy = (float) (0.6 * amp * G * Math.sin(2 * w * tau + 1.1));
                fz = (float) (G * (1 + 0.8 * amp * Math.sin(w * tau + 2.3)));
                wx = (float) (gyroAmp * Math.sin(2 * w * tau));
                wy = (float) (0.7 * gyroAmp * Math.sin(3 * w * tau + 0.6));
                wz = (float) (0.5 * gyroAmp * Math.sin(w * tau + 2.0));
            } else {
                fx = fxSettle; fy = 0; fz = fzSettle;
                wx = 0; wy = 0; wz = 0;
            }
            int b = i * 3;
            accel[b] = fx; accel[b + 1] = fy; accel[b + 2] = fz;
            gyro[b] = wx; gyro[b + 1] = wy; gyro[b + 2] = wz;
        }
        return new Trace(1_700_000_000_000_000_000L, SETTLE_US + SHAKE_US, 0,
                new SensorStream(tUs, accel), new SensorStream(tUs, gyro));
    }

    private static double chi2(int[] c) {
        double total = 0;
        for (int i = 0; i < 4; i++) total += c[i];
        if (total <= 0) return 0;
        double[] e = {0.125, 0.375, 0.375, 0.125};
        double chi = 0;
        for (int i = 0; i < 4; i++) {
            double exp = e[i] * total;
            double d = c[i] - exp;
            chi += d * d / exp;
        }
        return chi;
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
