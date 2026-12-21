package haihou.frame.continuity;

import java.util.concurrent.atomic.AtomicBoolean;

/** SR 0.9.3-alpha.2 only. No device-wide locks, GPU waits or extra signalling. */
public final class ResourceHandoff {
    private ResourceHandoff() {}
    private static final AtomicBoolean unknown = new AtomicBoolean();
    static int general, source, destination, unexpected;

    public static int[] correct(int[] incoming, int layout) {
        if (incoming.length == 1 && incoming[0] == 0x9593) incoming[0] = glLayout(layout);
        return incoming;
    }

    // EXT_external_objects, GL_EXT_semaphore table 4.4. At wait time the source
    // layout is the layout left by the external queue, not the next GL use.
    public static int glLayout(int layout) {
        return switch (layout) {
            case 0 -> 0;
            case 1 -> { general++; yield 0x958D; }
            case 2 -> 0x958E;
            case 3 -> 0x958F;
            case 4 -> 0x9590;
            case 5 -> 0x9591;
            case 6 -> { source++; yield 0x9592; }
            case 7 -> { destination++; yield 0x9593; }
            case 1000117000 -> 0x9530;
            case 1000117001 -> 0x9531;
            default -> {
                unexpected++;
                if (unknown.compareAndSet(false,true))
                    org.slf4j.LoggerFactory.getLogger("HaihouFrame").warn("Unexpected capture layout {}", layout);
                // Preserve SR behaviour outside the supported layouts.
                yield 0x9593;
            }
        };
    }

    // Do not enqueue an independent image view release if the image will be
    // retired below. The combined action takes ONE snapshot of command fences.
    public static long standalone(long view, long allocation, long memory) {
        return (allocation | memory) == 0L ? view : 0L;
    }

    public static Runnable ordered(Runnable image, long view, Runnable destroyView) {
        if (view == 0) return image;
        return () -> {
            destroyView.run();
            image.run();
        };
    }
}
