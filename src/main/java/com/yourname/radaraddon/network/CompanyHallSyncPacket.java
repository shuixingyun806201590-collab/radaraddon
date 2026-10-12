package com.yourname.radaraddon.network;

import com.yourname.radaraddon.company.CompanySnapshot;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class CompanyHallSyncPacket {
    public final CompanySnapshot snapshot;

    public CompanyHallSyncPacket(CompanySnapshot snapshot) {
        this.snapshot = snapshot;
    }

    public static void encode(CompanyHallSyncPacket pkt, FriendlyByteBuf buf) {
        pkt.snapshot.write(buf);
    }

    public static CompanyHallSyncPacket decode(FriendlyByteBuf buf) {
        return new CompanyHallSyncPacket(CompanySnapshot.read(buf));
    }

    public static void handle(CompanyHallSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            if (FMLEnvironment.dist == Dist.CLIENT) {
                try {
                    Class.forName("com.yourname.radaraddon.client.GuiPacketClientHooks")
                            .getMethod("companyHallSync", CompanyHallSyncPacket.class)
                            .invoke(null, pkt);
                } catch (Throwable t) {
                    t.printStackTrace();
                }
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
