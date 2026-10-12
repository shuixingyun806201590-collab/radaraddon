package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** S2C：服务端 PhysTPS 覆盖层（专用服官方 VS HUD 读的是客户端管线，会显示 false）。 */
public class PhysTpsHudPacket {

    private static final String CLIENT_HOOKS = "com.yourname.radaraddon.client.PhysDiagClientHooks";

    public final double tps;
    public final boolean running;
    public final int voxels;
    public final boolean hooked;
    public final boolean show;

    public PhysTpsHudPacket(double tps, boolean running, int voxels, boolean hooked, boolean show) {
        this.tps = tps;
        this.running = running;
        this.voxels = voxels;
        this.hooked = hooked;
        this.show = show;
    }

    public static void encode(PhysTpsHudPacket pkt, FriendlyByteBuf buf) {
        buf.writeDouble(pkt.tps);
        buf.writeBoolean(pkt.running);
        buf.writeVarInt(pkt.voxels);
        buf.writeBoolean(pkt.hooked);
        buf.writeBoolean(pkt.show);
    }

    public static PhysTpsHudPacket decode(FriendlyByteBuf buf) {
        return new PhysTpsHudPacket(buf.readDouble(), buf.readBoolean(), buf.readVarInt(),
                buf.readBoolean(), buf.readBoolean());
    }

    public static void handle(PhysTpsHudPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            if (FMLEnvironment.dist != Dist.CLIENT) return;
            try {
                Class.forName(CLIENT_HOOKS)
                        .getMethod("physHud", PhysTpsHudPacket.class)
                        .invoke(null, pkt);
            } catch (Throwable ignored) {}
        });
        ctx.get().setPacketHandled(true);
    }
}
