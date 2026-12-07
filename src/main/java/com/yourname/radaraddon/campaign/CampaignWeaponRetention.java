package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Keeps real campaign targets/launchers until their in-flight weapons finish, inside the encounter boundary.
 * Index membership is used only for lifecycle custody, never detection, targeting or firing permission. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class CampaignWeaponRetention {
    private static final Map<ServerLevel, CampaignWeaponPins> CACHE = new IdentityHashMap<>();
    private CampaignWeaponRetention() {}

    static boolean holds(ServerLevel level, CampaignUnit unit) {
        if (!eligible(level,unit)) return false;
        return contains(snapshot(level,false),unit);
    }

    /** Recheck a negative cached answer immediately before teardown/static conversion: a shot may launch later in the same tick. */
    static boolean holdsNow(ServerLevel level, CampaignUnit unit) {
        if (!eligible(level,unit)) return false;
        CampaignWeaponPins current=CACHE.get(level);
        if (current!=null && current.tick==level.getGameTime() && contains(current,unit)) return true;
        return contains(snapshot(level,true),unit);
    }

    private static boolean eligible(ServerLevel level, CampaignUnit unit) {
        return VsPhysics.isLiveLevel(level) && level.getServer().isSameThread() && unit!=null
                && unit.alive() && unit.live() && unit.kind.mobile()
                && CampaignEncounter.keepPhysical(true,CampaignRuntime.near(level,unit.pos));
    }

    private static boolean contains(CampaignWeaponPins pins, CampaignUnit unit) {
        return unit.shipId>0 && pins.ships.contains(unit.shipId)
                || unit.contact!=0 && pins.contacts.contains(unit.contact);
    }

    private static CampaignWeaponPins snapshot(ServerLevel level, boolean fresh) {
        long now=level.getGameTime();
        CampaignWeaponPins pins=CACHE.get(level);
        if (!fresh && pins!=null && pins.tick==now) return pins;
        pins=new CampaignWeaponPins(now);
        for (CampaignShot shot:CampaignCombat.shots(level)) {
            if (shot.ended) continue;
            if (shot.target>0) pins.ships.add(shot.target);
            if (shot.source!=0) pins.contacts.add(shot.source);
        }
        for (var entry:ActiveMissileIndex.all(level)) {
            var entity=ActiveMissileIndex.resolve(level,entry.id());
            if (entity==null || entity.isRemoved() || !entity.isAlive()) continue;
            long target=entity.getPersistentData().getLong("target_ship");
            long launch= BreadMissileVsSafety.launchShipId(entity);
            if (target>0) pins.ships.add(target);
            if (launch>0) pins.ships.add(launch);
        }
        CACHE.put(level,pins);
        return pins;
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) CACHE.remove(level);
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event) { CACHE.clear(); }
}
