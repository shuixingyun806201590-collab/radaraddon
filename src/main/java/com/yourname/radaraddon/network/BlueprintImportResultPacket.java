package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/** S2C：蓝图审查结果 + 港口报价。 */
public final class BlueprintImportResultPacket {

    public final boolean passed;
    public final UUID quoteId;
    public final int price;
    public final int blocks;
    public final String name;
    public final List<String> reasons;

    public BlueprintImportResultPacket(boolean passed, UUID quoteId, int price, int blocks,
                                       String name, List<String> reasons) {
        this.passed = passed;
        this.quoteId = quoteId == null ? new UUID(0, 0) : quoteId;
        this.price = price;
        this.blocks = blocks;
        this.name = name == null ? "" : name;
        this.reasons = reasons == null ? List.of() : List.copyOf(reasons);
    }

    public static void encode(BlueprintImportResultPacket pkt, FriendlyByteBuf buf) {
        buf.writeBoolean(pkt.passed);
        buf.writeUUID(pkt.quoteId);
        buf.writeVarInt(pkt.price);
        buf.writeVarInt(pkt.blocks);
        buf.writeUtf(pkt.name, 64);
        int n = Math.min(16, pkt.reasons.size());
        buf.writeVarInt(n);
        for (int i = 0; i < n; i++) buf.writeUtf(pkt.reasons.get(i), 160);
    }

    public static BlueprintImportResultPacket decode(FriendlyByteBuf buf) {
        boolean passed = buf.readBoolean();
        UUID id = buf.readUUID();
        int price = buf.readVarInt();
        int blocks = buf.readVarInt();
        String name = buf.readUtf(64);
        int n = buf.readVarInt();
        List<String> reasons = new ArrayList<>();
        for (int i = 0; i < n && i < 16; i++) reasons.add(buf.readUtf(160));
        return new BlueprintImportResultPacket(passed, id, price, blocks, name, reasons);
    }

    public static void handle(BlueprintImportResultPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() ->
                ClientGuiDispatch.call("blueprintImportResult", BlueprintImportResultPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
