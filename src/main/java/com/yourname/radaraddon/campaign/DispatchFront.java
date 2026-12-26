package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.company.CompanyContract;
import com.yourname.radaraddon.company.CompanyProfile;
import com.yourname.radaraddon.company.CompanySavedData;
import com.yourname.radaraddon.company.strike.StrikeOps;
import com.yourname.radaraddon.company.tech.ResearchStages;
import com.yourname.radaraddon.company.tech.TechCatalog;
import com.yourname.radaraddon.company.tech.WorldTechSavedData;
import com.yourname.radaraddon.shipyard.ChequeCurrency;
import com.yourname.radaraddon.shipyard.ShipYardSavedData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.util.FakePlayer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Read only the campaign ledger and research catalogue, never request a chart or a chunk. */
public final class DispatchFront {
    private DispatchFront() {}

    static boolean eligible(ServerPlayer p) {
        return p!=null && p.isAlive() && !p.isSpectator() && !(p instanceof FakePlayer);
    }

    // Mirror OperationAtlas.refresh, including custom town counts and legacy four-zone worlds.
    private static CompoundTag towns(ServerLevel level,CampaignSavedData d,CampaignSiegeData siege) {
        var city=CampaignCityData.get(level);
        int total=0,held=0;
        for(int slot=0;slot<CampaignCityData.SLOTS;slot++) {
            if(!city.vertex(slot) || slot%CampaignCityData.ZONES>=d.regions.size()) continue;
            total++;
            if(siege.taken.contains(slot)) held++;
        }
        int expected=Math.max(total,CampaignCities.perZone(d)*d.regions.size());
        var out=new CompoundTag();
        out.putInt("cities",held);
        out.putInt("total",expected);
        out.putInt("remaining",Math.max(0,expected-1-held));
        out.putBoolean("unlocked",expected>1 && held>=expected-1);
        return out;
    }

    static CompoundTag board(ServerLevel level,ServerPlayer reader,CampaignSavedData d) {
        var siege=CampaignSiegeData.get(level);
        var out=towns(level,d,siege);
        out.putString("enemy",enemy(d,siege.raid));
        out.putString("pulse",pulse(d));
        if(d.enabled && d.initialized && !d.paused) out.putInt("pulseSeconds",secondsLeft(d));
        var tech=WorldTechSavedData.get(level.getServer());
        int best=-1;
        String name="暂无项目";
        for(var def:TechCatalog.merged(tech).values()) {
            var st=tech.nodes.get(def.id());
            if(!started(st)) continue;
            int pct=progress(def,st);
            if(pct>best) { best=pct; name=def.name(); }
        }
        out.putString("research",name);
        out.putInt("progress",Math.max(0,best));
        return out;
    }

    private static String enemy(CampaignSavedData d,CounterRaid raid) {
        if(!d.enabled) return "未开战";
        if(d.paused) return "已暂停";
        if(raid.target>=0) return raid.defending(raid.target)?"反攻中":"车队接近";
        if(d.raid.launchedClock>=0) return "空袭中";
        if(d.raid.approved && d.raid.target!=null) return "集结中";
        if(raid.ceasefire>System.currentTimeMillis()) return "反攻停火";
        return "正常";
    }

    private static String clock(long seconds) {
        return String.format(Locale.ROOT,"%02d:%02d",seconds/60,seconds%60);
    }

    static String pulse(CampaignSavedData d) {
        if(!d.enabled || !d.initialized) return "未启用";
        if(d.paused) return "已暂停";
        return clock(secondsLeft(d));
    }

    static int secondsLeft(CampaignSavedData d) {
        return (int)((48000-Math.floorMod(d.clock,48000L)+19)/20);
    }

    static String situation(ServerLevel level,CampaignSavedData d) {
        var raid=CampaignSiegeData.get(level).raid;
        long now=System.currentTimeMillis();
        String alert;
        if(!d.enabled || !d.initialized) alert="战役未开启，暂无作战预报。";
        else if(d.paused) alert="战役暂停，前线等候指令。";
        else if(raid.defending(raid.target)) alert="敌军正在反攻，守城剩余 "+clock(raid.remaining)+"。";
        else if(raid.target>=0) alert="敌方车队正在逼近城 "+raid.target+"，请尽快组织拦截。";
        else if(d.raid.launchedClock>=0) alert="敌机编队已经升空，请检查基地防空。";
        else if(d.raid.approved && d.raid.target!=null && !d.raid.waitingLogin)
            alert="基地空袭计划已确认，距预定时间 "+clock(Math.max(0,d.raid.attackMs-now)/1000)+"。";
        else if(CampaignFront.current(d)!=null) alert="据点争夺中，留意敌方运输机动向。";
        else alert="暂无已确认的敌军反攻或空袭计划。";
        return alert;
    }

    static List<String> bulletins(ServerLevel level,ServerPlayer reader,CampaignSavedData d) {
        var siege=CampaignSiegeData.get(level);
        var city=towns(level,d,siege);
        var raid=siege.raid;
        long now=System.currentTimeMillis();
        String alert=situation(level,d);
        if(d.enabled && d.initialized && !d.paused)
            alert="侦察汇总倒计时 "+pulse(d)+"。"+alert;
        String status="敌军动态："+enemy(d,raid)+"。";
        if(raid.ceasefire>now && d.enabled)
            status+="反攻停火期还剩 "+clock((raid.ceasefire-now)/1000)+"。";
        else if(d.enabled && !d.paused && OperationBoard.get(level).active()>=0)
            status+="我方正在组织"+OperationBoard.get(level).mode()+"。";
        else if(d.enabled && !d.paused) status+="暂无限时增减益通报。";
        String goal=city.getInt("total")<=1?"城市规划尚未就绪，等待作战地图更新。":
                city.getBoolean("unlocked")?"首都进攻条件已达成，详情见作战地图。":
                "解锁首都总攻还需占领 "+city.getInt("remaining")+" 座城市。";
        return List.of(alert,status,orders(level,reader),goal);
    }

