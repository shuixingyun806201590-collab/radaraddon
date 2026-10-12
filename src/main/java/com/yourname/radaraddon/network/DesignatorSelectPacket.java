package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.CoordinateDesignatorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class DesignatorSelectPacket {
    public final BlockPos pos;
    public final long shipId;

    public DesignatorSelectPacket(BlockPos pos, long shipId) {
        this.pos = pos;
        this.shipId = shipId;
    }

    public static void encode(DesignatorSelectPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeLong(pkt.shipId);
    }

    public static DesignatorSelectPacket decode(FriendlyByteBuf buf) {
        return new DesignatorSelectPacket(buf.readBlockPos(), buf.readLong());
    }

    public static void handle(DesignatorSelectPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null) return;
            var level = sender.level();
            if (level == null || level.isClientSide) return;
            if (!NetworkGuards.requireNearBlock(sender, pkt.pos, NetworkGuards.DEFAULT_BLOCK_RANGE)) return;
            BlockEntity be = level.getBlockEntity(pkt.pos);
            if (be instanceof CoordinateDesignatorBlockEntity designator) {
                if (pkt.shipId == 0) {
                    designator.clearDesignation();
                    sender.sendSystemMessage(Component.literal("坐标定位器：已清除装定"));
                } else {
                    designator.designate(pkt.shipId);
                    sender.sendSystemMessage(Component.literal("坐标定位器：已装定目标 #" + pkt.shipId));
                }
            }
        });
        ctx.get().setPacketHandled(true);
    }
}