package com.yourname.radaraddon.network;

import com.yourname.radaraddon.arena.AiSchematicMesh;
import com.yourname.radaraddon.arena.ArenaOps;
import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import com.yourname.radaraddon.shipyard.ShipYardOps;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * 船坞 3D 预览：按需请求蓝图外表面网格（不进列表快照）。
 * 客户端 GUI 经 {@link ClientGuiDispatch} 反射打开，专用服常量池不引用 Screen。
 */
public final class ShipYardMeshPacket {

    public final boolean request;
    public final UUID storageId;
    public final String title;
    public final AiSchematicMesh mesh;

    private ShipYardMeshPacket(boolean request, UUID storageId, String title, AiSchematicMesh mesh) {
        this.request = request;
        this.storageId = storageId == null ? new UUID(0, 0) : storageId;
        this.title = title == null ? "" : title;
        this.mesh = mesh == null ? AiSchematicMesh.empty() : mesh;
    }

    public static ShipYardMeshPacket request(UUID storageId) {
        return new ShipYardMeshPacket(true, storageId, "", null);
    }

    public static ShipYardMeshPacket reply(UUID storageId, String title, AiSchematicMesh mesh) {
        return new ShipYardMeshPacket(false, storageId, title, mesh);
    }

    public static void encode(ShipYardMeshPacket pkt, FriendlyByteBuf buf) {
        buf.writeBoolean(pkt.request);
        buf.writeUUID(pkt.storageId);
        if (pkt.request) return;
        buf.writeUtf(pkt.title == null ? "" : pkt.title, 128);
        pkt.mesh.write(buf);
    }

    public static ShipYardMeshPacket decode(FriendlyByteBuf buf) {
        boolean req = buf.readBoolean();
        UUID id = buf.readUUID();
        if (req) return request(id);
        String title = buf.readUtf(128);
        AiSchematicMesh mesh = AiSchematicMesh.read(buf);
        return reply(id, title, mesh);
    }

    public static void handle(ShipYardMeshPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            if (pkt.request) {
                ServerPlayer player = ctx.get().getSender();
                if (player == null) return;
                if (ArenaOps.blocksShipYard(player)) return;
                AircraftBlueprint bp = ShipYardOps.findAccessibleBlueprint(player, pkt.storageId);
                String title = ShipYardOps.findAccessibleTitle(player, pkt.storageId);
                AiSchematicMesh mesh = bp == null ? AiSchematicMesh.empty() : AiSchematicMesh.fromBlueprint(bp);
                RadarAddonNetwork.INSTANCE.send(
                        PacketDistributor.PLAYER.with(() -> player),
                        reply(pkt.storageId, title, mesh));
            } else {
                ClientGuiDispatch.call("shipYardMeshApply", ShipYardMeshPacket.class, pkt);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
