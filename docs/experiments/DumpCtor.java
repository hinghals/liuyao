public final class DumpCtor {
    public static void main(String[] a) throws Exception {
        Class<?> g = Class.forName("com.liuyao.demo.physics.GeometryConfig");
        for (var c : g.getDeclaredConstructors()) {
            StringBuilder sb = new StringBuilder("CTOR(");
            for (var t : c.getParameterTypes()) sb.append(t.getSimpleName()).append(' ');
            System.out.println(sb.append(')'));
        }
        for (var m : g.getDeclaredMethods()) {
            if (!m.getName().contains("component") && !m.getName().startsWith("copy")) continue;
            StringBuilder sb = new StringBuilder(m.getName()).append('(');
            for (var t : m.getParameterTypes()) sb.append(t.getSimpleName()).append(' ');
            System.out.println(sb.append(')'));
        }
        System.out.println("--- getters ---");
        for (var m : g.getDeclaredMethods()) {
            if (m.getParameterCount() == 0 && m.getName().startsWith("get")) System.out.println(m.getName());
        }
    }
}
