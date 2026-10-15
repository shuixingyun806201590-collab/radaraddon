import java.io.File;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;

/** One process, two loaders: old kernel and new kernel. */
public final class RadarK2Dual {
    private RadarK2Dual() {}

    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            System.out.println("need old-dir new-dir");
            System.exit(2);
        }
        ClassLoader platform = ClassLoader.getPlatformClassLoader();
        try (URLClassLoader oldL = new URLClassLoader(new URL[]{new File(args[0]).toURI().toURL()}, platform);
             URLClassLoader newL = new URLClassLoader(new URL[]{new File(args[1]).toURI().toURL()}, platform)) {
            System.out.println("OLD");
            dump(oldL);
            System.out.println("NEW");
            dump(newL);
        }
    }

    private static void dump(ClassLoader loader) throws Exception {
        Class<?> type = Class.forName("com.yourname.radaraddon.sensor.RadarK2Ring", true, loader);
        Method time = type.getMethod("time");
        Method near = type.getMethod("near");
        System.out.println(time.invoke(null));
        System.out.println(near.invoke(null));
    }
}
