package com.yourname.radaraddon.quad;

import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

public record QuadSyncPacket(int entity,UUID identity,BlockPos local,CompoundTag data) {
    public static void encode(QuadSyncPacket p,FriendlyByteBuf b) { b.writeVarInt(p.entity);b.writeUUID(p.identity);b.writeBlockPos(p.local);b.writeNbt(p.data); }
    public static QuadSyncPacket decode(FriendlyByteBuf b) { return new QuadSyncPacket(b.readVarInt(),b.readUUID(),b.readBlockPos(),b.readNbt()); }
    public static void handle(QuadSyncPacket p,Supplier<NetworkEvent.Context> ctx) {
        var c=ctx.get();c.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->com.yourname.radaraddon.quad.client.QuadClientSync.receive(p)));c.setPacketHandled(true);
    }
}
