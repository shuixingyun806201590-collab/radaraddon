package com.yourname.radaraddon.network;

import com.yourname.radaraddon.RadarBand;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public class TrackingDataPacket {
    public final BlockPos pos;
    public final long lockedShipId;
    public final double antennaAngle;
    public final Vec3 targetPos;
    public final Vec3 targetVel;
    public final double distance;
    public final boolean burnThrough;
    public final boolean warmingUp;
    public final int warmUpTicks;
    public final boolean coolingDown;
    public final int coolDownTicks;
    public final boolean powered;
    public final RadarBand radarBand;
    public final TrackingRadarBlockEntity.TrackMode trackMode;
    public final int bandSwitchCooldown;
    public final String guidanceMode;
    public final double targetDx;
    public final double targetDy;
    public final double targetDz;
    public final byte[] echoSide;
    public final byte[] echoTop;
    public final boolean echoComplete;
    public final float echoProgress;
    public final float inboundCpa;
    public final float inboundCpaSec;
    public final float trackQuality;
    public final boolean jamHint;
    public final int settleRemain;
    public final int missCount;
    public final int ownIffCode;
    public final boolean lockedIffFriend;
    public final float ownHeadingDeg;
    public final float lockRelX;
    public final float lockRelY;
    public final float lockRelZ;
    public final List<FcrSaContact> queueContacts;
    public final List<FcrSaContact> inboundContacts;
    public final float freqGHz;
    public final float feedHpbw;
    public final int apW;
    public final int apH;

    public TrackingDataPacket(BlockPos pos, long lockedShipId, double antennaAngle,
                              Vec3 targetPos, Vec3 targetVel, double distance, boolean burnThrough,
                              boolean warmingUp, int warmUpTicks, boolean coolingDown, int coolDownTicks,
                              boolean powered,
                              RadarBand radarBand, TrackingRadarBlockEntity.TrackMode trackMode,
                              int bandSwitchCooldown, String guidanceMode,
                              double targetDx, double targetDy, double targetDz,
                              byte[] echoSide, byte[] echoTop, boolean echoComplete, float echoProgress,
                              float inboundCpa, float inboundCpaSec,
                              float trackQuality, boolean jamHint,
                              int settleRemain, int missCount, int ownIffCode, boolean lockedIffFriend,
                              float ownHeadingDeg, float lockRelX, float lockRelY, float lockRelZ,
                              List<FcrSaContact> queueContacts, List<FcrSaContact> inboundContacts) {
        this(pos, lockedShipId, antennaAngle, targetPos, targetVel, distance, burnThrough,
                warmingUp, warmUpTicks, coolingDown, coolDownTicks, powered,
                radarBand, trackMode, bandSwitchCooldown, guidanceMode,
                targetDx, targetDy, targetDz,
                echoSide, echoTop, echoComplete, echoProgress,
                inboundCpa, inboundCpaSec, trackQuality, jamHint,
                settleRemain, missCount, ownIffCode, lockedIffFriend,
                ownHeadingDeg, lockRelX, lockRelY, lockRelZ, queueContacts, inboundContacts,
                0f, 90f, 1, 1);
    }

    public TrackingDataPacket(BlockPos pos, long lockedShipId, double antennaAngle,
                              Vec3 targetPos, Vec3 targetVel, double distance, boolean burnThrough,
                              boolean warmingUp, int warmUpTicks, boolean coolingDown, int coolDownTicks,
                              boolean powered,
                              RadarBand radarBand, TrackingRadarBlockEntity.TrackMode trackMode,
                              int bandSwitchCooldown, String guidanceMode,
                              double targetDx, double targetDy, double targetDz,
                              byte[] echoSide, byte[] echoTop, boolean echoComplete, float echoProgress,
                              float inboundCpa, float inboundCpaSec,
                              float trackQuality, boolean jamHint,
                              int settleRemain, int missCount, int ownIffCode, boolean lockedIffFriend,
                              float ownHeadingDeg, float lockRelX, float lockRelY, float lockRelZ,
                              List<FcrSaContact> queueContacts, List<FcrSaContact> inboundContacts,
                              float freqGHz, float feedHpbw, int apW, int apH) {
        this.pos = pos;
        this.lockedShipId = lockedShipId;
        this.antennaAngle = antennaAngle;
        this.targetPos = targetPos;
        this.targetVel = targetVel;
        this.distance = distance;
        this.burnThrough = burnThrough;
        this.warmingUp = warmingUp;
        this.warmUpTicks = warmUpTicks;
        this.coolingDown = coolingDown;
        this.coolDownTicks = coolDownTicks;
        this.powered = powered;
        this.radarBand = radarBand;
        this.trackMode = trackMode;
        this.bandSwitchCooldown = bandSwitchCooldown;
        this.guidanceMode = guidanceMode;
        this.targetDx = targetDx;
        this.targetDy = targetDy;
        this.targetDz = targetDz;
        this.echoSide = echoSide != null ? echoSide : new byte[0];
        this.echoTop = echoTop != null ? echoTop : new byte[0];
        this.echoComplete = echoComplete;
        this.echoProgress = echoProgress;
        this.inboundCpa = inboundCpa;
        this.inboundCpaSec = inboundCpaSec;
        this.trackQuality = trackQuality;
        this.jamHint = jamHint;
        this.settleRemain = settleRemain;
        this.missCount = missCount;
        this.ownIffCode = ownIffCode;
        this.lockedIffFriend = lockedIffFriend;
        this.ownHeadingDeg = ownHeadingDeg;
        this.lockRelX = lockRelX;
        this.lockRelY = lockRelY;
        this.lockRelZ = lockRelZ;
        this.queueContacts = queueContacts != null ? queueContacts : List.of();
        this.inboundContacts = inboundContacts != null ? inboundContacts : List.of();
        this.freqGHz = freqGHz;
        this.feedHpbw = feedHpbw;
        this.apW = Math.max(1, Math.min(32, apW));
        this.apH = Math.max(1, Math.min(32, apH));
    }

    public static void encode(TrackingDataPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeLong(pkt.lockedShipId);
        buf.writeDouble(pkt.antennaAngle);
        buf.writeDouble(pkt.targetPos.x);
        buf.writeDouble(pkt.targetPos.y);
        buf.writeDouble(pkt.targetPos.z);
        buf.writeDouble(pkt.targetVel.x);
        buf.writeDouble(pkt.targetVel.y);
        buf.writeDouble(pkt.targetVel.z);
        buf.writeDouble(pkt.distance);
        buf.writeBoolean(pkt.burnThrough);
        buf.writeBoolean(pkt.warmingUp);
        buf.writeInt(pkt.warmUpTicks);
        buf.writeBoolean(pkt.coolingDown);
        buf.writeInt(pkt.coolDownTicks);
        buf.writeBoolean(pkt.powered);
        buf.writeUtf(pkt.radarBand.name());
        buf.writeUtf(pkt.trackMode.name());
        buf.writeInt(pkt.bandSwitchCooldown);
        buf.writeUtf(pkt.guidanceMode, 16);
        buf.writeDouble(pkt.targetDx);
        buf.writeDouble(pkt.targetDy);
        buf.writeDouble(pkt.targetDz);
        boolean hasEcho = pkt.echoSide.length > 0 && pkt.echoTop.length > 0;
        buf.writeBoolean(hasEcho);
        if (hasEcho) {
            buf.writeByteArray(pkt.echoSide);
            buf.writeByteArray(pkt.echoTop);
            buf.writeBoolean(pkt.echoComplete);
            buf.writeFloat(pkt.echoProgress);
        }
        buf.writeFloat(pkt.inboundCpa);
        buf.writeFloat(pkt.inboundCpaSec);
        buf.writeFloat(pkt.trackQuality);
        buf.writeBoolean(pkt.jamHint);
        buf.writeVarInt(pkt.settleRemain);
        buf.writeVarInt(pkt.missCount);
        buf.writeVarInt(pkt.ownIffCode);
        buf.writeBoolean(pkt.lockedIffFriend);
        buf.writeFloat(pkt.ownHeadingDeg);
        buf.writeFloat(pkt.lockRelX);
        buf.writeFloat(pkt.lockRelY);
        buf.writeFloat(pkt.lockRelZ);
        List<FcrSaContact> q = pkt.queueContacts != null ? pkt.queueContacts : List.of();
        buf.writeVarInt(q.size());
        for (FcrSaContact c : q) c.encode(buf);
        List<FcrSaContact> ib = pkt.inboundContacts != null ? pkt.inboundContacts : List.of();
        buf.writeVarInt(ib.size());
        for (FcrSaContact c : ib) c.encode(buf);
        buf.writeFloat(pkt.freqGHz);
        buf.writeFloat(pkt.feedHpbw);
        buf.writeByte(pkt.apW);
        buf.writeByte(pkt.apH);
    }

    public static TrackingDataPacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        long lockedShipId = buf.readLong();
        double antennaAngle = buf.readDouble();
        Vec3 targetPos = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        Vec3 targetVel = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        double distance = buf.readDouble();
        boolean burnThrough = buf.readBoolean();
        boolean warmingUp = buf.readBoolean();
        int warmUpTicks = buf.readInt();
        boolean coolingDown = buf.readBoolean();
        int coolDownTicks = buf.readInt();
        boolean powered = buf.readBoolean();
        RadarBand band = RadarBand.fromString(buf.readUtf());
        TrackingRadarBlockEntity.TrackMode mode = TrackingRadarBlockEntity.TrackMode.valueOf(buf.readUtf());
        int bandCd = buf.readInt();
        String guidanceMode = buf.readUtf(16);
        double targetDx = buf.readDouble();
        double targetDy = buf.readDouble();
        double targetDz = buf.readDouble();
        byte[] echoSide = new byte[0];
        byte[] echoTop = new byte[0];
        boolean echoComplete = false;
        float echoProgress = 0f;
        if (buf.readBoolean()) {
            echoSide = buf.readByteArray();
            echoTop = buf.readByteArray();
            echoComplete = buf.readBoolean();
            echoProgress = buf.readFloat();
        }
        float inboundCpa = buf.readFloat();
        float inboundCpaSec = buf.readFloat();
        float trackQuality = buf.readFloat();
        boolean jamHint = buf.readBoolean();
        int settleRemain = buf.readVarInt();
        int missCount = buf.readVarInt();
        int ownIff = buf.readVarInt();
        boolean lockedFriend = buf.readBoolean();
        float ownHeading = buf.readFloat();
        float lockRelX = buf.readFloat();
        float lockRelY = buf.readFloat();
        float lockRelZ = buf.readFloat();
        int qn = buf.readVarInt();
        List<FcrSaContact> queue = new ArrayList<>(qn);
        for (int i = 0; i < qn; i++) queue.add(FcrSaContact.decode(buf));
        int ibn = buf.readVarInt();
        List<FcrSaContact> inbound = new ArrayList<>(ibn);
        for (int i = 0; i < ibn; i++) inbound.add(FcrSaContact.decode(buf));
        float freqGHz = buf.readFloat();
        float feedHpbw = buf.readFloat();
        int apW = buf.readByte() & 0xFF;
        int apH = buf.readByte() & 0xFF;
        return new TrackingDataPacket(pos, lockedShipId, antennaAngle, targetPos, targetVel, distance, burnThrough,
                warmingUp, warmUpTicks, coolingDown, coolDownTicks, powered,
                band, mode, bandCd, guidanceMode, targetDx, targetDy, targetDz,
                echoSide, echoTop, echoComplete, echoProgress, inboundCpa, inboundCpaSec,
                trackQuality, jamHint, settleRemain, missCount, ownIff, lockedFriend,
                ownHeading, lockRelX, lockRelY, lockRelZ, queue, inbound,
                freqGHz, feedHpbw, apW, apH);
    }

    public static void handle(TrackingDataPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("trackingData", TrackingDataPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
