package com.yourname.radaraddon.dhground.client;
public final class FlushReserveCheck {
    public static void main(String[] args) {
        long count=0;
        for(long budget:new long[]{0,1,249999,250000,250001,375000,1000000,2000000,20000000}) {
            long last=budget;
            for(long estimate=0;estimate<=21000000;estimate+=10000) {
                long b=DhGroundUploadPacer.laneBudget(budget,estimate);
                if(b<Math.min(budget,250000)||b>budget||budget-b>budget/2||b>last)throw new AssertionError("budget");
                last=b;count++;
            }
        }
        long estimate=0;
        java.util.Random r=new java.util.Random(11);
        for(int i=0;i<100000;i++) {
            long actual=r.nextInt(100000000);
            long next=DhGroundUploadPacer.flushEstimate(estimate,actual);
            if(next<0||next>20000000||next<Math.min(actual,20000000))throw new AssertionError("estimate");
            if(actual==0&&next!=estimate)throw new AssertionError("empty");
            estimate=next;count++;
        }
        System.out.println(count+" cases PASS");
    }
}
