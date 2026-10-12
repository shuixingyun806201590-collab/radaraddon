package com.yourname.radaraddon.combat;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * 按发射点直线距离限制最大飞行包线（到顶返回 true → 调用方自毁）。
 */
public final class MunitionFlightBudget {
    public static final String NBT_LX = "radaraddon_launch_x";
    public static final String NBT_LY = "radaraddon_launch_y";
    public static final String NBT_LZ = "radaraddon_launch_z";
    public static final String NBT_FAR_ACTIVE = "radaraddon_far_active_ins";

    private MunitionFlightBudget() {}

    public static void rememberLaunch(Entity e) {
        if (e == null) return;
        CompoundTag tag = e.getPersistentData();
        if (tag.contains(NBT_LX) && !launchLooksUnset(tag, e)) {
            return;
        }
        stampLaunch(e, tag);
    }

    /** 出管后再记发射点。构造时在 (0,0,0) 记下会把包线一次性吃掉几千米。 */
    public static void resetLaunch(Entity e) {
        if (e == null) return;
        CompoundTag tag = e.getPersistentData();
        tag.putDouble(NBT_LX, e.getX());
        tag.putDouble(NBT_LY, e.getY());
        tag.putDouble(NBT_LZ, e.getZ());
    }

    /**
     * 三维或水平任一超过包线。高抛/垂飞只看水平会「超射程仍在动力段、还不下落」。
     */
    public static boolean overEnvelope(Entity e, double maxFly) {
        if (e == null || maxFly <= 0) return false;
        return traveled(e) > maxFly || traveledHoriz(e) > maxFly;
    }

    public static double traveled(Entity e) {
        if (e == null) return 0;
        rememberLaunch(e);
        CompoundTag tag = e.getPersistentData();
        Vec3 launch = new Vec3(tag.getDouble(NBT_LX), tag.getDouble(NBT_LY), tag.getDouble(NBT_LZ));
        return launch.distanceTo(e.position());
    }

    public static double traveledHoriz(Entity e) {
        if (e == null) return 0;
        rememberLaunch(e);
        CompoundTag tag = e.getPersistentData();
        double dx = e.getX() - tag.getDouble(NBT_LX);
        double dz = e.getZ() - tag.getDouble(NBT_LZ);
        return Math.hypot(dx, dz);
    }

    /** @return true if over max fly distance */
    public static boolean exceeded(Entity e, double maxFly) {
        return overEnvelope(e, maxFly);
    }

    private static void stampLaunch(Entity e, CompoundTag tag) {
        if (tag.contains("radaraddon_spawn_x")) {
            tag.putDouble(NBT_LX, tag.getDouble("radaraddon_spawn_x"));
            tag.putDouble(NBT_LY, tag.getDouble("radaraddon_spawn_y"));
            tag.putDouble(NBT_LZ, tag.getDouble("radaraddon_spawn_z"));
            return;
        }
        tag.putDouble(NBT_LX, e.getX());
        tag.putDouble(NBT_LY, e.getY());
        tag.putDouble(NBT_LZ, e.getZ());
    }

    /** 构造点 (0,0,0) 当发射点：实体已飞出去后包线从原点算，高抛永远吃不完。 */
    private static boolean launchLooksUnset(CompoundTag tag, Entity e) {
        double lx = tag.getDouble(NBT_LX);
        double ly = tag.getDouble(NBT_LY);
        double lz = tag.getDouble(NBT_LZ);
        if (lx * lx + ly * ly + lz * lz > 1.0) return false;
        if (tag.contains("radaraddon_spawn_x")) {
            double sx = tag.getDouble("radaraddon_spawn_x");
            double sy = tag.getDouble("radaraddon_spawn_y");
            double sz = tag.getDouble("radaraddon_spawn_z");
            return sx * sx + sy * sy + sz * sz > 64.0;
        }
        return e.tickCount < 4 && e.position().lengthSqr() > 64.0;
    }

    public static void markFarActiveIns(Entity e) {
        if (e != null) e.getPersistentData().putBoolean(NBT_FAR_ACTIVE, true);
    }

    public static boolean isFarActiveIns(Entity e) {
        return e != null && e.getPersistentData().getBoolean(NBT_FAR_ACTIVE);
    }

    /** 远距：路程超过门限则进入主动+惯导 */
    public static void tickFarActiveGate(Entity e, double afterMeters) {
        if (e == null) return;
        rememberLaunch(e);
        if (!isFarActiveIns(e) && traveled(e) >= afterMeters) {
            markFarActiveIns(e);
        }
    }
}
