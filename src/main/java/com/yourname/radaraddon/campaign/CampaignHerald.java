package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * CZ-3 (user 11-05: "提示敌方 X 从某方向来，赶过去多半什么都没有"). Stronghold inbound announcements follow the real hull, not the plan:
 * <ul>
 * <li>When a transport / bomber formation / the ace is sent, the chat only says it is forming up ("集结", no bearing): the unit is a
 * virtual one at a planned entry point and may wait minutes on the physics budget (live_limit), or never spawn.</li>
 * <li>Once it is a real hull (CampaignUnit.live) the bearing, distance and ETA go out from its real position. Slot aircraft and escorts
 * get no chat line; the HUD arrows and voice (CampaignSiegeView "inbound") now list real hulls only.</li>
 * <li>One stuck (a player in its spawn range, still not real) after failed spawns takes a fresh entry bearing (HeraldRules.REROLL);
 * stuck too long it is given up: the unit is retired, a slot aircraft frees its slot for a short retry, and a staged line gets a
 * correction. The transport is not given up here: CampaignFront.transports' own timeout replaces it and says so.</li>
 * <li>One log line per change ("CZ-3 herald ..."): staged / announced / rerolled / abandoned / dropped, with the unit's spawn
 * diagnostic and the spawn gate (CampaignSavedData.spawnWhy). No player names.</li>
 * </ul>
 * Transient (lost on restart: the units of a running wave are adopted quietly on the next tick). Top-level class.
 */
public final class CampaignHerald {
    private CampaignHerald(){}
    static final int TRANSPORT=0,FORMATION=1,ACE=2,SLOT=3,ESCORT=4;
    static final String[] WHAT={"transport","formation","ace","slot","escort"};
    /** A given-up slot aircraft's type may fly again this soon (its full cooldown is for one that was shot down or came home). */
    static final long SLOT_RETRY=30*20;
    private static final Map<UUID,HeraldEntry> FOLLOW=new HashMap<>();
    /** Formation groups whose "集结" line went out / whose bearing was announced. */
    private static final Set<Integer> GROUP_STAGED=new HashSet<>(),GROUP_ANNOUNCED=new HashSet<>();

    /** Level unload (CampaignFront.clearTransient). */
    static void clear(){FOLLOW.clear();GROUP_STAGED.clear();GROUP_ANNOUNCED.clear();}
    /** /campaign debug and tests: how many units are being followed. */
    static int following(){return FOLLOW.size();}

    /**
     * A stronghold just sent u. staged (may be null) goes to the chat now, with no bearing. For a formation pass every member; the line
     * goes out once per group.
     */
    static void expect(ServerLevel l,CampaignSavedData d,CampaignSite s,CampaignUnit u,int what,String staged){
        boolean say=staged!=null&&(what!=FORMATION||GROUP_STAGED.add(u.group));
        FOLLOW.put(u.id,new HeraldEntry(u.id,s.id,what,staged!=null,d.clock));
        if(say){all(l,staged);log(s,u,what,"staged","virtual at the planned entry "+HeraldRules.bearing(u.pos.x-s.pos.x,u.pos.z-s.pos.z)+" "+Math.round(CampaignFront.flat(u.pos,s.pos))+" m",d);}
    }

    /** What u is to its contested stronghold s (-1: not an inbound stronghold aircraft; the nuke bomber has its own mission). */
    static int classify(CampaignSite s,CampaignUnit u){
        if(!u.alive()||!aircraft(u.kind)||u.id.equals(s.nukeUnit))return -1;
        if(u.id.equals(s.transport))return TRANSPORT;
        if(s.formation!=0&&u.group==s.formation)return FORMATION;
        if(u.group!=CampaignFront.group(s))return -1;
        if(u.ace&&u.air==null)return ACE;
        for(SiegeSlot slot:s.slots)if(u.id.equals(slot.unit))return SLOT;
        return ESCORT;
    }
    static boolean aircraft(CampaignKind k){return k==CampaignKind.FIGHTER||k==CampaignKind.BOMBER||k==CampaignKind.HELI;}

