package com.yourname.radaraddon.client.perf;

/** VS 2.3.0-beta.10 wraps prepareCullFrustum in GameRenderer before the
 * LevelRenderer pass. Exclude unrelated ticks, GUI, and entity lighting
 * from stack inspection. Without a verified hook retain the full check. */
public final class WorldRenderWindow {
    private static Thread owner;
    private static boolean preparing;
    private WorldRenderWindow() {}
    public static void begin() { owner = Thread.currentThread(); preparing = true; }
    public static void end() { preparing = false; }
    public static boolean mayPrepare() { return Thread.currentThread() != owner || preparing; }
}
