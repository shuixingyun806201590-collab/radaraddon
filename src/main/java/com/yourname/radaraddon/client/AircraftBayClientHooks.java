package com.yourname.radaraddon.client;

import com.yourname.radaraddon.client.screen.AircraftBayScreen;
import com.yourname.radaraddon.menu.AircraftBayMenu;
import com.yourname.radaraddon.network.AircraftBayOutlinePacket;
import com.yourname.radaraddon.network.AircraftBaySyncPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.AABB;

/**
 * 飞机库坞包的客户端处理。由 packet 反射调用，避免专用服常量池引用 Screen/Minecraft。
 */
public final class AircraftBayClientHooks {

    private AircraftBayClientHooks() {}

    public static void sync(AircraftBaySyncPacket pkt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof AircraftBayScreen screen
                && screen.getMenu().getBlockPos().equals(pkt.pos)) {
            screen.getMenu().applySync(pkt.spaceClear, pkt.shipNearby, pkt.selectedSlot, pkt.metas, pkt.nearby);
        } else if (mc.player != null && mc.player.containerMenu instanceof AircraftBayMenu menu
                && menu.getBlockPos().equals(pkt.pos)) {
            menu.applySync(pkt.spaceClear, pkt.shipNearby, pkt.selectedSlot, pkt.metas, pkt.nearby);
        }
    }

    public static void outline(AircraftBayOutlinePacket pkt) {
        AABB box = new AABB(pkt.minX, pkt.minY, pkt.minZ, pkt.maxX, pkt.maxY, pkt.maxZ);
        AircraftBayOutlineClient.show(box, pkt.clear, 12000);
    }
}
