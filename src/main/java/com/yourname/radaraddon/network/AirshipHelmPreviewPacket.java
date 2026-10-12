package com.yourname.radaraddon.network;

import com.yourname.radaraddon.arena.AiSchematicMesh;
import com.yourname.radaraddon.ship.AirshipHelmLiveMesh;
import com.yourname.radaraddon.vs2.ShipBlockAccess;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.function.Supplier;

/** 驾驶台请求 / 回传连舰船体 3D 网格。 */
public class AirshipHelmPreviewPacket {

    public final boolean request;
    public final BlockPos pos;
    public final AiSchematicMesh mesh;

    private AirshipHelmPreviewPacket(boolean request, BlockPos pos, AiSchematicMesh mesh) {
        this.request = request;
        this.pos = pos;
        this.mesh = mesh == null ? AiSchematicMesh.empty() : mesh;
    }

    public static AirshipHelmPreviewPacket request(BlockPos pos) {
        return new AirshipHelmPreviewPacket(true, pos, AiSchematicMesh.empty());
    }

    public static AirshipHelmPreviewPacket reply(BlockPos pos, AiSchematicMesh mesh) {
        return new AirshipHelmPreviewPacket(false, pos, mesh);
    }

    public static void encode(AirshipHelmPreviewPacket p, FriendlyByteBuf buf) {
        buf.writeBoolean(p.request);
        buf.writeBlockPos(p.pos);
        if (!p.request) {
            p.mesh.write(buf);
        }
    }

    public static AirshipHelmPreviewPacket decode(FriendlyByteBuf buf) {
        boolean req = buf.readBoolean();
        BlockPos pos = buf.readBlockPos();
        if (req) return request(pos);
        return reply(pos, AiSchematicMesh.read(buf));
    }

    public static void handle(AirshipHelmPreviewPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            if (p.request) {
                ServerPlayer s = ctx.get().getSender();
                if (s == null) return;
                if (!ShipBlockAccess.isPlayerNear(s, s.serverLevel(), p.pos, 16.0)) return;
                Object ship = VsPhysics.shipAt(s.serverLevel(), p.pos);
                AiSchematicMesh mesh = AirshipHelmLiveMesh.capture(s.serverLevel(), ship);
                RadarAddonNetwork.INSTANCE.send(
                        PacketDistributor.PLAYER.with(() -> s),
                        reply(p.pos, mesh == null ? AiSchematicMesh.empty() : mesh));
            } else {
                SafeClientDispatch.run("airshipHelmPreview", AirshipHelmPreviewPacket.class, p);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
