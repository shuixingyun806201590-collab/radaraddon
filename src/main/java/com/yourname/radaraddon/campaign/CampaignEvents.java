package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.combat.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Native damage notifications feed the same identity ledger as virtual combat. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class CampaignEvents {
    private CampaignEvents() {}

    @SubscribeEvent public static void damage(ShipDamageEvent e) {
        CampaignUnit u=CampaignRuntime.unit(e.level,e.targetShipId);
        if(u==null||!u.alive()||!u.live())return;
        u.lastHit=CampaignSavedData.get(e.level).clock; // any native hit, even a zero-delta report, delays virtualization
        if(e.airframeAmount<=0 && e.kind!=ShipDamageKind.SINK)return;
        if(e.kind==ShipDamageKind.BLOCKS&&u.hullBlocks<=100){Object ship=VsPhysics.shipById(e.level,u.shipId);if(ship!=null){int hb=CampaignBodies.countHull(e.level,ship)+(int)Math.round(e.amount);if(hb>100)u.hullBlocks=hb;}} // hull size not known yet: count it now (plus what this hit took off)
        double amount=switch(e.kind){
            case MASS_FRACTION -> e.airframeAmount*u.kind.hp;
            case BLOCKS -> e.airframeAmount*u.kind.hp/Math.max(100,u.hullBlocks);
            case SINK -> u.hp;
        };
        settle(e.level,u,e.gameTime,e.kind,amount,e.attackerPlayer!=null?e.attackerPlayer.getUUID():
                CampaignCombat.crew(e.level,e.attackerShipId,e.targetShipId,e.gameTime));
    }

    public static void cannon(ServerLevel level,CampaignUnit u,double fraction,long source,java.util.UUID owner){
        long tick=level.getGameTime();
        settle(level,u,tick,null,fraction*u.kind.hp,owner!=null?owner:CampaignCombat.crew(level,source,u.shipId,tick));
    }

    // One impact may be reported by the direct hit, removed cells and mass change.
    private static void settle(ServerLevel level,CampaignUnit u,long tick,ShipDamageKind kind,double amount,java.util.UUID owner){
        if(u.damageTick!=tick){u.damageTick=tick;u.tickBlocks=u.tickMass=u.tickCannon=0;}
        double before=Math.max(u.tickCannon,Math.max(u.tickBlocks,u.tickMass));
        if(kind==null)u.tickCannon+=amount;
        else if(kind==ShipDamageKind.BLOCKS)u.tickBlocks+=amount;
        else u.tickMass+=amount;
        double delta=Math.max(u.tickCannon,Math.max(u.tickBlocks,u.tickMass))-before;
        if(u.tickCannon>0 && delta>0 && u.hp-delta<=1e-9*u.kind.hp)delta=u.hp;
        CampaignCombat.damage(level,u,delta,owner);
    }

    @SubscribeEvent public static void lost(ShipLostEvent e) {
        CampaignUnit u=CampaignRuntime.unit(e.level,e.targetShipId);
        if(u==null||!u.alive()||!u.live())return;
        if(e.reason==ShipLostReason.SUNK)CampaignCombat.damage(e.level,u,u.hp,null);
        else if(e.reason==ShipLostReason.DISCARDED||e.reason==ShipLostReason.DELETED_BY_SHIPYARD){
            // Administrative removal is not a kill and never reconstructs a fresh hull.
            u.retired=true;u.diagnostic="removed_without_kill";CampaignSavedData.get(e.level).setDirty();
        }
    }

    /** CBC 炮弹出膛记开炮者（它们没有 owner，打节点时要按这个记功）。存档里读回的炮弹不重记。 */
    @SubscribeEvent public static void cannonFired(EntityJoinLevelEvent e){
        if(e.loadedFromDisk()||!(e.getLevel() instanceof ServerLevel l)||!CampaignRuntime.enabled(l))return;
        try{CampaignCbcHits.stamp(l,e.getEntity());}catch(RuntimeException ignored){} // attribution only: never block a spawn
    }

    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST) public static void joined(EntityJoinLevelEvent e){
        if(!(e.getLevel() instanceof ServerLevel l))return;
        var n=e.getEntity().getPersistentData();if(n.getBoolean("CampaignResourceDebited"))return;com.yourname.radaraddon.deadlystrike.DsLaunchContext.stampIfPending(e.getEntity());long ship=n.getLong("radaraddon_host_ship");
        if(ship==0)ship=com.yourname.radaraddon.BreadMissileVsSafety.launchShipId(e.getEntity());
        CampaignUnit u=CampaignRuntime.unit(l,ship);
        if(u==null||!(e.getEntity() instanceof net.minecraft.world.entity.projectile.Projectile))return;
        if(CampaignAiPilots.flies(ship))return; // CZ-1: the new AI's virtual rounds: its own rules (GaSense / HeliSense campaign filter), no campaign ammunition
        // Missiles/rockets only (forEntity never returns null, so every cannon shell used to be gated and debited as a missile).
        if(!com.yourname.radaraddon.BreadMissileVsSafety.isMunition(e.getEntity()))return;
        long target=n.getLong("target_ship");
        if(!CampaignBodies.permits(l,ship,target)){e.setCanceled(true);return;}
        if(!n.getBoolean("CampaignResourceDebited")){
            n.putBoolean("CampaignResourceDebited",true);u.ammo=Math.max(0,u.ammo-1);CampaignSavedData.get(l).setDirty();
        }
    }

    @SubscribeEvent public static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent e){CampaignIntel.reset(e.getEntity().getUUID());}
    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent e){CampaignIntel.reset(e.getEntity().getUUID());}
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent e){
        if(e.getEntity() instanceof net.minecraft.server.level.ServerPlayer p)
            CampaignIntel.reset(p.getUUID());
    }
}
