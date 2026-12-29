package com.yourname.radaraddon.cannon;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** S2C internal guns. No rack kind, selection index, or shared pylon slot budget. */
public record CannonRadarSnapshot(@Nullable BlockPos radarPos, long shipId, Vec3 center,
                                  List<CannonRadarEntry> cannons) {
    static final int PAGE_SIZE = 256;

    public CannonRadarSnapshot {
        cannons = List.copyOf(cannons);
    }

    CannonRadarSnapshot keyed(BlockPos key) {
        return new CannonRadarSnapshot(key, shipId, center, cannons);
    }

    static void write(CannonRadarSnapshot data, FriendlyByteBuf buf) {
        if (data.cannons.size() > PAGE_SIZE) throw new IllegalArgumentException("Oversized cannon page");
        buf.writeBoolean(data.radarPos != null);
        if (data.radarPos != null) buf.writeBlockPos(data.radarPos);
        buf.writeLong(data.shipId);
        buf.writeDouble(data.center.x);
        buf.writeDouble(data.center.y);
        buf.writeDouble(data.center.z);
        buf.writeVarInt(data.cannons.size());
        for (var gun : data.cannons) gun.write(buf);
    }

    static CannonRadarSnapshot read(FriendlyByteBuf buf) {
        BlockPos radar = buf.readBoolean() ? buf.readBlockPos() : null;
        long id = buf.readLong();
        Vec3 center = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        int count = buf.readVarInt();
        if (count < 0 || count > PAGE_SIZE) throw new IllegalArgumentException("Invalid internal gun count");
        var guns = new ArrayList<CannonRadarEntry>(count);
        for (int i = 0; i < count; i++) guns.add(CannonRadarEntry.read(buf));
        return new CannonRadarSnapshot(radar, id, center, guns);
    }
}
