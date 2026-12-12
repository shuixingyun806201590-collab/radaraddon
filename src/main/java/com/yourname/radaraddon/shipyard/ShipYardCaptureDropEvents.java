package com.yourname.radaraddon.shipyard;

import com.yourname.radaraddon.debug.CombatPerfProbe;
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
        if (!(event.getEntity() instanceof ItemEntity)) return;
        if (event.getLevel().isClientSide) CombatPerfProbe.count(CombatPerfProbe.ITEM_JOINS);
        else if (!event.loadedFromDisk() && com.yourname.radaraddon.destruction.DestructionDrops.suppressShipSpill()) {
            CombatPerfProbe.count(CombatPerfProbe.SHIP_SPILLS);
            event.setCanceled(true);
            return;
        }
        if (!ShipYardCaptureGuard.isActive()) return;
        event.setCanceled(true);
        ShipYardCaptureGuard.countCancelled();
    }
}
