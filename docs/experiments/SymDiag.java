import com.liuyao.demo.physics.Coin;
import com.liuyao.demo.physics.Engine;
import com.liuyao.demo.physics.Faces;
import com.liuyao.demo.physics.Params;
import com.liuyao.demo.physics.Quat;
import com.liuyao.demo.physics.RandomInitial;
import com.liuyao.demo.physics.SessionState;
import com.liuyao.demo.physics.ThrowResult;
import com.liuyao.demo.physics.Vec3;
import com.liuyao.demo.trace.Trace;
import com.liuyao.demo.trace.TraceCodec;

import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** 分三层定位：变换本身对不对 → 物理对不对 → 读数对不对。 */
public final class SymDiag {

    private static Params params;
    private static final Vec3 UP = new Vec3(0f, 0f, 1f);

    public static void main(String[] args) throws Exception {
        params = defaultParams();
        Path dir = Path.of("docs", "data", "traces");
        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.list(dir)) {
            s.filter(x -> x.toString().endsWith(".lytr")).sorted().limit(3).forEach(files::add);
        }

        int tf = 0, tp = 0, n = 0;
        for (Path f : files) {
            Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(f));
            long seed = f.getFileName().toString().hashCode();

            // ---- 层 1：变换本身 ----
            SessionState a = RandomInitial.INSTANCE.sample(seed, params);
            SessionState b = RandomInitial.INSTANCE.sample(seed, params);
            for (int i = 0; i < 3; i++) b.getCoins().get(i).setQ(mirror(b.getCoins().get(i).getQ()));
            for (int i = 0; i < 3; i++) {
                int fa = Faces.INSTANCE.readFace(a.getCoins().get(i), UP, 1);
                int fb = Faces.INSTANCE.readFace(b.getCoins().get(i), UP, 1);
                n++;
                if (fb != -fa) tf++;
            }

            // ---- 层 2：物理 ----
            SessionState c = RandomInitial.INSTANCE.sample(seed, params);
            SessionState d = RandomInitial.INSTANCE.sample(seed, params);
            for (Coin co : d.getCoins()) co.setQ(mirror(co.getQ()));
            ThrowResult r1 = Engine.INSTANCE.simulate(tr, c, params, seed);
            ThrowResult r2 = Engine.INSTANCE.simulate(tr, d, params, seed);

            System.out.println(f.getFileName());
            System.out.println("  终面 A = " + r1.getFaces() + "  -> " + r1.getOutcome());
            System.out.println("  终面 B = " + r2.getFaces() + "  -> " + r2.getOutcome());
            List<Integer> expect = new ArrayList<>();
            for (int v : r1.getFaces()) expect.add(-v);
            System.out.println("  期望 B = " + expect + (expect.equals(r2.getFaces()) ? "   ✅" : "   ❌"));
            if (!expect.equals(r2.getFaces())) tp++;
            System.out.println();
        }
        System.out.printf("层1 变换检验：%d 个面，失败 %d%n", n, tf);
        System.out.printf("层2 物理检验：3 条轨迹，失败 %d%n", tp);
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
