package com.yourname.radaraddon.campaign;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** S2C: node threat warning bits (bit = CampaignThreats code). Zone bits are entry events; DET is a refresh. */
public record CampaignThreatPacket(short mask) {
    public static void encode(CampaignThreatPacket p, FriendlyByteBuf b) { b.writeShort(p.mask); }
    public static CampaignThreatPacket decode(FriendlyByteBuf b) { return new CampaignThreatPacket((short) (b.readShort() & ((1 << CampaignThreats.CODES) - 1))); }
    public static void handle(CampaignThreatPacket p, Supplier<NetworkEvent.Context> s) {
        var c = s.get();
        c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.yourname.radaraddon.campaign.client.CampaignThreatHud.accept(p.mask())));
        c.setPacketHandled(true);
    }
}
