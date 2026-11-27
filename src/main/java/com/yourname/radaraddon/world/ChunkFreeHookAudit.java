package com.yourname.radaraddon.world;

/** No Minecraft class references: safe to call from the mixin plugin. */
public final class ChunkFreeHookAudit {
    public static final int ALWAYS = 1, SAVE = 2, TICK = 4, READ = 8, SCOPE = 16, HIT = 32, CLIENT = 64;
    public static final int SERVER_MASK = ALWAYS | SAVE | TICK | READ | SCOPE | HIT;
    public static final int CLIENT_MASK = ALWAYS | CLIENT;
    private static volatile int applied;
    private ChunkFreeHookAudit() {}
    public static synchronized void mark(int bit) { applied |= bit; }
    public static int applied() { return applied; }
    public static boolean serverReady() { return (applied & SERVER_MASK) == SERVER_MASK; }
    public static boolean clientReady() { return (applied & CLIENT_MASK) == CLIENT_MASK; }
}
