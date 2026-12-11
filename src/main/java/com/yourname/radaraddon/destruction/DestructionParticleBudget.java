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
    /**
     * Early check for the same break-particle budget that the server levelEvent
     * Mixin enforces. If it is exhausted, avoid calling levelEvent thousands
     * more times only for its Mixin to cancel them. Do not consume a permit
     * here; suppress() remains the single owner of the count.
     */
    public static boolean exhausted(ServerLevel level) {
        return DEPTH.get() > 0 && tick == level.getServer().getTickCount() && sent >= 32;
    }

    public static boolean suppress(ServerLevel level,int event){
        if(event!=2001||DEPTH.get()==0)return false;
        long now=level.getServer().getTickCount();if(tick!=now){tick=now;sent=0;}
        return sent++>=32;
    }
}
