import com.liuyao.demo.physics.Engine;
import com.liuyao.demo.physics.Faces;
import com.liuyao.demo.physics.Params;
import com.liuyao.demo.physics.RandomInitial;
import com.liuyao.demo.physics.SessionState;
import com.liuyao.demo.physics.ThrowResult;
import com.liuyao.demo.trace.SensorStream;
import com.liuyao.demo.trace.Trace;
import com.liuyao.demo.trace.TraceCodec;

import java.lang.reflect.Constructor;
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
 * 幅度 × A8：把已录到的真实手势按比例缩小，重放成 A8 串联链，扫一阶相关 ρ1。
 *
 * 缩放只作用于**动态分量**：f = lowpass(f) + s * (f - lowpass(f))，陀螺整体乘 s。
 * 这样"同一个手势，做得更轻"，而不是把重力也缩掉。
 */
public final class AmplitudeChain {

    private static Params params;
    private static final int WIN = 160; // 约 0.4 s @ 397 Hz 的滑动平均

    public static void main(String[] args) throws Exception {
        params = defaultParams();
        Path root = Path.of(args.length > 0 ? args[0]
                : System.getProperty("user.home") + "\\liuyao-data");
        Path sessionsDir = root.resolve("sessions");
        Path tracesDir = root.resolve("traces");

        List<Session> sessions = new ArrayList<>();
        try (Stream<Path> s = Files.list(sessionsDir)) {
            s.filter(x -> x.toString().endsWith(".json")).sorted().forEach(p -> {
                try {
                    Session se = parse(p);
                    if (se.ids.size() == 6) sessions.add(se);
                } catch (Exception ignored) {
                    // 坏文件跳过
                }
            });
        }
        System.out.printf("%n=== 幅度 × A8 · %d 个会话 ===%n", sessions.size());
        System.out.println("缩放s | 阳比  | p_coin | p_line | rho1   | H6    | 6/7/8/9");
        System.out.println("------+-------+--------+--------+--------+-------+----------------");

        float[] scales = {1.0f, 0.85f, 0.7f, 0.55f, 0.45f, 0.35f, 0.25f};
        for (float s : scales) {
            measure(sessions, tracesDir, s);
        }
    }

    private static void measure(List<Session> sessions, Path tracesDir, float s) throws Exception {
        int[] counts = new int[4];
        int coinFlip = 0, coinTot = 0;
        int lineFlip = 0, lineTot = 0;
        double num = 0, den = 0;
        List<Integer> yang = new ArrayList<>();

        for (Session se : sessions) {
            SessionState st = RandomInitial.INSTANCE.sample(se.seeds.get(0), params);
            int prevCoin = -1;
            int[] prev = new int[3];
            int[] facePrev = null;
            int prevYang = -1;
            for (int i = 0; i < 6; i++) {
                Path tf = tracesDir.resolve(se.ids.get(i) + ".lytr");
                if (!Files.isRegularFile(tf)) { st = null; break; }
                Trace tr = scale(TraceCodec.INSTANCE.decode(Files.readAllBytes(tf)), s);
                ThrowResult r = Engine.INSTANCE.simulate(tr, st, params, se.seeds.get(i));
                st = r.getFinalState();
                int o = r.getOutcome();
                counts[o - 6]++;
                int y = Faces.INSTANCE.isYang(o) ? 1 : 0;
                yang.add(y);
                List<Integer> f = r.getFaces();
                if (facePrev != null) {
                    for (int c = 0; c < 3; c++) if (f.get(c) != facePrev[c]) coinFlip++;
                    coinTot += 3;
                }
                facePrev = new int[]{f.get(0), f.get(1), f.get(2)};
                if (prevYang >= 0) {
                    lineFlip += (y != prevYang) ? 1 : 0;
                    lineTot++;
                }
                prevYang = y;
                prevCoin = 0;
                prev = prev;
            }
        }

        double mean = 0;
        for (int v : yang) mean += v;
        mean /= yang.size();
        for (int i = 0; i < yang.size(); i++) {
            double d = yang.get(i) - mean;
            den += d * d;
            if (i > 0 && (i % 6) != 0) num += d * (yang.get(i - 1) - mean);
        }
        double rho = den > 0 ? num / den : 0;
        float pCoin = coinTot > 0 ? (float) coinFlip / coinTot : 0;
        float pLine = lineTot > 0 ? (float) lineFlip / lineTot : 0;
        float h6 = 1f + 5f * ent(pLine);
        double ch = chi2(counts);

        System.out.printf("%5.2f | %.3f | %6.3f | %6.3f | %+6.3f | %5.3f | %3d %3d %3d %3d   chi2=%.1f%n",
                s, mean, pCoin, pLine, rho, h6, counts[0], counts[1], counts[2], counts[3], ch);
    }

