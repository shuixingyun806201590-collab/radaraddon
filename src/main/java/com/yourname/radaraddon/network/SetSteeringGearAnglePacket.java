package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.SteeringGearBlockEntity;
import com.yourname.radaraddon.vs2.ShipBlockAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** C2S：对着舵轮模型推拉设定舵角步进 -7..+7。 */
public class SetSteeringGearAnglePacket {

    public final BlockPos pos;
    public final int angleStep;

    public SetSteeringGearAnglePacket(BlockPos pos, int angleStep) {
        this.pos = pos;
        this.angleStep = angleStep;
    }

    public static void encode(SetSteeringGearAnglePacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeVarInt(p.angleStep);
    }

    public static SetSteeringGearAnglePacket decode(FriendlyByteBuf buf) {
        return new SetSteeringGearAnglePacket(buf.readBlockPos(), buf.readVarInt());
    }

    public static void handle(SetSteeringGearAnglePacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) return;
            if (!ShipBlockAccess.isPlayerNear(player, player.serverLevel(), p.pos, 12.0)) return;
            BlockEntity be = player.serverLevel().getBlockEntity(p.pos);
            if (!(be instanceof SteeringGearBlockEntity gear)) return;
            gear.setAngleStep(p.angleStep);
            gear.notifyPlayer(player);
        });
        ctx.get().setPacketHandled(true);
    }
}
