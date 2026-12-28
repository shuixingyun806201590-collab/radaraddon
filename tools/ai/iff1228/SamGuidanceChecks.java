package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ew.EwBurnThrough;
import com.yourname.radaraddon.sensor.RadarQuery;
import net.minecraft.world.phys.Vec3;
import net.minecraft.nbt.CompoundTag;

public final class SamGuidanceChecks {
    static int checks;
    static void check(boolean ok) {
        ++checks;
        if (!ok) throw new AssertionError("SAM " + checks);
    }
    static int interrupted(CampaignConfig c, boolean tor, boolean pitbull, boolean notch,
                           boolean chaff, boolean clutter, double noise) {
        double risk=CampaignSamRules.interruption(c,tor,pitbull,notch,chaff,clutter,noise);
        int misses=0;
        for(int i=1;i<=100000;i++)
            if(CampaignSamRules.roll(43,1234,i,90)<risk) misses++;
        return misses;
    }
    public static void main(String[] args) {
        CampaignConfig c=new CampaignConfig();
        c.load(new CompoundTag());
        double pac=CampaignSamRules.burn(c,false),tor=CampaignSamRules.burn(c,true);
        check(pac==2340 && tor==450);
        check(!CampaignSamRules.canGoActive(false,false,10));
        check(!CampaignSamRules.canGoActive(true,true,10));
        check(!CampaignSamRules.canGoActive(false,true,1200*1200));
        check(CampaignSamRules.canGoActive(false,true,1199*1199));
        var radar=new CampaignSamRadar.Channel();
        check(!radar.fresh(0));
        check(!radar.sustainedCrossing(0,100,0));
        check(!radar.sustainedCrossing(10,100,13));
        check(radar.sustainedCrossing(20,100,13));
        check(!radar.sustainedCrossing(30,100,14));
        check(!radar.sustainedCrossing(40,100,0));
        check(!radar.sustainedCrossing(60,0,0));
        var v=new Vec3(-100,0,0);
        double far=EwBurnThrough.radarNoise(Vec3.ZERO,new Vec3(5000,0,0),v,pac);
        double near=EwBurnThrough.radarNoise(Vec3.ZERO,new Vec3(2300,0,0),v,pac);
        double mid=EwBurnThrough.radarNoise(Vec3.ZERO,new Vec3(3000,0,0),v,pac);
        check(near==0 && far==1 && mid>0 && mid<far);
        check(EwBurnThrough.radarNoise(Vec3.ZERO,new Vec3(2300,0,0),v,tor)==1);
        check(EwBurnThrough.radarNoise(Vec3.ZERO,new Vec3(450,0,0),v,tor)==0);
        var query=new RadarQuery();
        check(query.receiverJamScale==1);
        query.receiverJamScale=mid;
        check(query.copy().receiverJamScale==mid);
        int head=interrupted(c,false,false,false,true,false,0);
        int cross=interrupted(c,false,false,true,false,false,0);
        int combo=interrupted(c,false,false,true,true,false,0);
        int low=interrupted(c,false,false,false,false,true,far);
        int truck=interrupted(c,true,false,false,false,true,far);
        int burnt=interrupted(c,false,false,false,false,true,near);
        int terminal=interrupted(c,false,true,true,true,false,0);
        check(head>700 && head<1800 && cross>10000 && cross<16000);
        check(combo>49000 && combo<54000 && terminal>cross && terminal<combo);
        check(low>50000 && truck>low && burnt==0);
        long window=c.ticks("sam_coast_seconds");
        check(window==60);
        radar.checked=100;
        radar.accept(100,new Vec3(2400,0,0),v);
        check(radar.fresh(100) && !radar.fresh(120));
        radar.checked=110;
        radar.accepted=false; // missed dwell, never stamp a measurement with a predicted position
        check(!radar.fresh(110));
        check(CampaignSamRadar.extrapolate(radar.measured,radar.position,radar.velocity,130,window).x==2250);
        check(CampaignSamRadar.extrapolate(radar.measured,radar.position,radar.velocity,160,window)==null);
        check(CampaignSamRules.lostTicks(59,160,100)==60);
        check(CampaignSamRules.lostTicks(198,299,100)==199 && CampaignSamRules.lostTicks(199,300,100)==200);
        radar.checked=140;
        radar.accept(140,new Vec3(2200,30,0),v);
        check(radar.fresh(140) && CampaignSamRules.lostTicks(39,140,radar.measured)==0);
        check(!c.set("pac_burn_ratio",1.1) && !c.set("tor_burn_ratio",0));
        check(!c.set("sam_coast_seconds",1) && !c.set("sam_coast_seconds",4.1));
        check(!c.set("sam_chaff_base",-1) && !c.set("sam_combo_mult",101));
        check(c.set("sam_chaff_base",0) && c.set("sam_coast_seconds",4));
        var restored=new CampaignConfig(); restored.load(c.save());
        check(restored.ticks("sam_coast_seconds")==80 && restored.get("sam_chaff_base")==0);
        System.out.printf("SAM %d OK, per 100000 dwells head=%d notch=%d combo=%d lowPAC=%d lowTOR=%d burn=%d terminalCombo=%d%n",
                checks,head,cross,combo,low,truck,burnt,terminal);
    }
}
