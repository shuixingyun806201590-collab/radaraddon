package com.yourname.radaraddon.eo;

import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.eo.net.EoTvIntentPacket;

public final class EoTvSessions {
    private static final Map<ServerLevel,Map<UUID,EoControlSession>> WORLDS=new WeakHashMap<>();
    private EoTvSessions(){}
    public static void handle(ServerPlayer player,EoTvIntentPacket p){
        ServerLevel level=player.serverLevel();var missile=ActiveMissileIndex.resolve(level,p.missile());
        if(missile==null||!missile.isAlive()||!OpticalTargetRef.finite(p.direction()))return;
        var contract=OpticalWeaponService.flightContext(missile);
        if(contract==null||contract.mode()!=WeaponSeekerMode.TV||!player.getUUID().equals(contract.operator()))return;
        Map<UUID,EoControlSession> sessions=WORLDS.computeIfAbsent(level,l->new HashMap<>());
        if(p.begin()){
            sessions.entrySet().removeIf(e->ActiveMissileIndex.resolve(level,e.getKey())==null);
            if(sessions.size()>=256&&!sessions.containsKey(p.missile()))return;
            var session=sessions.computeIfAbsent(p.missile(),id->new EoControlSession());
            if(session.open(player.getUUID(),p.session())==null)return;
        }
        var session=sessions.get(p.missile());if(session==null||!session.accept(player.getUUID(),p.session(),p.sequence()))return;
        if(p.clear()){session.close();return;}
        if(p.direction().lengthSqr()<1e-10)return;
        OpticalWeaponService.steerTelevision(missile,player.getUUID(),p.direction().normalize());
    }
    public static void clear(ServerLevel level){WORLDS.remove(level);}
    public static void logout(UUID player){for(var map:WORLDS.values())for(var session:map.values())if(player.equals(session.operator()))session.close();}
}
