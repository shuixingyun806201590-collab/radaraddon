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
    private static long shotId;
    private static Entity spawned;
    private static boolean active;
    private static boolean added;
    private static boolean bound;

    private PendingPgBind() {}

    public static void begin(@Nullable Vec3 gpsAim, long sid) {
        begin(gpsAim, sid, 0L);
    }

    public static void begin(@Nullable Vec3 gpsAim, long sid, long shot) {
        aim = gpsAim;
        shipId = sid;
        shotId = shot;
        spawned = null;
        added = false;
        bound = false;
        active = true;
    }

    public static void end() {
        active = false;
        aim = null;
        shipId = 0L;
        shotId = 0L;
    }

    public static boolean active() {
        return active;
    }

    @Nullable
    public static Entity spawned() {
        return spawned;
    }

    public static long peekShipId() {
        return active ? shipId : 0L;
    }

    @Nullable
    public static Vec3 peekAim() {
        return active ? aim : null;
    }

    public static void reject() {
        added = false;
        bound = false;
        spawned = null;
    }

    public static void acceptAdded(@Nullable Entity e) {
        if (e == null || e.isRemoved()) {
            added = false;
            bound = false;
            return;
        }
        added = true;
        onSpawned(e);
        // 纯红外把捕获转成导引头初始指向（不写 target_ship），交接以 cue 为准
        bound = shipId != 0L && (e.getPersistentData().getLong("target_ship") == shipId
                || e.getPersistentData().getLong(com.yourname.radaraddon.guidance.ir.IrSeekerFlight.NBT_CUE_SHIP) == shipId);
    }

    public static com.yourname.radaraddon.guidance.aam.IrLaunchReceipt receipt() {
        boolean present = spawned != null;
        boolean removed = present && spawned.isRemoved();
        return new com.yourname.radaraddon.guidance.aam.IrLaunchReceipt(added, present, removed, bound);
    }

    public static boolean committed() {
        return receipt().committed();
    }

    public static void onSpawned(@Nullable Entity e) {
        if (!active || e == null) return;
        spawned = e;
        if (shotId != 0L) {
            e.getPersistentData().putLong(com.yourname.radaraddon.guidance.aam.IrLaunchCueService.NBT_SHOT, shotId);
            com.yourname.radaraddon.guidance.aam.IrShotTrace.note(shotId, "spawn", String.valueOf(e.getUUID()));
        }
        if (com.yourname.radaraddon.eo.OpticalWeaponService.owns(e)) return;
        if (shipId != 0L) {
            e.getPersistentData().remove("radaraddon_gps_only");
            MissileGuidanceSystem.register(e, shipId);
            if (shotId != 0L) {
                com.yourname.radaraddon.guidance.aam.IrShotTrace.note(shotId, "register", String.valueOf(shipId));
            }
            if (com.yourname.radaraddon.guidance.ir.IrSeekerFlight.owns(e)) return; // 红外导引头不吃坐标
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
        return nbt.getBoolean(com.yourname.radaraddon.guidance.ir.IrSeekerFlight.NBT_OWNED)
                || nbt.getBoolean("radaraddon_gps_only")
                || nbt.getLong("target_ship") != 0L
                || nbt.getBoolean("radaraddon_guided")
                || nbt.getBoolean(com.yourname.radaraddon.guidance.LaserSpotGuidance.NBT_FROM_POD);
    }
}
