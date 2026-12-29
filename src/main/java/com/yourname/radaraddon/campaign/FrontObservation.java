package com.yourname.radaraddon.campaign;

import net.minecraft.world.phys.Vec3;

/** One observer, campaign time only. High flight never refreshes its own pop-up memory. */
final class FrontObservation {
    long nextDistant,nextFlyby,nextFlak;
    long at, entered=-1, lowUntil=-1;
    int zone=-1;
    double agl;
    boolean ground, heli, cas, cap;
    Vec3 front,trench;

    void sample(long now,CampaignConfig config,int sector,double distance,double height,
                boolean aboard,boolean fastStraight,boolean attacking){
        if(now-at>20 || now<at || zone!=sector || distance>FrontLayer.CAS){
            entered=-1;
            lowUntil=-1;
        }
        at=now;zone=sector;agl=height;
        ground=height<=50 && distance<=FrontLayer.LEAVE;
        heli=distance<=400 && (ground || aboard && height>=10 && height<=150);
        cap=aboard && height>=200 && distance<=FrontLayer.CAS;
        cas=false;
        if(distance>FrontLayer.CAS)return;
        if(entered<0)entered=now;
        // A dive, slow orbit or sight can also start the grace period. Coasting on it never extends it.
        if(height<120 || aboard && height<=config.get("cas_max_agl") && (height<=400 || attacking || !fastStraight))
            lowUntil=now+config.ticks("cas_popup_memory");
        cas=aboard && height>50 && height<=config.get("cas_max_agl")
                && (height<=400 || now<=lowUntil || attacking || !fastStraight || now-entered>=60);
    }
}
