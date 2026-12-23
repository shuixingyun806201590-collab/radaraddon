package com.yourname.radaraddon.campaign;

public class PacerCheck {
    public static void main(String[] args) {
        long ms=1_000_000;
        if (CampaignJournalPacer.delay(4096,0,0,false,1,0)!=0) throw new AssertionError();
        for (int i=0;i<3;i++) {
            if(CampaignJournalPacer.delay(4096,8*ms,i,false,-1,0)!=0) throw new AssertionError();
            if(CampaignJournalPacer.delay(4096,8*ms,i,true,-1,0)!=0) throw new AssertionError();
            if(CampaignJournalPacer.delay(4096,0,i,true,0,0)!=20*ms) throw new AssertionError();
            if(CampaignJournalPacer.delay(4096,0,i,true,0,1500*ms)!=6144000) throw new AssertionError();
        }
        long total=0;
        for (int i=0;i<500;i++)total+=CampaignJournalPacer.delay(0,0,2,true,0,total);
        if(total!=1500*ms) throw new AssertionError("burst cap");
        if(CampaignJournalPacer.delay(4096,0,2,false,-1,0)!=3072000) throw new AssertionError();
        if(CampaignJournalPacer.delay(4096,0,1,false,-1,0)!=1024000) throw new AssertionError();
        System.out.println("PASS healthy, pressure, emergency, bounded assembly deferral, progress");
    }
}
