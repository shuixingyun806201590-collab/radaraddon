package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.MissileWarningBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import com.yourname.radaraddon.block.entity.MissileWarningTrack;
import com.yourname.radaraddon.aps.EcsSensorState;
import com.yourname.radaraddon.aps.EcsRadarMemory;
import com.yourname.radaraddon.aps.EcsWeaponStock;
import com.yourname.radaraddon.aps.ApsMode;

public class MissileWarningDataPacket {
    /** Effective radar range carried for the display; longer antennas are clamped on encode, never rejected. */
    public static final float MAX_RANGE = 3000f;
    public final BlockPos pos;
    public final Vec3 radarWorldPos;
    public final List<MissileWarningTrack> tracks;
    public final int radius;
    public final int apsMode;
    public final int readyRounds;
    public final int readyCells;
    public final boolean powered;
    public final EcsSensorState sensorState;
    public final BlockPos antenna;
    public final String callsign;
    public final Vec3 antennaOrigin;
    public final float effectiveRange, heading;
    public final List<EcsWeaponStock> weapons;

    public MissileWarningDataPacket(BlockPos pos, Vec3 radarWorldPos,
                                    List<MissileWarningTrack> tracks, int radius,
                                    int apsMode, int readyRounds, int readyCells, boolean powered) {
        this(pos, radarWorldPos, tracks, radius, apsMode, readyRounds, readyCells, powered,
                EcsSensorState.UNBOUND, null, "", radarWorldPos, 0, 0);
    }

    public MissileWarningDataPacket(BlockPos pos, Vec3 radarWorldPos, List<MissileWarningTrack> tracks, int radius,
                                    int apsMode, int readyRounds, int readyCells, boolean powered,
                                    EcsSensorState state, BlockPos antenna, String callsign, Vec3 antennaOrigin,
                                    float effectiveRange, float heading) {
        this(pos, radarWorldPos, tracks, radius, apsMode, readyRounds, readyCells, powered,
                state, antenna, callsign, antennaOrigin, effectiveRange, heading, List.of());
    }

    public MissileWarningDataPacket(BlockPos pos, Vec3 radarWorldPos, List<MissileWarningTrack> tracks, int radius,
                                    int apsMode, int readyRounds, int readyCells, boolean powered,
                                    EcsSensorState state, BlockPos antenna, String callsign, Vec3 antennaOrigin,
                                    float effectiveRange, float heading, List<EcsWeaponStock> weapons) {
        if (weapons.size() > EcsWeaponStock.MAX_TYPES) throw new IllegalArgumentException("ECS ammunition count");
        this.weapons = List.copyOf(weapons);
        this.pos = pos;
        this.radarWorldPos = radarWorldPos;
        this.tracks = tracks == null ? List.of() : List.copyOf(tracks.subList(0, Math.min(EcsRadarMemory.CAP, tracks.size())));
        this.radius = radius;
        this.apsMode = apsMode;
        this.readyRounds = readyRounds;
        this.readyCells = readyCells;
        this.powered = powered;
        this.sensorState = state;
        this.antenna = antenna;
        this.callsign = callsign;
        this.antennaOrigin = antennaOrigin;
        this.effectiveRange = effectiveRange;
        this.heading = heading;
    }

