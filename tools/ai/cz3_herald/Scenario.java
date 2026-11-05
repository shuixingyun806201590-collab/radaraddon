package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.phys.Vec3;
import java.util.List;

/** CZ-3 offline scenarios for CampaignHerald (stubbed Minecraft; the real CampaignHerald / HeraldRules / HeraldEntry). */
public final class Scenario {
    static int fails;
    static void check(boolean ok,String what){System.out.println((ok?"PASS ":"FAIL ")+what);if(!ok)fails++;}
    static List<String> said(){return PlayerList.SAID;}
    static ServerLevel l;static CampaignSavedData d;static CampaignSite s;
    static void reset(){PlayerList.SAID.clear();RadarAddonMod.Log.LINES.clear();CampaignHerald.clear();CampaignFront.ENTRIES=1;CampaignRuntime.NEAR=1500;
        l=new ServerLevel();d=new CampaignSavedData();d.clock=1000;s=new CampaignSite();s.id=3;d.sites.add(s);}
    static CampaignUnit unit(CampaignKind k,Vec3 p){CampaignUnit u=new CampaignUnit(d.units.size()+40,k,p);u.group=CampaignFront.group(s);return d.add(u);}
    /** n seconds of CampaignFront.tick. */
    static void run(int n){for(int i=0;i<n;i++){d.clock+=20;CampaignHerald.tick(l,d);}}
    static boolean any(String part){for(String x:said())if(x.contains(part))return true;return false;}
    static boolean logged(String part){for(String x:RadarAddonMod.Log.LINES)if(x.contains(part))return true;return false;}