    private static String orders(ServerLevel level,ServerPlayer reader) {
        // A saved edition is shared. Personal targets and deadlines belong only to a live reader.
        if(reader==null) return "特殊行动按个人分发，请在指挥室档案夹查收。";
        CompanyProfile p=CompanySavedData.get(level).byPlayer(reader.getUUID());
        if(p==null) return "档案夹尚无个人任务，请先刷新合同板。";
        long now=level.getGameTime(),left=Long.MAX_VALUE;
        String label="";
        boolean pending=false;
        for(var c:p.contracts) {
            if(c.kind!=CompanyContract.Kind.BOMB || c.strike==null || c.claimed || c.failed) continue;
            var s=c.strike;
            if(s.settled || s.due(now)) { pending=true; continue; }
            if(c.active() && s.reachedTick<0 && s.remaining(now)<left) {
                left=s.remaining(now);
                label=shortName(s.target.label());
            }
        }
        if(left!=Long.MAX_VALUE) return "轰炸行动「"+label+"」剩余 "+clock((left+19)/20)+"。";
        if(pending) return "特殊行动有待结算项目，请查阅档案夹。";
        if(p.activeCount()<p.maxActiveContracts()) for(var o:p.offers)
            if(o.kind==CompanyContract.Kind.BOMB && o.strike!=null && StrikeOps.acceptCheck(p,o)==null)
                return "可接轰炸行动「"+shortName(o.strike.label())+"」，详情见档案夹。";
        return "档案夹暂无可接的特殊行动。";
    }

    private static String shortName(String text) {
        return text.length()<=16?text:text.substring(0,15)+"…";
    }

    // The same start condition and equal-weight resource bars as WorldTechOps and the blueprint.
    static boolean started(WorldTechSavedData.NodeState st) {
        return st!=null && !st.complete && (st.chequePts>0 || st.rpPts>0 || st.matPts>0);
    }

    static int progress(TechCatalog.Node def,WorldTechSavedData.NodeState st) {
        int[] cost={def.chequeNeed(),def.rpNeed(),def.extraMatTotal(),def.questNeed(),def.timeNeed()};
        int[] paid={st.chequePts,st.rpPts,st.matPts,st.questPts,st.timePts};
        float sum=0;
        int n=0;
        for(int i=0;i<cost.length;i++) if(cost[i]>0) {
            sum+=Math.max(0,Math.min(1,paid[i]/(float)cost[i]));
            n++;
        }
        return n==0?0:Math.round(100*sum/n);
    }

    static boolean skewed(Map<String,TechCatalog.Node> catalog,WorldTechSavedData tech) {
        var graph=new LinkedHashMap<String,List<String>>();
        catalog.forEach((id,n)->graph.put(id,n.prereqs()));
        var stages=new ResearchStages(graph,id->tech.nodes.containsKey(id) && tech.nodes.get(id).complete);
        if(!stages.enabled) return false;
        int radar=0,naval=0,highest=0;
        for(var def:catalog.values()) {
            var st=tech.nodes.get(def.id());
            if(st==null || !st.complete) continue;
            int tier=1+stages.stage(def.id());
            if(def.branch().equals("radar")) radar=Math.max(radar,tier);
            if(def.branch().equals("naval")) naval=Math.max(naval,tier);
            if(!stages.isCore(def.id())) highest=Math.max(highest,tier);
        }
        return highest>=3 && (radar==1 || naval==1);
    }

    static void daily(ServerLevel level,CampaignSavedData d) {
        var tech=WorldTechSavedData.get(level.getServer());
        var catalog=TechCatalog.merged(tech);
        boolean busy=catalog.keySet().stream().anyMatch(id->started(tech.nodes.get(id)));
        var press=d.dispatch;
        press.idleDays=busy || press.today.getBoolean("researchActive")?0:Math.min(2,press.idleDays+1);
        if(press.idleDays>=2) {
            var yard=ShipYardSavedData.get(level);
            for(var p:level.getServer().getPlayerList().getPlayers()) {
                if(!eligible(p)) continue;
                var account=yard.profiles.get(p.getUUID());
                long balance=account==null?ChequeCurrency.balanceInInventory(p.getInventory()):ChequeCurrency.payable(account,p);
                if(balance>2000) { press.add("hoard",1); break; }
            }
        }
        if(skewed(catalog,tech)) press.add("skew",1);
    }

    /** A normal board reroll is not a missed mission. Only a dated offer left on the board expires. */
    public static void expireOffers(ServerLevel level,CompanyProfile p,long now) {
        if(p.dayId==0 || now/86400000L<=p.dayId || p.offers.isEmpty()) return;
        int missed=0;
        for(var o:p.offers) if(o.kind==CompanyContract.Kind.BOMB && o.strike!=null) missed++;
        if(missed>0) {
            FieldDispatchData.hit(level,"missed",missed);
            CompanySavedData.get(level).setDirty();
        }
    }

    public static void researchCompleted(ServerLevel level) {
        var d=CampaignSavedData.get(level);
        if(d.foreign!=null) return;
        FieldDispatchData.calendar(level,d);
        d.dispatch.today.putBoolean("researchActive",true);
        d.setDirty();
    }
}
