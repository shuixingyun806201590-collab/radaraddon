package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** 武器官 HUD 状态。 */
public class AirborneFcrDataPacket {
    public final BlockPos pos;
    public final boolean powered;
    public final boolean headTrackEnabled;
    public final boolean paired;
    public final boolean linkedEo;
    public final boolean eoWso;
    public final long slaveLock;
    public final long wsoCue;
    public final long gpsShipId;
    public final boolean hasGps;
    public final Vec3 gps;
    public final List<AirborneRadarTarget> targets;
    public final List<Long> cues;
    public final List<AirbornePylonSnap> pylons;
    public final List<AirborneFcrArmSnap> arms;
    public final int selectedArm;
    public final float desiredAlt;
    public final float desiredHdg;
    public final float pitchLo;
    public final float pitchHi;
    public final float tRel;
    public final boolean inBasket;
    public final String cueText;
    public final com.yourname.radaraddon.ew.EwPodSnap ew;

    public AirborneFcrDataPacket(BlockPos pos, boolean powered, boolean headTrackEnabled, boolean paired,
                                 boolean linkedEo, boolean eoWso, long slaveLock, long wsoCue, long gpsShipId,
                                 boolean hasGps, Vec3 gps,
                                 List<AirborneRadarTarget> targets, List<Long> cues,
                                 List<AirbornePylonSnap> pylons, List<AirborneFcrArmSnap> arms, int selectedArm,
                                 float desiredAlt, float desiredHdg, float pitchLo, float pitchHi,
                                 float tRel, boolean inBasket, String cueText) {
        this(pos, powered, headTrackEnabled, paired, linkedEo, eoWso, slaveLock, wsoCue, gpsShipId, hasGps, gps,
                targets, cues, pylons, arms, selectedArm, desiredAlt, desiredHdg, pitchLo, pitchHi, tRel, inBasket, cueText,
                com.yourname.radaraddon.ew.EwPodSnap.EMPTY);
    }

    public AirborneFcrDataPacket(BlockPos pos, boolean powered, boolean headTrackEnabled, boolean paired,
                                 boolean linkedEo, boolean eoWso, long slaveLock, long wsoCue, long gpsShipId,
                                 boolean hasGps, Vec3 gps,
                                 List<AirborneRadarTarget> targets, List<Long> cues,
                                 List<AirbornePylonSnap> pylons, List<AirborneFcrArmSnap> arms, int selectedArm,
                                 float desiredAlt, float desiredHdg, float pitchLo, float pitchHi,
                                 float tRel, boolean inBasket, String cueText,
                                 com.yourname.radaraddon.ew.EwPodSnap ew) {
        this.pos = pos;
        this.powered = powered;
        this.headTrackEnabled = headTrackEnabled;
        this.paired = paired;
        this.linkedEo = linkedEo;
        this.eoWso = eoWso;
        this.slaveLock = slaveLock;
        this.wsoCue = wsoCue;
        this.gpsShipId = gpsShipId;
        this.hasGps = hasGps;
        this.gps = gps != null ? gps : Vec3.ZERO;
        this.targets = targets != null ? targets : List.of();
        this.cues = cues != null ? cues : List.of();
        this.pylons = pylons != null ? pylons : List.of();
        this.arms = arms != null ? arms : List.of();
        this.selectedArm = selectedArm;
        this.desiredAlt = desiredAlt;
        this.desiredHdg = desiredHdg;
        this.pitchLo = pitchLo;
        this.pitchHi = pitchHi;
        this.tRel = tRel;
        this.inBasket = inBasket;
        this.cueText = cueText != null ? cueText : "";
        this.ew = ew != null ? ew : com.yourname.radaraddon.ew.EwPodSnap.EMPTY;
    }

