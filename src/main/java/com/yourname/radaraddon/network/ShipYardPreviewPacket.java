package com.yourname.radaraddon.network;

import com.yourname.radaraddon.arena.ArenaOps;
import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import com.yourname.radaraddon.shipyard.ShipYardOps;
import com.yourname.radaraddon.shipyard.ShipYardPreviewData;
import com.yourname.radaraddon.shipyard.ShipYardSnapshot;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * 船坞 / 市场 / 回收站：按需拉取单船图纸预览（列表快照不再塞全量 RGB）。
 */
public final class ShipYardPreviewPacket {

    public final boolean request;
    public final UUID storageId;
    public final ShipYardPreviewData data;

    private ShipYardPreviewPacket(boolean request, UUID storageId, ShipYardPreviewData data) {
        this.request = request;
        this.storageId = storageId == null ? new UUID(0, 0) : storageId;
        this.data = data;
    }

    public static ShipYardPreviewPacket request(UUID storageId) {
        return new ShipYardPreviewPacket(true, storageId, null);
    }

    public static ShipYardPreviewPacket reply(UUID storageId, ShipYardPreviewData data) {
        return new ShipYardPreviewPacket(false, storageId, data);
    }

    public static void encode(ShipYardPreviewPacket pkt, FriendlyByteBuf buf) {
        buf.writeBoolean(pkt.request);
        buf.writeUUID(pkt.storageId);
        if (pkt.request) return;
        ShipYardPreviewData d = pkt.data;
        if (d == null) {
            d = ShipYardPreviewData.metaOnly(null);
        }
        ShipYardSnapshot.writeUtfClamped(buf, d.analysis, 2000);
        ShipYardSnapshot.writePreviewPackPublic(buf,
                d.top, d.side, d.front, d.back,
                d.topElev, d.sideElev, d.topLayer, d.sideLayer, d.notes);
    }

    public static ShipYardPreviewPacket decode(FriendlyByteBuf buf) {
        boolean req = buf.readBoolean();
        UUID id = buf.readUUID();
        if (req) return request(id);
        String analysis = buf.readUtf(2000);
        ShipYardSnapshot.PreviewPack pack = ShipYardSnapshot.readPreviewPackPublic(buf);
        return reply(id, ShipYardPreviewData.fromPack(pack, analysis));
    }

    public static void handle(ShipYardPreviewPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            if (pkt.request) {
                ServerPlayer player = ctx.get().getSender();
                if (player == null) return;
                if (ArenaOps.blocksShipYard(player)) return;
                AircraftBlueprint bp = ShipYardOps.findAccessibleBlueprint(player, pkt.storageId);
                RadarAddonNetwork.INSTANCE.send(
                        PacketDistributor.PLAYER.with(() -> player),
                        reply(pkt.storageId, ShipYardPreviewData.of(bp)));
            } else {
                ClientGuiDispatch.call("shipYardPreviewApply", ShipYardPreviewPacket.class, pkt);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
