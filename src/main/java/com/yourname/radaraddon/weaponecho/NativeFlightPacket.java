package com.yourname.radaraddon.weaponecho;

import com.yourname.radaraddon.munition.runtime.net.MunitionClientBridge;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Positions sampled together at level tick END, including the tick even when Forge batches deliveries. */
public record NativeFlightPacket(ResourceLocation dimension, long tick, List<NativeFlightSample> rows) {
    public NativeFlightPacket {
        if (dimension == null || tick < 0 || rows.isEmpty() || rows.size() > WeaponEchoPolicy.MAX_BATCH)
            throw new IllegalArgumentException("invalid native flight batch");
        rows = List.copyOf(rows);
    }

    public static void encode(NativeFlightPacket packet, FriendlyByteBuf buf) {
        buf.writeResourceLocation(packet.dimension);
        buf.writeLong(packet.tick);
        buf.writeVarInt(packet.rows.size());
        for (var row : packet.rows) {
            buf.writeVarInt(row.entityId()); buf.writeUUID(row.uuid());
            buf.writeDouble(row.x()); buf.writeDouble(row.y()); buf.writeDouble(row.z());
            buf.writeFloat(row.vx()); buf.writeFloat(row.vy()); buf.writeFloat(row.vz());
        }
    }

    public static NativeFlightPacket decode(FriendlyByteBuf buf) {
        var dimension = buf.readResourceLocation();
        long tick = buf.readLong();
        int size = buf.readVarInt();
        if (tick < 0 || size <= 0 || size > WeaponEchoPolicy.MAX_BATCH)
            throw new DecoderException("invalid native flight count or tick");
        var rows = new ArrayList<NativeFlightSample>(size);
        for (int i = 0; i < size; i++) {
            var row = new NativeFlightSample(buf.readVarInt(), buf.readUUID(), buf.readDouble(),
                    buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(), buf.readFloat());
            if (!row.valid()) throw new DecoderException("invalid native flight coordinates");
            rows.add(row);
        }
        return new NativeFlightPacket(dimension, tick, rows);
    }

    public static void handle(NativeFlightPacket packet, Supplier<NetworkEvent.Context> context) {
        var ctx = context.get();
        ctx.enqueueWork(() -> MunitionClientBridge.acceptNativeFlight(packet));
        ctx.setPacketHandled(true);
    }
}
