package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public class CbrSyncPacket {
    public final BlockPos pos;
    public final boolean powered;
    public final boolean antOk;
    public final String footer;
    public final double ownX, ownZ;
    public final List<CbrSyncTrack> tracks;
    public final List<CbrSyncBattery> batteries;

    public CbrSyncPacket(BlockPos pos, boolean powered, boolean antOk, String footer,
                         Vec3 own, List<CbrSyncTrack> tracks, List<CbrSyncBattery> batteries) {
        this.pos = pos;
        this.powered = powered;
        this.antOk = antOk;
        this.footer = footer == null ? "" : footer;
        this.ownX = own == null ? 0 : own.x;
        this.ownZ = own == null ? 0 : own.z;
        this.tracks = tracks != null ? tracks : List.of();
        this.batteries = batteries != null ? batteries : List.of();
    }

    public static void encode(CbrSyncPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeBoolean(p.powered);
        buf.writeBoolean(p.antOk);
        buf.writeUtf(p.footer, 96);
        buf.writeDouble(p.ownX);
        buf.writeDouble(p.ownZ);
        buf.writeByte(Math.min(16, p.tracks.size()));
        int n = 0;
        for (CbrSyncTrack t : p.tracks) {
            if (n++ >= 16) break;
            buf.writeVarInt(t.id());
            buf.writeFloat(t.x());
            buf.writeFloat(t.y());
            buf.writeFloat(t.z());
            buf.writeFloat(t.ox());
            buf.writeFloat(t.oy());
            buf.writeFloat(t.oz());
            buf.writeLong(t.shipId());
        }
        buf.writeByte(Math.min(8, p.batteries.size()));
        n = 0;
        for (CbrSyncBattery b : p.batteries) {
            if (n++ >= 8) break;
            buf.writeLong(b.shipId());
            buf.writeFloat(b.x());
            buf.writeFloat(b.y());
            buf.writeFloat(b.z());
            buf.writeVarInt(b.rpm());
            buf.writeByte(Math.min(99, b.conf()));
            buf.writeByte(Math.min(16, b.inflight()));
        }
    }

    public static CbrSyncPacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        boolean powered = buf.readBoolean();
        boolean antOk = buf.readBoolean();
        String footer = buf.readUtf(96);
        double ox = buf.readDouble();
        double oz = buf.readDouble();
        int nt = buf.readUnsignedByte();
        List<CbrSyncTrack> tracks = new ArrayList<>();
        for (int i = 0; i < nt; i++) {
            tracks.add(new CbrSyncTrack(buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readLong()));
        }
        int nb = buf.readUnsignedByte();
        List<CbrSyncBattery> batteries = new ArrayList<>();
        for (int i = 0; i < nb; i++) {
            batteries.add(new CbrSyncBattery(buf.readLong(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readVarInt(), buf.readUnsignedByte(), buf.readUnsignedByte()));
        }
        return new CbrSyncPacket(pos, powered, antOk, footer, new Vec3(ox, 0, oz), tracks, batteries);
    }

    public static void handle(CbrSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("cbrSync", CbrSyncPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
