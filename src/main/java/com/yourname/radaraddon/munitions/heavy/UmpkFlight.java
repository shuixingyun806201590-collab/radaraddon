package com.yourname.radaraddon.munitions.heavy;

import com.yourname.radaraddon.BombDropSafe;
import com.yourname.radaraddon.MissileGuidanceSystem;
import com.yourname.radaraddon.airborne.AirbornePgBoard;
import com.yourname.radaraddon.eo.OpticalWeaponService;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

/** Server adapter for only the two wing-kit types. Existing bomb flight and terminal collision paths remain owners. */
public final class UmpkFlight {
    public static final String HX = "radaraddon_umpk_heading_x", HZ = "radaraddon_umpk_heading_z";
    private UmpkFlight() {}

    /** Before spawn: same coordinate keys as the penetrator; never import an optical seeker context. */
    public static void prepare(HeavyBombEntity bomb, CompoundTag rack) {
        if (!bomb.kind().glide()) return;
        CompoundTag n = bomb.getPersistentData();
        n.remove(OpticalWeaponService.NBT_CONTEXT);
        n.putBoolean("坐标模式", false);
        if (hasGps(rack)) AirbornePgBoard.applyGps(bomb,
                new Vec3(rack.getDouble("target_x"), rack.getDouble("target_y"), rack.getDouble("target_z")));
        n.putBoolean("radaraddon_gps_only", true);
        MissileGuidanceSystem.releaseToBreadGps(bomb);
        rememberHeading(bomb);
    }

    /** Called at the beginning of a server tick, including load/spawn paths other than the normal rack. */
    public static void before(HeavyBombEntity bomb) {
        if (!bomb.kind().glide() || bomb.level().isClientSide()
                || !com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(bomb.level())) return;
        bomb.startGlideClock();
        bomb.getPersistentData().putBoolean("radaraddon_gps_only", true);
        rememberHeading(bomb);
    }

    private static void rememberHeading(HeavyBombEntity bomb) {
        CompoundTag n=bomb.getPersistentData();
        if (n.contains(HX) && n.contains(HZ) && Double.isFinite(n.getDouble(HX))
                && Double.isFinite(n.getDouble(HZ)) && Math.hypot(n.getDouble(HX),n.getDouble(HZ)) > 1e-6) return;
        Vec3 v=bomb.getDeltaMovement();
        double x=v.x, z=v.z, length=Math.hypot(x,z);
        if (length < 1e-6) { x=n.getDouble(BombDropSafe.NBT_HX); z=n.getDouble(BombDropSafe.NBT_HZ); length=Math.hypot(x,z); }
        if (length < 1e-6) { x=0; z=1; length=1; }
        n.putDouble(HX,x/length); n.putDouble(HZ,z/length);
    }

    public static boolean hasGps(CompoundTag n) {
        if (n==null || !n.getBoolean("坐标模式") || !n.contains("target_x") || !n.contains("target_y") || !n.contains("target_z")) return false;
        double x=n.getDouble("target_x"), y=n.getDouble("target_y"), z=n.getDouble("target_z");
        return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z) && Math.abs(x)<29999984 && Math.abs(z)<29999984;
    }

    public static boolean flying(HeavyBombEntity bomb, boolean inGround) {
        return bomb.kind().glide() && !bomb.level().isClientSide()
                && com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(bomb.level()) && UmpkDeployment.open(bomb.glideAge(0))
                && !inGround && !bomb.isInWater() && !bomb.isRemoved()
                && !bomb.getPersistentData().contains("radaraddon_ep_last");
    }

    /** After vanilla has moved/collided. Replace ONLY untouched air integration, never a collision/penetration velocity. */
    public static void after(HeavyBombEntity bomb, Vec3 movedBy, boolean inGround) {
        if (!flying(bomb,inGround)) return;
        Vec3 actual=bomb.getDeltaMovement();
        double factor=0.99F, gravity=0.05F;
        if (Math.abs(actual.x-movedBy.x*factor)>1e-7 || Math.abs(actual.z-movedBy.z*factor)>1e-7
                || Math.min(Math.abs(actual.y-movedBy.y*factor),Math.abs(actual.y-(movedBy.y*factor-gravity)))>1e-7) return;
        CompoundTag n=bomb.getPersistentData();
        double[] v={movedBy.x,movedBy.y,movedBy.z};
        UmpkGlideMath.step(v,hasGps(n),n.getDouble("target_x")-bomb.getX(),n.getDouble("target_y")-bomb.getY(),
                n.getDouble("target_z")-bomb.getZ(),n.getDouble(HX),n.getDouble(HZ));
        bomb.setDeltaMovement(v[0],v[1],v[2]);
    }
}
