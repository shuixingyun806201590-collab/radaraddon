package com.yourname.radaraddon.director;

import java.util.ArrayDeque;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Server-to-client observations within an integrated server only. No references to entities or levels in the queue. */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class NativeBreaks {
    private static final int LIMIT = 2048;
    private static final ArrayDeque<NativeBreak> EVENTS = new ArrayDeque<>();
    private static volatile MinecraftServer recording;
    private static int dropped;

    private NativeBreaks() {}

    public static synchronized void start(MinecraftServer server) {
        stop();
        recording = server != null && !server.isDedicatedServer() ? server : null;
    }

    public static synchronized void stop() {
        recording = null;
        EVENTS.clear();
        dropped = 0;
    }

    @SubscribeEvent
    public static synchronized void stopped(ServerStoppedEvent event) {
        if (event.getServer() == recording) stop();
    }

    public static synchronized NativeBreak poll() { return EVENTS.pollFirst(); }
    public static synchronized int dropped() { return dropped; }

    /** Do not resolve hulls, build descriptions or acquire a lock on an unrecorded hit. */
    public static boolean accepting(ServerLevel level) {
        MinecraftServer server = recording;
        return server != null && level != null && level.getServer() == server && server.isSameThread()
                && level.dimension() == Level.OVERWORLD && server.overworld() == level;
    }

    public static synchronized void note(ServerLevel level, String kind, long ship, double x, double y, double z,
                                         String detail, UUID entity) {
        if (!accepting(level)) return;
        if (EVENTS.size() >= LIMIT || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            if (dropped < Integer.MAX_VALUE) dropped++;
            return;
        }
        EVENTS.addLast(new NativeBreak(kind, ship, level.getGameTime(), x, y, z, detail,
                entity == null ? "" : entity.toString()));
    }
}
