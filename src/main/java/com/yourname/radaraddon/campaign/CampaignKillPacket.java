package com.yourname.radaraddon.campaign;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.Locale;
import java.util.function.Supplier;

/** S2C kill notice: the unit this player helped destroy, whether they got the kill or an assist, and their share of the reward. */
public record CampaignKillPacket(byte kind, byte visual, boolean assist, int money, int rp) {
    /** Destruction animation on the client (client KillFx): 0 jet, 1 bomber, 2 heli, 3 ship, 4 ground, 5 battleship, 6 tank
     *  (tracked turret vehicles: T-72, Tor, Gepard; an older client draws an unknown class as ground). */
    public static byte visual(CampaignUnit u) {
        return switch (u.kind) {
            case FIGHTER -> 0;
            case BOMBER -> 1;
            case HELI -> 2;
            case SHIP -> battleship(u.blueprint) ? (byte) 5 : 3;
            case ARMOR, T72, TOR, GEPARD, SMERCH -> 6;
            default -> 4;
        };
    }
    static boolean battleship(String blueprint) {
        String b = blueprint == null ? "" : blueprint.toLowerCase(Locale.ROOT);
        return b.contains("battleship") || b.contains("战列");
    }
    public static void encode(CampaignKillPacket p, FriendlyByteBuf b) { b.writeByte(p.kind); b.writeByte(p.visual); b.writeBoolean(p.assist); b.writeVarInt(p.money); b.writeVarInt(p.rp); }
    public static CampaignKillPacket decode(FriendlyByteBuf b) { return new CampaignKillPacket(b.readByte(), b.readByte(), b.readBoolean(), Math.max(0, b.readVarInt()), Math.max(0, b.readVarInt())); }
    public static void handle(CampaignKillPacket p, Supplier<NetworkEvent.Context> s) {
        var c = s.get();
        c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.yourname.radaraddon.campaign.client.CampaignKillHud.accept(p.kind(), p.visual(), p.assist(), p.money(), p.rp())));
        c.setPacketHandled(true);
    }
}
