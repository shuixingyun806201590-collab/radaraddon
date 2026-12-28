package com.yourname.radaraddon.guidance;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

/** A pitch command only. The fleet controller and campaign kernel retain all motion and hit authority. */
public final class ArmLoft {
    public static final int DIRECT = 1, LOFT = 2, CRUISE = 3, DIVE = 4;
    public static final String PHASE = "radaraddon_arm_phase";
    private static final String HEIGHT = "radaraddon_arm_cruise";
    private ArmLoft() {}

    /** Only the loaded launch column is sampled, once. Unknown terrain falls back to the measured fix. */
    public static Vec3 aim(net.minecraft.world.entity.Entity missile, Vec3 pos, Vec3 predicted, Vec3 fix, double speed) {
        var data = missile.getPersistentData();
        double clearance = pos.y - fix.y;
        if (!data.contains(PHASE) && missile.level() instanceof net.minecraft.server.level.ServerLevel level
                && com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
            int x = (int)Math.floor(pos.x), z = (int)Math.floor(pos.z);
            var chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
            if (chunk != null) clearance = pos.y - chunk.getHeight(
                    net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15) - 1;
        }
        return aim(data, pos, predicted, pos.distanceTo(fix), clearance, speed);
    }

    public static Vec3 aim(CompoundTag data, Vec3 pos, Vec3 predicted, double range, double clearance, double speed) {
        int phase = data.getInt(PHASE);
        if (phase == 0) {
            // Latch once on first valid fix. Never launch into another climb after a HOJ switch or overshoot.
            phase = range > 400 && clearance < 200 ? LOFT : DIRECT;
            data.putInt(PHASE, phase);
            if (phase == LOFT) {
                double rise = Math.min(165, Math.max(18, (range - 360) * .29));
                data.putDouble("radaraddon_arm_dive", Math.min(465, range - Math.min(190, (range - 360) * .65)));
                data.putDouble(HEIGHT, Math.max(pos.y + Math.min(40, rise), predicted.y + rise));
            }
        }
        if (phase == DIRECT || phase == DIVE) return predicted;
        double horizontal = Math.hypot(predicted.x - pos.x, predicted.z - pos.z);
        double error = data.getDouble(HEIGHT) - pos.y;
        if (range <= data.getDouble("radaraddon_arm_dive") || horizontal < 160) {
            data.putInt(PHASE, DIVE);
            return predicted;
        }
        if (phase == LOFT && error < 12) data.putInt(PHASE, CRUISE);
        double slope = Math.min(.6, Math.max(-.2, error / Math.max(55, 10 * speed)));
        return new Vec3(predicted.x, pos.y + horizontal * slope, predicted.z);
    }
}