    /** Every second (CampaignFront.tick). */
    static void tick(ServerLevel l,CampaignSavedData d){
        // Adopt what is not followed yet (after a restart, units sent by older code paths): quietly, no chat.
        for(CampaignSite s:d.sites){if(s.state!=CampaignSite.CONTESTED||s.phase!=CampaignSite.WAVE)continue;
            for(CampaignUnit u:d.units.values()){if(FOLLOW.containsKey(u.id)||u.task.equals("RETURN")||u.task.equals("EGRESS"))continue;int w=classify(s,u);
                if(w>=0){HeraldEntry e=new HeraldEntry(u.id,s.id,w,false,d.clock);e.announced=u.live();FOLLOW.put(u.id,e);}}}
        if(FOLLOW.isEmpty())return;
        Map<Integer,CampaignSite> sites=new HashMap<>();for(CampaignSite s:d.sites)sites.put(s.id,s);
        List<HeraldEntry> gaveUp=new ArrayList<>();
        for(Iterator<HeraldEntry> it=FOLLOW.values().iterator();it.hasNext();){
            HeraldEntry e=it.next();CampaignSite s=sites.get(e.site);CampaignUnit u=d.units.get(e.unit);
            boolean siteWave=s!=null&&s.state==CampaignSite.CONTESTED&&s.phase==CampaignSite.WAVE;
            boolean alive=u!=null&&u.alive(),leaving=alive&&(u.task.equals("RETURN")||u.task.equals("EGRESS"));
            boolean live=alive&&u.live(),settling=alive&&!live&&!u.representation.equals("VIRTUAL");
            long dt=Math.max(0,d.clock-e.lastAt);e.lastAt=d.clock;
            if(live)e.stuck=0;else if(alive&&!settling&&CampaignRuntime.near(l,u.pos)<=CampaignShell.spawnRange(d,u.kind))e.stuck+=dt;
            int step=HeraldRules.step(siteWave,alive,leaving,live,settling,e.announced,e.stuck,alive&&u.spawnFails>0&&e.what!=FORMATION,e.rerolls,e.what!=TRANSPORT); // a formation is not rerolled member by member (it would scatter); stuck members are given up
            switch(step){
                case HeraldRules.ANNOUNCE->{e.announced=true;announce(l,d,s,u,e);}
                case HeraldRules.REROLL->{e.rerolls++;reroll(l,d,s,u,e);}
                case HeraldRules.GIVE_UP->{it.remove();gaveUp.add(e);giveUp(l,d,s,u,e);}
                case HeraldRules.DROP->{it.remove();if(s!=null&&u!=null)log(s,u,e.what,"dropped",!siteWave?"wave over":!alive?(u.destroyed||u.hp<=0?"destroyed":"retired"):"task "+u.task,d);
                    if(e.what==FORMATION&&u!=null)formationGone(l,d,s,u.group,e);}
                default->{}
            }
        }
        for(HeraldEntry e:gaveUp){CampaignUnit u=d.units.get(e.unit);if(e.what==FORMATION&&u!=null)formationGone(l,d,sites.get(e.site),u.group,e);}
    }

