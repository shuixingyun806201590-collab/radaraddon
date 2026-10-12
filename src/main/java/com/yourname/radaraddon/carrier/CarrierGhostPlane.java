package com.yourname.radaraddon.carrier;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** 一架幽灵机的可同步快照（无实体） */
public final class CarrierGhostPlane {

    /** 坐标为船坞局部（需乘船矩阵） */
    public static final byte FLAG_SHIP_LOCAL = 1;
    /** 带盘旋圆心/半径（俯视航线） */
    public static final byte FLAG_ORBIT = 2;
    /** 改航中：含 exit/entry 切点 */
    public static final byte FLAG_XFER = 4;

    public int sessionId;
    public int id;
    public ResourceLocation modelId;
    /** 世界坐标，或（FLAG_SHIP_LOCAL）船坞坐标 */
    public double x, y, z;
    public float yaw, pitch, roll;
    /** 螺旋桨动画；0=停 */
    public float engineRot;
    /**
     * 起落架：1=放下，0=收起（BB variable.gear_state）。
     */
    public float gearState = 1f;
    public byte state;
    /** 0=陆地/世界空间；非0=所属 VS 舰 */
    public long shipId;
    public byte flags;
    /** 中队号；0=未编队 */
    public int squadronId;

    /** 盘旋圆心 / 半径（仅 FLAG_ORBIT） */
    public double orbitCx = Double.NaN, orbitCz = Double.NaN;
    public float orbitRadius;
    /** 改航切点（仅 FLAG_XFER） */
    public double xferExitX, xferExitZ, xferEntryX, xferEntryZ;

    public CarrierGhostPlane() {}

    public CarrierGhostPlane(int id, ResourceLocation modelId, Vec3 pos, float yaw, float pitch, float roll, float engineRot) {
        this.id = id;
        this.modelId = modelId;
        this.x = pos.x;
        this.y = pos.y;
        this.z = pos.z;
        this.yaw = yaw;
        this.pitch = pitch;
        this.roll = roll;
        this.engineRot = engineRot;
    }

    public boolean shipLocal() {
        return (flags & FLAG_SHIP_LOCAL) != 0 && shipId != 0;
    }

    public boolean hasOrbit() {
        return (flags & FLAG_ORBIT) != 0 && Double.isFinite(orbitCx) && Double.isFinite(orbitCz);
    }

    public boolean hasXfer() {
        return (flags & FLAG_XFER) != 0;
    }

    public long compositeKey() {
        return ((long) sessionId << 32) | (id & 0xffffffffL);
    }

    public Vec3 pos() {
        return new Vec3(x, y, z);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(sessionId);
        buf.writeVarInt(id);
        buf.writeResourceLocation(modelId != null ? modelId : new ResourceLocation("immersive_aircraft", "biplane"));
        buf.writeDouble(x);
        buf.writeDouble(y);
        buf.writeDouble(z);
        buf.writeFloat(yaw);
        buf.writeFloat(pitch);
        buf.writeFloat(roll);
        buf.writeFloat(engineRot);
        buf.writeFloat(gearState);
        buf.writeByte(state);
        buf.writeLong(shipId);
        buf.writeByte(flags);
        buf.writeVarInt(squadronId);
        if ((flags & FLAG_ORBIT) != 0) {
            buf.writeDouble(orbitCx);
            buf.writeDouble(orbitCz);
            buf.writeFloat(orbitRadius);
        }
        if ((flags & FLAG_XFER) != 0) {
            buf.writeDouble(xferExitX);
            buf.writeDouble(xferExitZ);
            buf.writeDouble(xferEntryX);
            buf.writeDouble(xferEntryZ);
        }
    }

    public static CarrierGhostPlane read(FriendlyByteBuf buf) {
        CarrierGhostPlane p = new CarrierGhostPlane();
        p.sessionId = buf.readVarInt();
        p.id = buf.readVarInt();
        p.modelId = buf.readResourceLocation();
        p.x = buf.readDouble();
        p.y = buf.readDouble();
        p.z = buf.readDouble();
        p.yaw = buf.readFloat();
        p.pitch = buf.readFloat();
        p.roll = buf.readFloat();
        p.engineRot = buf.readFloat();
        p.gearState = buf.readFloat();
        p.state = buf.readByte();
        p.shipId = buf.readLong();
        p.flags = buf.readByte();
        p.squadronId = buf.readVarInt();
        if ((p.flags & FLAG_ORBIT) != 0) {
            p.orbitCx = buf.readDouble();
            p.orbitCz = buf.readDouble();
            p.orbitRadius = buf.readFloat();
        }
        if ((p.flags & FLAG_XFER) != 0) {
            p.xferExitX = buf.readDouble();
            p.xferExitZ = buf.readDouble();
            p.xferEntryX = buf.readDouble();
            p.xferEntryZ = buf.readDouble();
        }
        return p;
    }
}
