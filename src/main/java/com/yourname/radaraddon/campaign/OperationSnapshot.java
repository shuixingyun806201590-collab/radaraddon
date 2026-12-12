package com.yourname.radaraddon.campaign;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.api.distmarker.Dist;
import java.util.function.Supplier;

public record OperationSnapshot(CompoundTag data) {
    static void encode(OperationSnapshot p,FriendlyByteBuf b){b.writeNbt(p.data);}
    static OperationSnapshot decode(FriendlyByteBuf b){return new OperationSnapshot(b.readNbt());}
    static void handle(OperationSnapshot p,Supplier<NetworkEvent.Context> s){
        var c=s.get();
        if(p.data!=null)c.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->
            com.yourname.radaraddon.campaign.client.OperationView.receive(p.data)));
        c.setPacketHandled(true);
    }
}
