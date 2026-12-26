package com.yourname.radaraddon.campaign;

import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/** Overworld only. Explicit remaining time also works when the campaign clock is paused. */
public record NukeFalloutPacket(List<FalloutZone> zones, List<FalloutZone> towns) {
    public static final NukeFalloutPacket CLEAR = new NukeFalloutPacket(List.of(), List.of());

    public NukeFalloutPacket {
        zones = List.copyOf(zones);
        towns = List.copyOf(towns);
        if (zones.size() > CampaignNuke.MAX_RUINS || towns.size() > CampaignCityData.SLOTS)
            throw new IllegalArgumentException("Too many fallout discs");
    }

    public static void encode(NukeFalloutPacket packet, FriendlyByteBuf b) {
        write(b, packet.zones);
        write(b, packet.towns);
    }

    private static void write(FriendlyByteBuf b, List<FalloutZone> discs) {
        b.writeVarInt(discs.size());
        for (FalloutZone d : discs) {
            b.writeDouble(d.x()).writeDouble(d.z()).writeDouble(d.radius());
            b.writeVarInt(d.left());
        }
    }

    private static List<FalloutZone> read(FriendlyByteBuf b, int max) {
        int size = b.readVarInt();
        if (size < 0 || size > max) throw new IllegalArgumentException("Invalid fallout count");
        FalloutZone[] discs = new FalloutZone[size];
        for (int i=0; i<size; i++)
            discs[i] = new FalloutZone(b.readDouble(), b.readDouble(), b.readDouble(), b.readVarInt());
        return List.of(discs);
    }

    public static NukeFalloutPacket decode(FriendlyByteBuf b) {
        return new NukeFalloutPacket(read(b, CampaignNuke.MAX_RUINS), read(b, CampaignCityData.SLOTS));
    }

    public static void handle(NukeFalloutPacket packet, Supplier<NetworkEvent.Context> context) {
        NetworkEvent.Context c = context.get();
        c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> com.yourname.radaraddon.client.NukeFalloutClient.accept(packet)));
        c.setPacketHandled(true);
    }
}
