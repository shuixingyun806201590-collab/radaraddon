package com.yourname.radaraddon.crew;

import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

public record CrewConsoleAction(String action, long ship, UUID vehicle, UUID target, long cell) {
    public static final UUID NONE = new UUID(0L,0L);
    static void encode(CrewConsoleAction q, FriendlyByteBuf b) {
        b.writeUtf(q.action,24); b.writeLong(q.ship); b.writeUUID(q.vehicle); b.writeUUID(q.target); b.writeLong(q.cell);
    }
    static CrewConsoleAction decode(FriendlyByteBuf b) {
        return new CrewConsoleAction(b.readUtf(24),b.readLong(),b.readUUID(),b.readUUID(),b.readLong());
    }
    static void handle(CrewConsoleAction q, Supplier<NetworkEvent.Context> ctx) {
        var c=ctx.get(); c.enqueueWork(()->CrewConsole.handle(c.getSender(),q)); c.setPacketHandled(true);
    }
}
