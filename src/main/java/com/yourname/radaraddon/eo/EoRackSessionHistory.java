package com.yourname.radaraddon.eo;

import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;

/** Retired BEGIN identities outlive disposable rack adapters. Server-thread only and bounded per level. */
public final class EoRackSessionHistory {
    private static final int PLAYERS=512,NONCES=128;
    private static final Map<ServerLevel,LinkedHashMap<UUID,LinkedHashSet<UUID>>> WORLDS=new IdentityHashMap<>();
    private EoRackSessionHistory(){}
    public static boolean retired(ServerLevel level,UUID player,UUID nonce){
        var users=WORLDS.get(level);var nonces=users==null?null:users.get(player);
        return nonce==null||nonces!=null&&nonces.contains(nonce);
    }
    public static void retire(ServerLevel level,UUID player,UUID nonce){
        if(level==null||player==null||nonce==null)return;
        var users=WORLDS.computeIfAbsent(level,key->new LinkedHashMap<>());
        var nonces=users.computeIfAbsent(player,key->new LinkedHashSet<>());
        nonces.add(nonce);
        while(nonces.size()>NONCES)nonces.remove(nonces.iterator().next());
        while(users.size()>PLAYERS)users.remove(users.keySet().iterator().next());
    }
    public static void clear(ServerLevel level){WORLDS.remove(level);}
    public static void clearAll(){WORLDS.clear();}
}
