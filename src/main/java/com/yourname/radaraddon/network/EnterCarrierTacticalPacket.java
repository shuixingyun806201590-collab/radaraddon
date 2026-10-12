package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** S2C：进入航母战术俯视 */
public class EnterCarrierTacticalPacket {

    public final BlockPos carrierPos;
    public final double x, y, z;
    public final float yaw;
    public final int bombStock;
    public final int waveSize;
    public final int strikeSrc;

    public EnterCarrierTacticalPacket(BlockPos carrierPos, double x, double y, double z, float yaw,
                                      int bombStock, int waveSize, int strikeSrc) {
        this.carrierPos = carrierPos;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.bombStock = bombStock;
        this.waveSize = waveSize;
        this.strikeSrc = strikeSrc;
    }

    public static void encode(EnterCarrierTacticalPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.carrierPos);
        buf.writeDouble(pkt.x);
        buf.writeDouble(pkt.y);
        buf.writeDouble(pkt.z);
        buf.writeFloat(pkt.yaw);
        buf.writeVarInt(pkt.bombStock);
        buf.writeVarInt(pkt.waveSize);
        buf.writeVarInt(pkt.strikeSrc);
    }

    public static EnterCarrierTacticalPacket decode(FriendlyByteBuf buf) {
        return new EnterCarrierTacticalPacket(
                buf.readBlockPos(),
                buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readFloat(),
                buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
    }

    public static void handle(EnterCarrierTacticalPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("enterCarrierTactical", EnterCarrierTacticalPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
