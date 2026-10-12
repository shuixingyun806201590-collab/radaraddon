package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 退出坐标指示器 RTS。玩家身体从未离开，服务端只清标记，不 teleport。
 */
public class ExitDesignatorRtsPacket {

    public final double returnX, returnY, returnZ;
    public final float returnYaw, returnPitch;

    public ExitDesignatorRtsPacket(double returnX, double returnY, double returnZ,
                                    float returnYaw, float returnPitch) {
        this.returnX = returnX;
        this.returnY = returnY;
        this.returnZ = returnZ;
        this.returnYaw = returnYaw;
        this.returnPitch = returnPitch;
    }

    public static void encode(ExitDesignatorRtsPacket pkt, FriendlyByteBuf buf) {
        buf.writeDouble(pkt.returnX);
        buf.writeDouble(pkt.returnY);
        buf.writeDouble(pkt.returnZ);
        buf.writeFloat(pkt.returnYaw);
        buf.writeFloat(pkt.returnPitch);
    }

    public static ExitDesignatorRtsPacket decode(FriendlyByteBuf buf) {
        return new ExitDesignatorRtsPacket(
                buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readFloat(), buf.readFloat()
        );
    }

    public static void handle(ExitDesignatorRtsPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var player = ctx.get().getSender();
            if (player == null) return;
            player.getPersistentData().putBoolean("designator_rts_mode", false);
            player.getPersistentData().remove("designator_rts_pos");
            player.getPersistentData().remove("rts_cam_x");
            player.getPersistentData().remove("rts_cam_y");
            player.getPersistentData().remove("rts_cam_z");
            // 不 teleport：身体一直在船上
            player.setYRot(pkt.returnYaw);
            player.setXRot(pkt.returnPitch);
        });
        ctx.get().setPacketHandled(true);
    }
}
