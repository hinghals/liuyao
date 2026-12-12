import com.liuyao.demo.trace.SensorStream;
import com.liuyao.demo.trace.Trace;
import com.liuyao.demo.trace.TraceCodec;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * 真实摇动能量的正确口径：**去掉静态重力分量**。
 *
 * 旧口径 latRms = sqrt(mean(fx^2+fy^2))/g 被握持倾角污染：手机斜 45 度，
 * 不动也有 0.7 g。正确做法是先滑动平均取出静态分量，再算交流分量的均方根。
 *
 *   dyn(t) = f(t) - lowpass(f)(t)
 *   acLat  = rms(dyn.x, dyn.y) / g
 *   acVert = rms(dyn.z) / g
 */
public final class AcEnergy {

    private static final int WIN = 160; // ~0.4 s @ 397 Hz
    private static final float G = 9.80665f;

    public static void main(String[] args) throws Exception {
        Path root = Path.of(args.length > 0 ? args[0]
                : System.getProperty("user.home") + "\\liuyao-data");
        Path sessionsDir = root.resolve("sessions");
        Path tracesDir = root.resolve("traces");

        List<Path> jsons = new ArrayList<>();
        try (Stream<Path> s = Files.list(sessionsDir)) {
            s.filter(x -> x.toString().endsWith(".json")).sorted().forEach(jsons::add);
        }

        System.out.println();
        System.out.println("session | tilt | acLat | acVert | gyro | dur   | 6/7/8/9");
        System.out.println("--------+------+-------+--------+------+-------+----------------");

        List<double[]> acLat = new ArrayList<>();
        List<double[]> acVert = new ArrayList<>();
        List<Double> gyr = new ArrayList<>();
        List<Double> tilt = new ArrayList<>();
        List<String> label = new ArrayList<>();

        for (Path j : jsons) {
            Session se = parse(j);
            if (se.ids.size() != 6) continue;
            double la = 0, lv = 0, gg = 0, tl = 0;
            int n = 0;
            int[] counts = new int[4];
            for (int i = 0; i < 6; i++) {
                Path tf = tracesDir.resolve(se.ids.get(i) + ".lytr");
                if (!Files.isRegularFile(tf)) continue;
                Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(tf));
                Stats st = stats(tr);
                la += st.acLat;
                lv += st.acVert;
                gg += st.gyro;
                tl += st.tilt;
                counts[se.outcomes.get(i) - 6]++;
                n++;
            }
            if (n == 0) continue;
            la /= n; lv /= n; gg /= n; tl /= n;
            String snap = j.getFileName().toString().replace(".json", "");
            System.out.printf("%-7s | %4.0f | %5.2f | %6.2f | %4.2f | %5s | %3d %3d %3d %3d%n",
                    snap, Math.toDegrees(Math.acos(Math.min(1, tl))), la, lv, gg, "-", counts[0], counts[1], counts[2], counts[3]);
        }
    }

    private static int outcomeOf(int o) {
        return o;
    }

    private static final class Stats {
        double acLat, acVert, gyro, tilt;
    }

    private static Stats stats(Trace tr) {
        Stats s = new Stats();
        int[] tus = tr.getAccel().getTUs();
        float[] f = tr.getAccel().getXyz();
        float[] w = tr.getGyro().getXyz();
        int n = tus.length;
        int gn = tr.getGyro().getSize();
        int end = 0;
        while (end < n && tus[end] <= tr.getShakeEndUs()) end++;
        if (end < 2) return s;

        double al = 0, av = 0, gg = 0, tz = 0;
        double[] acc = new double[3];
        for (int i = 0; i < end; i++) {
            for (int k = 0; k < 3; k++) acc[k] += f[i * 3 + k];
            if (i >= WIN) for (int k = 0; k < 3; k++) acc[k] -= f[(i - WIN) * 3 + k];
            int len = Math.min(i + 1, WIN);
            double lx = acc[0] / len, ly = acc[1] / len, lz = acc[2] / len;
            double dx = f[i * 3] - lx, dy = f[i * 3 + 1] - ly, dz = f[i * 3 + 2] - lz;
            al += dx * dx + dy * dy;
            av += dz * dz;
            if (i < gn) {
                double wx = w[i * 3], wy = w[i * 3 + 1], wz = w[i * 3 + 2];
                gg += wx * wx + wy * wy + wz * wz;
            }
            double nl = Math.sqrt(lx * lx + ly * ly + lz * lz);
            if (nl > 1e-6) tz += lz / nl;
        }
        s.acLat = Math.sqrt(al / end) / G;
        s.acVert = Math.sqrt(av / end) / G;
        s.gyro = Math.sqrt(gg / end);
        s.tilt = tz / end;
        return s;
    }

    // ---------------------------------------------------------------- 解析

    private static final class Session {
        final List<String> ids = new ArrayList<>();
        final List<Integer> outcomes = new ArrayList<>();
    }

    private static Session parse(Path f) throws Exception {
        String json = Files.readString(f, StandardCharsets.UTF_8);
        int lb = json.indexOf('[', json.indexOf("\"lines\""));
        int rb = json.lastIndexOf(']');
        Session se = new Session();
        if (lb < 0 || rb < 0) return se;
        String body = json.substring(lb + 1, rb);
        List<String> objs = new ArrayList<>();
        int depth = 0, start = -1;
        boolean inStr = false;
        for (int i = 0; i < body.length(); i++) {
            char c = body.charAt(i);
            if (inStr) {
                if (c == '\\') i++;
                else if (c == '"') inStr = false;
                continue;
            }
            if (c == '"') inStr = true;
            else if (c == '{') { if (depth == 0) start = i; depth++; }
            else if (c == '}') {
                depth--;
                if (depth == 0 && start >= 0) { objs.add(body.substring(start, i + 1)); start = -1; }
            }
        }
        objs.sort(Comparator.comparingInt(AcEnergy::throwIndexOf));
        for (String o : objs) {
            se.ids.add(strOf(o, "trace_id"));
            se.outcomes.add(intOf(o, "outcome"));
        }
        return se;
    }

    private static int throwIndexOf(String o) {
        return intOf(o, "throw_index");
    }

    private static int intOf(String o, String k) {
        Matcher m = Pattern.compile("\"" + k + "\"\\s*:\\s*(-?\\d+)").matcher(o);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    private static String strOf(String o, String k) {
        Matcher m = Pattern.compile("\"" + k + "\"\\s*:\\s*\"([^\"]*)\"").matcher(o);
        return m.find() ? m.group(1) : "";
    }
}
