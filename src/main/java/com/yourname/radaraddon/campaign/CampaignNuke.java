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
 *   <li>爆心 NODE_RADIUS 内的节点整个摧毁（所有部件，伤害记投弹者，照常奖励）。用户 10-26：节点留在原地，雷达/指挥/补给/近防/道尔/猎豹
 *       照常单件修复，重型武器（PAC-2/PAC-3、岸防反舰发射架）LOCK_TICKS（3 小时）内不修；锁定期内节点不判失守、不开据点；</li>
 *   <li>其余单位 KILL_RADIUS 内摧毁、到 DAMAGE_RADIUS 线性递减；</li>
 *   <li>爆心 SITE_RADIUS 内的据点直接摧毁（不能再占领或夺回）；</li>
 *   <li>RUIN_RADIUS 成为核污染区 3 小时（用户 10-26，原为永久）：期间敌方不在其中建点、补建重型武器、开据点，到期自动消失。</li>
 * </ul>
 * 半径按 TaovHeBlast.aiNukeScale 缩放（玩家投的核弹为 1）。
 */
public final class CampaignNuke {
    private CampaignNuke(){}
    public static final double NODE_RADIUS=300,KILL_RADIUS=200,DAMAGE_RADIUS=400,SITE_RADIUS=400,RUIN_RADIUS=600;
    /** 已刷成实体的单位在这个半径内由 TAOV 自己击沉（TaovNukeStrike.sinkAiShips），这里不重复结算。 */
    static final double TAOV_SINK_RADIUS=100;
    static final int MAX_RUINS=32;
    /** 用户 10-26：“核弹炸了后 3 个小时内节点重型武器比如 PAC 恢复不了，但道尔和猎豹这种还是可以修复”；核污染区同样 3 小时。 */
    public static final long LOCK_TICKS=3L*60*60*20;

    public static void strike(ServerLevel l,UUID event,Vec3 at,UUID owner,double scale){
        if(!CampaignRuntime.enabled(l)||at==null||!Double.isFinite(at.lengthSqr()))return;
        CampaignSavedData d=CampaignSavedData.get(l);
        double s=Math.max(.25,Math.min(2,scale)),nodeR=NODE_RADIUS*s,kill=KILL_RADIUS*s,reach=DAMAGE_RADIUS*s,siteR=SITE_RADIUS*s,sink=TAOV_SINK_RADIUS*s;
        RegionOrders.splash(l,at,reach,event,true);
        int nodes=0,units=0,sites=0;
        // 1. Nodes at ground zero: every fixed component goes, the node is marked so it never becomes a stronghold or is rebuilt in place.
        for(CampaignNode n:d.nodes.values()){
            if(n.disabled||n.strike()||flat(n.pos,at)>nodeR)continue;
            n.heavyLockUntil=Math.max(n.heavyLockUntil,d.clock+LOCK_TICKS);nodes++; // stays put; light parts come back, heavy ones after the lock
            for(CampaignUnit u:new ArrayList<>(d.units.values()))if(u.node==n.id&&!CampaignSiegeTanks.siege(u)&&!u.kind.mobile()&&u.alive()){CampaignCollision.commit(l,receipt(event,u),u,u.hp,owner);units++;}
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
        if(d.ruins.size()>=MAX_RUINS){d.ruins.remove(0);d.ruinUntil.remove(0);}
        d.ruins.add(new Vec3(at.x,RUIN_RADIUS*s,at.z));d.ruinUntil.add(d.clock+LOCK_TICKS);CampaignFront.updateHoles(d);d.setDirty();
        if(nodes+units+sites>0)l.getServer().getPlayerList().broadcastSystemMessage(Component.literal("§4[战役] 核打击摧毁了 "+nodes+" 个敌方节点"+(sites>0?"、"+sites+" 个据点":"")
            +"（共 "+units+" 个目标）。被炸节点 3 小时内无法恢复重型防空/反舰发射架；爆心 "+(int)(RUIN_RADIUS*s)+" 格内 3 小时为核污染区。"),false);
        RadarAddonMod.LOGGER.info("Campaign nuclear strike at {}: nodes={} units={} sites={}",at,nodes,units,sites);
    }
    /** PAC-2/PAC-3 和岸防反舰发射架：核打击后锁定期内不修复（道尔、猎豹、近防、雷达、指挥、补给照常）。 */
    public static boolean heavy(CampaignKind k){return k==CampaignKind.PAC2||k==CampaignKind.PAC3||k==CampaignKind.ASM;}
    /** 节点还在核打击锁定期内：原地留守、不判失守，只补轻型部件。 */
    public static boolean holds(CampaignSavedData d,CampaignNode n){return d.clock<n.heavyLockUntil;}
    /** 到期的核污染区移除；返回是否有变化。 */
    public static boolean prune(CampaignSavedData d){
        boolean changed=false;
        for(int i=d.ruins.size()-1;i>=0;i--)if(i>=d.ruinUntil.size()||d.ruinUntil.get(i)<=d.clock){d.ruins.remove(i);if(i<d.ruinUntil.size())d.ruinUntil.remove(i);changed=true;}
        return changed;
    }
    /** 该点在核污染区内（敌方不建点/补建重型武器，不开据点）。 */
    public static boolean ruined(CampaignSavedData d,double x,double z){for(Vec3 r:d.ruins)if(Math.hypot(x-r.x,z-r.z)<r.y)return true;return false;}
    private static UUID receipt(UUID event,CampaignUnit u){return UUID.nameUUIDFromBytes((event+":nuke:"+u.id).getBytes(StandardCharsets.UTF_8));}
    private static double flat(Vec3 a,Vec3 b){return Math.hypot(a.x-b.x,a.z-b.z);}
}
