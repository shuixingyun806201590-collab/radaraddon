package com.yourname.radaraddon.shipyard;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.combat.ShipDamageEvent;
import com.yourname.radaraddon.combat.ShipDamageKind;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;

/** EW-06：外人打碎投保船方块时累计 {@code fblk}。每个事件只查一次索引，无 IO、不扫全表。 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class InsuranceDamageListener {

    private InsuranceDamageListener() {}

    @SubscribeEvent
    public static void onShipDamage(ShipDamageEvent event) {
        if (event.kind != ShipDamageKind.BLOCKS || event.level == null) return;
        MinecraftServer server = event.level.getServer();
        if (server == null) return;
        ShipYardSavedData data = ShipYardSavedData.get(server);
        UUID holder = data.insuredLive.get(event.targetShipId);
        if (holder == null) return;
        PlayerYardProfile prof = data.profiles.get(holder);
        HullInsurancePolicy pol = prof == null ? null : prof.insurance;
        if (InsuranceLineage.track(pol, System.currentTimeMillis(), event.targetShipId)
                == InsuranceLineage.Track.DROP_INDEX) {
            data.insuredLive.remove(event.targetShipId);
            return;
        }
        UUID attacker = event.attackerPlayer == null ? null : event.attackerPlayer.getUUID();
        if (!InsuranceLineage.isOutsider(who -> InsuranceHooks.isFriend(data, holder, who), attacker,
                event.attackerShipId, event.targetShipId, data.worldClaims::get)) {
            return;
        }
        InsuranceLineage.addForeign(pol, event.amount);
        data.setDirty();
    }
}
