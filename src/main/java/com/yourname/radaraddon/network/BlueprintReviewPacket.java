package com.yourname.radaraddon.network;

import com.yourname.radaraddon.shipyard.BlueprintImportOps;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** C2S：现场对准 VS 船体做审查 / 导出。 */
public final class BlueprintReviewPacket {

    public enum Kind {
        SCAN, EXPORT
    }

    public final Kind kind;
    public final long shipId;

    public BlueprintReviewPacket(Kind kind, long shipId) {
        this.kind = kind == null ? Kind.SCAN : kind;
        this.shipId = shipId;
    }

    public static void encode(BlueprintReviewPacket pkt, FriendlyByteBuf buf) {
        buf.writeEnum(pkt.kind);
        buf.writeLong(pkt.shipId);
    }

    public static BlueprintReviewPacket decode(FriendlyByteBuf buf) {
        return new BlueprintReviewPacket(buf.readEnum(Kind.class), buf.readLong());
    }

    public static void handle(BlueprintReviewPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var player = ctx.get().getSender();
            if (player == null) return;
            if (!com.yourname.radaraddon.shipyard.ShipYardPlayerAccess.mayUse(player)) {
                player.displayClientMessage(net.minecraft.network.chat.Component.literal(
                        com.yourname.radaraddon.shipyard.ShipYardPlayerAccess.DENY), false);
                return;
            }
            if (pkt.kind == Kind.EXPORT) {
                String msg = BlueprintImportOps.exportAimed(player, pkt.shipId);
                if (msg != null && !msg.isBlank()) {
                    player.displayClientMessage(net.minecraft.network.chat.Component.literal(msg), false);
                }
            } else {
                BlueprintImportOps.reviewLive(player, pkt.shipId);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
