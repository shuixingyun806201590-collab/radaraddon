package com.yourname.radaraddon.campaign;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * 据点在战役快照里的一行（CampaignIntel.send，按收件人）：控制区洞动画 + 波次防守 HUD（CampaignFrontHud）所需的全部公开信息。
 * 来袭敌机的方位是有意公开的告警（H4），不受雷达迷雾限制。
 */
public final class CampaignSiegeView {
    private CampaignSiegeView(){}
    /**
     * 来袭单位代码：0..CampaignSiege.TYPES-1 = 栏位机种，100 = 运输直升机，101 = 编队轰炸机，102 = 护航战斗机，103 = 核弹机（CZ-1）。
     * The specials were 8 / 9 / 10 until the slot types grew past 8 (campaign channel version 10).
     */
    public static final int TRANSPORT=100,FORMATION=101,ESCORT=102,NUKE=103;

    static CompoundTag site(ServerLevel l,CampaignSavedData d,CampaignSite s,ServerPlayer viewer,int queue){
        CompoundTag a=new CompoundTag();long now=d.clock;
        a.putInt("id",s.id);a.putInt("zone",s.zone);a.putInt("state",s.state);a.putInt("phase",s.phase);a.putString("type",s.nodeType);
        a.putDouble("x",s.pos.x);a.putDouble("z",s.pos.z);a.putDouble("r",s.radius);a.putDouble("r0",s.fromRadius);a.putLong("changed",s.changedAt);a.putBoolean("fast",s.fast);a.putInt("queue",queue);
        a.putInt("waves",CampaignSiege.WAVES);
        // This viewer's share of the last settled wave (H10, and the capture's H11: written before the early return, or the capture showed "1 wave held" and no pay).
        Integer pay=s.lastPay.get(viewer.getUUID());if(pay!=null){a.putInt("pay",pay);a.putInt("payWave",s.lastPayWave);}
        if(s.state!=CampaignSite.CONTESTED)return a;
        a.putInt("wave",s.wave);
        a.putLong("waveLeft",s.phase!=CampaignSite.WAVE||s.endSent?-1:Math.max(0,s.waveEnd-now));
        a.putLong("extend",CampaignSiege.extendTicks(s));a.putBoolean("endSent",s.endSent);
        a.putLong("repairLeft",s.phase==CampaignSite.REPAIR?Math.max(0,s.repairAt-now):-1);
        // Nobody in the node: ticks until the stronghold is lost (still inside the return window at the start of a wave when > grace).
        a.putLong("emptyLeft",s.phase==CampaignSite.WAVE&&s.emptySince>=0?Math.max(0,s.emptySince+CampaignSiege.graceTicks(s)-now):-1);
        a.putLong("grace",CampaignSiege.graceTicks(s));
        a.putInt("failures",s.failures);a.putInt("airCap",CampaignSiege.airCap(s));a.putInt("bomberCap",CampaignSiege.bomberCap(s));a.putString("penalty",s.lastPenalty);
        // Transport and the pallet drop.
        CampaignUnit t=s.transport==null?null:d.units.get(s.transport);
        a.putBoolean("transport",t!=null&&t.alive());a.putBoolean("tEnd",s.transportEnd);a.putLong("hover",s.hover);a.putLong("hoverNeed",CampaignSiege.hoverTicks(s));
        // Slots: one row per occupied slot, cooldowns for every type open this wave.
        ListTag slots=new ListTag();for(SiegeSlot slot:s.slots){CompoundTag r=new CompoundTag();r.putInt("k",slot.type);r.putBoolean("b",slot.bomber);slots.add(r);}a.put("slots",slots);
        ListTag cds=new ListTag();for(int k=0;k<CampaignSiege.TYPES;k++){if(CampaignSiege.FROM_WAVE[k]>s.wave)continue;CompoundTag r=new CompoundTag();r.putInt("k",k);r.putBoolean("b",CampaignSiege.bomber(k));r.putLong("left",Math.max(0,s.ready[k]-now));cds.add(r);}a.put("cds",cds);
        a.putBoolean("formationUp",s.formation!=0);a.putLong("formationLeft",s.wave>=2&&s.formation==0&&!s.endSent&&s.phase==CampaignSite.WAVE?Math.max(0,s.nextFormation-now):-1);
        // Inbound enemies (direction arrows, H4).
        ListTag in=new ListTag();int group=CampaignFront.group(s);
        for(CampaignUnit u:d.units.values()){
            if(!u.alive()||!u.kind.mobile()||in.size()>=24)continue;
            int code=-1;
            if(u.id.equals(s.nukeUnit))code=NUKE;
            else if(u.id.equals(s.transport))code=TRANSPORT;
            else if(s.formation!=0&&u.group==s.formation)code=FORMATION;
            else if(u.group==group){for(SiegeSlot slot:s.slots)if(u.id.equals(slot.unit))code=slot.type;if(code<0&&u.task.equals("REINFORCE")||code<0&&u.task.equals("ENGAGE"))code=ESCORT;}
            if(code<0||u.task.equals("RETURN"))continue;
            // CZ-3 (user 11-05): real hulls only. A virtual unit (waiting on the physics budget, its spawn failing, or never spawning) drew an
            // arrow and set off the voice to a point where nothing was; it shows up here the moment it is real (CampaignHerald says so in chat).
            if(!u.live())continue;
            CompoundTag r=new CompoundTag();r.putInt("k",code);r.putLong("u",u.contact);CampaignUnit.vector(r,"p",u.pos);in.add(r); // u: the HUD announces each unit once
        }
        a.put("inbound",in);
        // The nuke-intercept side mission (CZ-1, NukeInterceptHud): state, the bomber (where, how far, ETA at its ground speed), the bomb's
        // impact countdown; the rebuild countdown after a detonation is repairLeft.
        if(s.nukeState!=NukeMission.NONE){CompoundTag nk=new CompoundTag();nk.putInt("s",s.nukeState);nk.putBoolean("won",s.nukeWon);nk.putLong("t",Math.max(0,now-s.nukeStart));
            CampaignUnit b=s.nukeUnit==null?null:d.units.get(s.nukeUnit);
            if(b!=null&&b.alive()){double dist=CampaignFront.flat(b.pos,s.pos),v=Math.hypot(b.vel.x,b.vel.z);
                nk.putBoolean("up",true);CampaignUnit.vector(nk,"p",b.pos);nk.putDouble("d",dist);nk.putDouble("agl",b.pos.y-s.pos.y);nk.putInt("eta",v>1?(int)Math.round(dist/v):-1);}
            nk.putLong("impact",s.nukeState==NukeMission.AWAY?Math.max(0,s.nukeImpact-now):-1);
            a.put("nk",nk);}
        // Side mission.
        a.putLong("sideLeft",s.phase==CampaignSite.SIDE?Math.max(0,s.sideEnd-now):-1);
        ListTag side=new ListTag();for(int i=0;i<s.side.size();i++){CompoundTag r=new CompoundTag();r.putDouble("x",s.sidePos.get(i).x);r.putDouble("z",s.sidePos.get(i).z);r.putBoolean("tor",s.side.get(i)[1]==1);
            r.putBoolean("alive",com.yourname.radaraddon.strike.StrikeZoneOps.campaignZoneAlive(l,s.side.get(i)[0]));
            r.putFloat("hp",com.yourname.radaraddon.strike.StrikeZoneOps.campaignZoneHp(l,s.side.get(i)[0]));side.add(r);}a.put("side",side); // hp 0..1 (optional key: older clients ignore it)
        // The MLRS side mission (CampaignMlrs): the launchers in the same rows (alive, hp), sideKind 1 (optional key: older clients show them as zones).
        a.putInt("sideKind",s.sideKind);
        if(s.side.isEmpty())for(int i=0;i<s.mlrs.size()&&i<s.sidePos.size();i++){CampaignUnit u=d.units.get(s.mlrs.get(i));CompoundTag r=new CompoundTag();
            r.putDouble("x",s.sidePos.get(i).x);r.putDouble("z",s.sidePos.get(i).z);r.putBoolean("tor",false);boolean up=u!=null&&u.alive();r.putBoolean("alive",up);
            r.putFloat("hp",up?(float)Math.max(0,Math.min(1,u.hp/u.kind.hp)):0f);side.add(r);}
        return a;
    }
}
