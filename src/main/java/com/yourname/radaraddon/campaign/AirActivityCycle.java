package com.yourname.radaraddon.campaign;

import net.minecraft.nbt.CompoundTag;

/** Campaign time only. A paused or unloaded world consumes no flying hours. */
final class AirActivityCycle {
    private boolean active=true, warned;
    private long until=-1;

    boolean active(){return active;}
    private long period(CampaignConfig config){
        return Math.round(config.get(active?"air_active_minutes":"air_rest_minutes")*AirRules.MINUTE);
    }
    long remaining(long now,CampaignConfig config){
        return until<0?period(config):Math.max(0,until-now);
    }
    String status(long now,CampaignConfig config){
        long seconds=(remaining(now,config)+19)/20;
        return "敌方空军"+(active?"出勤":"休整")+"中，剩余 "+seconds/60+" 分 "+seconds%60+" 秒";
    }
    String change(boolean duty,long now,CampaignConfig config){
        active=duty;warned=false;until=now+period(config);
        return active?"敌方前线空军恢复出勤，注意空中截击。":"敌方前线空军转入整备，战线制空压力下降。";
    }
    String advance(long now,CampaignConfig config){
        if(until<0)until=now+period(config);
        if(now>=until)return change(!active,now,config);
        if(!warned&&until-now<=AirRules.MINUTE){
            warned=true;
            return active?"敌方前线空军将在一分钟内转入整备。":"敌方前线空军将在一分钟内恢复出勤。";
        }
        return null;
    }
    CompoundTag save(){
        var tag=new CompoundTag();
        tag.putBoolean("rest",!active);tag.putBoolean("warned",warned);tag.putLong("until",until);
        return tag;
    }
    void load(CompoundTag t){
        active=!t.getBoolean("rest");warned=t.getBoolean("warned");
        until=t.contains("until")?t.getLong("until"):-1;
    }
}
