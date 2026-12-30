package com.yourname.radaraddon.eventplatform;

import com.yourname.radaraddon.network.SafeClientDispatch;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

public record EventUpdate(String type, CompoundTag data) {
    static void encode(EventUpdate packet,FriendlyByteBuf b) {
        b.writeUtf(packet.type,32);
        b.writeNbt(packet.data);
    }
    static EventUpdate decode(FriendlyByteBuf b) {
        return new EventUpdate(b.readUtf(32),b.readNbt());
    }
    static void handle(EventUpdate packet,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        if (packet.data!=null) ctx.enqueueWork(()->SafeClientDispatch.run(
                "com.yourname.radaraddon.eventplatform.EventReceive","accept",EventUpdate.class,packet));
        ctx.setPacketHandled(true);
    }
}
