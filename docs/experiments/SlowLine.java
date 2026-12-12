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

/** 5.4 秒那一爻为什么慢：轨迹强度、摇动末状态、同轨迹多种子的沉降分布。 */
public final class SlowLine {

    private static Params p;

    public static void main(String[] args) throws Exception {
        p = defaultParams();
        String target = "80f32e2eceaf5ed1";

        System.out.println();
        System.out.println("=== 一、这一爻的摇动强度（对比另外几条）===");
        System.out.println(" 轨迹             时长s   |f|均值  |f|峰值  |ω|均值  摇动步数");
        String[] ids = { "e170e9d50a0e71b4", "80f32e2eceaf5ed1", "5330d18117d5a5f4",
                "c93d499c3174710e", "0376dc0c59faa080", "def12bc64c475a7b" };
        for (String id : ids) {
            Path f = Path.of("build", "live2", id + ".lytr");
            if (!Files.exists(f)) continue;
            Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(f));
            var m = new CapturedMotion(tr, p);
            int shakeEnd = (int) (tr.getShakeEndUs() / 1e6f / p.getSolver().getDt());
            double sf = 0, sfMax = 0, sw = 0;
            int n = 0;
            for (int k = 0; k < shakeEnd; k++) {
                var mo = m.at(k);
                double fm = Math.sqrt(mo.getF().getX() * mo.getF().getX()
                        + mo.getF().getY() * mo.getF().getY() + mo.getF().getZ() * mo.getF().getZ());
                double wm = Math.sqrt(mo.getOmega().getX() * mo.getOmega().getX()
                        + mo.getOmega().getY() * mo.getOmega().getY() + mo.getOmega().getZ() * mo.getOmega().getZ());
                sf += fm; sw += wm;
                if (fm > sfMax) sfMax = fm;
                n++;
            }
            System.out.printf(" %s  %5.1f   %6.2f   %6.2f   %5.2f   %6d%s%n",
                    id, shakeEnd / 2048.0, sf / n, sfMax, sw / n, shakeEnd,
                    id.equals(target) ? "   ← 这一爻" : "");
        }

        System.out.println();
        System.out.println("=== 二、摇动结束那一刻，三枚币在做什么 ===");
        Path tf = Path.of("build", "live2", target + ".lytr");
        Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(tf));
        int shakeEnd = (int) (tr.getShakeEndUs() / 1e6f / p.getSolver().getDt());
        System.out.printf("shakeEnd = %d 步（%.2f s）%n", shakeEnd, shakeEnd / 2048.0);
        for (int i = 0; i < 6; i++) {
            long seed = 0x9E3779B97F4A7C15L * (i + 1) + target.hashCode();
            SessionState st = RandomInitial.INSTANCE.sample(seed, p);
            Stepper stepper = new Stepper(p, new CapturedMotion(tr, p), st);
            for (int k = 0; k < shakeEnd; k++) stepper.step();
            StringBuilder sb = new StringBuilder(String.format("  种子%d  ", i));
            for (int ci = 0; ci < 3; ci++) {
                Coin c = st.getCoins().get(ci);
                float az = Math.abs(1f - 2f * (c.getQ().getX() * c.getQ().getX()
                        + c.getQ().getY() * c.getQ().getY()));
                sb.append(String.format("[z=%.1f |v|=%.2f |ω|=%.1f 轴%.2f] ",
                        c.getP().getZ() * 1000, vel(c), spin(c), az));
            }
            System.out.println(sb);
        }

        System.out.println();
        System.out.println("=== 三、同一条轨迹、20 个种子：收尾步数分布 ===");
        List<Integer> tails = new ArrayList<>();
        int timeout = 0;
        for (int i = 0; i < 20; i++) {
            long seed = 0x9E3779B97F4A7C15L * (i + 1) + target.hashCode();
            SessionState st = RandomInitial.INSTANCE.sample(seed, p);
            var r = Engine.INSTANCE.simulate(tr, st, p, seed);
            if (r.getBranches() != 0) { timeout++; continue; }
            tails.add(r.getTauSteps() - shakeEnd);
        }
        tails.sort(null);
        if (!tails.isEmpty()) {
            System.out.printf("  n=%d  中位 %d 步 (%.1f s)   最大 %d 步 (%.1f s)   超时 %d%n",
                    tails.size(), tails.get(tails.size() / 2), tails.get(tails.size() / 2) / 2048.0,
                    tails.get(tails.size() - 1), tails.get(tails.size() - 1) / 2048.0, timeout);
        } else {
            System.out.println("  全部超时");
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
