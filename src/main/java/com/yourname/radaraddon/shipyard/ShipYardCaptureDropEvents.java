package com.yourname.radaraddon.shipyard;

import net.minecraft.world.entity.item.ItemEntity;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 入库捕获期间拦截新生成的掉落物（兜底：漏过 destroyBlock 的 popResource 路径）。
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ShipYardCaptureDropEvents {

    private ShipYardCaptureDropEvents() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onItemJoin(EntityJoinLevelEvent event) {
        if (!ShipYardCaptureGuard.isActive()) return;
        if (event.getEntity() instanceof ItemEntity) {
            event.setCanceled(true);
            ShipYardCaptureGuard.countCancelled();
        }
    }
}
