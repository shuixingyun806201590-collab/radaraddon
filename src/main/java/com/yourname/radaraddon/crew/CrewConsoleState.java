package com.yourname.radaraddon.crew;

import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

public record CrewConsoleState(CompoundTag data) {
    static void encode(CrewConsoleState s, FriendlyByteBuf b) { b.writeNbt(s.data); }
    static CrewConsoleState decode(FriendlyByteBuf b) { return new CrewConsoleState(b.readNbt()); }
    static void handle(CrewConsoleState s, Supplier<NetworkEvent.Context> ctx) {
        var c=ctx.get();
        c.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->com.yourname.radaraddon.crew.client.CrewPanel.receive(s.data)));
        c.setPacketHandled(true);
    }
}
