import com.liuyao.demo.physics.Coin;
import com.liuyao.demo.physics.Faces;
import com.liuyao.demo.physics.Params;
import com.liuyao.demo.physics.Quat;
import com.liuyao.demo.physics.Vec3;

import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * **台账自证**：只凭 session.json 里的 `faces` / `up` / `final_q`，
 * 重算一遍读面，和记录的 `outcome` 对照。
 *
 * 如果不一致，说明"程序判断"这一环有问题；如果一致，说明
 * `final_q + up → faces → outcome` 整条链路在**真机上**是对的。
 *
 * 这是唯一能绕开 ARM/x86 混沌分岔的验证方式：
 * 不需要复现轨迹，只需要复现**读面**那一步。
 */
public final class LedgerAudit {

    private static Params p;

    public static void main(String[] args) throws Exception {
        p = defaultParams();
        Path f = Path.of(args.length > 0 ? args[0] : "build/live4/session.json");
        String json = Files.readString(f);
        System.out.println();

        // 逐条 line 抓字段
        Pattern linePat = Pattern.compile("\\{([^{}]*?)\\}", Pattern.DOTALL);
        Matcher m = linePat.matcher(json);
        List<String> blocks = new ArrayList<>();
        while (m.find()) {
            String b = m.group(1);
            if (b.contains("\"outcome\"") && b.contains("\"faces\"")) blocks.add(b);
        }
        if (blocks.isEmpty()) {
            System.out.println("这份台账没有审计字段（faces/up/final_q）——是旧版记录的。");
            System.out.println("v0.3.0 之后的卦才有。");
            return;
        }

        int ok = 0, bad = 0;
        System.out.println(" 爻  outcome  faces      三枚币 |轴·up|（越接近 0 越危险，< 0.05 会作废）  一致");
        System.out.println("------------------------------------------------------------------------------------");
        for (int i = 0; i < blocks.size(); i++) {
            String b = blocks.get(i);
            int outcome = (int) num(b, "outcome");
            int[] faces = ints(str(b, "faces"));
            float[] up = floats(str(b, "up"));
            float[] q = floats(str(b, "final_q"));
            if (faces.length != 3 || up.length != 3 || q.length != 12) {
                System.out.printf(" %2d  ？字段不全 faces=%d up=%d final_q=%d%n",
                        i + 1, faces.length, up.length, q.length);
                bad++;
                continue;
            }
            Vec3 upv = new Vec3(up[0], up[1], up[2]);
            List<Integer> re = new ArrayList<>();
            StringBuilder detail = new StringBuilder();
            for (int c = 0; c < 3; c++) {
                Quat qq = new Quat(q[c * 4], q[c * 4 + 1], q[c * 4 + 2], q[c * 4 + 3]);
                Coin coin = new Coin(new Vec3(0f, 0f, 0f), qq, new Vec3(0f, 0f, 0f), new Vec3(0f, 0f, 0f));
                int face = Faces.INSTANCE.readFace(coin, upv, 1);
                re.add(face);
                double d = dot(axisOf(qq), upv);
                detail.append(String.format("%+.0f(%.2f) ", (double) face, Math.abs(d)));
            }
            int reOutcome = Faces.INSTANCE.outcomeOf(re);
            boolean same = reOutcome == outcome
                    && re.get(0) == faces[0] && re.get(1) == faces[1] && re.get(2) == faces[2];
            if (same) ok++; else bad++;
            System.out.printf(" %2d  %8d   %-10s  %s  %s%n",
                    i + 1, outcome, joinInt(faces), detail.toString().trim(), same ? "✔" : "✘");
        }

        System.out.printf("%n结果：%d 条一致，%d 条不一致%n", ok, bad);
        System.out.println(bad == 0
                ? "⟹ 台账自证通过：`final_q + up → faces → outcome` 在真机上是对的"
                : "⟹ **有不一致，读面链路有问题**");
    }

    // ---- 极简 JSON 字段提取（台账格式固定，够用）----
    private static String str(String b, String key) {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*\"([^\"]*)\"").matcher(b);
        return m.find() ? m.group(1) : "";
    }

    private static double num(String b, String key) {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*(-?[0-9.]+)").matcher(b);
        return m.find() ? Double.parseDouble(m.group(1)) : Double.NaN;
    }

    private static int[] ints(String s) {
        if (s.isBlank()) return new int[0];
        String[] t = s.split(",");
        int[] r = new int[t.length];
        for (int i = 0; i < t.length; i++) r[i] = Integer.parseInt(t[i].trim());
        return r;
    }

    private static float[] floats(String s) {
        if (s.isBlank()) return new float[0];
        String[] t = s.split(",");
        float[] r = new float[t.length];
        for (int i = 0; i < t.length; i++) r[i] = Float.parseFloat(t[i].trim());
        return r;
    }

    private static String joinInt(int[] a) {
        StringBuilder sb = new StringBuilder();
        for (int v : a) { if (sb.length() > 0) sb.append(','); sb.append(v); }
        return sb.toString();
    }

    private static String joinInt(List<Integer> a) {
        StringBuilder sb = new StringBuilder();
        for (int v : a) { if (sb.length() > 0) sb.append(','); sb.append(v); }
        return sb.toString();
    }

    private static Vec3 axisOf(Quat q) {
        float x = q.getX(), y = q.getY(), z = q.getZ(), w = q.getW();
        return new Vec3(2f * (x * z + y * w), 2f * (y * z - x * w), 1f - 2f * (x * x + y * y));
    }

    private static double dot(Vec3 a, Vec3 b) {
        return a.getX() * b.getX() + a.getY() * b.getY() + a.getZ() * b.getZ();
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
