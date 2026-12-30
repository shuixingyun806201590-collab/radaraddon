package com.yourname.radaraddon.combat;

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
import java.util.Map;
import java.util.UUID;
import java.util.LinkedHashMap;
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
    private static final Map<UUID,Long> LAST=new HashMap<>();
    private static final Map<Long,Long> DESTROYED=new LinkedHashMap<>();
    private HitMarkerServer() {}

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event){
        LAST.remove(event.getEntity().getUUID());
    }
    @SubscribeEvent public static synchronized void stop(ServerStoppedEvent event){
        LAST.clear();
        DESTROYED.clear();
    }
    public static synchronized void pooled(long id){ DESTROYED.remove(id); }

    // Pool cleanup may run separately. Keep at most 1024 completed hull identities.
    private static synchronized boolean duplicate(long id,long tick,boolean kill){
        Long prior=DESTROYED.get(id);
        if(prior!=null){
            if(tick>=prior && tick-prior<1200)return true;
            DESTROYED.remove(id);
        }
        if(kill){
            if(DESTROYED.size()>=1024)DESTROYED.remove(DESTROYED.keySet().iterator().next());
            DESTROYED.put(id,tick);
        }
        return false;
    }

    private static ServerPlayer online(ServerLevel level,UUID id){
        if(id==null)return null;
        var p=level.getServer().getPlayerList().getPlayer(id);
        return p==null || p.serverLevel()!=level || p.connection==null || p.isSpectator()
                || FarCoordEntityGuard.isForgeFakePlayer(p) ? null : p;
    }
    private static boolean cooling(ServerPlayer p,long now){
        var last=LAST.get(p.getUUID());
        return last!=null && now-last<60;
    }
    private static void send(ServerPlayer p,byte kind){
        long now=Util.getMillis();
        if(kind!=HitMarkerPacket.KILL && cooling(p,now))return;
        LAST.put(p.getUUID(),now);
        RadarAddonNetwork.INSTANCE.send(PacketDistributor.PLAYER.with(()->p),new HitMarkerPacket(kind));
    }

    private static boolean sameSide(ServerPlayer p,ServerPlayer other){
        if(p==other || p.isAlliedTo(other))return true;
        var side=ArenaTeamRegistry.sideOfPlayerRaw(p.getUUID());
        if(side!=ArenaSide.NONE && side==ArenaTeamRegistry.sideOfPlayerRaw(other.getUUID()))return true;
        String team=TaovFactionBridge.teamKey(p);
        return team!=null && !team.isEmpty() && team.equals(TaovFactionBridge.teamKey(other));
    }
    private static boolean protectedHull(ServerLevel level,ServerPlayer p,long source,long target){
        long aboard=CampaignIntel.playerShip(p);
        if(source==target || target==aboard)return true;
        if(aboard>0 && aboard!=source && new TargetIff(aboard,0).friendly(level,target))return true;
        var side=ArenaTeamRegistry.sideOfShipRaw(target);
        if(side!=ArenaSide.NONE && (side==ArenaTeamRegistry.sideOfShipRaw(source)
                || side==ArenaTeamRegistry.sideOfPlayerRaw(p.getUUID())))return true;
        if(new TargetIff(source,0).friendly(level,target)
                || TaovAllyIff.isPlayerSideAi(level,target) || FriendlyArmor.armorSide(level,target)>0
                || TaovAllyIff.isFriendlyPlayer(level,target,p))return true;
        if(p.getTeam()!=null){
            for(var crew:level.players())
                if(crew!=p && p.isAlliedTo(crew) && CampaignIntel.playerShip(crew)==target)return true;
        }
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
        if(p==null || !kill && cooling(p,Util.getMillis()))return;
        if(source<=0)source=CampaignIntel.playerShip(p);
        if(protectedHull(level,p,source,target))return;
        // Different destruction callbacks may confirm the same hull. Never rate-limit distinct kills.
        if(duplicate(target,level.getGameTime(),kill))return;
        send(p,kill?HitMarkerPacket.KILL:HitMarkerPacket.VEHICLE_HIT);
    }
    /** Only for a confirmed primary award without a physical hull. */
    public static void confirmed(ServerLevel level,UUID attacker){
        var p=online(level,attacker);
        if(p!=null)send(p,HitMarkerPacket.KILL);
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
        if(victim instanceof SoldierBody soldier){
            if(soldier.side()!=SoldierSide.ENEMY)return;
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
        if(p==null || victim==p || !kill && cooling(p,Util.getMillis()) || p.isAlliedTo(victim))return;
        if(victim instanceof OwnableEntity pet && id.equals(pet.getOwnerUUID()))return;
        if(source<=0)source=CampaignIntel.playerShip(p);
        long target=0;
        if(victim instanceof ServerPlayer other){
            if(other.isSpectator() || sameSide(p,other))return;
            target=CampaignIntel.playerShip(other);
        }else if(victim.isPassenger()){
            target=VsPhysics.shipId(VsPhysics.seatedShip(victim));
        }
        if(target>0 && protectedHull(level,p,source,target))return;
        send(p,kill?HitMarkerPacket.KILL:HitMarkerPacket.HIT);
    }
}
