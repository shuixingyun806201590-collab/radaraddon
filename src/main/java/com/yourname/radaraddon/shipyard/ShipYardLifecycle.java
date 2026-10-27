package com.yourname.radaraddon.shipyard;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.island.IslandStructureRestore;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 船坞 / 蓝图 / 设计局 / 岛屿复原的静态运行期状态清理。
 * 集成服切换存档时 static 不会自动重置，必须在停服后清空。没有内部类。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ShipYardLifecycle {

    private ShipYardLifecycle() {}

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        BlueprintImportOps.clearAll();
        DesignBureauOps.clearAll();
        ShipYardOps.clearRuntime();
        IslandStructureRestore.clear();
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() == null) return;
        BlueprintImportOps.forgetPlayer(event.getEntity().getUUID());
        DesignBureauOps.forgetPlayer(event.getEntity().getUUID());
    }
}
