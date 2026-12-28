package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

/** Fixed-size stock view, no units or persistent roster data leave the server. */
public record RadioStockSnapshot(int session, int attack, int fighter, int rseji, int ch53,
                                 int infantry, int n90m, int il76, byte ammo) {
    static void encode(RadioStockSnapshot p, FriendlyByteBuf b) {
        b.writeInt(p.session);
        b.writeVarInt(p.attack).writeVarInt(p.fighter).writeVarInt(p.rseji).writeVarInt(p.ch53);
        b.writeVarInt(p.infantry).writeVarInt(p.n90m).writeVarInt(p.il76).writeByte(p.ammo);
    }

    static RadioStockSnapshot decode(FriendlyByteBuf b) {
        return new RadioStockSnapshot(b.readInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(),
                b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readByte());
    }

    static void handle(RadioStockSnapshot p, Supplier<NetworkEvent.Context> ctx) {
        var c = ctx.get();
        if (FMLEnvironment.dist == Dist.CLIENT) {
            c.enqueueWork(() -> com.yourname.radaraddon.client.RadioStockView.receive(p));
        }
        c.setPacketHandled(true);
    }

    public int available(String blueprint) {
        return switch (blueprint) {
            case "jh17", "jh17-cbu", "noxes-jdam" -> attack;
            case "noxes-FOX2" -> fighter;
            case "rseji-AGM" -> rseji;
            case "ch53-lift" -> ch53;
            default -> 0;
        };
    }
}
