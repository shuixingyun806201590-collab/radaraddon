package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.AircraftBayBlockEntity;
import com.yourname.radaraddon.blueprint.BlueprintIO;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public class AircraftBaySyncPacket {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final String CLIENT_HOOKS = "com.yourname.radaraddon.client.AircraftBayClientHooks";

    public final BlockPos pos;
    public final boolean spaceClear;
    public final boolean shipNearby;
    public final int selectedSlot;
    public final CompoundTag[] metas;
    public final List<BlueprintIO.NearbyShip> nearby;

    public AircraftBaySyncPacket(BlockPos pos, boolean spaceClear, boolean shipNearby,
                                 int selectedSlot, CompoundTag[] metas,
                                 List<BlueprintIO.NearbyShip> nearby) {
        this.pos = pos;
        this.spaceClear = spaceClear;
        this.shipNearby = shipNearby;
        this.selectedSlot = selectedSlot;
        this.metas = metas != null ? metas : new CompoundTag[AircraftBayBlockEntity.SLOTS];
        this.nearby = nearby != null ? nearby : List.of();
    }

    public static void encode(AircraftBaySyncPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeBoolean(pkt.spaceClear);
        buf.writeBoolean(pkt.shipNearby);
        buf.writeVarInt(pkt.selectedSlot);
        buf.writeVarInt(AircraftBayBlockEntity.SLOTS);
        for (int i = 0; i < AircraftBayBlockEntity.SLOTS; i++) {
            CompoundTag t = i < pkt.metas.length && pkt.metas[i] != null ? pkt.metas[i] : new CompoundTag();
            buf.writeNbt(t);
        }
        buf.writeVarInt(pkt.nearby.size());
        for (BlueprintIO.NearbyShip n : pkt.nearby) {
            buf.writeLong(n.id());
            buf.writeUtf(n.name() == null ? "" : n.name(), 64);
            buf.writeFloat((float) n.dist());
        }
    }

    public static AircraftBaySyncPacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        boolean clear = buf.readBoolean();
        boolean ship = buf.readBoolean();
        int sel = buf.readVarInt();
        int n = buf.readVarInt();
        CompoundTag[] metas = new CompoundTag[AircraftBayBlockEntity.SLOTS];
        for (int i = 0; i < n && i < AircraftBayBlockEntity.SLOTS; i++) {
            metas[i] = buf.readNbt();
        }
        int nearCount = buf.readVarInt();
        List<BlueprintIO.NearbyShip> nearby = new ArrayList<>();
        for (int i = 0; i < nearCount; i++) {
            nearby.add(new BlueprintIO.NearbyShip(buf.readLong(), buf.readUtf(64), buf.readFloat()));
        }
        return new AircraftBaySyncPacket(pos, clear, ship, sel, metas, nearby);
    }

    public static void handle(AircraftBaySyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            if (FMLEnvironment.dist != Dist.CLIENT) return;
            try {
                Class.forName(CLIENT_HOOKS)
                        .getMethod("sync", AircraftBaySyncPacket.class)
                        .invoke(null, pkt);
            } catch (Throwable t) {
                LOGGER.error("[RadarAddon] AircraftBaySync client hook failed", t);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