    public static void encode(AirborneFcrDataPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeBoolean(p.powered);
        buf.writeBoolean(p.headTrackEnabled);
        buf.writeBoolean(p.paired);
        buf.writeBoolean(p.linkedEo);
        buf.writeBoolean(p.eoWso);
        buf.writeLong(p.slaveLock);
        buf.writeLong(p.wsoCue);
        buf.writeLong(p.gpsShipId);
        buf.writeBoolean(p.hasGps);
        buf.writeDouble(p.gps.x);
        buf.writeDouble(p.gps.y);
        buf.writeDouble(p.gps.z);
        List<AirborneRadarTarget> targets = new ArrayList<>();
        for (AirborneRadarTarget target : p.targets) {
            if (target == null || target.pos() == null || target.vel() == null) continue;
            targets.add(target);
            if (targets.size() >= 48) break;
        }
        int tn = targets.size();
        buf.writeByte(tn);
        for (int i = 0; i < tn; i++) {
            var t = targets.get(i);
            buf.writeLong(t.shipId());
            buf.writeDouble(t.pos().x);
            buf.writeDouble(t.pos().y);
            buf.writeDouble(t.pos().z);
            buf.writeDouble(t.vel().x);
            buf.writeDouble(t.vel().y);
            buf.writeDouble(t.vel().z);
            buf.writeDouble(t.distance());
            buf.writeBoolean(t.jammed());
            buf.writeBoolean(t.iffFriend());
            buf.writeByte(t.targetDomain);
            buf.writeByte(t.sizeClass);
            buf.writeByte(Math.max(0, Math.min(255, t.memoryAge())));
            buf.writeByte(Math.round(t.quality() * 255f));
            buf.writeByte(t.trackState());
            buf.writeByte(t.captureState());
            buf.writeByte(Math.round(t.captureProgress() * 255f));
            buf.writeFloat(t.positionErrorMeters());
            buf.writeFloat(t.velocityErrorMps());
        }
        int cn = Math.min(3, p.cues.size());
        buf.writeByte(cn);
        for (int i = 0; i < cn; i++) buf.writeLong(p.cues.get(i));
        int pn = Math.min(AirbornePylonSnap.MAX, p.pylons.size());
        buf.writeByte(pn);
        for (int i = 0; i < pn; i++) AirbornePylonSnap.write(buf, p.pylons.get(i));
        int an = Math.min(8, p.arms.size());
        buf.writeByte(an);
        for (int i = 0; i < an; i++) {
            AirborneFcrArmSnap a = p.arms.get(i);
            buf.writeBlockPos(a.pos());
            buf.writeByte(a.kind());
            buf.writeFloat(a.bearing());
            buf.writeFloat(a.dist());
        }
        buf.writeByte(p.selectedArm);
        buf.writeFloat(p.desiredAlt);
        buf.writeFloat(p.desiredHdg);
        buf.writeFloat(p.pitchLo);
        buf.writeFloat(p.pitchHi);
        buf.writeFloat(p.tRel);
        buf.writeBoolean(p.inBasket);
        buf.writeUtf(p.cueText, 96);
        com.yourname.radaraddon.ew.EwPodSnap.write(buf, p.ew);
    }

    public static AirborneFcrDataPacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        boolean powered = buf.readBoolean();
        boolean ht = buf.readBoolean();
        boolean paired = buf.readBoolean();
        boolean eo = buf.readBoolean();
        boolean eoWso = buf.readBoolean();
        long lock = buf.readLong();
        long cue = buf.readLong();
        long gpsShip = buf.readLong();
        boolean hasGps = buf.readBoolean();
        Vec3 gps = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        int tn = buf.readUnsignedByte();
        List<AirborneRadarTarget> targets = new ArrayList<>(tn);
        for (int i = 0; i < tn; i++) {
            long id = buf.readLong();
            Vec3 p = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            Vec3 v = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            double d = buf.readDouble();
            boolean jam = buf.readBoolean();
            boolean iff = buf.readBoolean();
            int domain = buf.readUnsignedByte(), size = buf.readUnsignedByte();
            int age = buf.readUnsignedByte();
            float quality = buf.readUnsignedByte() / 255f;
            int state = Math.min(3, buf.readUnsignedByte());
            int capture = buf.readUnsignedByte();
            float progress = buf.readUnsignedByte() / 255f;
            float positionError = buf.readFloat();
            float velocityError = buf.readFloat();
            targets.add(new AirborneRadarTarget(id, p, v, d, jam, iff, age, quality, state,
                    capture, progress, positionError, velocityError).withClassification(domain, size));
        }
        int cn = buf.readUnsignedByte();
        List<Long> cues = new ArrayList<>(cn);
        for (int i = 0; i < cn; i++) cues.add(buf.readLong());
        int pn = buf.readUnsignedByte();
        int pLim = Math.min(AirbornePylonSnap.MAX, pn);
        List<AirbornePylonSnap> pylons = new ArrayList<>(pLim);
        for (int i = 0; i < pLim; i++) pylons.add(AirbornePylonSnap.read(buf));
        for (int i = pLim; i < pn; i++) AirbornePylonSnap.skip(buf);
        int an = buf.readUnsignedByte();
        List<AirborneFcrArmSnap> arms = new ArrayList<>(an);
        for (int i = 0; i < an; i++) {
            arms.add(new AirborneFcrArmSnap(buf.readBlockPos(), buf.readByte(), buf.readFloat(), buf.readFloat()));
        }
        int sel = buf.readUnsignedByte();
        float dAlt = buf.readFloat();
        float dHdg = buf.readFloat();
        float pLo = buf.readFloat();
        float pHi = buf.readFloat();
        float tRel = buf.readFloat();
        boolean basket = buf.readBoolean();
        String text = buf.readUtf(96);
        com.yourname.radaraddon.ew.EwPodSnap ew = com.yourname.radaraddon.ew.EwPodSnap.read(buf);
        return new AirborneFcrDataPacket(pos, powered, ht, paired, eo, eoWso, lock, cue, gpsShip, hasGps, gps,
                targets, cues, pylons, arms, sel, dAlt, dHdg, pLo, pHi, tRel, basket, text, ew);
    }

    public static void handle(AirborneFcrDataPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("airborneFcrData", AirborneFcrDataPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
