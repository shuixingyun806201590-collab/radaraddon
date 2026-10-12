package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;

/**
 * 火控态势 PPI 接触：相对雷达世界坐标（东=+X，南=+Z）。
 */
public final class FcrSaContact {
    public static final byte FRIEND = 1;
    public static final byte SOURCE = 2;
    public static final byte INBOUND = 4;
    public static final byte LOCKED = 8;

    public final long id;
    public final float relX;
    public final float relY;
    public final float relZ;
    public final float velX;
    public final float velZ;
    public final byte flags;

    public FcrSaContact(long id, float relX, float relY, float relZ, float velX, float velZ, byte flags) {
        this.id = id;
        this.relX = relX;
        this.relY = relY;
        this.relZ = relZ;
        this.velX = velX;
        this.velZ = velZ;
        this.flags = flags;
    }

    public FcrSaContact(long id, Vec3 rel, Vec3 vel, byte flags) {
        this(id,
                (float) (rel != null ? rel.x : 0),
                (float) (rel != null ? rel.y : 0),
                (float) (rel != null ? rel.z : 0),
                (float) (vel != null ? vel.x : 0),
                (float) (vel != null ? vel.z : 0),
                flags);
    }

    public boolean friend() {
        return (flags & FRIEND) != 0;
    }

    public boolean source() {
        return (flags & SOURCE) != 0;
    }

    public boolean inbound() {
        return (flags & INBOUND) != 0;
    }

    public boolean locked() {
        return (flags & LOCKED) != 0;
    }

    public Vec3 rel() {
        return new Vec3(relX, relY, relZ);
    }

    public Vec3 velHoriz() {
        return new Vec3(velX, 0, velZ);
    }

    public double horizRange() {
        return Math.hypot(relX, relZ);
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeLong(id);
        buf.writeFloat(relX);
        buf.writeFloat(relY);
        buf.writeFloat(relZ);
        buf.writeFloat(velX);
        buf.writeFloat(velZ);
        buf.writeByte(flags);
    }

    public static FcrSaContact decode(FriendlyByteBuf buf) {
        return new FcrSaContact(buf.readLong(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                buf.readFloat(), buf.readFloat(), buf.readByte());
    }
}
