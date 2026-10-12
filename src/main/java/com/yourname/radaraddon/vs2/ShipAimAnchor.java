package com.yourname.radaraddon.vs2;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * 随 VS 船体变换的命中锚点。坐标永久保存于船坞系，世界坐标仅按当前姿态临时计算。
 */
public final class ShipAimAnchor {

    static final String NBT_SHIP = "radaraddon_anchor_ship";
    static final String NBT_X = "radaraddon_anchor_yx";
    static final String NBT_Y = "radaraddon_anchor_yy";
    static final String NBT_Z = "radaraddon_anchor_yz";
    static final String NBT_ZONE = "radaraddon_anchor_zone";
    static final String NBT_CHECK = "radaraddon_anchor_check";
    static final String NBT_RETRY = "radaraddon_anchor_retry";
    static final String NBT_NEXT_SELECT = "radaraddon_anchor_next";

    private final long shipId;
    private final Vec3 shipyard;
    private final ShipAimZone zone;

    public ShipAimAnchor(long shipId, Vec3 shipyard, ShipAimZone zone) {
        this.shipId = shipId;
        this.shipyard = shipyard;
        this.zone = zone != null ? zone : ShipAimZone.CENTER_MASS;
    }

    public long shipId() {
        return shipId;
    }

    public Vec3 shipyard() {
        return shipyard;
    }

    public ShipAimZone zone() {
        return zone;
    }

    public void save(Entity missile, long gameTime) {
        if (missile == null || shipyard == null) return;
        CompoundTag nbt = missile.getPersistentData();
        nbt.putLong(NBT_SHIP, shipId);
        nbt.putDouble(NBT_X, shipyard.x);
        nbt.putDouble(NBT_Y, shipyard.y);
        nbt.putDouble(NBT_Z, shipyard.z);
        nbt.putByte(NBT_ZONE, (byte) zone.ordinal());
        nbt.putLong(NBT_CHECK, gameTime);
        nbt.remove(NBT_NEXT_SELECT);
    }

    @Nullable
    public Vec3 world(ServerLevel level) {
        if (level == null || shipyard == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return null;
        Object ship = VS2ReflectionHelper.getLoadedShipById(level, shipId);
        if (ship == null) return null;
        return VS2ReflectionHelper.shipyardPosToWorld(ship, shipyard.x, shipyard.y, shipyard.z);
    }

    public Vec3 pointVelocity(ServerLevel level, Vec3 fallback) {
        Vec3 world = world(level);
        Object ship = level != null ? VS2ReflectionHelper.getLoadedShipById(level, shipId) : null;
        if (ship == null || world == null) return fallback != null ? fallback : Vec3.ZERO;
        Vec3 velocity = VS2ReflectionHelper.getPointWorldVelocity(ship, world);
        return velocity != null ? velocity : (fallback != null ? fallback : Vec3.ZERO);
    }

    public boolean isCollisionVoxel(ServerLevel level) {
        Vec3 world = world(level);
        return world != null && WorldShipRayClip.hasCollisionVoxel(level, world, shipId);
    }

    @Nullable
    public static ShipAimAnchor load(Entity missile, long expectedShipId) {
        if (missile == null) return null;
        CompoundTag nbt = missile.getPersistentData();
        if (!nbt.contains(NBT_SHIP) || !nbt.contains(NBT_X)
                || nbt.getLong(NBT_SHIP) != expectedShipId) {
            return null;
        }
        return new ShipAimAnchor(expectedShipId,
                new Vec3(nbt.getDouble(NBT_X), nbt.getDouble(NBT_Y), nbt.getDouble(NBT_Z)),
                ShipAimZone.fromOrdinal(nbt.getByte(NBT_ZONE)));
    }

    public static void clear(Entity missile, boolean advanceRetry) {
        if (missile == null) return;
        CompoundTag nbt = missile.getPersistentData();
        nbt.remove(NBT_SHIP);
        nbt.remove(NBT_X);
        nbt.remove(NBT_Y);
        nbt.remove(NBT_Z);
        nbt.remove(NBT_ZONE);
        nbt.remove(NBT_CHECK);
        if (advanceRetry) nbt.putInt(NBT_RETRY, Math.max(0, nbt.getInt(NBT_RETRY)) + 1);
    }
}