    public static void main(String[] a){
        // 1. Transport: staged with no bearing; announced only once real, from the real hull's position.
        reset();CampaignUnit t=unit(CampaignKind.HELI,new Vec3(0,154,-1500));t.task="SUPPLY";s.transport=t.id;s.transportEnd=true;
        CampaignHerald.expect(l,d,s,t,CampaignHerald.TRANSPORT,"§4[战役] 敌方运输直升机正在向据点 #3 集结（第 2 波最后一架），出现后报告方位。准备击落它！");
        check(said().size()==1&&said().get(0).contains("集结")&&!said().get(0).contains("方向"),"transport: the dispatch line is staged, no bearing");
        run(20);check(said().size()==1,"transport: still virtual (queued on the physics budget) -> no bearing, no ETA");
        long realAt=d.clock+20;t.real(new Vec3(1400,154,100));run(1);
        String last=said().get(said().size()-1);
        check(said().size()==2&&last.contains("东方向")&&!last.contains("北方向")&&last.contains("最后一架")&&last.contains("后抵达"),"transport: announced from the real hull (east), not the planned entry (north): "+last);
        check(logged("transport")&&logged("announced")&&logged("real after"),"diagnostic log: announced with spawn delay");
        boolean before=false;for(String x:RadarAddonMod.Log.LINES)if(x.contains("announced")&&d.clock<realAt)before=true;check(!before,"announcement never before the spawn");
        run(30);check(said().size()==2,"transport: announced once");

        // 2. Transport stuck for 20 minutes (no spawn failures): never given up here (the wave's transport timeout replaces it).
        reset();t=unit(CampaignKind.HELI,new Vec3(0,154,-1500));t.task="SUPPLY";s.transport=t.id;
        CampaignHerald.expect(l,d,s,t,CampaignHerald.TRANSPORT,"集结");run(1200);
        check(t.alive()&&said().size()==1,"transport: not abandoned by the herald, no bearing while virtual");

        // 3. Slot aircraft queued behind a full physics budget: no chat ever, given up after STUCK_GIVE_UP, slot freed for a short retry.
        reset();d.spawnWhy="实体上限 6/6";CampaignUnit f=unit(CampaignKind.FIGHTER,new Vec3(0,284,-1500));SiegeSlot slot=new SiegeSlot();slot.type=1;slot.unit=f.id;s.slots.add(slot);
        CampaignHerald.expect(l,d,s,f,CampaignHerald.SLOT,null);
        run((int)(HeraldRules.STUCK_GIVE_UP/20)-2);check(f.alive()&&s.slots.size()==1,"slot: waits while queued");
        check(f.pos.z==-1500,"slot: a full physics budget does not move the entry (no spawn failure)");
        run(3);check(!f.alive()&&s.slots.isEmpty()&&s.ready[1]>d.clock&&s.ready[1]<=d.clock+CampaignHerald.SLOT_RETRY,"slot: given up, slot freed, short retry");
        check(said().isEmpty(),"slot: no chat line at all (no false prompt)");
        check(logged("abandoned")&&logged("实体上限 6/6")&&logged("never became real"),"diagnostic log: abandoned with the spawn gate");

        // 4. Nobody in spawn range: not stuck, not given up.
        reset();CampaignRuntime.NEAR=5000;f=unit(CampaignKind.FIGHTER,new Vec3(0,284,-1500));slot=new SiegeSlot();slot.type=0;slot.unit=f.id;s.slots.add(slot);
        CampaignHerald.expect(l,d,s,f,CampaignHerald.SLOT,null);run(600);check(f.alive()&&s.slots.size()==1,"slot: no player in spawn range -> not stuck");

        // 5. Ace whose spawns fail: two fresh entry bearings, then given up with a correction.
        reset();CampaignUnit ace=unit(CampaignKind.FIGHTER,new Vec3(0,284,-1500));ace.ace=true;ace.spawnFails=2;ace.diagnostic="spawn_volume_not_clear";
        CampaignHerald.expect(l,d,s,ace,CampaignHerald.ACE,"§4[战役] 警报：敌方王牌「赤蝎」正在接近据点 #3 空域，出现后报告方位。");
        Vec3 p0=ace.pos;run(31);check(ace.pos.x!=p0.x||ace.pos.z!=p0.z,"ace: spawn failing -> fresh entry bearing");check(ace.home==ace.pos,"ace: hold axis moves with the entry");
        Vec3 p1=ace.pos;run(30);check(ace.pos!=p1,"ace: second fresh entry");Vec3 p2=ace.pos;run(20);check(ace.pos==p2&&ace.alive(),"ace: at most MAX_REROLL entries");
        run(15);check(!ace.alive()&&any("更正")&&any("未能进入"),"ace: given up with a correction");
        check(!any("方向"),"ace: never a bearing for a hull that never existed");

        // 6. Formation: one staged line per group, one announcement when the first bomber is real, counting real ones.
        reset();int g=777;s.formation=g;CampaignUnit[] b=new CampaignUnit[3];
        for(int i=0;i<3;i++){b[i]=unit(CampaignKind.BOMBER,new Vec3((i-1)*50,264,1500));b[i].task="RAID";b[i].group=g;CampaignHerald.expect(l,d,s,b[i],CampaignHerald.FORMATION,"§4[战役] 敌方轰炸机编队（3 架）正在集结，目标据点 #3，出现后报告方位。");}
        check(said().size()==1,"formation: staged once per group");
        run(5);b[0].real(new Vec3(-50,264,1450));run(1);
        check(said().size()==2&&said().get(1).contains("南方向")&&said().get(1).contains("（1 架）"),"formation: announced at the first real bomber, real count: "+said().get(1));
        b[1].real(new Vec3(0,264,1450));run(2);check(said().size()==2,"formation: one announcement per group");

        // 7. Formation that never shows: corrected once all members are given up.
        reset();s.formation=g;for(int i=0;i<3;i++){b[i]=unit(CampaignKind.BOMBER,new Vec3((i-1)*50,264,1500));b[i].task="RAID";b[i].group=g;CampaignHerald.expect(l,d,s,b[i],CampaignHerald.FORMATION,"编队集结");}
        for(CampaignUnit x:b)x.spawnFails=1;Vec3 f0=b[0].pos;run(40);check(b[0].pos==f0,"formation: not rerolled member by member (stays together)");
        run((int)(HeraldRules.STUCK_GIVE_UP/20)-38);check(!b[0].alive()&&!b[2].alive()&&any("更正")&&any("编队"),"formation: never real -> retired and corrected");
        check(said().stream().filter(x->x.contains("更正")).count()==1,"formation: one correction");

        // 8. Announced slot aircraft that TAOV took back (virtual again) and never returns: given up so no arrow/slot stays on a ghost.
        reset();f=unit(CampaignKind.HELI,new Vec3(0,154,-1500));slot=new SiegeSlot();slot.type=2;slot.unit=f.id;s.slots.add(slot);CampaignHerald.expect(l,d,s,f,CampaignHerald.SLOT,null);
        f.real(new Vec3(0,154,-1400));run(2);f.virt();f.diagnostic="taov_pooled";run((int)(HeraldRules.LOST_GIVE_UP/20)+2);
        check(!f.alive()&&s.slots.isEmpty()&&logged("went back to virtual"),"slot: pooled after spawn and never back -> given up");

        // 9. Wave over: followed units dropped quietly (recall handles them).
        reset();f=unit(CampaignKind.FIGHTER,new Vec3(0,284,-1500));CampaignHerald.expect(l,d,s,f,CampaignHerald.ESCORT,null);s.phase=CampaignSite.SIDE;run(2);
        check(CampaignHerald.following()==0&&f.alive()&&said().isEmpty(),"wave over: dropped, no chat");

        // 10. Adoption after a restart: a running wave's units are followed quietly.
        reset();f=unit(CampaignKind.FIGHTER,new Vec3(0,284,-1500));slot=new SiegeSlot();slot.type=0;slot.unit=f.id;s.slots.add(slot);run(1);
        check(CampaignHerald.following()==1&&said().isEmpty(),"restart: slot unit adopted quietly");
        CampaignUnit other=unit(CampaignKind.FIGHTER,new Vec3(0,284,-1500));other.group=5;run(1);check(CampaignHerald.following()==1,"restart: node units are not adopted");

        System.out.println(fails==0?"ALL OK":"FAILED "+fails);System.exit(fails==0?0:1);
    }
}
