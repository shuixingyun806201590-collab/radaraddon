package com.yourname.radaraddon.bombsight.net;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** S2C (bombsight protocol 1): open = enter the sight at pos (heading yaw of the aircraft for the first look), else leave it. */
public final class NordenOpenPacket {
    public final BlockPos sight;
    public final boolean open;
    public final float headingYaw;

    public NordenOpenPacket(BlockPos sight, boolean open, float headingYaw) { this.sight = sight; this.open = open; this.headingYaw = headingYaw; }

    public static void encode(NordenOpenPacket p, FriendlyByteBuf b) { b.writeBlockPos(p.sight); b.writeBoolean(p.open); b.writeFloat(p.headingYaw); }

    public static NordenOpenPacket decode(FriendlyByteBuf b) { return new NordenOpenPacket(b.readBlockPos(), b.readBoolean(), b.readFloat()); }

    public static void handle(NordenOpenPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> com.yourname.radaraddon.client.bombsight.NordenSightClient.onOpen(p)));
        ctx.get().setPacketHandled(true);
    }
}
