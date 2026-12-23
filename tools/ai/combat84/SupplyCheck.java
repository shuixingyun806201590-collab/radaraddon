package com.yourname.radaraddon.campaign;
public class SupplyCheck {
    static int n;
    static void check(boolean value){n++;if(!value)throw new AssertionError("check "+n);}
    public static void main(String[] args){
        CampaignTickPace pace=new CampaignTickPace();
        long t=1;
        for(int i=0;i<400;i++)check(!pace.begin(t+=50_000_000L));
        check(pace.begin(t+=912_000_000L));
        int blocked=0,streak=0;
        for(int i=0;i<30;i++){
            boolean hold=pace.begin(t+=5_000_000L);
            if(hold){blocked++;streak++;}else streak=0;
            check(streak<=4);
        }
        check(blocked>10 && blocked<20);
        check(!pace.begin(t+=5_350_000_000L));
        for(int i=0;i<500;i++){
            boolean hold=pace.begin(t+=120_000_000L);
            if(hold)streak++;else streak=0;
            check(streak<=4);
        }
        CampaignBudget.begin(true);
        check(!CampaignBudget.fresh()&&!CampaignBudget.room()&&CampaignBudget.remaining()==0L);
        check(CampaignBudget.take()&&!CampaignBudget.take());
        CampaignBudget.begin(false);
        check(CampaignBudget.fresh()&&CampaignBudget.take());
        CampaignBudget.begin(pace);
        CampaignBudget.spike(20);
        CampaignBudget.begin(pace);
        check(!CampaignBudget.take());
        CampaignBudget.begin(new CampaignTickPace());
        check(CampaignBudget.take());
        CampaignSpawnPace first = new CampaignSpawnPace();
        first.spawned(340000, "test", 300_000_000L);
        check(first.admit(340001,"test",false,false,true)==CampaignSpawnPace.COOLDOWN);
        check(new CampaignSpawnPace().admit(1,"test",false,false,true)==CampaignSpawnPace.OK);
        for(int x=-256;x<=256;x++){
            int offset=CampaignBlankPreparation.edge(x);
            for(int near=x-2;near<=x+2;near++){
                int dir=(near>>4)-(x>>4);
                check(dir==0||dir==offset);
            }
        }
        System.out.println("supply and catch-up checks passed "+n);
    }
}