import com.liuyao.demo.physics.Engine;
import com.liuyao.demo.physics.Faces;
import com.liuyao.demo.physics.Params;
import com.liuyao.demo.physics.RandomInitial;
import com.liuyao.demo.physics.SessionState;
import com.liuyao.demo.physics.ThrowResult;
import com.liuyao.demo.trace.Trace;
import com.liuyao.demo.trace.TraceCodec;

import java.lang.reflect.Constructor;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * 离线探针：把一批真机 snapshot 读成一张可分析的线表。
 *
 * 关键点：**A8（状态跨投掷延续）不需要改 app 也能测。**
 * 每投的轨迹都落盘了，第一投的初态由 `seed` 还原（`RandomInitial.sample` 是纯函数），
 * 之后每投把上一投的 `ThrowResult.finalState` 喂进去 —— 这就是对同一批真实摇动的
 * A8 反事实重放。
 *
 * 输入：一个根目录，下面每个子目录是一份 `files/` 快照（含 session.json 与 traces/）；
 *       根目录自己也可以是快照。
 * 条件：可选 `conditions.txt`，每行 `<ISO时刻> <标签>`，按时间取"最近的前一条"。
 *
 * 输出：CSV（stdout）+ 汇总。
 */
public final class Probe {

    private static final Pattern NUM = Pattern.compile("\"%s\"\\s*:\\s*(-?\\d+)");
    private static final Pattern STR = Pattern.compile("\"%s\"\\s*:\\s*\"([^\"]*)\"");

