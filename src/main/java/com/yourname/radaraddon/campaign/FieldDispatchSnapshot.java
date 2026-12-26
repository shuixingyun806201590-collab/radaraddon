package com.yourname.radaraddon.campaign;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.api.distmarker.Dist;
import java.util.function.Supplier;

/** S2C header, bounded archive, or a fresh front page for an unchanged edition. */
public record FieldDispatchSnapshot(CompoundTag data) {
    static void encode(FieldDispatchSnapshot p,FriendlyByteBuf b) { b.writeNbt(p.data); }
    static FieldDispatchSnapshot decode(FriendlyByteBuf b) { return new FieldDispatchSnapshot(b.readNbt()); }
    static void handle(FieldDispatchSnapshot p,Supplier<NetworkEvent.Context> s) {
        var c=s.get();
        if(p.data!=null) c.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->
            com.yourname.radaraddon.client.screen.FieldDispatchClient.receive(p.data)));
        c.setPacketHandled(true);
    }
}
