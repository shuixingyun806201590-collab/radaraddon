package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.UUID;

/**
 * 核打击对战役（用户 10-20）。核弹不走方块破坏/原版爆炸，原来对节点毫无作用；由 TaovNukeStrike.onNuclearBomb 在核爆时调用：
 * <ul>
 *   <li>爆心 NODE_RADIUS 内的节点整个摧毁（所有部件，伤害记投弹者，照常奖励），标记 nuked：不成为据点、不就地修复/夺回，按常规换址重建；</li>
 *   <li>其余单位 KILL_RADIUS 内摧毁、到 DAMAGE_RADIUS 线性递减；</li>
 *   <li>爆心 SITE_RADIUS 内的据点直接摧毁（不能再占领或夺回）；</li>
 *   <li>RUIN_RADIUS 成为核污染区：敌方不在其中建点/补建部件，也不在其中开据点。</li>
 * </ul>
 * 半径按 TaovHeBlast.aiNukeScale 缩放（玩家投的核弹为 1）。
 */
public final class CampaignNuke {
    private CampaignNuke(){}
    public static final double NODE_RADIUS=300,KILL_RADIUS=200,DAMAGE_RADIUS=400,SITE_RADIUS=400,RUIN_RADIUS=600;
    /** 已刷成实体的单位在这个半径内由 TAOV 自己击沉（TaovNukeStrike.sinkAiShips），这里不重复结算。 */
    static final double TAOV_SINK_RADIUS=100;
    static final int MAX_RUINS=32;

    public static void strike(ServerLevel l,UUID event,Vec3 at,UUID owner,double scale){
        if(!CampaignRuntime.enabled(l)||at==null||!Double.isFinite(at.lengthSqr()))return;
        CampaignSavedData d=CampaignSavedData.get(l);
        double s=Math.max(.25,Math.min(2,scale)),nodeR=NODE_RADIUS*s,kill=KILL_RADIUS*s,reach=DAMAGE_RADIUS*s,siteR=SITE_RADIUS*s,sink=TAOV_SINK_RADIUS*s;
        int nodes=0,units=0,sites=0;
        // 1. Nodes at ground zero: every fixed component goes, the node is marked so it never becomes a stronghold or is rebuilt in place.
        for(CampaignNode n:d.nodes.values()){
            if(n.disabled||n.strike()||flat(n.pos,at)>nodeR)continue;
            n.nuked=true;nodes++;
            for(CampaignUnit u:new ArrayList<>(d.units.values()))if(u.node==n.id&&!u.kind.mobile()&&u.alive()){CampaignCollision.commit(l,receipt(event,u),u,u.hp,owner);units++;}
        }
        // 2. Everything else in reach: destroyed inside KILL_RADIUS, linear fall-off to DAMAGE_RADIUS.
        for(CampaignUnit u:new ArrayList<>(d.units.values())){
            if(!u.alive()||u.retired)continue;double dist=u.pos.distanceTo(at);if(dist>reach)continue;
            if(u.live()&&dist<=sink)continue; // TAOV sinks these itself
            double dmg=dist<=kill?u.hp:u.kind.hp*(1-(dist-kill)/Math.max(1,reach-kill));
            if(dmg<=0)continue;boolean was=u.alive();CampaignCollision.commit(l,receipt(event,u),u,dmg,owner);if(was&&!u.alive())units++;
        }
        // 3. Strongholds caught in the blast are gone for good (no capture, no retake); their node keeps no claim on the spot.
        for(CampaignSite site:d.sites){
            if(!site.active()||flat(site.pos,at)>siteR)continue;
            CampaignFront.destroyByNuke(l,d,site);CampaignNode n=d.nodes.get(site.node);if(n!=null)n.nuked=true;sites++;
        }
        // 4. Fallout: nothing is built, repaired or contested here again.
        if(d.ruins.size()>=MAX_RUINS)d.ruins.remove(0);
        d.ruins.add(new Vec3(at.x,RUIN_RADIUS*s,at.z));CampaignFront.updateHoles(d);d.setDirty();
        if(nodes+units+sites>0)l.getServer().getPlayerList().broadcastSystemMessage(Component.literal("§4[战役] 核打击摧毁了 "+nodes+" 个敌方节点"+(sites>0?"、"+sites+" 个据点":"")
            +"（共 "+units+" 个目标）。爆心 "+(int)(RUIN_RADIUS*s)+" 格内成为核污染区：敌方无法在此重建，据点无法再被占领。"),false);
        RadarAddonMod.LOGGER.info("Campaign nuclear strike at {}: nodes={} units={} sites={}",at,nodes,units,sites);
    }
    /** 该点在核污染区内（敌方不建点/补建部件，不开据点）。 */
    public static boolean ruined(CampaignSavedData d,double x,double z){for(Vec3 r:d.ruins)if(Math.hypot(x-r.x,z-r.z)<r.y)return true;return false;}
    private static UUID receipt(UUID event,CampaignUnit u){return UUID.nameUUIDFromBytes((event+":nuke:"+u.id).getBytes(StandardCharsets.UTF_8));}
    private static double flat(Vec3 a,Vec3 b){return Math.hypot(a.x-b.x,a.z-b.z);}
}
