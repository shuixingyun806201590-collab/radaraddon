import com.yourname.radaraddon.dhground.*;
import java.lang.reflect.Method;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Random;
import java.util.function.LongFunction;

/** Execute the original git source and the current source in isolated loaders; no geometry algorithm is recreated here. */
public final class FineSurfaceRefactorReview {
    private static int checks;
    private static void require(boolean ok, String why) { checks++; if (!ok) throw new AssertionError(why); }
    private static Method method(Class<?> type, String name, Class<?>... signature) throws Exception {
        Method m = type.getDeclaredMethod(name, signature); m.setAccessible(true); return m;
    }
    private static short[] samples(Random random, int n) {
        short[] out = new short[n];
        for (int i = 0; i < n; i++) out[i] = (short) (random.nextInt(260) + 30);
        return out;
    }
    private static boolean equal(double a, double b) {
        return Double.isNaN(a) && Double.isNaN(b) || Math.abs(a - b) < 1e-9;
    }
    public static void main(String[] args) throws Exception {
        ClassLoader core = FineSurfaceRefactorReview.class.getClassLoader();
        try (URLClassLoader oldLoader = new URLClassLoader(new java.net.URL[]{Path.of(args[0]).toUri().toURL()}, core);
             URLClassLoader newLoader = new URLClassLoader(new java.net.URL[]{Path.of(args[1]).toUri().toURL()}, core)) {
            Class<?> oldTemplates = oldLoader.loadClass("com.yourname.radaraddon.dhground.client.DhGroundMeshTemplates");
            Class<?> newTemplates = newLoader.loadClass("com.yourname.radaraddon.dhground.client.DhGroundMeshTemplates");
            Method oldTemplate = method(oldTemplates, "cell", boolean.class, int.class, boolean.class, int.class);
            Method newTemplate = method(newTemplates, "cell", boolean.class, int.class, boolean.class, int.class);
            for (boolean split : new boolean[]{false, true}) for (int mask = 0; mask < 16; mask++)
                for (boolean fan : new boolean[]{false, true}) for (int subs = 0; subs < 16; subs++) {
                    int[] old = (int[]) oldTemplate.invoke(null, split, mask, fan, subs);
                    int[] now = (int[]) newTemplate.invoke(null, split, mask, fan, subs);
                    require(Arrays.equals(old, now), "triangle topology/winding changed for split/mask/fan/subs "
                            + split + "/" + mask + "/" + fan + "/" + subs);
                }
            Class<?> oldSplit = oldLoader.loadClass("com.yourname.radaraddon.dhground.client.DhGroundMeshSplit");
            Class<?> newSplit = newLoader.loadClass("com.yourname.radaraddon.dhground.client.DhGroundMeshSplit");
            Method oldCell = method(oldSplit, "cell", DhGroundTile.class, int.class, int.class, LongFunction.class);
            Method newCell = method(newSplit, "cell", DhGroundTile.class, int.class, int.class, LongFunction.class);
            Method oldSurface = method(oldSplit, "surfaceAt", DhGroundTile.class, int.class, int.class, int.class, double.class, double.class);
            Method newSurface = method(newSplit, "surfaceAt", DhGroundTile.class, int.class, int.class, int.class, double.class, double.class);
            Random random = new Random(0x52c66aa1L);
            for (int fixture = 0; fixture < 24; fixture++) {
                boolean[] flags = new boolean[100];
                for (int k = 0; k < flags.length; k++) flags[k] = random.nextBoolean();
                DhGroundFine fine = new DhGroundFine(flags, samples(random, 72), samples(random, 72), samples(random, 256));
                DhGroundTile tile = new DhGroundTile(0, -2, 3, (short) 63, (short) -64, samples(random, 100),
                        new short[64], null, null, null, samples(random, 121)).withFine(fine);
                for (int i = 0; i < 8; i++) for (int j = 0; j < 8; j++) {
                    int was = (int) oldCell.invoke(null, tile, i, j, null);
                    int now = (int) newCell.invoke(null, tile, i, j, null);
                    require(was == now && now == DhGroundFineSurface.cell(tile, i, j), "split/edge/sub-fan packing changed");
                    for (double u : new double[]{0.125, 0.5, 0.875}) for (double v : new double[]{0.125, 0.5, 0.875}) {
                        double before = (double) oldSurface.invoke(null, tile, i, j, was, u * 4, v * 4);
                        double after = (double) newSurface.invoke(null, tile, i, j, now, u * 4, v * 4);
                        require(equal(before, after), "client ground surface changed during helper extraction");
                        require(equal(before, DhGroundFineSurface.surface(tile, i + u, j + v)),
                                "shared colour/water ground differs from original rendered fine triangles");
                    }
                }
            }
        }
        System.out.println("FINE_SURFACE_REFACTOR_RESULT checks=" + checks + " failed=0; original git classes vs current classes; templates exact, heights within 1e-9");
    }
}
