package com.yourname.radaraddon.network;

import com.yourname.radaraddon.economy.EconomySnapshot;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class RouteBoardSyncPacket {
    public final EconomySnapshot snapshot;

    public RouteBoardSyncPacket(EconomySnapshot snapshot) {
        this.snapshot = snapshot;
    }

    public static void encode(RouteBoardSyncPacket pkt, FriendlyByteBuf buf) {
        pkt.snapshot.write(buf);
    }

    public static RouteBoardSyncPacket decode(FriendlyByteBuf buf) {
        return new RouteBoardSyncPacket(EconomySnapshot.read(buf));
    }

    public static void handle(RouteBoardSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            if (FMLEnvironment.dist == Dist.CLIENT) {
                try {
                    Class.forName("com.yourname.radaraddon.client.GuiPacketClientHooks")
                            .getMethod("routeBoardSync", RouteBoardSyncPacket.class)
                            .invoke(null, pkt);
                } catch (Throwable t) {
                    t.printStackTrace();
                }
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
