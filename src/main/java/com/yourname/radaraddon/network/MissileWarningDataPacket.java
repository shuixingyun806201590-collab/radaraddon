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

public class MissileWarningDataPacket {
    public final BlockPos pos;
    public final Vec3 radarWorldPos;
    public final List<MissileWarningTrack> tracks;
    public final int radius;
    public final int apsMode;
    public final int readyRounds;
    public final int readyCells;
    public final boolean powered;

    public MissileWarningDataPacket(BlockPos pos, Vec3 radarWorldPos,
                                    List<MissileWarningTrack> tracks, int radius,
                                    int apsMode, int readyRounds, int readyCells, boolean powered) {
        this.pos = pos;
        this.radarWorldPos = radarWorldPos;
        this.tracks = tracks != null ? tracks : List.of();
        this.radius = radius;
        this.apsMode = apsMode;
        this.readyRounds = readyRounds;
        this.readyCells = readyCells;
        this.powered = powered;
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
        int count = buf.readVarInt();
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
            list.add(new MissileWarningTrack(id, p, v, dist, type, tti, closing, cpa, eng));
        }
        return new MissileWarningDataPacket(pos, radarWorldPos, list, radius, apsMode, readyRounds, readyCells, powered);
    }

    public static void handle(MissileWarningDataPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("missileWarningData", MissileWarningDataPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
