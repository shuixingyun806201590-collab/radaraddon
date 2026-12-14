package com.yourname.radaraddon.network;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

public record RegionSnapshot(UUID screen,CompoundTag data) {
    static void encode(RegionSnapshot p,FriendlyByteBuf b) {
        b.writeUUID(p.screen); b.writeNbt(p.data);
    }
    static RegionSnapshot decode(FriendlyByteBuf b) {
        return new RegionSnapshot(b.readUUID(),b.readNbt());
    }
    static void handle(RegionSnapshot p,Supplier<NetworkEvent.Context> ctx) {
        var c=ctx.get();
        if(FMLEnvironment.dist==Dist.CLIENT && p.data!=null)
            c.enqueueWork(()->com.yourname.radaraddon.client.screen.RegionScreen.receive(p));
        c.setPacketHandled(true);
    }
}
