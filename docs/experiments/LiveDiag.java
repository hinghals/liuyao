import com.liuyao.demo.physics.CapturedMotion;
import com.liuyao.demo.physics.Coin;
import com.liuyao.demo.physics.Engine;
import com.liuyao.demo.physics.Params;
import com.liuyao.demo.physics.RandomInitial;
import com.liuyao.demo.physics.SessionState;
import com.liuyao.demo.physics.Stepper;
import com.liuyao.demo.trace.Trace;
import com.liuyao.demo.trace.TraceCodec;

import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 慢的那一爻，是**真在动**还是**数值没停**？
 *
 * 三个量分开看：
 *   ① shakeEnd —— tau 里有多少是"你还在摇"
 *   ② 摇完之后每个时刻的三枚币 |v| / |ω| —— 真在动，数值就该大
 *   ③ 什么时候睡的 —— 睡眠计数器填满的时刻
 */
public final class LiveDiag {

    private static Params p;

    public static void main(String[] args) throws Exception {
        p = defaultParams();
        String[] ids = {
                "0ffe22ba5fb9ee0c", "f8b4a97e21b147fa", "3bb9a963ffe5888d",
                "60d4a7da69eedadd", "04e839c005600dd2", "8413c7e6cf7016fc",
        };
        long[] seeds = {
                8641531262875048011L, -5138313388546533515L, 2098432183228968693L,
                821293420264716276L, -6064904259512832242L, 2926423714421870437L,
        };

        System.out.println();
        System.out.println(" 轨迹              摇动末   tau    摇动占比  摇完之后到停");
        System.out.println("-----------------------------------------------------------------");
        for (int i = 0; i < ids.length; i++) {
            Path f = Path.of("build", "live", ids[i] + ".lytr");
            if (!Files.exists(f)) continue;
            Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(f));
            int shakeEnd = (int) (tr.getShakeEndUs() / 1e6f / p.getSolver().getDt());
            SessionState st = RandomInitial.INSTANCE.sample(seeds[i], p);
            var r = Engine.INSTANCE.simulate(tr, st, p, seeds[i]);
            int tau = r.getTauSteps();
            System.out.printf(" %s  %6d  %6d   %5.1f%%   %6d 步 = %5.1f s%n",
                    ids[i], shakeEnd, tau, 100.0 * shakeEnd / Math.max(tau, 1),
                    tau - shakeEnd, (tau - shakeEnd) / 2048.0);
        }

        System.out.println();
        System.out.println("=== 最慢那一爻（60d4a7da，tau=70088）摇完之后的运动 ===");
        Path f = Path.of("build", "live", "60d4a7da69eedadd.lytr");
        Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(f));
        int shakeEnd = (int) (tr.getShakeEndUs() / 1e6f / p.getSolver().getDt());
        SessionState st = RandomInitial.INSTANCE.sample(821293420264716276L, p);
        Stepper stepper = new Stepper(p, new CapturedMotion(tr, p), st);

        System.out.printf("shakeEnd = %d 步（%.1f s）%n%n", shakeEnd, shakeEnd / 2048.0);
        System.out.println("  摇完后(步)   币0 |v|/|ω|          币1              币2           已睡");
        int nextPrint = 1000;
        for (int k = 0; k < 80000; k++) {
            stepper.step();
            if (k < shakeEnd) continue;
            int post = k - shakeEnd;
            if (post < nextPrint) continue;
            if (post > 70000) break;
            StringBuilder sb = new StringBuilder(String.format("  %7d   ", post));
            int asleep = 0;
            for (int ci = 0; ci < 3; ci++) {
                Coin c = st.getCoins().get(ci);
                sb.append(String.format("%.4f/%.3f   ", vel(c), spin(c)));
                if (c.getAsleep()) asleep++;
            }
            sb.append(asleep).append("/3");
            System.out.println(sb);
            nextPrint += 6000;
        }
    }

    private static float vel(Coin c) {
        return (float) Math.sqrt(c.getVx() * c.getVx() + c.getVy() * c.getVy() + c.getVz() * c.getVz());
    }

    private static float spin(Coin c) {
        return (float) Math.sqrt(c.getWx() * c.getWx() + c.getWy() * c.getWy() + c.getWz() * c.getWz());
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
