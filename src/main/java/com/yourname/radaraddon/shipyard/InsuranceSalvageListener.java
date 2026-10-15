package com.yourname.radaraddon.shipyard;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;

/**
 * EW-06：自己人亲手拆投保船的方块时累计 {@code sblk}。最低优先级、已取消的不计
 * （保护区、吊舱禁挖等拦下的破坏不算拆）。每个事件只查一次索引，无 IO。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class InsuranceSalvageListener {

    private InsuranceSalvageListener() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (event.isCanceled()) return;
        Player player = event.getPlayer();
        if (player == null || !(event.getLevel() instanceof ServerLevel level)) return;
        ShipYardSavedData data = ShipYardSavedData.get(level.getServer());
        if (data.insuredLive.isEmpty()) return;
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, event.getPos());
        if (ship == null) return;
        long shipId = VS2ReflectionHelper.getShipId(ship);
        UUID holder = data.insuredLive.get(shipId);
        if (holder == null) return;
        PlayerYardProfile prof = data.profiles.get(holder);
        HullInsurancePolicy pol = prof == null ? null : prof.insurance;
        if (InsuranceLineage.track(pol, System.currentTimeMillis(), shipId) == InsuranceLineage.Track.DROP_INDEX) {
            data.insuredLive.remove(shipId);
            return;
        }
        if (!InsuranceHooks.isFriend(data, holder, player.getUUID())) return;
        InsuranceLineage.addSelf(pol);
        data.setDirty();
    }
}
