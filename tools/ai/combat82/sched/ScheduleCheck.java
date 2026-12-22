package com.yourname.radaraddon.server.vsr;

import com.yourname.radaraddon.ai.AirScanPeriod;
import com.yourname.radaraddon.vsr.ShipRenderHealPlan;

/** Run via check.py. No Forge or runtime mods required. */
public final class ScheduleCheck {
    static int checks;
    static void require(boolean ok) { checks++; if (!ok) throw new AssertionError("check "+checks); }

    public static void main(String[] args) {
        ShipRetryQueue<Integer> q = new ShipRetryQueue<>();
        q.add(911, 8);
        q.add(20, 1);
        q.add(20, 2);
        require(q.next(19)==null);
        int blocked = q.next(20);
        q.add(21, blocked);
        require(q.next(20)==2);
        require(q.next(20)==null);
        require(q.next(21)==1);
        require(q.size()==1);
        q.clear();
        require(q.next(999)==null);
        for (int pressure=0; pressure<=2; pressure++) {
            for (int pass=0;pass<3;pass++) for (int item=0;item<136;item++)
                q.add(ShipRenderHealPlan.STEP_TICKS[pass], 136*pass+item);
            int cap = ShipRetryQueue.sends(pressure);
            require(cap == new int[]{8,3,1}[pressure]);
            int peak=0, done=0;
            for(int now=0;now<500;now++) {
                int sent=0;
                while(sent<cap){
                    Integer due=q.next(now);
                    if(due==null)break;
                    require(due == done);
                    require(now >= ShipRenderHealPlan.STEP_TICKS[done/136]);
                    sent++;done++;
                }
                peak=Math.max(peak,sent);
            }
            require(peak == cap && done == 408 && q.size()==0);
            System.out.println("pressure="+pressure+" jobs="+done+" peak="+peak);
        }
        ShipRenderHealPlan plan=new ShipRenderHealPlan();
        long[] fleet=new long[30];
        for(int i=0;i<fleet.length;i++)fleet[i]=i+1;
        plan.observe(0,fleet,fleet.length);
        long[] id=new long[1];
        int[] step=new int[2], calls=new int[31];
        for (int tick=0;tick<=850;tick++) {
            if (plan.due(tick,id,step)==1) require(calls[(int)id[0]]++==step[0]);
        }
        for (long ship:fleet) require(calls[(int)ship]==5);
        long[] previous=new long[31];
        int peak=0;
        for (long now=1;now<=100;now++) {
            int count=0;
            for(long ship:fleet)if(AirScanPeriod.due(now,previous[(int)ship],ship,20)){
                require(!AirScanPeriod.due(now,now,ship,20));
                count++;
                previous[(int)ship]=now;
            }
            peak=Math.max(peak,count);
        }
        require(peak==2);
        require(AirScanPeriod.due(0,-20,983,20));
        require(AirScanPeriod.due(2,40,923,20));
        require(AirScanPeriod.due(42,38,41,20));
        require(!AirScanPeriod.due(42,41,41,20));
        System.out.println("PASS scheduler checks="+checks+" 30 consecutive ships steady scan peak="+peak);
    }
}
