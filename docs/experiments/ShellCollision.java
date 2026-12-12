import com.liuyao.demo.physics.CapturedMotion;
import com.liuyao.demo.physics.Params;
import com.liuyao.demo.physics.RandomInitial;
import com.liuyao.demo.physics.SessionState;
import com.liuyao.demo.physics.Stepper;
import com.liuyao.demo.trace.Trace;
import com.liuyao.demo.trace.TraceCodec;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** 龟壳 vs 长方体：摇动段的币币碰撞次数/步。 */
public final class ShellCollision {

    private static Params base;

    public static void main(String[] args) throws Exception {
        base = defaultParams();
        int nTraces = args.length > 0 ? Integer.parseInt(args[0]) : 6;

        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.list(Path.of("docs", "data", "traces"))) {
            s.filter(x -> x.toString().endsWith(".lytr")).sorted().limit(nTraces).forEach(files::add);
        }

        System.out.println();
        System.out.println(" 容器      轨迹数   摇动步数   币币接触   次/步");
        System.out.println("----------------------------------------------");
        for (boolean shell : new boolean[] { false, true }) {
            Params p = withShell(shell);
            long totalContacts = 0, totalSteps = 0;
            for (Path f : files) {
                Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(f));
                int shakeEnd = (int) (tr.getShakeEndUs() / 1e6f / p.getSolver().getDt());
                long seed = 0x9E3779B97F4A7C15L + f.getFileName().toString().hashCode();
                SessionState st = RandomInitial.INSTANCE.sample(seed, p);
                Stepper stepper = new Stepper(p, new CapturedMotion(tr, p), st);
                for (int k = 0; k < shakeEnd; k++) stepper.step();
                totalContacts += stepper.getCoinContacts();
                totalSteps += shakeEnd;
            }
            System.out.printf(" %-8s  %4d   %8d   %8d   %.3f%n",
                    shell ? "**龟壳**" : "长方体", files.size(), totalSteps, totalContacts,
                    (double) totalContacts / totalSteps);
        }
    }

    private static Params withShell(boolean shell) throws Exception {
        var g = base.getGeometry();
        Object g2 = null;
        for (Constructor<?> c : g.getClass().getDeclaredConstructors()) {
            if (c.getParameterCount() != 9) continue;
            c.setAccessible(true);
            g2 = c.newInstance(g.getR(), g.getH(), g.getHoleSide(), g.getM(),
                    g.getLx(), g.getLy(), g.getLz(), shell, g.getBoxOrigin());
            break;
        }
        for (Method m : Params.class.getMethods()) {
            if (!m.getName().equals("copy") || m.getParameterCount() != 7) continue;
            return (Params) m.invoke(base, g2, base.getMaterial(), base.getSolver(), base.getSettle(),
                    base.getLimits(), base.getConventions(), base.getDeviations());
        }
        throw new IllegalStateException("找不到 Params.copy");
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
