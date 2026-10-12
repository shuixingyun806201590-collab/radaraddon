package com.yourname.radaraddon.network;

import com.yourname.radaraddon.company.CompanySnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class CompanyHallOpenPacket {
    public final CompanySnapshot snapshot;
    public final BlockPos hallPos;

    public CompanyHallOpenPacket(CompanySnapshot snapshot, BlockPos hallPos) {
        this.snapshot = snapshot;
        this.hallPos = hallPos == null ? BlockPos.ZERO : hallPos.immutable();
    }

    public static void encode(CompanyHallOpenPacket pkt, FriendlyByteBuf buf) {
        pkt.snapshot.write(buf);
        buf.writeBlockPos(pkt.hallPos);
    }

    public static CompanyHallOpenPacket decode(FriendlyByteBuf buf) {
        return new CompanyHallOpenPacket(CompanySnapshot.read(buf), buf.readBlockPos());
    }

    public static void handle(CompanyHallOpenPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            if (FMLEnvironment.dist == Dist.CLIENT) {
                try {
                    Class.forName("com.yourname.radaraddon.client.GuiPacketClientHooks")
                            .getMethod("companyHallOpen", CompanyHallOpenPacket.class)
                            .invoke(null, pkt);
                } catch (Throwable t) {
                    t.printStackTrace();
                }
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
