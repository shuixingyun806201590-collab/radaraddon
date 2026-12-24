package com.yourname.radaraddon.client.perf;

import com.yourname.radaraddon.debug.AirCombatProbe;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.FlightFramePressure;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

/** Linked from CBC through its mod-container bridge, never through a foreign class descriptor. */
public final class CbcVisualWork {
    private static final CbcSmokeBudget SMOKE = new CbcSmokeBudget();

    // The bridge runs only on the client main thread. Draws have a separate
    // entry point so they do not disturb the tick allocation baseline.
    private static long roundStart;
    private CbcVisualWork() {}

    public static long startTick() {
        if (!AirCombatProbe.enabled()) return 0L;
        roundStart=com.yourname.radaraddon.debug.AllocationMeter.start();
        return System.nanoTime();
    }

    private static final boolean ORIGINAL=Boolean.getBoolean("radaraddon.legacyCbcSmoke");
    private static int pressure() {
        int frame=FlightFramePressure.local();
        if (ORIGINAL) return frame;
        int terrain=com.yourname.radaraddon.world.TerrainPacing.recent(System.nanoTime());
        int pressure=Math.max(frame,terrain);
        if (pressure>=2 && com.yourname.radaraddon.dhground.DhGroundMemoryGuard.emergency()) return 3;
        return pressure;
    }

    public static int trailLife(int original) {
        if (ORIGINAL || !Minecraft.getInstance().isSameThread()) return original;
        return CbcSmokeBudget.lifetime(original,pressure());
    }

    public static int select(Entity round, int group) {
        var level = round.level();
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return 1023;
        Minecraft mc = Minecraft.getInstance();
        if (level != mc.level || !mc.isSameThread()) return 1023;
        var camera = mc.gameRenderer.getMainCamera();
        if (!camera.isInitialized()) return 1023;
        return SMOKE.select(System.identityHashCode(level), level.getGameTime(), round.getId(),
                group, round.distanceToSqr(camera.getPosition()), pressure());
    }

    static int streamMask(int world,long tick,int id,double distanceSquared) {
        return SMOKE.select(world,tick,id,0,distanceSquared,pressure());
    }

    public static long start() {
        return AirCombatProbe.enabled() ? System.nanoTime() : 0L;
    }

    public static void endTick(long start, int requested, int emitted) {
        AirCombatProbe.cbcTick(System.nanoTime() - start);
        AirCombatProbe.roundBytes(com.yourname.radaraddon.debug.AllocationMeter.delta(roundStart));
        if (requested != 0) AirCombatProbe.smoke(requested, emitted);
    }

    public static void endDraw(long start) {
        AirCombatProbe.cbcDraw(System.nanoTime() - start);
    }
}
