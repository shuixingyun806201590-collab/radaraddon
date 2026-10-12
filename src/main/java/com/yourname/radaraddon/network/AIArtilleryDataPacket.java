package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class AIArtilleryDataPacket {
    public final BlockPos pos;
    public final int detectRange, cooldownTicks, barrageDuration, shellInterval, lockTimeTicks, dropHeight, targetMode;
    public final double spread;
    public final String shellEntityId, shellNbt;
    public final int state, cooldownTimer, barrageTimer, lockTimer;

    public AIArtilleryDataPacket(BlockPos pos, int detectRange, int cooldownTicks, int barrageDuration,
                                  int shellInterval, int lockTimeTicks, int dropHeight, double spread, String shellEntityId, String shellNbt,
                                  int targetMode, int state, int cooldownTimer, int barrageTimer, int lockTimer) {
        this.pos = pos; this.detectRange = detectRange; this.cooldownTicks = cooldownTicks;
        this.barrageDuration = barrageDuration; this.shellInterval = shellInterval; this.lockTimeTicks = lockTimeTicks;
        this.dropHeight = dropHeight; this.spread = spread;
        this.shellEntityId = shellEntityId; this.shellNbt = shellNbt; this.targetMode = targetMode;
        this.state = state; this.cooldownTimer = cooldownTimer; this.barrageTimer = barrageTimer; this.lockTimer = lockTimer;
    }

    public static void encode(AIArtilleryDataPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos); buf.writeInt(pkt.detectRange); buf.writeInt(pkt.cooldownTicks);
        buf.writeInt(pkt.barrageDuration); buf.writeInt(pkt.shellInterval); buf.writeInt(pkt.lockTimeTicks);
        buf.writeInt(pkt.dropHeight); buf.writeDouble(pkt.spread);
        buf.writeUtf(pkt.shellEntityId, 100); buf.writeUtf(pkt.shellNbt, 500); buf.writeInt(pkt.targetMode);
        buf.writeInt(pkt.state); buf.writeInt(pkt.cooldownTimer); buf.writeInt(pkt.barrageTimer); buf.writeInt(pkt.lockTimer);
    }

    public static AIArtilleryDataPacket decode(FriendlyByteBuf buf) {
        return new AIArtilleryDataPacket(buf.readBlockPos(), buf.readInt(), buf.readInt(), buf.readInt(),
                buf.readInt(), buf.readInt(), buf.readInt(), buf.readDouble(), buf.readUtf(100), buf.readUtf(500), buf.readInt(),
                buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt());
    }

    public static void handle(AIArtilleryDataPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("aiArtilleryData", AIArtilleryDataPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
