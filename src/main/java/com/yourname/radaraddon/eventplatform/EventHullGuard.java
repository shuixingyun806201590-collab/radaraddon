package com.yourname.radaraddon.eventplatform;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.CampaignCombat;
import com.yourname.radaraddon.combat.LaunchIdentity;
import com.yourname.radaraddon.combat.ShipDamageEvents;
import com.yourname.radaraddon.destruction.DestructionExplosion;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=RadarAddonMod.MOD_ID)
public final class EventHullGuard {
    private EventHullGuard() {}

    private static long launcher(Entity e) {
        long id=ShipDamageEvents.launchShipOf(e);
        return id>0?id:Math.max(0,LaunchIdentity.fromShip(e));
    }

    public static boolean blocks(Level level,BlockPos pos,Entity e) {
        if(!(level instanceof ServerLevel sl) || !EventPlatform.active(sl.getServer()) || !VsPhysics.isLiveLevel(sl)) return false;
        long victim=VsPhysics.shipId(VsPhysics.shipAt(sl,pos));
        return victim>0 && EventPlatform.protectedHull(sl,victim,launcher(e),CampaignCombat.owner(e));
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void blast(ExplosionEvent.Detonate event) {
        if(!(event.getLevel() instanceof ServerLevel sl) || !EventPlatform.active(sl.getServer()) || !VsPhysics.isLiveLevel(sl)
                || event.getExplosion() instanceof DestructionExplosion || event.getAffectedBlocks().isEmpty()) return;
        var source=event.getExplosion().getExploder();
        long launcher=launcher(source);
        var owner=CampaignCombat.owner(source==null?event.getExplosion().getIndirectSourceEntity():source);
        var decisions=new java.util.HashMap<Long,Boolean>();
        event.getAffectedBlocks().removeIf(pos->{
            long victim=VsPhysics.shipId(VsPhysics.shipAt(sl,pos));
            return victim>0 && decisions.computeIfAbsent(victim,id->EventPlatform.protectedHull(sl,id,launcher,owner));
        });
    }
}
