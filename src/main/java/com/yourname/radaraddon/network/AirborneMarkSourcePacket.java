package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class AirborneMarkSourcePacket {
    public final BlockPos pos;

    public AirborneMarkSourcePacket(BlockPos pos) {
        this.pos = pos;
    }

    public static void encode(AirborneMarkSourcePacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
    }

    public static AirborneMarkSourcePacket decode(FriendlyByteBuf buf) {
        return new AirborneMarkSourcePacket(buf.readBlockPos());
    }

    public static void handle(AirborneMarkSourcePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null) return;
            var level = sender.level();
            if (level == null || level.isClientSide) return;
            if (!NetworkGuards.requireNearBlock(sender, pkt.pos, NetworkGuards.DEFAULT_BLOCK_RANGE)) return;
            BlockEntity be = level.getBlockEntity(pkt.pos);
            if (be instanceof AirborneRadarBlockEntity radar) {
                radar.markRadarSource((net.minecraft.server.level.ServerLevel) level);
                sender.sendSystemMessage(Component.literal("§c反辐射锁定已启动"));
            } else if (be instanceof com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity fcr
                    && level instanceof net.minecraft.server.level.ServerLevel sl) {
                boolean ok = fcr.markSelectedArmOnPilot(sl);
                sender.sendSystemMessage(Component.literal(ok ? "§cARM 源已标给驾驶员雷达" : "§c无可用辐射源"));
            }
        });
        ctx.get().setPacketHandled(true);
    }
}