    private static float ent(float p) {
        if (p <= 0f || p >= 1f) return 0f;
        double q = 1 - p;
        return (float) (-(p * Math.log(p) + q * Math.log(q)) / Math.log(2));
    }

    private static double chi2(int[] c) {
        double t = 0;
        for (int x : c) t += x;
        if (t <= 0) return 0;
        double[] e = {0.125, 0.375, 0.375, 0.125};
        double chi = 0;
        for (int i = 0; i < 4; i++) {
            double ex = e[i] * t;
            double d = c[i] - ex;
            chi += d * d / ex;
        }
        return chi;
    }

    // ------------------------------------------------------------ 缩放

    private static Trace scale(Trace tr, float s) {
        return new Trace(tr.getT0Ns(), tr.getShakeEndUs(), tr.getFlags(),
                scaleA(tr.getAccel(), s), scaleG(tr.getGyro(), s));
    }

    /** f = lowpass + s * (f - lowpass)：只缩动态分量，不动重力。 */
    private static SensorStream scaleA(SensorStream st, float s) {
        int n = st.getSize();
        float[] out = new float[n * 3];
        float[] xyz = st.getXyz();
        double[] acc = new double[3];
        for (int i = 0; i < n; i++) {
            for (int k = 0; k < 3; k++) acc[k] += xyz[i * 3 + k];
            if (i >= WIN) for (int k = 0; k < 3; k++) acc[k] -= xyz[(i - WIN) * 3 + k];
            int len = Math.min(i + 1, WIN);
            for (int k = 0; k < 3; k++) {
                float lp = (float) (acc[k] / len);
                float v = xyz[i * 3 + k];
                out[i * 3 + k] = lp + s * (v - lp);
            }
        }
        return new SensorStream(st.getTUs().clone(), out);
    }

    private static SensorStream scaleG(SensorStream st, float s) {
        float[] out = new float[st.getXyz().length];
        for (int i = 0; i < out.length; i++) out[i] = st.getXyz()[i] * s;
        return new SensorStream(st.getTUs().clone(), out);
    }

    // ------------------------------------------------------------ 解析

    private static final class Session {
        final List<String> ids = new ArrayList<>();
        final List<Long> seeds = new ArrayList<>();
    }

    private static Session parse(Path f) throws Exception {
        String json = Files.readString(f, StandardCharsets.UTF_8);
        int lp = json.indexOf("\"lines\"");
        int lb = json.indexOf('[', lp);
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
        objs.sort(Comparator.comparingInt(o -> intOf(o, "throw_index")));
        for (String o : objs) {
            se.ids.add(strOf(o, "trace_id"));
            se.seeds.add(longOf(o, "seed"));
        }
        return se;
    }

    private static int intOf(String o, String k) {
        Matcher m = Pattern.compile("\"" + k + "\"\\s*:\\s*(-?\\d+)").matcher(o);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    private static long longOf(String o, String k) {
        Matcher m = Pattern.compile("\"" + k + "\"\\s*:\\s*(-?\\d+)").matcher(o);
        return m.find() ? Long.parseLong(m.group(1)) : 0L;
    }

    private static String strOf(String o, String k) {
        Matcher m = Pattern.compile("\"" + k + "\"\\s*:\\s*\"([^\"]*)\"").matcher(o);
        return m.find() ? m.group(1) : "";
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
