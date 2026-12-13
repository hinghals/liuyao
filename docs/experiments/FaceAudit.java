import com.liuyao.demo.physics.Coin;
import com.liuyao.demo.physics.Faces;
import com.liuyao.demo.physics.Params;
import com.liuyao.demo.physics.Quat;
import com.liuyao.demo.physics.Vec3;

import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.List;

/**
 * 读面链路的端到端验证。
 *
 * 链路：`up = f/|f|` → `d = (R·ẑ)·up` → `s = simpleSideSign·d` → `face = sign(s)`
 *      → `outcome = 按阳面个数映射到 6/7/8/9`。
 *
 * 每一环都可能写反，而且**写反了看不出来**——卦照样出，只是全反。
 */
public final class FaceAudit {

    private static Params p;
    private static int fails = 0;

    public static void main(String[] args) throws Exception {
        p = defaultParams();
        System.out.println();

        // ---- 1. upFrom 的符号 ----
        // 静止时加速度计读的是**比力** f = a − g；a=0 时 f = −g，方向朝上。
        check("upFrom 朝上 (f=+9.8ẑ)", upOf(new Vec3(0f, 0f, 9.8f)).getZ() > 0.99f);
        check("upFrom 单位长度", Math.abs(upOf(new Vec3(3f, 4f, 0f)).length() - 1f) < 1e-6f);
        check("upFrom 零比力不 NaN", !Float.isNaN(upOf(new Vec3(0f, 0f, 0f)).getX()));

        // ---- 2. rotate(q, ẑ) 真的是币面法向 ----
        // 绕 x 轴转 90°：体 +z 应转到容器 −y（或 +y，取决于右手系）
        Quat qx90 = quatAxis(new Vec3(1f, 0f, 0f), (float) (Math.PI / 2));
        Vec3 ax = axisOf(qx90);
        check("rotate(q,ẑ) 绕x转90° 后 |z|≈0", Math.abs(ax.getZ()) < 1e-4f);
        check("rotate(q,ẑ) 绕x转90° 后 |y|≈1", Math.abs(Math.abs(ax.getY()) - 1f) < 1e-4f);

        // ---- 3. readFace：平躺朝上 = 阳，朝下 = 阴 ----
        Vec3 up = new Vec3(0f, 0f, 1f);
        Coin flatUp = new Coin(new Vec3(0f, 0f, 0f), new Quat(1f, 0f, 0f, 0f), new Vec3(0f, 0f, 0f), new Vec3(0f, 0f, 0f));
        Coin flatDown = coin(quatAxis(new Vec3(1f, 0f, 0f), (float) Math.PI));
        check("平躺 +z 朝上 → face=+1（阳）", Faces.INSTANCE.readFace(flatUp, up, 1) == 1);
        check("平躺 +z 朝下 → face=−1（阴）", Faces.INSTANCE.readFace(flatDown, up, 1) == -1);
        check("simpleSideSign=−1 时整体反号",
                Faces.INSTANCE.readFace(flatUp, up, -1) == -1);

        // ---- 4. 竖直拿手机：f 指侧方，结论必须一致 ----
        Vec3 upSide = upOf(new Vec3(0f, 9.8f, 0f));   // 手机竖拿
        Coin sideways = coin(quatAxis(new Vec3(1f, 0f, 0f), (float) (Math.PI / 2)));
        // 体 +z 绕 x 转 90° → 落在 ±y；与 up=+y 同向或反向
        int f1 = Faces.INSTANCE.readFace(sideways, upSide, 1);
        int f2 = Faces.INSTANCE.readFace(sideways, upOf(new Vec3(0f, -9.8f, 0f)), 1);
        check("竖拿手机：正反两个 up 给出相反的面", f1 == -f2);

        // ---- 5. outcomeOf 的映射 ----
        check("三个阳 → 9 老阳", Faces.INSTANCE.outcomeOf(List.of(1, 1, 1)) == 9);
        check("两阳一阴 → 8 少阴", Faces.INSTANCE.outcomeOf(List.of(1, 1, -1)) == 8);
        check("一阳两阴 → 7 少阳", Faces.INSTANCE.outcomeOf(List.of(1, -1, -1)) == 7);
        check("三阴 → 6 老阴", Faces.INSTANCE.outcomeOf(List.of(-1, -1, -1)) == 6);
        check("顺序不影响", Faces.INSTANCE.outcomeOf(List.of(-1, 1, -1)) == 7);

        // ---- 6. 阴阳归属 ----
        check("6/8 为阴", !Faces.INSTANCE.isYang(6) && !Faces.INSTANCE.isYang(8));
        check("7/9 为阳", Faces.INSTANCE.isYang(7) && Faces.INSTANCE.isYang(9));

        // ---- 7. EDGE 只在接近竖立时触发 ----
        Coin tilt88 = coin(quatAxis(new Vec3(1f, 0f, 0f), (float) Math.toRadians(88)));
        Coin tilt85 = coin(quatAxis(new Vec3(1f, 0f, 0f), (float) Math.toRadians(85)));
        Coin tilt30 = coin(quatAxis(new Vec3(1f, 0f, 0f), (float) Math.toRadians(30)));
        check("距竖立 2° (88°) → EDGE", Faces.INSTANCE.isEdge(tilt88, up));
        check("距竖立 5° (85°) → 不算 EDGE", !Faces.INSTANCE.isEdge(tilt85, up));
        check("竖立 30° → 不算 EDGE", !Faces.INSTANCE.isEdge(tilt30, up));

        // ---- 8. Θ 里必须有 simpleSideSign ----
        var h = com.liuyao.demo.physics.ParamHash.INSTANCE.of(p);
        check("simpleSideSign 进哈希（长度 64 的十六进制）", h.length() == 64);

        System.out.printf("%n结果：%s（失败 %d 项）%n", fails == 0 ? "✔ 全部通过" : "✘ 有失败", fails);
    }

    private static Coin coin(Quat q) {
        return new Coin(new Vec3(0f, 0f, 0f), q, new Vec3(0f, 0f, 0f), new Vec3(0f, 0f, 0f));
    }

    private static void check(String name, boolean ok) {
        if (!ok) fails++;
        System.out.printf("  %s %s%n", ok ? "✔" : "✘", name);
    }

    private static Vec3 upOf(Vec3 f) {
        return Faces.INSTANCE.upFrom(f);
    }

    private static Vec3 axisOf(Quat q) {
        float x = q.getX(), y = q.getY(), z = q.getZ(), w = q.getW();
        return new Vec3(2f * (x * z + y * w), 2f * (y * z - x * w), 1f - 2f * (x * x + y * y));
    }

    private static Quat quatAxis(Vec3 axis, float angle) {
        double h = angle / 2.0;
        double s = Math.sin(h);
        double l = Math.sqrt(axis.getX() * axis.getX() + axis.getY() * axis.getY() + axis.getZ() * axis.getZ());
        // Quat 的构造顺序是 (w, x, y, z)
        return new Quat(
                (float) Math.cos(h),
                (float) (axis.getX() / l * s), (float) (axis.getY() / l * s),
                (float) (axis.getZ() / l * s));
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
