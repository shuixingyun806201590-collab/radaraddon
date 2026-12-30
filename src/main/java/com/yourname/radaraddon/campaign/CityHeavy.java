package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.siege.SiegeTankPlan;
import net.minecraft.nbt.CompoundTag;

/** One campaign clock for the patrol and garrison. Parked reserve hulls are not deployments. */
final class CityHeavy {
    static final boolean GLOBAL=true;
    static final int LIMIT=1;
    static final long DELAY=4*MotorRoster.DELAY;
    private final long[] deadlines=new long[CampaignCityData.SLOTS*2];

    static boolean heavy(String name){return "s50".equals(name)||"n1000".equals(name);}
    private static int index(int town,String model){
        return 2*(GLOBAL?0:town)+("s50".equals(model)?0:1);
    }
    static String name(String key){
        return CityDefense.S50.equals(key)?"s50":CityDefense.N1000.equals(key)?"n1000":"";
    }
    long due(int town,String model){return deadlines[index(town,model)];}
    void lost(int town,String model,long clock){
        if(heavy(model)) deadlines[index(town,model)]=clock+DELAY;
    }
    void load(CompoundTag t){
        long[] data=t.getLongArray("heavyCooldown");
        System.arraycopy(data,0,deadlines,0,Math.min(deadlines.length,data.length));
    }
    void save(CompoundTag t){t.putLongArray("heavyCooldown",deadlines);}
    boolean free(net.minecraft.server.level.ServerLevel level,CampaignSavedData d,int town,String model){
        for(var v:CampaignSiegeData.get(level).escorts.values())if(model.equals(v.model))return false;
        if(GLOBAL && "n1000".equals(model) && CampaignSiegeData.get(level).fronts.battle.hasHeavy())return false;
        return free(d,town,model);
    }
    boolean free(CampaignSavedData d,int town,String model){
        if(!heavy(model))return true;
        if(d.clock<due(town,model))return false;
        int used=0;
        for(var patrol:d.patrols.rows)if(patrol!=null && (GLOBAL||patrol.town==town)){
            for(var tank:patrol.tanks)if(tank!=null && model.equals(tank.model) && ++used>=LIMIT)return false;
        }
        for(var u:d.units.values()){
            if(!CampaignSiegeTanks.siege(u)||!model.equals(name(u.blueprint)))continue;
            int slot=SiegeTankPlan.zoneOf(u.group);
            if(!GLOBAL && town!=slot)continue;
            if(u.alive() || u.shipId>0){if(++used>=LIMIT)return false;}
        }
        return true;
    }
    void casualty(CampaignSavedData d,CampaignUnit u){
        if(!CampaignSiegeTanks.siege(u)||u.heavyLoss || !(u.destroyed || u.hp<=0))return;
        String model=name(u.blueprint);
        if(!heavy(model))return;
        lost(SiegeTankPlan.zoneOf(u.group),model,d.clock);
        u.heavyLoss=true;
        d.setDirty();
    }
}
