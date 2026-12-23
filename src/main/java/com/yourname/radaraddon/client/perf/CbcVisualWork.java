package com.yourname.radaraddon.client.perf;

import com.yourname.radaraddon.debug.AirCombatProbe;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.FlightFramePressure;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

/** Linked from CBC through its mod-container bridge, never through a foreign class descriptor. */
public final class CbcVisualWork {
    private static final CbcSmokeBudget SMOKE = new CbcSmokeBudget();

    private CbcVisualWork() {}

    public static int select(Entity round, int group) {
        var level = round.level();
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return 1023;
        Minecraft mc = Minecraft.getInstance();
        if (level != mc.level || !mc.isSameThread()) return 1023;
        var camera = mc.gameRenderer.getMainCamera();
        if (!camera.isInitialized()) return 1023;
        return SMOKE.select(System.identityHashCode(level), level.getGameTime(), round.getId(),
                group, round.distanceToSqr(camera.getPosition()), FlightFramePressure.local());
    }

    public static long start() {
        return AirCombatProbe.enabled() ? System.nanoTime() : 0L;
    }

    public static void endTick(long start, int requested, int emitted) {
        AirCombatProbe.cbcTick(System.nanoTime() - start);
        if (requested != 0) AirCombatProbe.smoke(requested, emitted);
    }

    public static void endDraw(long start) {
        AirCombatProbe.cbcDraw(System.nanoTime() - start);
    }
}
