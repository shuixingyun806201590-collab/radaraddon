package haihou.frame.present;

/** One Vulkan presenter writes. Embeddium++ only reads the latest complete sample. */
public final class PresentedFrames {
    private PresentedFrames() {}

    // Never load radaraddon on a dedicated server or from the Vulkan thread.
    private static final class PhysicsPanel {
        static final java.lang.invoke.MethodHandle SHOWING = lookup();
        static java.lang.invoke.MethodHandle lookup() {
            try {
                Class<?> panel = Class.forName("com.yourname.radaraddon.client.PhysTpsHudOverlay");
                return java.lang.invoke.MethodHandles.publicLookup().findStatic(panel, "isShowing",
                        java.lang.invoke.MethodType.methodType(boolean.class));
            } catch (ReflectiveOperationException | LinkageError unavailable) {
                return null;
            }
        }
    }

    public static float top(float y, float x) {
        if (x > 166 || y >= 33 || PhysicsPanel.SHOWING == null) return y;
        try {
            if ((boolean) PhysicsPanel.SHOWING.invokeExact()) return 33;
        } catch (Throwable ignored) {
            // Optional overlay. Preserve the configured margin if its API changes.
        }
        return y;
    }

    private static final long SECOND = 1_000_000_000L;
    private static long start, last;
    private static int total, generated;
    private static volatile long updated;
    private static volatile int fps;
    private static final String IDLE = "  |  AI补帧 —";
    private static String cachedBase, cachedLine;
    private static int cachedFps;

    public static void presented(int result, boolean synthetic) {
        // VK_SUCCESS or VK_SUBOPTIMAL_KHR. A resize can also return OUT_OF_DATE.
        if (result != 0 && result != 1000001003) return;
        long now = System.nanoTime();
        if (last == 0 || now - last > SECOND) {
            start = last = now;
            total = generated = 0;
            updated = 0;
            return;
        }
        last = now;
        total++;
        if (synthetic) generated++;
        long span = now - start;
        if (span < SECOND) return;
        fps = generated == 0 ? 0 : (int) Math.round(total * (double) SECOND / span);
        updated = now;
        start = now;
        total = generated = 0;
    }

    /** Called before measuring text so gravity, scale, background and hide-GUI still work. */
    public static String append(String base) {
        if (base == null || base.isEmpty()) return base;
        long sample = updated;
        int rate = sample == 0 || System.nanoTime() - sample > SECOND * 2 ? 0 : fps;
        if (rate != cachedFps || !base.equals(cachedBase)) {
            cachedBase = base;
            cachedFps = rate;
            cachedLine = base + "§r" + (rate > 0 ? "  |  AI补帧 " + rate : IDLE);
        }
        return cachedLine;
    }
}
