package com.yourname.radaraddon.network;

import com.yourname.radaraddon.company.MissionContact;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public record MissionContactPacket(List<MissionContact> contacts, boolean launch) {
    static void encode(MissionContactPacket p, FriendlyByteBuf b) {
        b.writeBoolean(p.launch);
        b.writeByte(p.contacts.size());
        for (var c : p.contacts) {
            b.writeLong(c.id());
            b.writeUtf(c.role(), 28);
            b.writeDouble(c.x()); b.writeDouble(c.y()); b.writeDouble(c.z());
            b.writeLong(c.shipId());
            b.writeBoolean(c.radiating());
        }
    }

    static MissionContactPacket decode(FriendlyByteBuf b) {
        boolean launch = b.readBoolean();
        int size = b.readUnsignedByte();
        if (size > 64) throw new IllegalArgumentException("mission contacts");
        List<MissionContact> contacts = new ArrayList<>(size);
        for (int i = 0; i < size; i++) contacts.add(new MissionContact(b.readLong(), b.readUtf(28), b.readDouble(),
                b.readDouble(), b.readDouble(), b.readLong(), b.readBoolean()));
        return new MissionContactPacket(List.copyOf(contacts), launch);
    }

    static void handle(MissionContactPacket p, Supplier<NetworkEvent.Context> context) {
        var ctx = context.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> com.yourname.radaraddon.client.DailyMissionProxy.receive(p)));
        ctx.setPacketHandled(true);
    }
}
