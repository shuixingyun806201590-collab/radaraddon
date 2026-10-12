package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 火控打击状态。result: -1 飞行中, 0 MISS, 1 HIT。
 * relX/Y/Z：弹药相对火控雷达世界坐标；非有限值表示未知（客户端不画假轨迹）。
 */
public class FcrStrikeStatusPacket {
    public final BlockPos fcrPos;
    public final long targetShipId;
    public final String weaponLabel;
    public final float etaSec;
    public final boolean launched;
    public final byte result;
    public final float impactAlong;
    public final float impactElev;
    public final float impactBeam;
    /** 0–1 到舰表面进度；&lt;0 未提供 */
    public final float progress01;
    public final int munitionId;
    public final float relX;
    public final float relY;
    public final float relZ;
    public final float velX;
    public final float velZ;

    public FcrStrikeStatusPacket(BlockPos fcrPos, long targetShipId, String weaponLabel,
                                 float etaSec, boolean launched, byte result) {
        this(fcrPos, targetShipId, weaponLabel, etaSec, launched, result, -1f, -1f, -1f, -1f,
                0, Float.NaN, Float.NaN, Float.NaN, 0f, 0f);
    }

    public FcrStrikeStatusPacket(BlockPos fcrPos, long targetShipId, String weaponLabel,
                                 float etaSec, boolean launched, byte result,
                                 float impactAlong, float impactElev, float impactBeam) {
        this(fcrPos, targetShipId, weaponLabel, etaSec, launched, result,
                impactAlong, impactElev, impactBeam, -1f, 0, Float.NaN, Float.NaN, Float.NaN, 0f, 0f);
    }

    public FcrStrikeStatusPacket(BlockPos fcrPos, long targetShipId, String weaponLabel,
                                 float etaSec, boolean launched, byte result,
                                 float impactAlong, float impactElev, float impactBeam,
                                 float progress01) {
        this(fcrPos, targetShipId, weaponLabel, etaSec, launched, result,
                impactAlong, impactElev, impactBeam, progress01,
                0, Float.NaN, Float.NaN, Float.NaN, 0f, 0f);
    }

    public FcrStrikeStatusPacket(BlockPos fcrPos, long targetShipId, String weaponLabel,
                                 float etaSec, boolean launched, byte result,
                                 float impactAlong, float impactElev, float impactBeam,
                                 float progress01, int munitionId,
                                 float relX, float relY, float relZ, float velX, float velZ) {
        this.fcrPos = fcrPos;
        this.targetShipId = targetShipId;
        this.weaponLabel = weaponLabel != null ? weaponLabel : "";
        this.etaSec = etaSec;
        this.launched = launched;
        this.result = result;
        this.impactAlong = impactAlong;
        this.impactElev = impactElev;
        this.impactBeam = impactBeam;
        this.progress01 = progress01;
        this.munitionId = munitionId;
        this.relX = relX;
        this.relY = relY;
        this.relZ = relZ;
        this.velX = velX;
        this.velZ = velZ;
    }

    public boolean hasRel() {
        return Float.isFinite(relX) && Float.isFinite(relZ);
    }

    public Vec3 rel() {
        return hasRel() ? new Vec3(relX, Float.isFinite(relY) ? relY : 0, relZ) : null;
    }

    public static void encode(FcrStrikeStatusPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.fcrPos);
        buf.writeLong(p.targetShipId);
        buf.writeUtf(p.weaponLabel, 32);
        buf.writeFloat(p.etaSec);
        buf.writeBoolean(p.launched);
        buf.writeByte(p.result);
        buf.writeFloat(p.impactAlong);
        buf.writeFloat(p.impactElev);
        buf.writeFloat(p.impactBeam);
        buf.writeFloat(p.progress01);
        buf.writeVarInt(p.munitionId);
        buf.writeFloat(p.relX);
        buf.writeFloat(p.relY);
        buf.writeFloat(p.relZ);
        buf.writeFloat(p.velX);
        buf.writeFloat(p.velZ);
    }

    public static FcrStrikeStatusPacket decode(FriendlyByteBuf buf) {
        return new FcrStrikeStatusPacket(buf.readBlockPos(), buf.readLong(), buf.readUtf(32),
                buf.readFloat(), buf.readBoolean(), buf.readByte(),
                buf.readFloat(), buf.readFloat(), buf.readFloat(),
                buf.readFloat(), buf.readVarInt(),
                buf.readFloat(), buf.readFloat(), buf.readFloat(),
                buf.readFloat(), buf.readFloat());
    }

    public static void handle(FcrStrikeStatusPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("fcrStrikeStatus", FcrStrikeStatusPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
