package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 同船机组快照：驾驶员锁/黄框 + 武器官反喊 + 飞向提示。 */
public class CrewBusSyncPacket {
    public final BlockPos fcrPos;
    public final BlockPos radarPos;
    public final boolean paired;
    public final long pilotLock;
    public final long wsoCue;
    public final Vec3 wsoCuePos;
    public final boolean eoWso;
    public final boolean hasGps;
    public final Vec3 gps;
    public final float desiredAlt;
    public final float desiredHdg;
    public final float hdgErr;
    public final float altErr;
    public final float altNow;
    public final float pitchLo;
    public final float pitchHi;
    public final float tRel;
    public final boolean inBasket;
    public final String cueText;
    /** 机载雷达 HUD 操作者准星（世界 yaw/pitch）。 */
    public final boolean radarLookValid;
    public final float radarLookYaw;
    public final float radarLookPitch;
    /** 机载火控 HUD 操作者准星。 */
    public final boolean fcrLookValid;
    public final float fcrLookYaw;
    public final float fcrLookPitch;
    /** 武器官按 F 后驾驶员面罩加强提示剩余 tick。 */
    public final short cueBoostRemain;

    public CrewBusSyncPacket(BlockPos fcrPos, BlockPos radarPos, boolean paired, long pilotLock, long wsoCue,
                             Vec3 wsoCuePos, boolean eoWso, boolean hasGps, Vec3 gps,
                             float desiredAlt, float desiredHdg, float hdgErr, float altErr, float altNow,
                             float pitchLo, float pitchHi, float tRel, boolean inBasket, String cueText) {
        this(fcrPos, radarPos, paired, pilotLock, wsoCue, wsoCuePos, eoWso, hasGps, gps,
                desiredAlt, desiredHdg, hdgErr, altErr, altNow, pitchLo, pitchHi, tRel, inBasket, cueText,
                false, 0f, 0f, false, 0f, 0f, (short) 0);
    }

    public CrewBusSyncPacket(BlockPos fcrPos, BlockPos radarPos, boolean paired, long pilotLock, long wsoCue,
                             Vec3 wsoCuePos, boolean eoWso, boolean hasGps, Vec3 gps,
                             float desiredAlt, float desiredHdg, float hdgErr, float altErr, float altNow,
                             float pitchLo, float pitchHi, float tRel, boolean inBasket, String cueText,
                             boolean radarLookValid, float radarLookYaw, float radarLookPitch,
                             boolean fcrLookValid, float fcrLookYaw, float fcrLookPitch, short cueBoostRemain) {
        this.fcrPos = fcrPos;
        this.radarPos = radarPos != null ? radarPos : BlockPos.ZERO;
        this.paired = paired;
        this.pilotLock = pilotLock;
        this.wsoCue = wsoCue;
        this.wsoCuePos = wsoCuePos != null ? wsoCuePos : Vec3.ZERO;
        this.eoWso = eoWso;
        this.hasGps = hasGps;
        this.gps = gps != null ? gps : Vec3.ZERO;
        this.desiredAlt = desiredAlt;
        this.desiredHdg = desiredHdg;
        this.hdgErr = hdgErr;
        this.altErr = altErr;
        this.altNow = altNow;
        this.pitchLo = pitchLo;
        this.pitchHi = pitchHi;
        this.tRel = tRel;
        this.inBasket = inBasket;
        this.cueText = cueText != null ? cueText : "";
        this.radarLookValid = radarLookValid;
        this.radarLookYaw = radarLookYaw;
        this.radarLookPitch = radarLookPitch;
        this.fcrLookValid = fcrLookValid;
        this.fcrLookYaw = fcrLookYaw;
        this.fcrLookPitch = fcrLookPitch;
        this.cueBoostRemain = cueBoostRemain < 0 ? 0 : cueBoostRemain;
    }

    public static void encode(CrewBusSyncPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.fcrPos);
        buf.writeBoolean(p.paired);
        if (p.paired) buf.writeBlockPos(p.radarPos);
        buf.writeLong(p.pilotLock);
        buf.writeLong(p.wsoCue);
        buf.writeDouble(p.wsoCuePos.x);
        buf.writeDouble(p.wsoCuePos.y);
        buf.writeDouble(p.wsoCuePos.z);
        buf.writeBoolean(p.eoWso);
        buf.writeBoolean(p.hasGps);
        buf.writeDouble(p.gps.x);
        buf.writeDouble(p.gps.y);
        buf.writeDouble(p.gps.z);
        buf.writeFloat(p.desiredAlt);
        buf.writeFloat(p.desiredHdg);
        buf.writeFloat(p.hdgErr);
        buf.writeFloat(p.altErr);
        buf.writeFloat(p.altNow);
        buf.writeFloat(p.pitchLo);
        buf.writeFloat(p.pitchHi);
        buf.writeFloat(p.tRel);
        buf.writeBoolean(p.inBasket);
        buf.writeUtf(p.cueText, 96);
        buf.writeBoolean(p.radarLookValid);
        if (p.radarLookValid) {
            buf.writeFloat(p.radarLookYaw);
            buf.writeFloat(p.radarLookPitch);
        }
        buf.writeBoolean(p.fcrLookValid);
        if (p.fcrLookValid) {
            buf.writeFloat(p.fcrLookYaw);
            buf.writeFloat(p.fcrLookPitch);
        }
        buf.writeShort(p.cueBoostRemain);
    }

    public static CrewBusSyncPacket decode(FriendlyByteBuf buf) {
        BlockPos fcr = buf.readBlockPos();
        boolean paired = buf.readBoolean();
        BlockPos radar = paired ? buf.readBlockPos() : BlockPos.ZERO;
        long lock = buf.readLong();
        long cue = buf.readLong();
        Vec3 cuePos = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        boolean eoWso = buf.readBoolean();
        boolean hasGps = buf.readBoolean();
        Vec3 gps = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        float dAlt = buf.readFloat();
        float dHdg = buf.readFloat();
        float hdgErr = buf.readFloat();
        float altErr = buf.readFloat();
        float altNow = buf.readFloat();
        float pLo = buf.readFloat();
        float pHi = buf.readFloat();
        float tRel = buf.readFloat();
        boolean basket = buf.readBoolean();
        String text = buf.readUtf(96);
        boolean radarLook = buf.readBoolean();
        float rYaw = radarLook ? buf.readFloat() : 0f;
        float rPitch = radarLook ? buf.readFloat() : 0f;
        boolean fcrLook = buf.readBoolean();
        float fYaw = fcrLook ? buf.readFloat() : 0f;
        float fPitch = fcrLook ? buf.readFloat() : 0f;
        short boost = buf.readShort();
        return new CrewBusSyncPacket(fcr, radar, paired, lock, cue, cuePos, eoWso, hasGps, gps,
                dAlt, dHdg, hdgErr, altErr, altNow, pLo, pHi, tRel, basket, text,
                radarLook, rYaw, rPitch, fcrLook, fYaw, fPitch, boost);
    }

    public static void handle(CrewBusSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("crewBusSync", CrewBusSyncPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
