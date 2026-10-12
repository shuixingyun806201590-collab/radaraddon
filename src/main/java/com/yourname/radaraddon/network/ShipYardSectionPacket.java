package com.yourname.radaraddon.network;

import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import com.yourname.radaraddon.shipyard.ShipYardOps;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * 船坞真剖面：客户端请求刀口，服务端按蓝图体素切一刀后回传 RGB+图层。
 * 客户端应用经 {@link ClientGuiDispatch}，专用服不引用 Screen/Minecraft。
 */
public final class ShipYardSectionPacket {

    public final boolean request;
    public final UUID storageId;
    public final int axis;
    public final int pos;
    public final byte[] rgb;
    public final byte[] layer;

    private ShipYardSectionPacket(boolean request, UUID storageId, int axis, int pos, byte[] rgb, byte[] layer) {
        this.request = request;
        this.storageId = storageId == null ? new UUID(0, 0) : storageId;
        this.axis = axis & 3;
        this.pos = Math.max(0, Math.min(254, pos));
        this.rgb = rgb == null ? new byte[0] : rgb;
        this.layer = layer == null ? new byte[0] : layer;
    }

    public static ShipYardSectionPacket request(UUID storageId, int axis, int pos) {
        return new ShipYardSectionPacket(true, storageId, axis, pos, null, null);
    }

    public static ShipYardSectionPacket reply(UUID storageId, int axis, int pos, byte[] rgb, byte[] layer) {
        return new ShipYardSectionPacket(false, storageId, axis, pos, rgb, layer);
    }

    public static void encode(ShipYardSectionPacket pkt, FriendlyByteBuf buf) {
        buf.writeBoolean(pkt.request);
        buf.writeUUID(pkt.storageId);
        buf.writeByte(pkt.axis);
        buf.writeByte(pkt.pos);
        if (pkt.request) return;
        int rlen = Math.min(AircraftBlueprint.PREVIEW_RGB_BYTES, pkt.rgb.length);
        buf.writeVarInt(rlen);
        if (rlen > 0) buf.writeBytes(pkt.rgb, 0, rlen);
        int llen = Math.min(AircraftBlueprint.PREVIEW_MAP_BYTES, pkt.layer.length);
        buf.writeVarInt(llen);
        if (llen > 0) buf.writeBytes(pkt.layer, 0, llen);
    }

    public static ShipYardSectionPacket decode(FriendlyByteBuf buf) {
        boolean req = buf.readBoolean();
        UUID id = buf.readUUID();
        int axis = buf.readUnsignedByte() & 3;
        int pos = buf.readUnsignedByte();
        if (req) return request(id, axis, pos);
        int rlen = buf.readVarInt();
        if (rlen < 0 || rlen > AircraftBlueprint.PREVIEW_RGB_BYTES + 64) {
            return reply(id, axis, pos, new byte[0], new byte[0]);
        }
        byte[] rgb = new byte[rlen];
        if (rlen > 0) buf.readBytes(rgb);
        int llen = buf.readVarInt();
        if (llen < 0 || llen > AircraftBlueprint.PREVIEW_MAP_BYTES + 64) {
            return reply(id, axis, pos, rgb, new byte[0]);
        }
        byte[] layer = new byte[llen];
        if (llen > 0) buf.readBytes(layer);
        return reply(id, axis, pos, rgb, layer);
    }

    public static void handle(ShipYardSectionPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            if (pkt.request) {
                ServerPlayer player = ctx.get().getSender();
                if (player == null) return;
                if (com.yourname.radaraddon.arena.ArenaOps.blocksShipYard(player)) return;
                byte[][] sec = ShipYardOps.renderSchematicSection(player, pkt.storageId, pkt.axis, pkt.pos);
                byte[] rgb = sec == null ? new byte[0] : sec[0];
                byte[] layer = sec == null || sec.length < 2 ? new byte[0] : sec[1];
                RadarAddonNetwork.INSTANCE.send(
                        PacketDistributor.PLAYER.with(() -> player),
                        reply(pkt.storageId, pkt.axis, pkt.pos, rgb, layer));
            } else {
                ClientGuiDispatch.call("shipYardSectionApply", ShipYardSectionPacket.class, pkt);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
