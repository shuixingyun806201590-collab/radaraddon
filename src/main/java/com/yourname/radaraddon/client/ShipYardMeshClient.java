package com.yourname.radaraddon.client;

import com.yourname.radaraddon.arena.AiSchematicMesh;
import com.yourname.radaraddon.client.screen.ShipYardMeshPreviewScreen;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.ShipYardMeshPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.UUID;

/** 船坞 3D 预览：仅客户端（避免 packet 常量池引用 Screen）。 */
public final class ShipYardMeshClient {

    // Only the open screen owns a mesh. A late response must not outlive its preview.
    private static UUID pending;

    private ShipYardMeshClient() {}

    public static void requestOpen(UUID storageId) {
        if (storageId == null) return;
        pending = storageId;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.displayClientMessage(Component.literal("§7正在加载 3D 预览…"), true);
        }
        RadarAddonNetwork.INSTANCE.sendToServer(ShipYardMeshPacket.request(storageId));
    }

    public static void apply(ShipYardMeshPacket pkt) {
        if (pending != null && pending.equals(pkt.storageId)) {
            pending = null;
            open(pkt.title == null || pkt.title.isEmpty() ? "船只" : pkt.title,
                    pkt.mesh == null ? AiSchematicMesh.empty() : pkt.mesh);
        }
    }

    private static void open(String title, AiSchematicMesh mesh) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        if (mesh == null || mesh.isEmpty()) {
            if (mc.player != null) {
                mc.player.displayClientMessage(Component.literal("§c无法生成 3D 预览"), true);
            }
            return;
        }
        mc.setScreen(new ShipYardMeshPreviewScreen(mc.screen, title, mesh));
    }

    public static void clearCache() {
        pending = null;
    }
}
