package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.munition.MissileSmokeBudget;
import com.yourname.radaraddon.debug.AirCombatProbe;
import java.util.UUID;
import net.minecraft.world.entity.Entity;

public final class PlumeRegression {
    private static void submission() {
        var entity=new Entity();
        var level=entity.level();
        var id=entity.getUUID();
        var collision=new UUID(29,0);
        AirCombatProbe.enable(true);
        MissileSmokeBudget.setCamera(level, 1,2,3);
        if(MissileSmokeBudget.cameraDistanceSquared(level,4,6,3)!=25)throw new AssertionError("distance");
        AirMissilePlume.visual(level, 0,0,0,entity);
        AirMissilePlume.visual(level, 0,0,0,entity);
        if(level.count!=3 || MissileSmokeBudget.reservedAlive()!=2)throw new AssertionError("duplicate FX");
        long[] data=new long[AirCombatProbe.WORDS];
        AirCombatProbe.drain(data,0);
        if(data[9]!=(6L | 3L<<32))throw new AssertionError("plume counters");
        if(!MissileSmokeBudget.beginPlume(level,0,collision) || MissileSmokeBudget.beginPlume(level,0,id))
            throw new AssertionError("identity collision");
        if(!MissileSmokeBudget.beginPlume(level,1,id))throw new AssertionError("new tick");
        level.tick++;
        AirMissilePlume.visual(level,3,0,0,entity);
        if(level.count!=3)throw new AssertionError("proxy plus live FX");
        if(!MissileSmokeBudget.beginPlume(level,0,id))throw new AssertionError("time reset");
        if(!MissileSmokeBudget.beginPlume(new Object(),0,id))throw new AssertionError("world change");
        MissileSmokeBudget.clear();
        AirCombatProbe.enable(false);
    }

    public static void main(String[] args) {
        submission();
        for(int phase=-12;phase<12;phase++) {
            for(int interval : new int[]{1,2,4,6}) {
                int metres=switch(interval){case 1->30;case 2->110;case 4->300;default->810;};
                for(int pressure=0;pressure<=2;pressure++) {
                    int core=0, smoke=0;
                    for(int age=0;age<144;age++) {
                        long tick=age+2400L-phase;
                        int mask=RocketPlumeBudget.mask(tick,age,phase,metres*metres,pressure);
                        int fallback=RocketPlumeBudget.fallbackSmoke(age,metres*metres,pressure);
                        int expected=pressure==0 || age<3 ? 2 : pressure==2 && metres==30 && age%2==1 ? 0 : 1;
                        if(fallback!=expected)throw new AssertionError("fallback");
                        if((pressure==0||age<3) && mask!=(age%2==0?3:1))throw new AssertionError("launch");
                        if((mask&1)!=0)core++;
                        if((mask&2)!=0 && Math.floorMod(tick+phase,interval)==0)smoke++;
                    }
                    int unthrottled=144/Math.max(2,interval);
                    if(core!=(interval==1||pressure==0?144:pressure==1?73:50))throw new AssertionError("core");
                    if(smoke<unthrottled/(pressure+1) || smoke>unthrottled/(pressure+1)+2)
                        throw new AssertionError("smoke starvation or overproduction");
                }
            }
        }
        System.out.println("PASS 41472 plume decisions, all 4 distance bands, 3 pressure tiers and signed phases");
    }
}
