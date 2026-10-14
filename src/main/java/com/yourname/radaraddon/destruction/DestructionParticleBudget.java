package com.yourname.radaraddon.destruction;

import net.minecraft.server.level.ServerLevel;

/** Only ordinary break particles produced by this service; block updates/drops are never suppressed. */
public final class DestructionParticleBudget {
    private static final ThreadLocal<Integer> DEPTH=ThreadLocal.withInitial(()->0);
    private static long tick=Long.MIN_VALUE;
    private static int sent;
    private DestructionParticleBudget(){}
    static void enter(){DEPTH.set(DEPTH.get()+1);}
    static void leave(){DEPTH.set(Math.max(0,DEPTH.get()-1));}
    public static boolean suppress(ServerLevel level,int event){
        if(event!=2001||DEPTH.get()==0)return false;
        long now=level.getServer().getTickCount();if(tick!=now){tick=now;sent=0;}
        return sent++>=32;
    }
}
