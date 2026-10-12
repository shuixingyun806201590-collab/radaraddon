package com.yourname.radaraddon.network;

import com.yourname.radaraddon.company.tech.TechSnapshot;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.function.Supplier;

/** S2C：大厅科技树 / 产线快照。 */
public class TechSyncPacket {

    public final TechSnapshot snapshot;

    public TechSyncPacket(TechSnapshot snapshot) {
        this.snapshot = snapshot == null ? new TechSnapshot() : snapshot;
    }

    public static void encode(TechSyncPacket pkt, FriendlyByteBuf buf) {
        pkt.snapshot.write(buf);
    }

    public static TechSyncPacket decode(FriendlyByteBuf buf) {
        return new TechSyncPacket(TechSnapshot.read(buf));
    }

    public static void handle(TechSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            if (FMLEnvironment.dist == Dist.CLIENT) {
                try {
                    Class.forName("com.yourname.radaraddon.client.GuiPacketClientHooks")
                            .getMethod("techSync", TechSyncPacket.class)
                            .invoke(null, pkt);
                } catch (Throwable t) {
                    t.printStackTrace();
                }
            }
        });
        ctx.get().setPacketHandled(true);
    }

    public static void send(ServerPlayer player) {
        if (player == null) return;
        RadarAddonNetwork.INSTANCE.send(
                PacketDistributor.PLAYER.with(() -> player),
                new TechSyncPacket(TechSnapshot.build(player)));
    }
}
