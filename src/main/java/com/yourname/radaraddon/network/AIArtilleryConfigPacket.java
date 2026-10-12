package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.AIArtilleryBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class AIArtilleryConfigPacket {
    public final BlockPos pos;
    public final int detectRange, cooldownTicks, barrageDuration, shellInterval, lockTimeTicks, dropHeight, targetMode;
    public final double spread;
    public final String shellEntityId, shellNbt;

    public AIArtilleryConfigPacket(BlockPos pos, int detectRange, int cooldownTicks, int barrageDuration,
                                    int shellInterval, int lockTimeTicks, int dropHeight, double spread, String shellEntityId, String shellNbt, int targetMode) {
        this.pos = pos; this.detectRange = detectRange; this.cooldownTicks = cooldownTicks;
        this.barrageDuration = barrageDuration; this.shellInterval = shellInterval; this.lockTimeTicks = lockTimeTicks;
        this.dropHeight = dropHeight; this.spread = spread;
        this.shellEntityId = shellEntityId; this.shellNbt = shellNbt; this.targetMode = targetMode;
    }

    public static void encode(AIArtilleryConfigPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos); buf.writeInt(pkt.detectRange); buf.writeInt(pkt.cooldownTicks);
        buf.writeInt(pkt.barrageDuration); buf.writeInt(pkt.shellInterval); buf.writeInt(pkt.lockTimeTicks);
        buf.writeInt(pkt.dropHeight); buf.writeDouble(pkt.spread);
        buf.writeUtf(pkt.shellEntityId, 100); buf.writeUtf(pkt.shellNbt, 500); buf.writeInt(pkt.targetMode);
    }

    public static AIArtilleryConfigPacket decode(FriendlyByteBuf buf) {
        return new AIArtilleryConfigPacket(buf.readBlockPos(), buf.readInt(), buf.readInt(), buf.readInt(),
                buf.readInt(), buf.readInt(), buf.readInt(), buf.readDouble(), buf.readUtf(100), buf.readUtf(500), buf.readInt());
    }

    public static void handle(AIArtilleryConfigPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender(); if (sender == null) return;
            var level = sender.level(); if (level == null || level.isClientSide) return;
            BlockEntity be = level.getBlockEntity(pkt.pos);
            if (be instanceof AIArtilleryBlockEntity artillery) {
                artillery.applyConfig(pkt.detectRange, pkt.cooldownTicks, pkt.barrageDuration, pkt.shellInterval,
                        pkt.lockTimeTicks, pkt.dropHeight, pkt.spread, pkt.shellEntityId, pkt.shellNbt, pkt.targetMode);
                sender.sendSystemMessage(Component.literal("§aAI炮击方块配置已更新"));
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
