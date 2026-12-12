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

/** 卡死那一投，为什么姿态窗口判据不触发。 */
public final class WhyStuck {

    private static Params p;

    public static void main(String[] args) throws Exception {
        p = defaultParams();
        Path f = Path.of("build", "live3", "a560fd22c74ed3ca.lytr");
        Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(f));
        int shakeEnd = (int) (tr.getShakeEndUs() / 1e6f / p.getSolver().getDt());
        SessionState st = RandomInitial.INSTANCE.sample(-2267812824616104964L, p);
        Stepper stepper = new Stepper(p, new CapturedMotion(tr, p), st);
        setAllowSleep(stepper, false);
        for (int k = 0; k < shakeEnd; k++) stepper.step();
        setAllowSleep(stepper, true);

        System.out.printf("%n摇动末 = %d 步。之后逐步看\"窗口内姿态变化\"是否超过 %.3f rad%n%n",
                shakeEnd, p.getSettle().getSleepMoveAngle());
        System.out.println("  步     币0 |v|/|ω|/z/轴     币1 |v|/|ω|/z/轴     币2 |v|/|ω|/z/轴   睡");
        int nextPrint = 2000;
        for (int post = 0; post < 60000; post++) {
            stepper.step();
            if (post < nextPrint) continue;
            if (post > 50000) break;
            StringBuilder sb = new StringBuilder(String.format("  %6d ", post));
            int asleep = 0;
            for (int ci = 0; ci < 3; ci++) {
                Coin c = st.getCoins().get(ci);
                sb.append(String.format("%.3f/%.2f/%.1f/%.2f  ", vel(c), spin(c),
                        c.getP().getZ() * 1000, axisZ(c)));
                if (c.getAsleep()) asleep++;
            }
            sb.append(asleep).append("/3");
            System.out.println(sb);
            nextPrint += 8000;
        }
    }

    private static void setAllowSleep(Object s, boolean v) throws Exception {
        for (var cls = s.getClass(); cls != null; cls = cls.getSuperclass()) {
            for (var fl : cls.getDeclaredFields()) {
                if (fl.getName().contains("allowSleep")) {
                    fl.setAccessible(true);
                    fl.setBoolean(s, v);
                    return;
                }
            }
        }
        StringBuilder sb = new StringBuilder();
        for (var fl : s.getClass().getDeclaredFields()) sb.append(fl.getName()).append(' ');
        throw new IllegalStateException("找不到字段，实际字段：" + sb);
    }
    private static float vel(Coin c) {
        return (float) Math.sqrt(c.getVx() * c.getVx() + c.getVy() * c.getVy() + c.getVz() * c.getVz());
    }

    private static float spin(Coin c) {
        return (float) Math.sqrt(c.getWx() * c.getWx() + c.getWy() * c.getWy() + c.getWz() * c.getWz());
    }

    /** 体轴 z 在容器系里的竖直分量：|1| = 平躺（轴竖直），0 = 立着。 */
    private static float axisZ(Coin c) {
        Quat q = c.getQ();
        float ux = q.getX(), uy = q.getY(), uz = q.getZ(), w = q.getW();
        Vec3 a = new Vec3(0f, 0f, 1f);
        float tx = 2f * (uy * a.getZ() - uz * a.getY());
        float ty = 2f * (uz * a.getX() - ux * a.getZ());
        float tz = 2f * (ux * a.getY() - uy * a.getX());
        float rz = a.getZ() + tz * w + (ux * ty - uy * tx);
        return Math.abs(rz);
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
