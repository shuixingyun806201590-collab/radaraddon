package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** All flight renderers, sound readers and effect origins use one instant per game frame. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class MunitionFrameClock {
    private static final ServerClock CLOCK = new ServerClock();
    private static ClientLevel world;
    private static long lastSample = Long.MIN_VALUE;
    private static long clientTicks;
    private static long wall = Long.MIN_VALUE, nanos;
    private static boolean paused;
    private static double frameTick = Double.NaN;

    private MunitionFrameClock() {}

    private static void world() {
        ClientLevel current = Minecraft.getInstance().level;
        if (world == current) return;
        world = current;
        clientTicks = 0;
        wall = Long.MIN_VALUE;
        resetServer();
    }

    static void resetServer() {
        lastSample = Long.MIN_VALUE;
        frameTick = Double.NaN;
        CLOCK.reset();
    }

    static void observe(long serverTick) {
        world();
        if (world == null || serverTick <= lastSample) return;
        lastSample = serverTick;
        if (!CLOCK.set) frameTick = Double.NaN;
        CLOCK.observe(serverTick, clientTicks);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        world();
        if (world == null || Minecraft.getInstance().isPaused()) return;
        clientTicks++;
        CLOCK.advance();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void frame(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        world();
        startFrame(System.nanoTime(), Minecraft.getInstance().isPaused());
    }

    static void startFrame(long now, boolean isPaused) {
        if (wall == Long.MIN_VALUE) nanos = now;
        else if (!isPaused && !paused) nanos += Math.max(0, now - wall);
        wall = now;
        paused = isPaused;
        frameTick = Double.NaN;
    }

    public static long frameNanos() {
        world();
        if (wall == Long.MIN_VALUE) startFrame(System.nanoTime(), Minecraft.getInstance().isPaused());
        return nanos;
    }

    static long receiptNanos() {
        long start = frameNanos();
        if (paused || Minecraft.getInstance().isPaused()) return start;
        return start + Math.max(0, System.nanoTime() - wall);
    }

    static double tickTime(float partial) {
        return CLOCK.set ? CLOCK.at(partial) : (world == null ? 0 : world.getGameTime() + partial);
    }

    static double present(float partial) {
        long now = frameNanos();
        if (Double.isNaN(frameTick)) {
            frameTick = CLOCK.set ? CLOCK.present(partial, now, paused) : tickTime(partial);
        }
        return frameTick;
    }

    static double rate() { return CLOCK.rate; }
    /** Monotonic local game ticks, frozen in pause and independent of server world-time corrections. */
    static long clientTick() { world(); return clientTicks; }
}
