package com.yourname.radaraddon.eventplatform.air;

import com.yourname.radaraddon.ActiveMissileIndex;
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
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;

/** Keep only an identity across ticks. A team switch invalidates the lock even in flight. */
record AirTarget(long ship, UUID entity) {
    static AirTarget pick(ServerLevel level, AirNode node) {
        double best=node.range*node.range;
        AirTarget choice=null;
        for (var track:ActiveMissileIndex.query(level,node.center,node.range)) {
            var e=ActiveMissileIndex.resolve(level,track.id);
            if (!incoming(level,node,e)) continue;
            double d=e.position().distanceToSqr(node.center);
            if (d < best) {
                best=d;
                choice=new AirTarget(0,track.id);
            }
        }
        if (choice!=null) return choice;
        for (var pilot:level.players()) {
            if (!eligible(pilot,node.side)) continue;
            long ship=EventFleet.primary(level.getServer(),pilot.getUUID());
            if (ship>0) {
                var aim=hull(level,node,ship);
                if (aim!=null && aim.dist()*aim.dist()<best) {
                    best=aim.dist()*aim.dist();
                    choice=new AirTarget(ship,null);
                }
            }
            if (!node.close && !pilot.isPassenger()) {
                double d=pilot.position().distanceToSqr(node.center);
                if (d<best) {
                    best=d;
                    choice=new AirTarget(0,pilot.getUUID());
                }
            }
        }
        return choice;
    }

    private static boolean eligible(ServerPlayer player,String side) {
        return player.isAlive() && !player.isSpectator() && AirRules.hostile(side,EventPlatform.team(player));
    }

    private static boolean incoming(ServerLevel level, AirNode node, Entity e) {
        if (e==null || !e.isAlive() || !ApsInterceptorGuidance.isValidThreat(e)
                || IncomingMunitionFilter.matchesMunitionIff(e,AirRules.code(node.side))
                || node.center.subtract(e.position()).dot(e.getDeltaMovement())<=0) return false;
        var srv=level.getServer();
        long launch=IncomingMunitionFilter.resolveLaunchShip(level,e);
        var owner=launch<=0?null:EventFleet.owner(srv,launch);
        if (owner==null && e instanceof Projectile p && p.getOwner() instanceof ServerPlayer user) owner=user.getUUID();
        return owner!=null && AirRules.hostile(node.side,EventPlatform.team(srv,owner));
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
            if (node.close || !eligible(pilot,node.side) || pilot.isPassenger()) return null;
        } else {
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
    }
    static AirTarget read(CompoundTag tag) {
        return new AirTarget(tag.getLong("eventHull"),tag.hasUUID("eventTrack")?tag.getUUID("eventTrack"):null);
    }
}
