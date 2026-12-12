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
 * 静止时实测比力指向哪里？
 *
 * `Faces.upFrom(f)` 用 **−f** 当"上"，不是容器 z 轴。
 * 手机被斜着拿时两者差很多——用错参考系会把"平躺"量成"立着"。
 */
public final class UpCheck {

    public static void main(String[] args) throws Exception {
        Params p = defaultParams();
        int n = args.length > 0 ? Integer.parseInt(args[0]) : 10;

        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.list(Path.of("docs", "data", "traces"))) {
            s.filter(x -> x.toString().endsWith(".lytr")).sorted().limit(n).forEach(files::add);
        }

        System.out.println();
        System.out.println(" 轨迹      |f|    f 方向          −f 与 +z 夹角（0° = 手机水平朝上）");
        System.out.println("---------------------------------------------------------------");
        double maxTilt = 0;
        for (Path f : files) {
            Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(f));
            int shakeEnd = (int) (tr.getShakeEndUs() / 1e6f / p.getSolver().getDt());
            CapturedMotion m = new CapturedMotion(tr, p);
            Vec3 fv = m.at(Math.min(shakeEnd + 2000, 100000)).getF();
            double fm = Math.sqrt(fv.getX() * fv.getX() + fv.getY() * fv.getY() + fv.getZ() * fv.getZ());
            // up = −f/|f|；与 +z 的夹角
            double uz = -fv.getZ() / fm;
            double tilt = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, uz))));
            if (tilt > maxTilt) maxTilt = tilt;
            System.out.printf(" %s  %5.2f  (%+.2f,%+.2f,%+.2f)   %5.1f°%n",
                    f.getFileName().toString().substring(0, 8), fm,
                    fv.getX() / fm, fv.getY() / fm, fv.getZ() / fm, tilt);
        }
        System.out.printf("%n 最大倾角 %.1f°%n", maxTilt);
        System.out.println(maxTilt < 5 ? " ⟹ up ≈ 容器 z 轴，前面用 z 轴量朝向是对的"
                : " ⟹ up 与容器 z 轴差别很大，前面用 z 轴量朝向是错的");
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
