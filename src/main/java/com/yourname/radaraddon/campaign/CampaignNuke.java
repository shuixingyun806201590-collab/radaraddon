package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.soldier.GasMaskItem;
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
 *   <li>RUIN_RADIUS 污染 3 小时，期间不建点、补建重型武器、开据点。战术灰区另存，仅免除野战遭遇，不封锁到期的城市和节点。</li>
 * </ul>
 * 半径按 TaovHeBlast.aiNukeScale 缩放（玩家投的核弹为 1）。
 */
public final class CampaignNuke {
    private CampaignNuke(){}
    public static final double NODE_RADIUS=300,KILL_RADIUS=200,DAMAGE_RADIUS=400,SITE_RADIUS=400,RUIN_RADIUS=600;
    /** 已刷成实体的单位在这个半径内由 TAOV 自己击沉（TaovNukeStrike.sinkAiShips），这里不重复结算。 */
    static final double TAOV_SINK_RADIUS=100;
    static final int MAX_RUINS=32;
    public static final int MAX_GRAY=256;
    /** 用户 10-26：“核弹炸了后 3 个小时内节点重型武器比如 PAC 恢复不了，但道尔和猎豹这种还是可以修复”；核污染区同样 3 小时。 */
    public static final long LOCK_TICKS=NukeRules.DURATION;

    public static void strike(ServerLevel l,UUID event,Vec3 at,UUID owner,double scale){
        if(!CampaignRuntime.enabled(l)||at==null||!Double.isFinite(at.lengthSqr())||!Double.isFinite(scale))return;
        CampaignSavedData d=CampaignSavedData.get(l);
        double s=Math.max(.25,Math.min(2,scale)),nodeR=NODE_RADIUS*s,kill=KILL_RADIUS*s,reach=DAMAGE_RADIUS*s,siteR=SITE_RADIUS*s,sink=TAOV_SINK_RADIUS*s;
        RegionOrders.splash(l,at,reach,event,true);
        int nodes=0,units=0,sites=0;
        // 1. Existing combat components settle through the usual receipts, never a terrain explosion.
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
        // 4. Pollution and the strategic field encounter exclusion have independent lifetimes.
        Vec3 zone=new Vec3(at.x,RUIN_RADIUS*s,at.z);
        recordZone(d,zone);
        CampaignFront.updateHoles(d);
        if(CampaignCitySiege.enabled(d)){
            CampaignCityData cd=CampaignCityData.get(l);
            for(int i=0;i<cd.x.length;i++)if(CampaignCityBuild.operational(cd,i)&&inside(zone,cd.x[i],cd.z[i]))
                CampaignCitySiege.fallout(l,d,i);
        }
        if(nodes+units+sites>0)l.getServer().getPlayerList().broadcastSystemMessage(Component.literal("§4[战役] 核打击摧毁了 "+nodes+" 个敌方节点"+(sites>0?"、"+sites+" 个据点":"")
            +"（共 "+units+" 个目标）。爆心 "+(int)(RUIN_RADIUS*s)+" 格内污染 3 小时，重型发射架停用。请戴防毒面具。污染消退后仍无野战拦截。"),false);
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
    static void recordZone(CampaignSavedData d,Vec3 zone){
        prune(d);
        int old=d.ruins.indexOf(zone);
        if(old>=0){d.ruins.remove(old);d.ruinUntil.remove(old);}
        if(d.ruins.size()>=MAX_RUINS){d.ruins.remove(0);d.ruinUntil.remove(0);}
        d.ruins.add(zone);d.ruinUntil.add(d.clock+LOCK_TICKS);
        remember(d,zone);
        d.setDirty();
    }

    static void remember(CampaignSavedData d,Vec3 zone){
        d.grayZones.remove(zone);
        if(d.grayZones.size()>=MAX_GRAY)d.grayZones.remove(0);
        d.grayZones.add(zone);
    }

    private static boolean inside(Vec3 zone,double x,double z){
        double dx=x-zone.x,dz=z-zone.z;
        return dx*dx+dz*dz<zone.y*zone.y;
    }

    /** Only the tactical exclusion survives the campaign-clock deadline. */
    public static boolean gray(CampaignSavedData d,double x,double z){
        for(Vec3 zone:d.grayZones)if(inside(zone,x,z))return true;
        return false;
    }

    /** A second strike resets the city window only where its own disc reaches. */
    public static long remaining(CampaignSavedData d,double x,double z){
        long left=0;
        for(int i=0;i<d.ruins.size();i++)if(inside(d.ruins.get(i),x,z))
            left=Math.max(left,d.ruinUntil.get(i)-d.clock);
        return left;
    }
    public static boolean ruined(CampaignSavedData d,double x,double z){return remaining(d,x,z)>0;}

    public static int phase(ServerLevel l,int town){
        if(town<0||town>=CampaignCityData.SLOTS)return 0;
        CampaignSavedData d=CampaignSavedData.get(l);
        if(!d.enabled||d.ruins.isEmpty())return 0;
        CampaignCityData cd=CampaignCityData.get(l);
        return CampaignCityBuild.operational(cd,town)?NukeRules.phase(remaining(d,cd.x[town],cd.z[town])):0;
    }

    static boolean locked(CampaignSavedData d,CampaignNode node,CampaignUnit u){
        return heavy(u.kind)&&(node!=null&&holds(d,node)||ruined(d,u.pos.x,u.pos.z));
    }

    /** Use the strongest overlapping hazard, with the same falloff and clock as visual recovery. */
    public static double exposure(CampaignSavedData d,double x,double z){
        double strongest=0;
        for(int i=0;i<d.ruins.size();i++){
            Vec3 zone=d.ruins.get(i);
            if(!inside(zone,x,z))continue;
            double strength=NukeRules.radial(x-zone.x,z-zone.z,zone.y)*NukeRules.decay(d.ruinUntil.get(i)-d.clock);
            strongest=Math.max(strongest,strength);
        }
        return strongest;
    }

    /** SoldierMob squads automatically use their masks, both physical and parked. */
    static void irradiate(ServerLevel l,CampaignSavedData d){
        if(d.ruins.isEmpty())return;
        for(var p:l.players()){
            if(!p.isAlive()||p.isCreative()||p.isSpectator()
                    ||com.yourname.radaraddon.vs2.FarCoordEntityGuard.isForgeFakePlayer(p)
                    ||l.getServer().getPlayerList().getPlayer(p.getUUID())!=p)continue;
            Vec3 at=CampaignIntel.playerPos(p);
            if(!CampaignIntel.inWorld(at))continue;
            float amount=(float)(2*exposure(d,at.x,at.z));
            if(amount>0&&!GasMaskItem.protect(p))p.hurt(l.damageSources().magic(),amount);
        }
    }
    private static UUID receipt(UUID event,CampaignUnit u){return UUID.nameUUIDFromBytes((event+":nuke:"+u.id).getBytes(StandardCharsets.UTF_8));}
    private static double flat(Vec3 a,Vec3 b){return Math.hypot(a.x-b.x,a.z-b.z);}
}
