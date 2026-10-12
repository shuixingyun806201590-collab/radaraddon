package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 服务端 → 客户端：现代炮镜激光测距。 */
public class ModernCannonScopeRangePacket {

    public final BlockPos mountPos;
    public final int range;
    public final double x;
    public final double y;
    public final double z;
    public final boolean hit;

    public ModernCannonScopeRangePacket(BlockPos mountPos, int range, double x, double y, double z, boolean hit) {
        this.mountPos = mountPos;
        this.range = range;
        this.x = x;
        this.y = y;
        this.z = z;
        this.hit = hit;
    }

    public static void encode(ModernCannonScopeRangePacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.mountPos);
        buf.writeVarInt(pkt.range);
        buf.writeDouble(pkt.x);
        buf.writeDouble(pkt.y);
        buf.writeDouble(pkt.z);
        buf.writeBoolean(pkt.hit);
    }

    public static ModernCannonScopeRangePacket decode(FriendlyByteBuf buf) {
        return new ModernCannonScopeRangePacket(
                buf.readBlockPos(), buf.readVarInt(),
                buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readBoolean());
    }

    public static void handle(ModernCannonScopeRangePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("modernCannonScopeRange", ModernCannonScopeRangePacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
