package com.yourname.radaraddon.combat;

import com.yourname.radaraddon.ai.AiInfoName;
import com.yourname.radaraddon.ai.ship.core.ShipCores;
import com.yourname.radaraddon.arena.ArenaSide;
import com.yourname.radaraddon.arena.ArenaTeamRegistry;
import com.yourname.radaraddon.campaign.CampaignCombat;
import com.yourname.radaraddon.campaign.CampaignIntel;
import com.yourname.radaraddon.campaign.FriendlyArmor;
import com.yourname.radaraddon.campaign.soldier.SoldierBody;
import com.yourname.radaraddon.campaign.soldier.SoldierSide;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.compat.taov.TaovFactionBridge;
import com.yourname.radaraddon.network.HitMarkerPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.vs2.FarCoordEntityGuard;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.Util;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

@Mod.EventBusSubscriber(modid="radaraddon")
public final class HitMarkerServer {
    // One timestamp per connected shooter and category. An enemy hit must not mask an immediate warning.
    private static final Map<UUID,Long> LAST=new HashMap<>();
    private static final Map<UUID,Long> WARNED=new HashMap<>();
    private static final Map<UUID,HitMarkerContact> CONTACTS=new ConcurrentHashMap<>();
    private static final long HULL_MEMORY=1200, BODY_MEMORY=20;
    private static final Map<Long,HitMarkerLoss> DESTROYED=new LinkedHashMap<>();
    private static final Map<UUID,HitMarkerLoss> DEATHS=new LinkedHashMap<>();
    private HitMarkerServer() {}

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event){
        LAST.remove(event.getEntity().getUUID());
        WARNED.remove(event.getEntity().getUUID());
        CONTACTS.remove(event.getEntity().getUUID());
    }
    @SubscribeEvent public static synchronized void stop(ServerStoppedEvent event){
        LAST.clear();
        WARNED.clear();
        CONTACTS.clear();
        DESTROYED.clear();
        DEATHS.clear();
    }
    public static synchronized void pooled(long id){
        DESTROYED.remove(id);
        CONTACTS.values().removeIf(c->c.source()==id || c.target()==id);
    }

    // Up to 1024 identities each. Hulls expire on pool reuse or after a minute, bodies after the death animation.
    private static synchronized <T> boolean duplicate(Map<T,HitMarkerLoss> seen,T id,long tick,long lifetime,boolean kill,UUID friendly){
        var prior=seen.get(id);
        if(prior!=null){
            if(prior.active(tick,lifetime))return true;
            seen.remove(id);
        }
        if(kill){
            if(seen.size()>=1024)seen.remove(seen.keySet().iterator().next());
            seen.put(id,new HitMarkerLoss(tick,friendly));
        }
        return false;
    }

    // A later settlement callback may have neither the launch hull nor the destroyed hull's attachments.
    private static synchronized boolean friendlyAtLoss(UUID shooter,long target,long tick){
        var loss=DESTROYED.get(target);
        if(loss!=null && loss.active(tick,HULL_MEMORY) && shooter.equals(loss.friendly()))return true;
        var last=CONTACTS.get(shooter);
        return last!=null && last.target()==target && last.tick()==tick && last.friendly();
    }

    private static ServerPlayer online(ServerLevel level,UUID id){
        if(id==null)return null;
        var p=level.getServer().getPlayerList().getPlayer(id);
        return p==null || p.serverLevel()!=level || p.connection==null || p.isSpectator()
                || FarCoordEntityGuard.isForgeFakePlayer(p) ? null : p;
    }
    private static void send(ServerPlayer p,byte kind,String unitName){
        long now=Util.getMillis();
        var times=kind==HitMarkerPacket.FRIENDLY_HIT || kind==HitMarkerPacket.FRIENDLY_KILL ? WARNED : LAST;
        Long last=times.get(p.getUUID());
        if(kind!=HitMarkerPacket.KILL && kind!=HitMarkerPacket.FRIENDLY_KILL && last!=null && now-last<60)return;
        times.put(p.getUUID(),now);
        RadarAddonNetwork.INSTANCE.send(PacketDistributor.PLAYER.with(()->p),new HitMarkerPacket(kind,unitName));
    }

    private static boolean sameSide(ServerPlayer p,ServerPlayer other){
        if(p==other || p.isAlliedTo(other))return true;
        var side=ArenaTeamRegistry.sideOfPlayerRaw(p.getUUID());
        if(side!=ArenaSide.NONE && side==ArenaTeamRegistry.sideOfPlayerRaw(other.getUUID()))return true;
        String team=TaovFactionBridge.teamKey(p);
        return team!=null && !team.isBlank() && team.equals(TaovFactionBridge.teamKey(other));
    }
    /** Shared by hit markers and settlement, including globally friendly armor with an offline contributor. */
    public static boolean friendlyHull(ServerLevel level,ServerPlayer p,long source,long target){
        if(target<=0)return false;
        if(TaovAllyIff.isPlayerSideAi(level,target) || FriendlyArmor.armorSide(level,target)>0)return true;
        if(p==null || p.serverLevel()!=level)return false;
        if(source<=0 && friendlyAtLoss(p.getUUID(),target,level.getGameTime()))return true;
        long aboard=CampaignIntel.playerShip(p);
        if(source<=0)source=aboard;
        if(source==target || target==aboard)return true;
        if(aboard>0 && aboard!=source && new TargetIff(aboard,0).friendly(level,target))return true;
        var side=ArenaTeamRegistry.sideOfShipRaw(target);
        if(side!=ArenaSide.NONE && (side==ArenaTeamRegistry.sideOfShipRaw(source)
                || side==ArenaTeamRegistry.sideOfPlayerRaw(p.getUUID())))return true;
        // The targeting helper also excludes dead players and spectators. Neither is itself a faction.
        if(new TargetIff(source,0).friendly(level,target)
                || p.isAlive() && !p.isSpectator() && TaovAllyIff.isFriendlyPlayer(level,target,p))return true;
        for(var crew:level.players())
            if(crew!=p && !crew.isSpectator() && !FarCoordEntityGuard.isForgeFakePlayer(crew)
                    && CampaignIntel.playerShip(crew)==target && sameSide(p,crew))return true;
        var owner=ShipCores.ownerOf(level,target);
        if(owner==null)return false;
        var other=online(level,owner);
        return p.getUUID().equals(owner) || other!=null && sameSide(p,other);
    }

    @SubscribeEvent public static void damage(ShipDamageEvent event){
        if(event.level==null || event.targetShipId<=0 || event.targetShipId==event.attackerShipId
                || !(event.amount>0) || !Double.isFinite(event.amount) || event.kind==ShipDamageKind.SINK)return;
        long source=event.attackerShipId;
        if(source<=0)source=ShipDamageEvents.launchAtHit(event.level,event.targetShipId,event.gameTime);
        UUID owner=event.attackerPlayer!=null ? event.attackerPlayer.getUUID()
                : CampaignCombat.crew(event.level,source,event.targetShipId,event.gameTime);
        vehicle(event.level,owner,source,event.targetShipId,false);
    }

    public static void vehicle(ServerLevel level,UUID attacker,long source,long target,boolean kill){
        if(level==null || target<=0 || target==source)return;
        if(attacker==null)attacker=CampaignCombat.crew(level,source);
        var p=online(level,attacker);
        if(p==null || target==CampaignIntel.playerShip(p))return;
        if(kill){
            confirmed(level,attacker,target,friendlyHull(level,p,source,target),"");
            return;
        }
        long tick=level.getGameTime();
        if(duplicate(DESTROYED,target,tick,HULL_MEMORY,false,null))return;
        // One last damage contact per shooter. Reuse its IFF only for this exact pair in the same tick.
        var contact=CONTACTS.get(attacker);
        if(contact==null || contact.tick()!=tick || contact.source()!=source || contact.target()!=target){
            contact=new HitMarkerContact(source,target,tick,friendlyHull(level,p,source,target));
            CONTACTS.put(attacker,contact);
        }
        send(p,contact.friendly()?HitMarkerPacket.FRIENDLY_HIT:HitMarkerPacket.VEHICLE_HIT,"");
    }

    /** Campaign units without a physical hull are already guarded by CampaignUnit.settled. */
    public static void confirmed(ServerLevel level,UUID attacker,long target,boolean friendly,String name){
        var p=online(level,attacker);
        if(p==null || target>0 && target==CampaignIntel.playerShip(p))return;
        // Different destruction callbacks may confirm the same hull. Never rate-limit distinct kills.
        if(target>0 && duplicate(DESTROYED,target,level.getGameTime(),HULL_MEMORY,true,friendly?attacker:null))return;
        if(friendly && (name==null || name.isBlank())){
            var ship=target>0?VsPhysics.loadedShipById(level,target):null;
            name=AiInfoName.of(ship);
            if(name.isBlank())name=VsPhysics.shipName(ship);
            if(name.isBlank() || name.startsWith("ai_"))name=target>0?"载具 #"+target:"战区单位";
        }
        send(p,friendly?HitMarkerPacket.FRIENDLY_KILL:HitMarkerPacket.KILL,name);
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void hit(LivingDamageEvent event){
        if(!event.isCanceled() && event.getAmount()>0)living(event.getEntity(),event.getSource(),false);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void death(LivingDeathEvent event){
        if(!event.isCanceled())living(event.getEntity(),event.getSource(),true);
    }
    private static void living(LivingEntity victim,DamageSource damage,boolean kill){
        if(!(victim.level() instanceof ServerLevel level))return;
        boolean friendly=false;
        if(victim instanceof SoldierBody soldier){
            friendly=soldier.side()==SoldierSide.FRIENDLY;
            if(!friendly && soldier.side()!=SoldierSide.ENEMY)return;
        }else if(!(victim instanceof ServerPlayer || victim instanceof Enemy
                || victim instanceof Mob mob && (mob.getTarget()!=null || mob.isPassenger())))return;

        var direct=damage.getDirectEntity();
        var firing=damage.getEntity();
        if(direct==null && firing==null)return;
        long source=direct instanceof LivingEntity ? 0 : ShipDamageEvents.launchShipOf(direct);
        UUID id=firing instanceof ServerPlayer player ? player.getUUID()
                : direct instanceof LivingEntity && !(direct instanceof ServerPlayer) ? null : CampaignCombat.owner(direct);
        if(id==null && firing!=direct && !(firing instanceof LivingEntity))id=CampaignCombat.owner(firing);
        if(id==null && source>0)id=CampaignCombat.crew(level,source);
        var p=online(level,id);
        if(p==null || victim==p)return;
        if(victim instanceof OwnableEntity pet && id.equals(pet.getOwnerUUID()))return;
        if(source<=0)source=CampaignIntel.playerShip(p);
        long target=0;
        if(victim instanceof ServerPlayer other){
            if(other.isSpectator() || FarCoordEntityGuard.isForgeFakePlayer(other))return;
            friendly=sameSide(p,other);
            target=CampaignIntel.playerShip(other);
        }else if(victim.isPassenger()){
            target=VsPhysics.shipId(VsPhysics.seatedShip(victim));
        }
        if(duplicate(DEATHS,victim.getUUID(),level.getGameTime(),BODY_MEMORY,kill,null))return;
        friendly=friendly || p.isAlliedTo(victim) || friendlyHull(level,p,source,target);
        if(friendly){
            String name=kill ? victim instanceof SoldierBody && !victim.hasCustomName() ? "步兵" : victim.getName().getString() : "";
            send(p,kill?HitMarkerPacket.FRIENDLY_KILL:HitMarkerPacket.FRIENDLY_HIT,name);
        }else send(p,kill?HitMarkerPacket.KILL:HitMarkerPacket.HIT,"");
    }
}

record HitMarkerContact(long source,long target,long tick,boolean friendly) {}
record HitMarkerLoss(long tick,UUID friendly) {
    boolean active(long now,long lifetime){return now>=tick && now-tick<lifetime;}
}
