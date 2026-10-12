package com.yourname.radaraddon.minefield;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** 一条幽灵地雷。不是方块、不是实体。 */
public final class GhostMine {
    public int id;
    public GhostMineKind kind = GhostMineKind.GAS;
    public double x;
    public double y;
    public double z;
    public float yaw;
    public long expireAt;
    public long armedAt;
    public UUID owner = new UUID(0L, 0L);

    public Vec3 pos() {
        return new Vec3(x, y, z);
    }

    public long chunkKey() {
        int cx = net.minecraft.util.Mth.floor(x) >> 4;
        int cz = net.minecraft.util.Mth.floor(z) >> 4;
        return net.minecraft.world.level.ChunkPos.asLong(cx, cz);
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putInt("id", id);
        t.putByte("k", kind.id);
        t.putDouble("x", x);
        t.putDouble("y", y);
        t.putDouble("z", z);
        t.putFloat("yaw", yaw);
        t.putLong("exp", expireAt);
        t.putLong("arm", armedAt);
        t.putUUID("own", owner);
        return t;
    }

    public static GhostMine load(CompoundTag t) {
        if (t == null) return null;
        GhostMine m = new GhostMine();
        m.id = t.getInt("id");
        m.kind = GhostMineKind.byId(t.getByte("k"));
        m.x = t.getDouble("x");
        m.y = t.getDouble("y");
        m.z = t.getDouble("z");
        m.yaw = t.getFloat("yaw");
        m.expireAt = t.getLong("exp");
        m.armedAt = t.getLong("arm");
        if (t.hasUUID("own")) m.owner = t.getUUID("own");
        if (!Double.isFinite(m.x) || !Double.isFinite(m.z)) return null;
        return m;
    }
}
