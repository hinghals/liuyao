import com.liuyao.demo.trace.Trace;
import com.liuyao.demo.trace.TraceCodec;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** 轨迹里的峰值：|f| 与 |ω| 有没有碰到限幅。 */
public final class PeakTest {

    public static void main(String[] args) throws Exception {
        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.list(Path.of("docs", "data", "traces"))) {
            s.filter(x -> x.toString().endsWith(".lytr")).sorted().forEach(files::add);
        }
        double fMax = 0, wMax = 0;
        String fFile = "", wFile = "";
        long nAcc = 0, nGyr = 0;
        int fClip = 0, wClip = 0;

        for (Path p : files) {
            Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(p));
            float[] a = tr.getAccel().getXyz();
            float[] g = tr.getGyro().getXyz();
            for (int i = 0; i < a.length; i += 3) {
                double v = Math.sqrt(a[i] * a[i] + a[i + 1] * a[i + 1] + a[i + 2] * a[i + 2]);
                if (v > fMax) { fMax = v; fFile = p.getFileName().toString(); }
                if (v >= 159.9) fClip++;
                nAcc++;
            }
            for (int i = 0; i < g.length; i += 3) {
                double v = Math.sqrt(g[i] * g[i] + g[i + 1] * g[i + 1] + g[i + 2] * g[i + 2]);
                if (v > wMax) { wMax = v; wFile = p.getFileName().toString(); }
                if (v >= 34.9) wClip++;
                nGyr++;
            }
        }

        System.out.printf("%n轨迹 %d 条   加速度样本 %d   陀螺样本 %d%n%n", files.size(), nAcc, nGyr);
        System.out.printf("max |f| = %7.2f m/s²  (%5.2f g)   限幅 fMax      = 160   触顶样本 %d%n",
                fMax, fMax / 9.80665, fClip);
        System.out.printf("           %s%n", fFile);
        System.out.printf("max |ω| = %7.2f rad/s              限幅 omegaMax  =  35   触顶样本 %d%n",
                wMax, wClip);
        System.out.printf("           %s%n%n", wFile);

        System.out.println("=== 接触余量 vs 每步位移 ===");
        float dt = 1f / 2048f, margin = 1e-3f;
        System.out.printf("dt = %.4f ms   margin = %.2f mm%n", dt * 1000, margin * 1000);
        double vCrit = margin / dt;
        System.out.printf("margin/dt = %.2f m/s  ⟹ 相对接近速度超过它，一步就能越过 margin%n", vCrit);
        System.out.println("撞击速度分位见 ImpactCurve 注释：p50=0.593  p95=1.893  p99=2.407  max=3.39 m/s");
    }
}
