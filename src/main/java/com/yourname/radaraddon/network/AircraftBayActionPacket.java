package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.AircraftBayBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class AircraftBayActionPacket {

    public enum Action { SELECT, STORE, DEPLOY, DELETE, SHOW_VOLUME, PROTECT_NEARBY }

    private final BlockPos pos;
    private final Action action;
    private final int slot;
    private final String query;

    public AircraftBayActionPacket(BlockPos pos, Action action, int slot) {
        this(pos, action, slot, "");
    }

    public AircraftBayActionPacket(BlockPos pos, Action action, int slot, String query) {
        this.pos = pos;
        this.action = action;
        this.slot = slot;
        this.query = query == null ? "" : query;
    }

    public static void encode(AircraftBayActionPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeEnum(pkt.action);
        buf.writeVarInt(pkt.slot);
        buf.writeUtf(pkt.query, 64);
    }

    public static AircraftBayActionPacket decode(FriendlyByteBuf buf) {
        return new AircraftBayActionPacket(buf.readBlockPos(), buf.readEnum(Action.class),
                buf.readVarInt(), buf.readUtf(64));
    }

    public static void handle(AircraftBayActionPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) return;
            BlockEntity be = player.serverLevel().getBlockEntity(pkt.pos);
            if (!(be instanceof AircraftBayBlockEntity bay)) return;
            if (!bay.isPlayerInRange(player)) return;

            switch (pkt.action) {
                case SELECT -> {
                    if (pkt.slot >= 0 && pkt.slot < AircraftBayBlockEntity.SLOTS) {
                        bay.selectedSlot = pkt.slot;
                        bay.setChanged();
                        bay.syncTo(player);
                    }
                }
                case STORE -> bay.storeAircraft(player, pkt.slot, pkt.query);
                case DEPLOY -> bay.deployAircraft(player, pkt.slot);
                case DELETE -> bay.deleteBlueprint(player, pkt.slot);
                case SHOW_VOLUME -> bay.showVolume(player);
                case PROTECT_NEARBY -> bay.protectNearbyShips(player);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
