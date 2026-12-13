import com.liuyao.demo.physics.CapturedMotion;
import com.liuyao.demo.physics.Params;
import com.liuyao.demo.physics.Vec3;
import com.liuyao.demo.trace.Trace;
import com.liuyao.demo.trace.TraceCodec;

import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * 判定阴阳用的 `up = f/|f|`，在收尾窗口里抖多少？
 *
 * `up` 取的是**单步瞬时值**。如果手放下后还有残余晃动，`f` 的方向就会抖，
 * 而一个采样点就决定了三枚币的阴阳。
 *
 * 这里量：收尾前 32 步（一个睡眠窗口）内，`up` 相对其均值的**最大夹角**。
 */
public final class UpNoise {

    private static Params p;

    public static void main(String[] args) throws Exception {
        p = defaultParams();
        int nTraces = args.length > 0 ? Integer.parseInt(args[0]) : 20;

        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.list(Path.of("docs", "data", "traces"))) {
            s.filter(x -> x.toString().endsWith(".lytr")).sorted().limit(nTraces).forEach(files::add);
        }

        System.out.println();
        System.out.println(" 轨迹      收尾步   up 在 32 步内的最大偏离   |f| 均值   竖直角(与容器+z)");
        System.out.println("--------------------------------------------------------------------------------");
        double worst = 0;
        for (Path f : files) {
            Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(f));
            int shakeEnd = (int) (tr.getShakeEndUs() / 1e6f / p.getSolver().getDt());
            CapturedMotion m = new CapturedMotion(tr, p);

            // 均值方向
            double sx = 0, sy = 0, sz = 0, fm = 0;
            int from = shakeEnd + 8, to = shakeEnd + 40;
            for (int k = from; k < to; k++) {
                Vec3 fv = m.at(k).getF();
                double n = Math.sqrt(fv.getX() * fv.getX() + fv.getY() * fv.getY() + fv.getZ() * fv.getZ());
                if (n < 1e-6) continue;
                sx += fv.getX() / n; sy += fv.getY() / n; sz += fv.getZ() / n;
                fm += n;
            }
            double sl = Math.sqrt(sx * sx + sy * sy + sz * sz);
            if (sl < 1e-9) continue;
            sx /= sl; sy /= sl; sz /= sl;

            double maxAng = 0;
            for (int k = from; k < to; k++) {
                Vec3 fv = m.at(k).getF();
                double n = Math.sqrt(fv.getX() * fv.getX() + fv.getY() * fv.getY() + fv.getZ() * fv.getZ());
                if (n < 1e-6) continue;
                double dot = (fv.getX() / n) * sx + (fv.getY() / n) * sy + (fv.getZ() / n) * sz;
                double ang = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, dot))));
                if (ang > maxAng) maxAng = ang;
            }
            if (maxAng > worst) worst = maxAng;
            double vert = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, sz))));
            System.out.printf(" %s  %6d   %8.2f°            %6.2f     %6.1f°%n",
                    f.getFileName().toString().substring(0, 8), shakeEnd, maxAng,
                    fm / Math.max(1, to - from), vert);
        }
        System.out.printf("%n最大偏离 %.2f°%n", worst);
        System.out.printf("边缘阈值 EDGE_D = %.3f → 距竖立 %.2f°%n",
                com.liuyao.demo.physics.Faces.EDGE_D,
                Math.toDegrees(Math.asin(com.liuyao.demo.physics.Faces.EDGE_D)));
        System.out.println(worst > Math.toDegrees(Math.asin(com.liuyao.demo.physics.Faces.EDGE_D))
                ? " ⟹ **抖动比 edge 阈值还大**：一个币只要倾角小于抖动幅度，阴阳就可能被噪声决定"
                : " ⟹ 抖动小于 edge 阈值，阈值能盖住它");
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
