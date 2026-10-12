package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.EngineTelegraphBlockEntity;
import com.yourname.radaraddon.ship.EngineOrder;
import com.yourname.radaraddon.vs2.ShipBlockAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** C2S：对着车钟模型拖动换挡。 */
public class SetEngineTelegraphOrderPacket {

    public final BlockPos pos;
    public final int orderIndex;

    public SetEngineTelegraphOrderPacket(BlockPos pos, int orderIndex) {
        this.pos = pos;
        this.orderIndex = orderIndex;
    }

    public static void encode(SetEngineTelegraphOrderPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeVarInt(p.orderIndex);
    }

    public static SetEngineTelegraphOrderPacket decode(FriendlyByteBuf buf) {
        return new SetEngineTelegraphOrderPacket(buf.readBlockPos(), buf.readVarInt());
    }

    public static void handle(SetEngineTelegraphOrderPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) return;
            if (!ShipBlockAccess.isPlayerNear(player, player.serverLevel(), p.pos, 12.0)) return;
            BlockEntity be = player.serverLevel().getBlockEntity(p.pos);
            if (!(be instanceof EngineTelegraphBlockEntity telegraph)) return;
            EngineOrder order = EngineOrder.byIndex(p.orderIndex);
            telegraph.setOrder(order);
            telegraph.notifyPlayer(player);
        });
        ctx.get().setPacketHandled(true);
    }
}