    public static void encode(MissileWarningDataPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeDouble(pkt.radarWorldPos.x);
        buf.writeDouble(pkt.radarWorldPos.y);
        buf.writeDouble(pkt.radarWorldPos.z);
        buf.writeInt(pkt.radius);
        buf.writeByte(pkt.apsMode);
        buf.writeVarInt(pkt.readyRounds);
        buf.writeVarInt(pkt.readyCells);
        buf.writeBoolean(pkt.powered);
        buf.writeByte(pkt.sensorState.ordinal());
        buf.writeBoolean(pkt.antenna != null);
        if (pkt.antenna != null) buf.writeBlockPos(pkt.antenna);
        buf.writeUtf(pkt.callsign, 8);
        buf.writeDouble(pkt.antennaOrigin.x);
        buf.writeDouble(pkt.antennaOrigin.y);
        buf.writeDouble(pkt.antennaOrigin.z);
        // never send what decode rejects: an L-band antenna reaches 5500 (K1); the display caps at MAX_RANGE
        buf.writeFloat(Math.max(0f, Math.min(MAX_RANGE, pkt.effectiveRange)));
        buf.writeFloat(pkt.heading);
        buf.writeVarInt(pkt.tracks.size());
        for (var t : pkt.tracks) {
            buf.writeUUID(t.id());
            buf.writeDouble(t.pos().x);
            buf.writeDouble(t.pos().y);
            buf.writeDouble(t.pos().z);
            buf.writeDouble(t.vel().x);
            buf.writeDouble(t.vel().y);
            buf.writeDouble(t.vel().z);
            buf.writeDouble(t.distance());
            buf.writeUtf(t.type(), 24);
            buf.writeFloat((float) t.ttiSec());
            buf.writeBoolean(t.closing());
            buf.writeFloat(t.cpaM());
            buf.writeByte(t.engStatus());
            buf.writeVarInt(t.ageTicks());
        }
        buf.writeVarInt(pkt.weapons.size());
        for (var w : pkt.weapons) {
            buf.writeUtf(w.itemId(), 128);
            buf.writeUtf(w.translationKey(), 256);
            buf.writeVarInt(w.loaded());
            buf.writeVarInt(w.ready());
        }
    }

    public static MissileWarningDataPacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        Vec3 radarWorldPos = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        int radius = buf.readInt();
        int apsMode = buf.readByte();
        int readyRounds = buf.readVarInt();
        int readyCells = buf.readVarInt();
        boolean powered = buf.readBoolean();
        EcsSensorState state = EcsSensorState.decode(buf.readUnsignedByte());
        BlockPos antenna = buf.readBoolean() ? buf.readBlockPos() : null;
        String callsign = buf.readUtf(8);
        Vec3 origin = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        float range = buf.readFloat(), heading = buf.readFloat();
        if (!EcsRadarMemory.finite(radarWorldPos) || !EcsRadarMemory.finite(origin)
                || !Float.isFinite(range) || range < 0 || range > MAX_RANGE || !Float.isFinite(heading)
                || radius < 500 || radius > 3000 || readyRounds < 0 || readyCells < 0
                // ECS-2 appended ApsMode.MANUAL = 3; the old "> 2" check dropped the client on the 手动 key (11-04)
                || (apsMode & ~0x47) != 0 || (apsMode & 7) > ApsMode.values().length - 1)
            throw new IllegalArgumentException("Invalid ECS frame");
        int count = buf.readVarInt();
        if (count < 0 || count > EcsRadarMemory.CAP) throw new IllegalArgumentException("ECS track count");
        List<MissileWarningTrack> list = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            UUID id = buf.readUUID();
            Vec3 p = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            Vec3 v = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            double dist = buf.readDouble();
            String type = buf.readUtf(24);
            float tti = buf.readFloat();
            boolean closing = buf.readBoolean();
            float cpa = buf.readFloat();
            byte eng = buf.readByte();
            int age = buf.readVarInt();
            if (!EcsRadarMemory.finite(p) || !EcsRadarMemory.finite(v) || !Double.isFinite(dist) || dist < 0
                    || !Float.isFinite(tti) || !Float.isFinite(cpa) || cpa < 0 || eng < 0 || eng > 4
                    || age < 0 || age > EcsRadarMemory.DISPLAY_AGE)
                throw new IllegalArgumentException("Invalid ECS track");
            list.add(new MissileWarningTrack(id, p, v, dist, type, tti, closing, cpa, eng, age));
        }
        int types = buf.readVarInt();
        if (types < 0 || types > EcsWeaponStock.MAX_TYPES) throw new IllegalArgumentException("ECS ammunition count");
        List<EcsWeaponStock> weapons = new ArrayList<>();
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (int i = 0; i < types; i++) {
            var w = new EcsWeaponStock(buf.readUtf(128), buf.readUtf(256), buf.readVarInt(), buf.readVarInt());
            if (!ids.add(w.itemId())) throw new IllegalArgumentException("Duplicate ECS ammunition");
            weapons.add(w);
        }
        return new MissileWarningDataPacket(pos, radarWorldPos, list, radius, apsMode, readyRounds, readyCells, powered,
                state, antenna, callsign, origin, range, heading, weapons);
    }

    public static void handle(MissileWarningDataPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("missileWarningData", MissileWarningDataPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
