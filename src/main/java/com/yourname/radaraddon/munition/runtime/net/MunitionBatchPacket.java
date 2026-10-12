package com.yourname.radaraddon.munition.runtime.net;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

public record MunitionBatchPacket(UUID session, ResourceLocation dimension, long tick,
        List<MunitionSnapshot> snapshots, List<MunitionRemoval> removed) {
    public static final int MAX_BATCH = 128;
    public MunitionBatchPacket {
        snapshots = List.copyOf(snapshots);
        removed = List.copyOf(removed);
        if (snapshots.size() > MAX_BATCH || removed.size() > MAX_BATCH)
            throw new IllegalArgumentException("munition batch exceeds bound");
    }
    public static void encode(MunitionBatchPacket p, FriendlyByteBuf b) {
        b.writeUUID(p.session); b.writeResourceLocation(p.dimension); b.writeLong(p.tick);
        b.writeVarInt(p.snapshots.size());
        for (MunitionSnapshot s : p.snapshots) {
            if(!s.valid())throw new IllegalArgumentException("invalid munition snapshot");
            var definition=com.yourname.radaraddon.munition.runtime.MunitionTypes.CATALOG.requireKind(s.kind());
            b.writeUUID(s.id()); b.writeVarLong(s.generation());
            b.writeUtf(definition.id(),128); b.writeVarInt(definition.profile().version);
            b.writeVarInt(s.entityId()); b.writeBoolean(s.virtual());
            b.writeDouble(s.x()); b.writeDouble(s.y()); b.writeDouble(s.z());
            b.writeFloat(s.vx()); b.writeFloat(s.vy()); b.writeFloat(s.vz());
            b.writeFloat(s.qx()); b.writeFloat(s.qy()); b.writeFloat(s.qz()); b.writeFloat(s.qw());
            b.writeVarInt(s.layout().size());
            for (int code : s.layout()) b.writeByte(code);
            b.writeBoolean(s.powered());
        }
        b.writeVarInt(p.removed.size());
        for (MunitionRemoval r : p.removed) { b.writeUUID(r.id()); b.writeVarLong(r.generation()); }
    }
    public static MunitionBatchPacket decode(FriendlyByteBuf b) {
        UUID session = b.readUUID(); ResourceLocation dimension = b.readResourceLocation(); long tick = b.readLong();
        int count = boundedCount(b);
        List<MunitionSnapshot> snapshots = new ArrayList<>(count);
        for (int i=0; i<count; i++) {
            UUID id=b.readUUID(); long generation=b.readVarLong();
            var definition=com.yourname.radaraddon.munition.runtime.MunitionTypes.CATALOG.byId(b.readUtf(128));
            int profileVersion=b.readVarInt();
            if(definition==null || definition.profile().version!=profileVersion)
                throw new DecoderException("unknown munition type/profile");
            int entityId = b.readVarInt(); boolean virtual = b.readBoolean();
            double x = b.readDouble(), y = b.readDouble(), z = b.readDouble();
            float vx = b.readFloat(), vy = b.readFloat(), vz = b.readFloat();
            float qx = b.readFloat(), qy = b.readFloat(), qz = b.readFloat(), qw = b.readFloat();
            int segments = b.readVarInt();
            if (segments < 0 || segments > 16) throw new DecoderException("ordinance layout");
            java.util.List<Integer> layout = new java.util.ArrayList<>(segments);
            for (int n = 0; n < segments; n++) layout.add(b.readUnsignedByte() & 0xFF);
            MunitionSnapshot s = new MunitionSnapshot(id, generation, definition.kind(),
                    entityId, virtual, x, y, z, vx, vy, vz, qx, qy, qz, qw, layout,b.readBoolean());
            if (!s.valid()) throw new DecoderException("invalid munition snapshot");
            snapshots.add(s);
        }
        int removedCount = boundedCount(b);
        List<MunitionRemoval> removed = new ArrayList<>(removedCount);
        for (int i=0; i<removedCount; i++) {
            UUID id = b.readUUID(); long generation = b.readVarLong();
            if (generation <= 0) throw new DecoderException("invalid munition generation");
            removed.add(new MunitionRemoval(id, generation));
        }
        return new MunitionBatchPacket(session, dimension, tick, snapshots, removed);
    }
    private static int boundedCount(FriendlyByteBuf b) {
        int n = b.readVarInt();
        if (n < 0 || n > MAX_BATCH) throw new DecoderException("invalid munition batch count");
        return n;
    }
    public static void handle(MunitionBatchPacket p, Supplier<NetworkEvent.Context> context) {
        NetworkEvent.Context ctx = context.get();
        ctx.enqueueWork(() -> MunitionClientBridge.accept(p));
        ctx.setPacketHandled(true);
    }
}
