package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * GPS 世界图态势：IFF 友军舰 ID + 本舰弹药实时点。
 */
public final class WorldMapSaPacket {

    public static final byte TYPE_MSL = 0;
    public static final byte TYPE_CM = 1;
    public static final byte TYPE_AAM = 2;
    public static final byte TYPE_PGM = 3;
    public static final byte TYPE_TBM = 4;
    public static final byte TYPE_TORP = 5;
    public static final byte TYPE_APS = 6;

    public final long[] friends;
    public final List<WorldMapSaMun> muns;

    public WorldMapSaPacket(long[] friends, List<WorldMapSaMun> muns) {
        this.friends = friends != null ? friends : new long[0];
        this.muns = muns != null ? muns : List.of();
    }

    public static void encode(WorldMapSaPacket p, FriendlyByteBuf buf) {
        buf.writeVarInt(p.friends.length);
        for (long id : p.friends) buf.writeLong(id);
        buf.writeVarInt(p.muns.size());
        for (WorldMapSaMun m : p.muns) {
            buf.writeUUID(m.id());
            buf.writeFloat(m.x());
            buf.writeFloat(m.y());
            buf.writeFloat(m.z());
            buf.writeFloat(m.vx());
            buf.writeFloat(m.vz());
            buf.writeByte(m.type());
        }
    }

    public static WorldMapSaPacket decode(FriendlyByteBuf buf) {
        int nf = Math.min(48, buf.readVarInt());
        long[] friends = new long[nf];
        for (int i = 0; i < nf; i++) friends[i] = buf.readLong();
        int nm = Math.min(32, buf.readVarInt());
        List<WorldMapSaMun> muns = new ArrayList<>(nm);
        for (int i = 0; i < nm; i++) {
            muns.add(new WorldMapSaMun(buf.readUUID(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readFloat(), buf.readFloat(), buf.readByte()));
        }
        return new WorldMapSaPacket(friends, muns);
    }

    public static void handle(WorldMapSaPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("worldMapSa", WorldMapSaPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }

    public static String typeLabel(byte t) {
        return switch (t) {
            case TYPE_CM -> "CM";
            case TYPE_AAM -> "AAM";
            case TYPE_PGM -> "PGM";
            case TYPE_TBM -> "TBM";
            case TYPE_TORP -> "TORP";
            case TYPE_APS -> "APS";
            default -> "MSL";
        };
    }
}
