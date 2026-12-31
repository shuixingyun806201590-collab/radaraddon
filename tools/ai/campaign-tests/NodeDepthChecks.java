package com.yourname.radaraddon.campaign;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

public class NodeDepthChecks {
    private static int total;
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);total++;}
    private static void contest(String type,boolean built){
        var d=new CampaignSavedData();
        d.regions.add(new CampaignRegion());
        var n=new CampaignNode();n.zone=0;n.type=type;d.nodes.put(n.id,n);
        n.radarOffline="RADAR".equals(type);
        if(!n.radarOffline)n.pacRepairAt=CampaignPacCycle.REPAIR;
        if(built){
            n.targets=new NodeObjectives();
            for(int i=0;i<2;i++){
                n.targets.select(i);
                n.targets.sites[i].built=n.targets.sites[i].lost=true;
            }
        }
        check(NodeObjectives.cleared(n,!built),"unblocked "+type);
        CampaignRuntime.disableObjectives(d,n);
        check(n.disabled && !n.radarOffline && n.recoverAt==d.config.ticks("recovery"),"disabled "+type);
        var site=CampaignFront.queue(d,n);
        check(site!=null && site.state==CampaignSite.QUEUED && CampaignFront.holdsNode(d,n.id),"contest "+type);
        check(CampaignFront.queue(d,n)==null && d.sites.size()==1,"no duplicate");
        check(CampaignFront.retainedBattery(CampaignNode.load(n.save())),"keep new contest after reload");
    }

    private static void repair(){
        var d=new CampaignSavedData();
        var n=new CampaignNode();n.zone=0;n.type="PAC";d.nodes.put(n.id,n);
        n.targets=new NodeObjectives();n.targets.sites[0].built=true;
        var radar=CampaignRuntime.newUnit(d,n,CampaignKind.RADAR,n.pos);
        var one=CampaignRuntime.newUnit(d,n,CampaignKind.PAC2,n.pos);
        var two=CampaignRuntime.newUnit(d,n,CampaignKind.PAC3,n.pos);
        radar.hp=one.hp=two.hp=0;n.radarOffline=true;
        CampaignPacCycle.tick(d,n);
        long due=n.pacRepairAt;
        check(due==36000 && !NodeObjectives.cleared(n,true),"surviving building keeps repair window");
        check(!CampaignPacCycle.repairReady(n,one,due-1,0,true,false,false),"not early");
        d.clock=due;
        check(CampaignPacCycle.repairReady(n,one,d.clock,0,true,false,false),"repair despite player");
        check(!CampaignPacCycle.repairReady(n,two,d.clock,0,true,true,false),"wreck veto");
        one.hp=one.kind.hp;two.hp=two.kind.hp;
        CampaignPacCycle.tick(d,n);
        check(n.pacRepairAt==due,"wait for radar");
        radar.hp=radar.kind.hp;
        CampaignPacCycle.tick(d,n);
        check(n.pacRepairAt==-1 && !n.radarOffline && !n.disabled,"ready");
        check(NodeSites.placeDistance(d)>=1000,"matches deployment range");
    }

    public static void main(String[] args) {
        contest("RADAR",false);contest("PAC",false);contest("PAC",true);repair();
        double[] x={0,24000,24000,0},z={0,0,24000,24000};
        check(NodeSpacing.minimum(true,x,z)==6800,"standard");
        check(NodeSpacing.minimum(false,x,z)==3500,"legacy");
        check(NodeSpacing.minimum(true,new double[]{0,12000,12000,0},new double[]{0,0,12500,12500})==4000,"small");
        check(NodeSpacing.score(2200,6800,6800)>0 && NodeSpacing.score(2199,6800,6800)<0,"other sites");
        check(NodeSpacing.score(6800,6799,6800)<0,"PAC apart");
        check(NodeSpacing.score(4000,8500,6800)>NodeSpacing.score(4000,6800,6800),"spread");
        var d=new CampaignSavedData();
        var old=new CompoundTag();
        old.putDouble("threat_pac",6500); old.putInt("cfg_ver",6);
        d.config.load(old);check(d.config.get("threat_pac")==3000,"migrate default");
        old.putDouble("threat_pac",4011);d.config.load(old);check(d.config.get("threat_pac")==4011,"keep custom");
        old.putInt("cfg_ver",7);old.putDouble("threat_pac",6500);
        d.config.load(old);check(d.config.get("threat_pac")==6500,"keep admin override");
        var n=new CampaignNode();n.id=1;n.zone=0;n.pos=Vec3.ZERO;d.nodes.put(n.id,n);
        var a=d.air.losses;
        UUID pilot=UUID.randomUUID();
        n.pacEmptyAt=1;a.observe(d,n,pilot);
        check(!n.lossSent && d.air.save().getList("nodeLost",10).isEmpty(),"not a kill");
        n.pacRepairAt=108000;n.pacEmptyAt=-1;
        a.observe(d,n,pilot);
        for(int i=0;i<100;i++)a.observe(d,n,UUID.randomUUID());
        var saved=d.air.save();var pending=saved.getList("nodeLost",10);
        check(pending.size()==1 && pilot.equals(pending.getCompound(0).getUUID("pilot")),"once and first owner");
        var copy=new AirCommand();copy.load(saved);
        var restored=CampaignNode.load(n.save());check(restored.lossSent,"retain edge");
        copy.losses.observe(d,restored,pilot);
        check(copy.save().getList("nodeLost",10).equals(pending),"no replay on reload");
        restored.pacRepairAt=-1;
        copy.losses.observe(d,restored,null);check(!restored.lossSent,"rearm");
        var cleared=new AirCommand();
        restored.disabled=true;cleared.losses.observe(d,restored,null);
        check(cleared.save().getList("nodeLost",10).size()==1,"offline event without pilot");
        for(int air=0;air<=16;air++)for(int ground=0;ground<=16;ground++){
            NodeSortie s=new NodeSortie();
            s.sample(3,1,false,air,ground);
            s.sample(3,21,true,air,0);
            s.sample(3,41,true,0,0);
            check(s.airCombat()==(air>ground),"initial loadout");
            int fighters=0,transports=0;
            for(int wave=1;wave>0;wave=NodeSortie.next(wave,s.airCombat())){
                fighters+=NodeSortie.fighters(wave);if(wave==3)transports++;
            }
            check(fighters==(air>ground?7:2)&&transports==(air>ground?1:0),"wave totals");
            s.sample(4,61,true,1,0);check(s.airCombat(),"new ship");
            s.sample(4,61+NodeSortie.KEEP+1,true,0,0);check(!s.airCombat(),"expiry");
        }
        for(int index=0;index<=6;index++){
            int k=CampaignTargetNotice.kind(index);
            check(k < -1 && CampaignTargetNotice.label((byte)k)!=null,"signed label");
        }
        check(CampaignTargetNotice.label(-1)==null && CampaignTargetNotice.label(0)==null,"preserve legacy");
        var b=new AirBase(0,21,-1200,84,2530,1,0,1000);d.air.bases.put(0,b);
        d.air.launch(d,n,b,7,0,AirMission.SUPPORT,-1,n.pos,pilot,CampaignSiege.TRANSPORT,2);
        var u=d.units.values().iterator().next();
        check(u.kind==CampaignKind.HELI && !u.air.fighter() && !u.air.raid() && u.ammo==0,"unarmed support");
        for(int role=1;role<=AirMission.HIGH;role++){
            var mission=new AirMission();
            mission.role=role;
            check(mission.raid()==(role==AirMission.BOMBS||role==AirMission.ARM),"raid admission");
        }
        check(CampaignUnit.load(u.save()).air.role==AirMission.SUPPORT && b.stock[2]==5,"reload support");
        System.out.println("NodeDepthChecks passed "+total);
    }
}
