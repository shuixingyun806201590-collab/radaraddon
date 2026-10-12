package com.yourname.radaraddon.network;

import com.yourname.radaraddon.economy.EconomySnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class RouteBoardOpenPacket {
    public final EconomySnapshot snapshot;
    public final BlockPos boardPos;

    public RouteBoardOpenPacket(EconomySnapshot snapshot, BlockPos boardPos) {
        this.snapshot = snapshot;
        this.boardPos = boardPos == null ? BlockPos.ZERO : boardPos.immutable();
    }

    public static void encode(RouteBoardOpenPacket pkt, FriendlyByteBuf buf) {
        pkt.snapshot.write(buf);
        buf.writeBlockPos(pkt.boardPos);
    }

    public static RouteBoardOpenPacket decode(FriendlyByteBuf buf) {
        EconomySnapshot snap = EconomySnapshot.read(buf);
        return new RouteBoardOpenPacket(snap, buf.readBlockPos());
    }

    public static void handle(RouteBoardOpenPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            if (FMLEnvironment.dist == Dist.CLIENT) {
                try {
                    Class.forName("com.yourname.radaraddon.client.GuiPacketClientHooks")
                            .getMethod("routeBoardOpen", RouteBoardOpenPacket.class)
                            .invoke(null, pkt);
                } catch (Throwable t) {
                    t.printStackTrace();
                }
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
