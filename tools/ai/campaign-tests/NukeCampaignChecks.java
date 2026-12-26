package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.soldier.SiegeStrength;
import com.yourname.radaraddon.campaign.soldier.SoldierKind;
import com.yourname.radaraddon.campaign.soldier.SquadTemplate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

/** Run on the mapped classpath. Uses actual SavedData, NBT and city/field policies without loading a world. */
public final class NukeCampaignChecks {
    private static int checks;

    private static void check(boolean value,String message){
        if(!value)throw new AssertionError(message);
        checks++;
    }

    public static void main(String[] args){
        var d=new CampaignSavedData();
        d.enabled=true;
        long start=d.clock=7000;
        var zone=new Vec3(100,600,-300);
        CampaignNuke.recordZone(d,zone);
        check(d.isDirty()&&d.ruins.size()==1&&d.grayZones.size()==1,"strike persisted");
        check(CampaignNuke.remaining(d,100,-300)==216000,"campaign clock");
        check(CampaignNuke.gray(d,699.9,-300)&&!CampaignNuke.gray(d,700,-300),"field border");
        check(CampaignNuke.exposure(d,100,-300)==1&&CampaignNuke.exposure(d,400,-300)==.5
                &&CampaignNuke.exposure(d,700,-300)==0,"radial damage");
        check(!CampaignNuke.ruined(d,Double.NaN,0)&&!CampaignNuke.gray(d,Double.POSITIVE_INFINITY,0),"invalid coordinates");

        var disk=d.save(new CompoundTag());
        var malformed=disk.copy();
        malformed.getList("ruins",10).getCompound(0).putDouble("ry",1201);
        malformed.getList("grayZones",10).getCompound(0).putDouble("rx",Double.NaN);
        var clean=CampaignSavedData.load(malformed);
        check(clean.ruins.isEmpty()&&clean.ruinUntil.isEmpty()&&clean.grayZones.isEmpty(),"invalid discs discarded");
        var legacy=disk.copy();
        legacy.remove("grayZones");
        legacy.getList("ruins",10).getCompound(0).remove("until");
        var old=CampaignSavedData.load(legacy);
        check(old.grayZones.equals(d.ruins)&&old.ruinUntil.get(0)==start+216000,"schema 1 upgrade");
        var foreign=new CompoundTag();
        foreign.putInt("schema",999);
        check(CampaignSavedData.load(foreign).save(new CompoundTag()).equals(foreign),"unknown schema retained");

        d.clock=start+71999;
        check(NukeRules.phase(CampaignNuke.remaining(d,100,-300))==1,"quiet city");
        d.clock++;
        check(NukeRules.phase(CampaignNuke.remaining(d,100,-300))==2,"garrison returns");
        for(var template:SquadTemplate.values())for(int role:template.roster(0)){
            int k=SoldierKind.friendly(role);
            check(k==(role==SoldierKind.LMG?SoldierKind.LMG:SoldierKind.RIFLE),"residual troops "+role);
        }
        long delay=CampaignSiegeData.enemyInterval(2,6000);
        check(delay==12000&&CampaignSiegeData.enemyInterval(0,6000)==6000,"reinforcement period");
        var wave=new SiegeStrength();
        check(wave.due(0,15,15,delay)==0&&wave.due(11999,10,15,delay)==0
                &&wave.due(12000,10,15,delay)==5,"full double wait");
        for(int i=0;i<5;i++)wave.joined();
        check(wave.due(15000,10,15,6000)==0&&wave.due(19499,10,15,6000)==0
                &&wave.due(19500,10,15,6000)==5,"restored progress on expiry");

        var node=new CampaignNode();
        var launcher=new CampaignUnit(UUID.randomUUID(),d.allocate(),1,0,CampaignKind.PAC3,new Vec3(590,80,-300));
        check(CampaignNuke.locked(d,node,launcher),"surviving outer launcher");
        var tor=new CampaignUnit(UUID.randomUUID(),d.allocate(),1,0,CampaignKind.TOR,launcher.pos);
        check(!CampaignNuke.locked(d,node,tor),"light guards unaffected");
        d.clock=start+210000;
        check(CampaignNuke.exposure(d,100,-300)==.5,"ten minute fade");
        var again=CampaignSavedData.load(d.save(new CompoundTag()));
        check(again.clock==d.clock&&CampaignNuke.remaining(again,100,-300)==6000,"resume, no new timer");
        d.clock=start+216000;
        check(!CampaignNuke.locked(d,node,launcher)&&CampaignNuke.remaining(d,100,-300)==0
                &&CampaignNuke.exposure(d,100,-300)==0,"expires between prune ticks");
        check(CampaignNuke.prune(d)&&!CampaignNuke.prune(d)&&d.ruins.isEmpty()&&d.ruinUntil.isEmpty(),"prune once");
        var post=CampaignSavedData.load(d.save(new CompoundTag()));
        check(CampaignNuke.gray(post,100,-300)&&!CampaignNuke.ruined(post,100,-300),"persistent field exclusion only");

        CampaignNuke.recordZone(again,new Vec3(400,600,-300));
        check(CampaignNuke.exposure(again,100,-300)==.5,"overlap does not stack");
        check(CampaignNuke.remaining(again,100,-300)==216000&&CampaignNuke.remaining(again,-300,-300)==6000,
                "fresh strike changes only covered towns");
        again.clock+=6000;
        check(CampaignNuke.prune(again)&&again.ruins.size()==1&&again.grayZones.size()==2,"overlap expiry");
        CampaignNuke.recordZone(again,new Vec3(400,600,-300));
        check(again.ruins.size()==1&&again.grayZones.size()==2&&CampaignNuke.remaining(again,400,-300)==216000,
                "exact repeats refresh without growing history");
        for(int i=0;i<CampaignNuke.MAX_GRAY+5;i++){
            again.clock++;
            CampaignNuke.recordZone(again,new Vec3(i*1500,600,8000));
        }
        again=CampaignSavedData.load(again.save(new CompoundTag()));
        check(again.grayZones.size()==CampaignNuke.MAX_GRAY&&again.ruins.size()==CampaignNuke.MAX_RUINS
                &&again.ruins.size()==again.ruinUntil.size()&&again.grayZones.containsAll(again.ruins),"bounded aligned history");
        System.out.println("NukeCampaignChecks OK "+checks);
    }
}
