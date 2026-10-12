package com.yourname.radaraddon.network;

import com.yourname.radaraddon.carrier.CarrierRtsSupport;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** C2S：退出航母战术俯视并传送回甲板（坐标以服务端存档为准） */
public class ExitCarrierTacticalPacket {

    public final double returnX, returnY, returnZ;
    public final float returnYaw, returnPitch;

    public ExitCarrierTacticalPacket(double returnX, double returnY, double returnZ,
                                     float returnYaw, float returnPitch) {
        this.returnX = returnX;
        this.returnY = returnY;
        this.returnZ = returnZ;
        this.returnYaw = returnYaw;
        this.returnPitch = returnPitch;
    }

    public static void encode(ExitCarrierTacticalPacket pkt, FriendlyByteBuf buf) {
        buf.writeDouble(pkt.returnX);
        buf.writeDouble(pkt.returnY);
        buf.writeDouble(pkt.returnZ);
        buf.writeFloat(pkt.returnYaw);
        buf.writeFloat(pkt.returnPitch);
    }

    public static ExitCarrierTacticalPacket decode(FriendlyByteBuf buf) {
        return new ExitCarrierTacticalPacket(
                buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readFloat(), buf.readFloat());
    }

    public static void handle(ExitCarrierTacticalPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) return;
            // 忽略客户端传来的返回坐标，统一用进入时服务端记下的点
            CarrierRtsSupport.endSession(player);
        });
        ctx.get().setPacketHandled(true);
    }
}
