import com.liuyao.demo.physics.Params;
import com.liuyao.demo.trace.Trace;
import com.liuyao.demo.trace.TraceCodec;

import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/** 每爻的收尾时间 = 台账里的 tau_steps − 轨迹里的 shakeEnd。都来自设备，与架构无关。 */
public final class SettleTime {

    public static void main(String[] args) throws Exception {
        Params p = defaultParams();
        // trace_id → 台账 tau_steps（按爻序）
        String[] ids = {
                "51ab62ef8a8a1c4b", "1a22a6ca5ebfc3ae", "4186574ab56783cc",
                "235be31e5ee65c80", "9aacfa5c89b97973", "d3dd1b2ac08c35f0",
        };
        int[] tau = { 11500, 8650, 6743, 8557, 7908, 8495 };
        int[] outcome = { 7, 7, 6, 7, 8, 9 };

        System.out.println();
        System.out.println(" 爻  爻值  摇动末步   tau     收尾步数   收尾时间");
        System.out.println("---------------------------------------------------");
        int worst = 0;
        for (int i = 0; i < ids.length; i++) {
            Path f = Path.of("build", "live4", ids[i] + ".lytr");
            Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(f));
            int shakeEnd = (int) (tr.getShakeEndUs() / 1e6f / p.getSolver().getDt());
            int tail = tau[i] - shakeEnd;
            if (tail > worst) worst = tail;
            System.out.printf(" %2d   %d   %7d  %6d   %7d    %5.2f s%s%n",
                    i + 1, outcome[i], shakeEnd, tau[i], tail, tail / 2048.0,
                    tail <= 0 ? "  ← 摇动结束即在停" : "");
        }
        System.out.printf("%n最长收尾 %d 步 = %.2f s%n", worst, worst / 2048.0);
        System.out.println(worst <= 0 ? "⟹ 六爻全部在摇动结束的瞬间就已停稳" : "");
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