    private static Params params;

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            System.out.println("用法: Probe <snapshot根目录> [conditions.txt]");
            return;
        }
        params = defaultParams();
        Path root = Path.of(args[0]);
        List<Cond> conds = args.length > 1 ? loadConds(Path.of(args[1])) : List.of();

        List<Path> snaps = new ArrayList<>();
        Path sharedTraces = null;
        if (Files.isDirectory(root.resolve("sessions"))) {
            // 扁平布局：sessions/*.json 是历次 session.json，traces/ 共用
            try (Stream<Path> s = Files.list(root.resolve("sessions"))) {
                s.filter(x -> x.getFileName().toString().endsWith(".json"))
                        .sorted()
                        .forEach(snaps::add);
            }
            sharedTraces = root.resolve("traces");
        } else if (Files.isRegularFile(root.resolve("session.json"))) {
            snaps.add(root.resolve("session.json"));
        } else if (Files.isDirectory(root)) {
            try (Stream<Path> s = Files.list(root)) {
                s.filter(Files::isDirectory).sorted()
                        .map(d -> d.resolve("session.json"))
                        .filter(Files::isRegularFile)
                        .forEach(snaps::add);
            }
        }
        if (snaps.isEmpty()) {
            System.out.println("没找到任何 session.json");
            return;
        }

        List<Row> rows = new ArrayList<>();
        for (Path json : snaps) {
            Path tracesDir = sharedTraces != null
                    ? sharedTraces
                    : json.getParent().resolve("traces");
            rows.addAll(readSnapshot(json, tracesDir, conds));
        }

        dump(rows);
    }

    // ---------------------------------------------------------------- 读快照

    private static List<Row> readSnapshot(Path f, Path tracesDir, List<Cond> conds) throws Exception {
        if (!Files.isRegularFile(f)) return List.of();
        String json = Files.readString(f, StandardCharsets.UTF_8);

        int lp = json.indexOf("\"lines\"");
        if (lp < 0) return List.of();
        int lb = json.indexOf('[', lp);
        int rb = matchBracket(json, lb);
        if (lb < 0 || rb < 0) return List.of();
        String body = json.substring(lb + 1, rb);

        List<Line> lines = new ArrayList<>();
        for (String obj : splitObjects(body)) {
            int outcome = intOf(obj, "outcome", -1);
            String traceId = strOf(obj, "trace_id");
            if (outcome < 6 || outcome > 9 || traceId.isEmpty()) continue;
            lines.add(new Line(
                    outcome,
                    traceId,
                    longOf(obj, "seed", 0L),
                    intOf(obj, "throw_index", -1),
                    intOf(obj, "branches", 0),
                    longOf(obj, "created_at_ns", 0L)));
        }
        if (lines.isEmpty()) return List.of();
        lines.sort(Comparator.comparingInt(l -> l.throwIndex < 0 ? 0 : l.throwIndex));

        // 逐投：载入轨迹、算能量、跑 A8 重放
        List<Row> out = new ArrayList<>();
        SessionState state = null;
        for (int i = 0; i < lines.size(); i++) {
            Line ln = lines.get(i);
            Path tf = findTrace(tracesDir, ln.traceId);
            if (tf == null) continue;
            Trace tr = TraceCodec.INSTANCE.decode(Files.readAllBytes(tf));

            if (state == null) state = RandomInitial.INSTANCE.sample(ln.seed, params);
            ThrowResult r = Engine.INSTANCE.simulate(tr, state, params, ln.seed);
            state = r.getFinalState();

            Energy e = energy(tr);
            Row row = new Row();
            row.snapshot = f.getFileName().toString().replace(".json", "");
            row.index = i;
            row.timeNs = ln.createdAtNs;
            row.condition = conditionAt(conds, ln.createdAtNs);
            row.outcomeApp = ln.outcome;
            row.outcomeA8 = r.getOutcome();
            row.branches = ln.branches;
            row.latRms = e.latRms;
            row.vPeak = e.vPeak;
            row.gyroRms = e.gyroRms;
            row.durationS = e.durationS;
            out.add(row);
        }
        return out;
    }

    // ---------------------------------------------------------------- 输出

    private static void dump(List<Row> rows) {
        System.out.println("snapshot,line,iso_time,condition,outcome_app,outcome_a8,branches,latRms_g,vPeak_g,gyroRms,duration_s");
        for (Row r : rows) {
            System.out.printf("%s,%d,%s,%s,%d,%d,%d,%.4f,%.3f,%.3f,%.2f%n",
                    r.snapshot, r.index, iso(r.timeNs), r.condition,
                    r.outcomeApp, r.outcomeA8, r.branches,
                    r.latRms, r.vPeak, r.gyroRms, r.durationS);
        }
        System.out.println();

        summary("app 记录", rows, true);
        summary("A8 重放（反事实）", rows, false);
    }

    private static void summary(String title, List<Row> rows, boolean useApp) {
        int[] counts = new int[4];
        int n = 0;
        for (Row r : rows) {
            counts[(useApp ? r.outcomeApp : r.outcomeA8) - 6]++;
            n++;
        }
        if (n == 0) return;
        double chi = chi2(counts);
        System.out.printf("=== %s === n=%d%n", title, n);

        System.out.printf("  6/7/8/9 = %d %d %d %d   chi2(vs 1:3:3:1) = %.2f%n",
                counts[0], counts[1], counts[2], counts[3], chi);

        // 一阶相关（同一快照内相邻爻；A8 才有意义）
        double num = 0;
        double den = 0;
        int pairs = 0;
        double sum = 0;
        for (Row r : rows) sum += Faces.INSTANCE.isYang(useApp ? r.outcomeApp : r.outcomeA8) ? 1 : 0;
        double mean = sum / n;
        for (int i = 1; i < rows.size(); i++) {
            if (!rows.get(i).snapshot.equals(rows.get(i - 1).snapshot)) continue;
            double a = (Faces.INSTANCE.isYang(useApp ? rows.get(i - 1).outcomeApp : rows.get(i - 1).outcomeA8) ? 1 : 0) - mean;
            double b = (Faces.INSTANCE.isYang(useApp ? rows.get(i).outcomeApp : rows.get(i).outcomeA8) ? 1 : 0) - mean;
            num += a * b;
            pairs++;
        }
        for (Row r : rows) {
            double d = (Faces.INSTANCE.isYang(useApp ? r.outcomeApp : r.outcomeA8) ? 1 : 0) - mean;
            den += d * d;
        }
        if (pairs > 0 && den > 0) {
            System.out.printf("  相邻爻 rho1 = %+.3f  (n_pairs=%d, se≈%.3f)%n",
                    num / den, pairs, 1.0 / Math.sqrt(pairs));
        }

        // 按能量分箱
        double[] edges = {0.5, 1.0, 1.5, 2.5, 1e9};
        System.out.println("  能量分箱（latRms g）  6/7/8/9        阳比");
        double lo = 0;
        for (double hi : edges) {
            int[] c = new int[4];
            int k = 0;
            for (Row r : rows) {
                if (r.latRms >= lo && r.latRms < hi) {
                    c[(useApp ? r.outcomeApp : r.outcomeA8) - 6]++;
                    k++;
                }
            }
            if (k > 0) {
                System.out.printf("    [%.1f, %.1f)  n=%3d   %3d %3d %3d %3d    %.2f%n",
                        lo, hi > 1e8 ? 99.0 : hi, k, c[0], c[1], c[2], c[3],
                        (c[1] + c[3]) / (double) k);
            }
            lo = hi;
        }

        // 按条件
        List<String> labels = new ArrayList<>();
        for (Row r : rows) if (!labels.contains(r.condition)) labels.add(r.condition);
        if (labels.size() > 1) {
            System.out.println("  按条件:");
            for (String lab : labels) {
                int[] c = new int[4];
                int k = 0;
                double energy = 0;
                for (Row r : rows) {
                    if (!r.condition.equals(lab)) continue;
                    c[(useApp ? r.outcomeApp : r.outcomeA8) - 6]++;
                    energy += r.latRms;
                    k++;
                }
                System.out.printf("    %-12s n=%3d  阳比=%.2f  平均能量=%.2f g  6/7/8/9 = %d %d %d %d%n",
                        lab, k, (c[1] + c[3]) / (double) k, energy / k, c[0], c[1], c[2], c[3]);
            }
        }
        System.out.println();
    }

    // ---------------------------------------------------------------- 小工具

    private static final class Line {
        final int outcome;
        final String traceId;
        final long seed;
        final int throwIndex;
        final int branches;
        final long createdAtNs;

        Line(int outcome, String traceId, long seed, int throwIndex, int branches, long createdAtNs) {
            this.outcome = outcome;
            this.traceId = traceId;
            this.seed = seed;
            this.throwIndex = throwIndex;
            this.branches = branches;
            this.createdAtNs = createdAtNs;
        }
    }

    private static final class Row {
        String snapshot = "";
        int index;
        long timeNs;
        String condition = "-";
        int outcomeApp;
        int outcomeA8;
        int branches;
        double latRms, vPeak, gyroRms, durationS;
    }

    private static final class Cond {
        final long atNs;
        final String label;

        Cond(long atNs, String label) {
            this.atNs = atNs;
            this.label = label;
        }
    }

    private static final class Energy {
        double latRms, vPeak, gyroRms, durationS;
    }

    private static Energy energy(Trace t) {
        Energy e = new Energy();
        int[] tus = t.getAccel().getTUs();
        float[] a = t.getAccel().getXyz();
        float[] g = t.getGyro().getXyz();
        int gn = t.getGyro().getSize();
        double lat2 = 0;
        double gy2 = 0;
        int k = 0;
        for (int i = 0; i < tus.length; i++) {
            if (tus[i] > t.getShakeEndUs()) break;
            float fx = a[i * 3];
            float fy = a[i * 3 + 1];
            float fz = a[i * 3 + 2];
            lat2 += fx * fx + fy * fy;
            e.vPeak = Math.max(e.vPeak, Math.abs(fz) / Engine.GRAVITY);
            if (i < gn) {
                float wx = g[i * 3];
                float wy = g[i * 3 + 1];
                float wz = g[i * 3 + 2];
                gy2 += wx * wx + wy * wy + wz * wz;
            }
            k++;
        }
        e.latRms = k > 0 ? Math.sqrt(lat2 / k) / Engine.GRAVITY : 0;
        e.gyroRms = k > 0 ? Math.sqrt(gy2 / k) : 0;
        e.durationS = tus.length > 0 ? tus[tus.length - 1] / 1e6 : 0;
        return e;
    }

    private static Path findTrace(Path dir, String id) {
        Path p = dir.resolve(id + ".lytr");
        if (Files.isRegularFile(p)) return p;
        p = dir.resolve(id);
        if (Files.isRegularFile(p)) return p;
        if (!Files.isDirectory(dir)) return null;
        try (Stream<Path> s = Files.list(dir)) {
            return s.filter(x -> x.getFileName().toString().startsWith(id)).findFirst().orElse(null);
        } catch (Exception ex) {
            return null;
        }
    }

    private static List<Cond> loadConds(Path p) throws Exception {
        List<Cond> out = new ArrayList<>();
        for (String raw : Files.readAllLines(p, StandardCharsets.UTF_8)) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] parts = line.split("\\s+", 2);
            if (parts.length < 2) continue;
            out.add(new Cond(Instant.parse(parts[0]).toEpochMilli() * 1_000_000L, parts[1].trim()));
        }
        out.sort(Comparator.comparingLong(c -> c.atNs));
        return out;
    }

    private static String conditionAt(List<Cond> conds, long ns) {
        String label = "-";
        for (Cond c : conds) {
            if (c.atNs <= ns) label = c.label;
            else break;
        }
        return label;
    }

    private static String iso(long ns) {
        if (ns <= 0) return "-";
        return Instant.ofEpochSecond(ns / 1_000_000_000L, ns % 1_000_000_000L).toString();
    }

    private static int matchBracket(String s, int open) {
        int depth = 0;
        boolean inStr = false;
        for (int i = open; i < s.length(); i++) {
            char c = s.charAt(i);
            if (inStr) {
                if (c == '\\') i++;
                else if (c == '"') inStr = false;
            } else if (c == '"') {
                inStr = true;
            } else if (c == '[') {
                depth++;
            } else if (c == ']') {
                depth--;
                if (depth == 0) return i;
            }
        }
        return -1;
    }

    private static List<String> splitObjects(String body) {
        List<String> out = new ArrayList<>();
        int depth = 0;
        int start = -1;
        boolean inStr = false;
        for (int i = 0; i < body.length(); i++) {
            char c = body.charAt(i);
            if (inStr) {
                if (c == '\\') i++;
                else if (c == '"') inStr = false;
                continue;
            }
            if (c == '"') {
                inStr = true;
            } else if (c == '{') {
                if (depth == 0) start = i;
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0 && start >= 0) {
                    out.add(body.substring(start, i + 1));
                    start = -1;
                }
            }
        }
        return out;
    }

    private static int intOf(String obj, String key, int fallback) {
        Matcher m = Pattern.compile(String.format(NUM.pattern(), key)).matcher(obj);
        return m.find() ? Integer.parseInt(m.group(1)) : fallback;
    }

    private static long longOf(String obj, String key, long fallback) {
        Matcher m = Pattern.compile(String.format(NUM.pattern(), key)).matcher(obj);
        return m.find() ? Long.parseLong(m.group(1)) : fallback;
    }

    private static String strOf(String obj, String key) {
        Matcher m = Pattern.compile(String.format(STR.pattern(), key)).matcher(obj);
        return m.find() ? m.group(1) : "";
    }

    private static double chi2(int[] c) {
        double total = 0;
        for (int x : c) total += x;
        if (total <= 0) return 0;
        double[] e = {0.125, 0.375, 0.375, 0.125};
        double chi = 0;
        for (int i = 0; i < 4; i++) {
            double exp = e[i] * total;
            double d = c[i] - exp;
            chi += d * d / exp;
        }
        return chi;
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
