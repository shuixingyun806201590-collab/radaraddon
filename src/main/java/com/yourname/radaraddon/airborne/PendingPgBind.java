package com.yourname.radaraddon.airborne;

import com.yourname.radaraddon.MissileGuidanceSystem;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 挂架 {@code addFreshEntity} 当下就把 GPS / 锁舰写到这发弹上。
 * Join 事件会抢先偷锁，AABB 搜索又可能找不到弹，所以必须拿生成引用绑定。
 */
public final class PendingPgBind {

    private static Vec3 aim;
    private static long shipId;
    private static boolean active;

    private PendingPgBind() {}

    public static void begin(@Nullable Vec3 gpsAim, long sid) {
        aim = gpsAim;
        shipId = sid;
        active = true;
    }

    public static void end() {
        active = false;
        aim = null;
        shipId = 0L;
    }

    public static long peekShipId() {
        return active ? shipId : 0L;
    }

    @Nullable
    public static Vec3 peekAim() {
        return active ? aim : null;
    }

    public static void onSpawned(@Nullable Entity e) {
        if (!active || e == null) return;
        if (com.yourname.radaraddon.eo.OpticalWeaponService.owns(e)) return;
        if (shipId != 0L) {
            e.getPersistentData().remove("radaraddon_gps_only");
            MissileGuidanceSystem.register(e, shipId);
            if (aim != null) {
                AirbornePgBoard.applyGps(e, aim);
            }
            return;
        }
        if (aim != null) {
            MissileGuidanceSystem.releaseToBreadGps(e);
            e.getPersistentData().putBoolean("radaraddon_gps_only", true);
            AirbornePgBoard.applyGps(e, aim);
        }
        // 无锁舰也无坐标：不要标 gps_only，否则会清掉 Join/后续 bind 的 target_ship，弹飞向原点或乱光斑
    }

    public static boolean alreadyBound(@Nullable Entity e) {
        if (e == null) return false;
        if (com.yourname.radaraddon.eo.OpticalWeaponService.owns(e)) return true;
        var nbt = e.getPersistentData();
        return nbt.getBoolean("radaraddon_gps_only")
                || nbt.getLong("target_ship") != 0L
                || nbt.getBoolean("radaraddon_guided")
                || nbt.getBoolean(com.yourname.radaraddon.guidance.LaserSpotGuidance.NBT_FROM_POD);
    }
}
