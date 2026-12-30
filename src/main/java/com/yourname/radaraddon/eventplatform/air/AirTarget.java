package com.yourname.radaraddon.eventplatform.air;

import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.aps.ApsInterceptorGuidance;
import com.yourname.radaraddon.aps.CiwsVsTargeting;
import com.yourname.radaraddon.combat.IncomingMunitionFilter;
import com.yourname.radaraddon.eventplatform.EventPlatform;
import com.yourname.radaraddon.eventveh.EventFleet;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import com.yourname.radaraddon.AntiRadiationHelper;
import com.yourname.radaraddon.ai.AiArmThreat;
import com.yourname.radaraddon.ai.AiRadarEvade;
import com.yourname.radaraddon.ai.ArmThreat;
import com.yourname.radaraddon.campaign.CampaignCombat;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.combat.LaunchIdentity;
import com.yourname.radaraddon.flight.MunitionKinematics;
import net.minecraft.world.phys.Vec3;

/** Keep only an identity across ticks. A team switch invalidates the lock even in flight. */
record AirTarget(long ship, UUID entity, UUID life) {
    AirTarget(long ship,UUID entity) {this(ship,entity,null);}
    static AirTarget pick(ServerLevel level, AirNode node) {
        double best=node.range*node.range;
        AirTarget choice=null;
        for (var track:ActiveMissileIndex.query(level,node.center,node.range)) {
            var e=ActiveMissileIndex.resolve(level,track.id);
            if (!incoming(level,node,e)) continue;
            double d=MunitionKinematics.worldPos(e).distanceToSqr(node.center);
            if (d < best) {
                best=d;
                choice=new AirTarget(0,track.id);
            }
        }
        if (choice!=null) return choice;
        for (long ship:EventFleet.ships(level.getServer()).keySet()) {
            var aim=hull(level,node,ship);
            if (aim!=null && aim.dist()*aim.dist()<best) {
                best=aim.dist()*aim.dist();
                choice=new AirTarget(ship,null);
            }
        }
        for (var pilot:level.players()) {
            if (!eligible(pilot,node.side)) continue;
            if (!pilot.isPassenger()) {
                double d=pilot.position().distanceToSqr(node.center);
                if (d<best) {
                    best=d;
                    choice=new AirTarget(0,pilot.getUUID(),EventAir.life(pilot.getUUID()));
                }
            }
        }
        return choice;
    }

    private static boolean eligible(ServerPlayer player,String side) {
        return player.isAlive() && !player.isSpectator() && !player.hasDisconnected()
                && player.server.getPlayerList().getPlayer(player.getUUID())==player
                && AirRules.hostile(side,EventPlatform.team(player));
    }

    private static boolean enemyRound(ServerLevel level,AirNode node,Entity e) {
        if (e==null || !e.isAlive() || IncomingMunitionFilter.matchesMunitionIff(e,AirRules.code(node.side))) return false;
        var srv=level.getServer();
        long launch=AirRules.launchShip(BreadMissileVsSafety.launchShipId(e),LaunchIdentity.hostShip(e),LaunchIdentity.fromShip(e));
        if (launch==0) launch=IncomingMunitionFilter.resolveLaunchShip(level,e);
        var owner=CampaignCombat.owner(e);
        String pilot=EventPlatform.team(srv,owner);
        String side=launch>0 ? EventPlatform.team(srv,EventFleet.owner(srv,launch)) : pilot;
        return AirRules.enemyRound(node.side,side,pilot,LaunchIdentity.stampCode(e));
    }

    private static boolean incoming(ServerLevel level, AirNode node, Entity e) {
        if (!enemyRound(level,node,e) || !ApsInterceptorGuidance.isValidThreat(e)) return false;
        var pos=MunitionKinematics.worldPos(e);
        var v=MunitionKinematics.worldDelta(e);
        return node.center.subtract(pos).dot(v)>0;
    }

    static boolean evade(ServerLevel level,AirNode node) {
        var radar=node.radar.getCenter();
        long now=level.getGameTime(),before=node.cycle.mute;
        for (var snap:ActiveMissileIndex.query(level,radar,CombatRangeConfig.ESM_MISSILE)) {
            var shot=ActiveMissileIndex.resolve(level,snap.id());
            if (shot==null || !AntiRadiationHelper.isArm(shot) || AntiRadiationHelper.hasLostLock(shot)
                    || !node.radar.equals(AntiRadiationHelper.getEmitterBlockPos(shot))
                    || !enemyRound(level,node,shot)) continue;
            var pos=MunitionKinematics.worldPos(shot);
            var velocity=MunitionKinematics.worldDelta(shot);
            if (!(radar.subtract(pos).dot(velocity)>0)) continue;
            double dist=radar.distanceTo(pos);
            int eta=AiArmThreat.eta(pos,velocity,radar,Vec3.ZERO,dist);
            node.cycle.evade(now,AiRadarEvade.untilFor(new ArmThreat(snap.id(),dist,0,eta),now));
            AirSite.radiate(level,node,false);
            AntiRadiationHelper.loseLock(shot);
        }
        return before!=node.cycle.mute;
    }

    static CiwsVsTargeting.Aim hull(ServerLevel level,AirNode node,long id) {
        if (id<=0) return null;
        var srv=level.getServer();
        UUID owner=EventFleet.owner(srv,id);
        if (owner==null || !AirRules.hostile(node.side,EventPlatform.team(srv,owner))) return null;
        Object hull=VsPhysics.loadedShipById(level,id);
        if (hull==null) return null;
        var pos=VsPhysics.worldPos(hull);
        if (pos==null || !(pos.distanceToSqr(node.center)<=node.range*node.range)) return null;
        return new CiwsVsTargeting.Aim(id,pos,VsPhysics.linearVelocity(hull).scale(.05),true,pos.distanceTo(node.center));
    }

    Entity contact(ServerLevel level,AirNode node) {
        if (entity==null) return null;
        Entity e=level.getEntity(entity);
        if (e instanceof ServerPlayer pilot) {
            if (life==null || !life.equals(EventAir.life(entity)) || !eligible(pilot,node.side) || pilot.isPassenger()) return null;
        } else {
            if (life!=null) return null;
            if (e==null) e=ActiveMissileIndex.resolve(level,entity);
            if (!incoming(level,node,e)) return null;
        }
        return e.distanceToSqr(node.center)<=node.range*node.range ? e:null;
    }

    Vec3 point(ServerLevel level,AirNode node) {
        if (ship>0) {
            var aim=hull(level,node,ship);
            return aim==null?null:aim.pos();
        }
        var e=contact(level,node);
        return e==null?null:e.position().add(0,e.getBbHeight()*.5,0);
    }

    void write(CompoundTag tag) {
        tag.putLong("eventHull",ship);
        if (entity!=null) tag.putUUID("eventTrack",entity);
        if (life!=null) tag.putUUID("eventLife",life);
    }
    static AirTarget read(CompoundTag tag) {
        return new AirTarget(tag.getLong("eventHull"),tag.hasUUID("eventTrack")?tag.getUUID("eventTrack"):null,
                tag.hasUUID("eventLife")?tag.getUUID("eventLife"):null);
    }
}
