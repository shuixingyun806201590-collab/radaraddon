package com.yourname.radaraddon.eo;

import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.eo.net.EoTvIntentPacket;

/**
 * The only MITL (man-in-the-loop) channel since EO-R1: one UUID-addressed, session/sequence-checked packet.
 * <ul>
 *   <li>EO TV rounds: the launch operator flies them ({@link OpticalWeaponService#steerTelevision}).</li>
 *   <li>Non-EO rounds (bread TV/cruise/glide/JDAM/laser weapons flown from the chase camera): only the round the
 *       player is currently chasing; the direction is stored on the round ({@code LaserSpotGuidance} manual aim)
 *       and on the chase session so it survives the round leaving loaded chunks.</li>
 * </ul>
 */
public final class EoTvSessions {
    private static final Map<ServerLevel,Map<UUID,EoControlSession>> WORLDS=new WeakHashMap<>();
    /** Farthest a chased non-EO round may be from its pilot (same as the old manual-steer channel). */
    public static final double LEGACY_RANGE=8192.0;
    private EoTvSessions(){}
    public static void handle(ServerPlayer player,EoTvIntentPacket p){
        ServerLevel level=player.serverLevel();
        if(!OpticalTargetRef.finite(p.direction()))return;
        Entity missile=resolve(level,p.missile());
        var contract=missile==null?null:OpticalWeaponService.flightContext(missile);
        boolean optical=missile!=null&&OpticalWeaponService.owns(missile);
        if(optical&&(contract==null||contract.mode()!=WeaponSeekerMode.TV||!player.getUUID().equals(contract.operator())))return;
        if(!optical&&!chasing(player,missile))return;
        if(optical&&!missile.isAlive())return;
        Map<UUID,EoControlSession> sessions=WORLDS.computeIfAbsent(level,l->new HashMap<>());
        if(p.begin()){
            sessions.entrySet().removeIf(e->resolve(level,e.getKey())==null&&!e.getKey().equals(p.missile()));
            if(sessions.size()>=256&&!sessions.containsKey(p.missile()))return;
            var session=sessions.computeIfAbsent(p.missile(),id->new EoControlSession());
            if(session.open(player.getUUID(),p.session())==null)return;
        }
        var session=sessions.get(p.missile());if(session==null||!session.accept(player.getUUID(),p.session(),p.sequence()))return;
        if(optical){
            if(p.clear()){
                session.close();
                com.yourname.radaraddon.guidance.optical.AnalyticalOpticalSeeker.handoffFromManualTv(
                        com.yourname.radaraddon.guidance.optical.AnalyticalSeekerStateCache.of(missile).template,
                        4.0f, 3.0f, missile.getDeltaMovement(),
                        0.18 + 0.82 * OpticalEnvironment.clamp(OpticalEnvironment.daylight(level.getDayTime())),
                        level.getGameTime());
                return;
            }
            if(p.direction().lengthSqr()<1e-10)return;
            OpticalWeaponService.steerTelevision(missile,player.getUUID(),p.direction().normalize());
            return;
        }
        legacy(player,missile,p,session);
    }
    /** Chase-camera MITL for a non-EO round. Missing entity (outside loaded chunks): keep the aim on the chase session. */
    private static void legacy(ServerPlayer player,Entity missile,EoTvIntentPacket p,EoControlSession session){
        var d=p.direction();
        if(p.clear()){
            if(missile!=null)com.yourname.radaraddon.guidance.LaserSpotGuidance.clearManualAim(missile);
            session.close();return;
        }
        if(d.lengthSqr()<1e-10)return;
        var n=d.normalize();
        com.yourname.radaraddon.MissileChaseChunkSupport.setSessionAim(player.getUUID(),n.x,n.y,n.z);
        if(missile==null||!missile.isAlive())return;
        if(missile.position().distanceToSqr(player.position())>LEGACY_RANGE*LEGACY_RANGE||!steerable(missile))return;
        com.yourname.radaraddon.guidance.LaserSpotGuidance.setManualAim(missile,n.x,n.y,n.z);
    }
    /** The round must be this player's current chase target (entity id of the chase session). */
    private static boolean chasing(ServerPlayer player,Entity missile){
        var tag=player.getPersistentData();
        if(!tag.getBoolean("missile_chase_cam")||!tag.contains("missile_chase_eid"))return false;
        return missile==null||tag.getInt("missile_chase_eid")==missile.getId();
    }
    static boolean steerable(Entity e){
        if(e.getPersistentData().getBoolean(com.yourname.radaraddon.guidance.LaserSpotGuidance.NBT_FROM_POD))return true;
        String n=e.getClass().getSimpleName().toLowerCase();
        return n.contains("missile")||n.contains("jdam")||n.contains("bomb")||n.contains("tanshe")||n.contains("rocket")
                ||n.contains("cruise")||n.contains("agm")||n.contains("arm")||n.contains("penetrat")||n.contains("antitank");
    }
    private static Entity resolve(ServerLevel level,UUID id){
        if(id==null)return null;
        Entity e=ActiveMissileIndex.resolve(level,id);
        return e!=null?e:level.getEntity(id);
    }
    public static void clear(ServerLevel level){WORLDS.remove(level);}
    public static void logout(UUID player){for(var map:WORLDS.values())for(var session:map.values())if(player.equals(session.operator()))session.close();}
}
