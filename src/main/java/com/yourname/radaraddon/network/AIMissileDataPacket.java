package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class AIMissileDataPacket {
    public final BlockPos pos;
    public final int mode;
    public final boolean dumbMode;
    public final int status;        // 0=就绪 2=锁定中 4=冷却中
    public final int cooldownTicks; // 剩余冷却 tick

    public AIMissileDataPacket(BlockPos pos, int mode, boolean dumbMode, int status, int cooldownTicks) {
        this.pos = pos;
        this.mode = mode;
        this.dumbMode = dumbMode;
        this.status = status;
        this.cooldownTicks = cooldownTicks;
    }

    public static void encode(AIMissileDataPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeInt(pkt.mode);
        buf.writeBoolean(pkt.dumbMode);
        buf.writeInt(pkt.status);
        buf.writeInt(pkt.cooldownTicks);
    }

    public static AIMissileDataPacket decode(FriendlyByteBuf buf) {
        return new AIMissileDataPacket(buf.readBlockPos(), buf.readInt(), buf.readBoolean(), buf.readInt(), buf.readInt());
    }

    public static void handle(AIMissileDataPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("aiMissileData", AIMissileDataPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}