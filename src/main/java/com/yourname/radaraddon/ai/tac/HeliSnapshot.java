package com.yourname.radaraddon.ai.tac;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.api.distmarker.Dist;
import java.util.function.Supplier;

record HeliSnapshot(CompoundTag data) {
    static void encode(HeliSnapshot p,FriendlyByteBuf b){b.writeNbt(p.data);}
    static HeliSnapshot decode(FriendlyByteBuf b){return new HeliSnapshot(b.readNbt());}
    static void handle(HeliSnapshot p,Supplier<NetworkEvent.Context> supplier){
        var c=supplier.get();
        if(p.data!=null)c.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->
                com.yourname.radaraddon.campaign.client.OperationScreen.helicopters(p.data)));
        c.setPacketHandled(true);
    }
}
