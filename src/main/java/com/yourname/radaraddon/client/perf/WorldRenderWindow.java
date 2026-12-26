package com.yourname.radaraddon.client.perf;

/** VS 2.3.0-beta.10 wraps prepareCullFrustum in GameRenderer before the
 * LevelRenderer pass. Exclude unrelated ticks, GUI, and entity lighting
 * from stack inspection. Without a verified hook retain the full check. */
public final class WorldRenderWindow {
    private static Thread owner;
    private static boolean preparing, camera, verified;
    private WorldRenderWindow() {}
    public static void begin() { owner = Thread.currentThread(); preparing = true; camera = false; }
    public static void end() { preparing = camera = false; }

    // Only the verified VS wrapper queries the local passenger at this call site.
    public static void beforeCull() {
        if (Thread.currentThread() == owner && preparing) camera = verified = true;
    }
    public static void afterCull() { camera = false; }
    public static boolean verified() { return verified; }
    public static boolean consumeCamera() {
        if (Thread.currentThread() != owner || !camera) return false;
        camera = false;
        return true;
    }
    public static boolean mayPrepare() { return Thread.currentThread() != owner || preparing; }
}
