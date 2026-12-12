package com.yourname.radaraddon.client.eo;

import net.minecraft.client.Minecraft;

public final class EoSubviewBudget {
    private static final EoSubviewSchedule SCHEDULE=new EoSubviewSchedule();
    private static Object world;
    private static long start;
    private EoSubviewBudget(){}
    public static boolean claim(String id,int priority){
        return claim(id,priority,false);
    }
    /** Only the active central flight seeker requests the faster, still globally serialized budget. */
    public static boolean claim(String id,int priority,boolean focused){
        Object current=Minecraft.getInstance().level;
        if(world!=current){world=current;SCHEDULE.reset();}
        if(current==null)return false;
        long now=System.nanoTime();if(!SCHEDULE.claim(id,priority,now,focused))return false;start=now;return true;
    }
    public static void finish(){SCHEDULE.finish(System.nanoTime()-start);}
    public static String diagnostics(){return "副视图="+SCHEDULE.granted+" 延后="+SCHEDULE.deferred+" 累计ms="+SCHEDULE.totalNanos/1_000_000;}
}
