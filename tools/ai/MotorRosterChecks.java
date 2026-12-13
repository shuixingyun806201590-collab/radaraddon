package com.yourname.radaraddon.campaign;

import java.util.List;
import static com.yourname.radaraddon.campaign.MotorRoster.*;

public class MotorRosterChecks {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        long[] slots=reconcile(new long[0],5,0,0);
        check(waitTicks(slots,5)==0);
        slots=reconcile(slots,10,11,0);
        check(waitTicks(slots,12009)==1);
        check(waitTicks(slots.clone(),12010)==0);
        slots=reconcile(slots,12010,11,22);
        check(waitTicks(slots,50000)==Long.MAX_VALUE);
        check(java.util.Arrays.equals(slots,reconcile(slots,12011,22,11)));
        slots=reconcile(slots,13000,22,0);
        slots=reconcile(slots,15000,0,0);
        check(waitTicks(slots,24999)==1);
        slots=reconcile(slots,25000,33,0);
        check(waitTicks(slots,25000)==2000);
        check(waitTicks(reconcile(new long[0],100,44,0),100)==12000);
        int[] border={0,0,100,0,100,100,0,100};
        var sites=List.of(new int[]{25,50,1},new int[]{75,50,0});
        int[] left=OperationGeometry.district(border,25,50,sites);
        int[] right=OperationGeometry.district(border,75,50,sites);
        check(left.length==8&&right.length==8);
        for(int i=0;i<8;i+=2)check(left[i]<=50&&right[i]>=50);
        System.out.println("Roster and district checks passed");
    }
}