    private static void announce(ServerLevel l,CampaignSavedData d,CampaignSite s,CampaignUnit u,HeraldEntry e){
        double dist=CampaignFront.flat(u.pos,s.pos);String dir=HeraldRules.bearing(u.pos.x-s.pos.x,u.pos.z-s.pos.z),km=Math.round(dist/100)/10.0+" km",eta=HeraldRules.eta(dist,u.kind.speed);
        String line=null;
        if(e.staged)switch(e.what){
            case TRANSPORT->line="§4[战役] 敌方运输直升机出现在据点 #"+s.id+" "+dir+"方向 "+km+(s.transportEnd&&u.id.equals(s.transport)?"（第 "+s.wave+" 波最后一架）":"")+"，"+eta+"后抵达。击落它！";
            case FORMATION->{if(GROUP_STAGED.contains(u.group)&&GROUP_ANNOUNCED.add(u.group))line="§4[战役] 敌方轰炸机编队（"+members(d,u.group)+" 架）出现在据点 #"+s.id+" "+dir+"方向 "+km+"，"+eta+"后飞临。投弹成功本波延长 "+CampaignFront.span(CampaignSiege.extendTicks(s))+"——拦截它们！";}
            case ACE->line="§4[战役] 警报：敌方王牌「"+CampaignAce.CALLSIGN+"」从"+dir+"方向进入据点 #"+s.id+" 空域（"+km+"）！击落它可获得 "+CampaignAce.REWARD_MULT+" 倍奖励。";
            default->{}
        }
        if(line!=null)all(l,line);
        log(s,u,e.what,"announced",(line!=null?"chat ":"quiet ")+dir+" "+Math.round(dist)+" m eta "+HeraldRules.etaSeconds(dist,u.kind.speed)+" s, real after "+(d.clock-e.since)/20+" s",d);
    }
    /** A fresh entry bearing for a virtual unit whose spawns failed (blocked volume, chunk not ready, TAOV took the hull back). */
    private static void reroll(ServerLevel l,CampaignSavedData d,CampaignSite s,CampaignUnit u,HeraldEntry e){
        Vec3 at=CampaignFront.entry(l,s),p=new Vec3(at.x,u.pos.y,at.z);String why=u.diagnostic;
        u.pos=p;u.home=p;u.spawnRetryAt=d.clock;u.spawnHoldUntil=-1;
        Vec3 dir=new Vec3(s.pos.x-p.x,0,s.pos.z-p.z);u.vel=(dir.lengthSqr()<1?new Vec3(0,0,1):dir.normalize()).scale(u.kind.speed);d.setDirty();
        log(s,u,e.what,"rerolled","entry "+e.rerolls+"/"+HeraldRules.MAX_REROLL+" -> "+HeraldRules.bearing(p.x-s.pos.x,p.z-s.pos.z)+" after "+e.stuck/20+" s stuck, last failure "+(why.isEmpty()?"-":why),d);
    }
    private static void giveUp(ServerLevel l,CampaignSavedData d,CampaignSite s,CampaignUnit u,HeraldEntry e){
        String why=(u.diagnostic.isEmpty()?"no spawn diagnostic":u.diagnostic)+", spawn gate "+(d.spawnWhy.isEmpty()?"open":d.spawnWhy)+", fails "+u.spawnFails+", stuck "+e.stuck/20+" s";
        if(e.what==SLOT)for(Iterator<SiegeSlot> it=s.slots.iterator();it.hasNext();){SiegeSlot slot=it.next();if(u.id.equals(slot.unit)){it.remove();s.ready[slot.type]=d.clock+SLOT_RETRY;}}
        CampaignFront.vanish(l,d,u);
        log(s,u,e.what,"abandoned",(e.announced?"went back to virtual after the announcement; ":"never became real; ")+why,d);
        if(e.what==ACE&&e.staged)all(l,e.announced?"§7[战役] 更正：敌方王牌「"+CampaignAce.CALLSIGN+"」已脱离据点 #"+s.id+" 空域。":"§7[战役] 更正：敌方王牌「"+CampaignAce.CALLSIGN+"」未能进入据点 #"+s.id+" 空域。");
    }
    /** A formation member left the list: once none of its group is followed any more, a staged formation that never showed is corrected. */
    private static void formationGone(ServerLevel l,CampaignSavedData d,CampaignSite s,int group,HeraldEntry gone){
        for(HeraldEntry o:FOLLOW.values()){CampaignUnit u=d.units.get(o.unit);if(o.what==FORMATION&&u!=null&&u.group==group)return;}
        boolean staged=GROUP_STAGED.remove(group),shown=GROUP_ANNOUNCED.remove(group);
        if(staged&&!shown&&s!=null&&s.state==CampaignSite.CONTESTED&&s.phase==CampaignSite.WAVE)all(l,"§7[战役] 更正：敌方轰炸机编队未能飞抵据点 #"+s.id+"。");
    }
    /** Real (live) members of a formation group: the count announced is what is actually in the sky. */
    static int members(CampaignSavedData d,int group){int n=0;for(CampaignUnit u:d.units.values())if(u.alive()&&u.live()&&u.group==group)n++;return n;}
    private static void log(CampaignSite s,CampaignUnit u,int what,String state,String detail,CampaignSavedData d){
        RadarAddonMod.LOGGER.info("CZ-3 herald site #{} wave {} {} unit {} ({} {}): {} - {}",s.id,s.wave,WHAT[what],u.contact,u.kind,u.representation,state,detail);
    }
    private static void all(ServerLevel l,String text){l.getServer().getPlayerList().broadcastSystemMessage(Component.literal(text),false);}
}
