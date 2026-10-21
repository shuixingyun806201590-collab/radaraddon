package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * C2S（扩展通道，协议 4 起）：选中反辐射挂架时 HUD 轮询导引头（action 0），按 K 锁定/换下一个（action 1）。
 */
public final class ArmSeekerActionPacket {
    public static final int POLL = 0, LOCK = 1;
    public final BlockPos radar;
    public final BlockPos rack;
    public final int action;

    public ArmSeekerActionPacket(BlockPos radar, BlockPos rack, int action) {
        this.radar = radar == null ? BlockPos.ZERO : radar;
        this.rack = rack == null ? BlockPos.ZERO : rack;
        this.action = action;
    }

    public static void encode(ArmSeekerActionPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.radar);
        buf.writeBlockPos(p.rack);
        buf.writeByte(p.action);
    }

    public static ArmSeekerActionPacket decode(FriendlyByteBuf buf) {
        return new ArmSeekerActionPacket(buf.readBlockPos(), buf.readBlockPos(), buf.readUnsignedByte());
    }

    public static void handle(ArmSeekerActionPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sender = ctx.get().getSender();
            if (sender == null) return;
            com.yourname.radaraddon.guidance.ArmPilotLock.poll(sender, pkt.radar, pkt.rack, pkt.action == LOCK);
        });
        ctx.get().setPacketHandled(true);
    }
}
