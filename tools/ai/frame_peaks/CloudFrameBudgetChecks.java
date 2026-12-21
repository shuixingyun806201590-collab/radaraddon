package com.yourname.radaraddon.dhground.client.cloud;

/** Synthetic RenderLevel samples. Run with -ea. */
public class CloudFrameBudgetChecks {
    private static final CloudFrameBudget budget = new CloudFrameBudget();
    private static long now = 1_000_000;
    private static int advance(int n, int intervalMs) {
        int actual = -1;
        while(n-- > 0) actual=budget.sample(now+=intervalMs*1_000_000L,2560,1511,2,true);
        return actual;
    }

    public static void main(String[] args) {
        for(int i=0;i<8;i++){
            assert advance(119,10)==2;
            assert advance(1,100)==2;
        }
        budget.reset();
        assert advance(330,16)==2;
        assert advance(1,16)==1;
        assert advance(1000,12)==1;
        assert advance(1100,8)==1;
        assert advance(240,8)==2;
        assert advance(480,18)==1;
        assert budget.sample(now+=10_000_000L,2560,1511,0,true)==0;
        assert budget.sample(now+=10_000_000L,2560,1511,2,true)==2;
        for(int i=0;i<480;i++) {
            assert budget.sample(now+=20_000_000L,2560,1511,2,false)==2;
            assert budget.sample(now+=20_000_000L,1280,720,2,true)==2;
        }
        System.out.println("PASS cloud budget stalls, sustained pressure, recovery, inactive and small screens");
    }
}
