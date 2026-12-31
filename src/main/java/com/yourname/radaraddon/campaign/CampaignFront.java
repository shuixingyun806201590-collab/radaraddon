package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.strike.StrikeZoneOps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * 据点波次防守（用户 10-23，替换 10-20 的"坚守 2 小时 + 工兵夺回"）。流程见 docs/ai/tasks/2026-10-23-strikezone-capture.md：
 * PAC/岸舰节点的发射架与雷达都被毁 → 据点（同时只争夺一个，其余排队）→ 5 波：栏位轮换派机、第 2 波起轰炸机编队、
 * 每波中段和结尾各来一架 ch53 运输直升机；结尾那架被击落 = 本波守住（按在节点内时长分券），波间 8 分钟支线（2–3 个轰炸战区）。
 * 运输机在节点上空悬停 30 秒放下物资托盘、或节点内无人超过宽限 = 失守：5 分钟后节点原址修复、洞收回、武器 10 分钟无敌。
 * 第 5 波守住 = 占领：洞扩大、节点永久没了、敌方不能夺回（/campaign capture expand 让敌方往别处扩张）。
 */
public final class CampaignFront {
    private CampaignFront(){}
    /** 支线战区的 StrikeZone campaignNode 号：远离真节点号 0..15，每个据点 4 个号。 */
    static final int SIDE_BASE=100000;
    static final String PALLET_TAG="radaraddon_siege_pallet";
    /** 托盘下落的展示实体（不存档；重启后按标签清掉孤儿）。 */
    private static final Map<Integer,UUID> DROP=new HashMap<>();
    /** When each site's hover last counted a second (the pallet's descent runs on from there tick by tick; not saved). */
    private static final Map<Integer,Long> HOVER_AT=new HashMap<>();
    /** The transport switches to holding over the centre inside STATION_IN (m); the drop counts within DROP_R of it, settled to the drop height. */
    static final double STATION_IN=80,DROP_R=25,DROP_AGL=35;
    /** When each site's transport first came over the centre: after STATION_WAIT the drop counts even if it has not settled to the height (TAOV may not sink it at zero speed; a transport that never drops stalls the wave). Not saved. */
    private static final Map<Integer,Long> STATION_AT=new HashMap<>();
    static final long STATION_WAIT=20*20,STATION_GIVE_UP=45*20;
    /** The height the transport settles to over the site's centre to lower the pallet: DROP_AGL over the ground there (user 10-24: "悬停在投放目标中心上，然后降落一点，然后投放"). */
    static double dropHeight(ServerLevel l,Vec3 c){BlockPos col=BlockPos.containing(c.x,0,c.z);return (CampaignChunks.loaded(l,col)?l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,col.getX(),col.getZ()):c.y)+DROP_AGL;}
    private static boolean onStation(ServerLevel l,CampaignSavedData d,CampaignSite s,CampaignUnit t){
        if(!t.live()||flat(t.pos,s.pos)>CampaignSiege.HOVER_RANGE){STATION_AT.remove(s.id);return false;} // away from the site: the wait starts again
        long waited=d.clock-STATION_AT.computeIfAbsent(s.id,k->d.clock);
        // Over the centre at the drop height (or 20 s there); or 45 s anywhere over the site - holding at zero speed it may drift off the
        // centre or not sink, and then it hovered over the site and never dropped (10-24).
        return flat(t.pos,s.pos)<=DROP_R&&(t.pos.y<=dropHeight(l,s.pos)+8||waited>=STATION_WAIT)||waited>=STATION_GIVE_UP;
    }

    public static CampaignSite siteOfNode(CampaignSavedData d,int node){for(CampaignSite s:d.sites)if(s.node==node&&s.active())return s;return null;}
    /** 排队、争夺、占领期间原节点不在别处重建。 */
    public static boolean holdsNode(CampaignSavedData d,int node){return siteOfNode(d,node)!=null;}
    /** 正在打的那一个（失守后等修复的不算：下一个排队的可以开始）。 */
    /** A queued stronghold may open: none contested and no town siege running (PL-016 S3: one fight at a time, both ways). */
    static boolean free(ServerLevel l,CampaignSavedData d){return current(d)==null&&!CampaignCitySiege.anyActive(l,d);}
    static CampaignSite current(CampaignSavedData d){for(CampaignSite s:d.sites)if(s.state==CampaignSite.CONTESTED&&s.phase!=CampaignSite.REPAIR)return s;return null;}
    /** 本据点派出的栏位机、运输机、护航与支线防空车共用的 group。 */
    static int group(CampaignSite s){return -(1000+s.id);}
    /** 据点派出的栏位机/运输机/护航（group ≤ -1000）。 */
    public static boolean siegeUnit(CampaignUnit u){return u.group<=-1000;}
    /** 标记据点栏位/运输机/编队的调度优先级，所有实际机体仍受同类及全局上限约束。 */
    public static boolean capExempt(CampaignSavedData d,CampaignUnit u){return u.air!=null||siegeUnit(u)||formationSite(d,u)!=null;}

    /** 节点刚被摧毁（发射架与雷达都没了）：PAC/岸舰节点变成据点；已有争夺时排队，不挖洞。 */
    static CampaignSite queue(CampaignSavedData d,CampaignNode n){
        if(!(n.coastal() || retainedBattery(n)) || n.nuked || holdsNode(d,n.id)
                || n.zone<0 || n.zone>=d.regions.size() || CampaignNuke.ruined(d,n.pos.x,n.pos.z))return null;
        CampaignSite s=new CampaignSite();s.id=d.nextSite++;s.node=n.id;s.zone=n.zone;s.nodeType=n.type;s.pos=n.pos;s.state=CampaignSite.QUEUED;s.createdAt=d.clock;s.changedAt=d.clock;
        d.sites.add(s);d.setDirty();
        return s;
    }
    static boolean retainedBattery(CampaignNode n){
        return n!=null && n.disabled && NodeSites.eligible(n);
    }
    public static void contest(ServerLevel l,CampaignSavedData d,CampaignNode n){
        CampaignSite s=queue(d,n);
        if(s==null)return;
        if(free(l,d))open(l,d,s);
        else all(l,"§7[战役] "+typeName(n.type)+"节点被摧毁，据点 #"+s.id+" 排队中：当前争夺结束后立即开始。");
        RadarAddonMod.LOGGER.info("Campaign site {} at node {} ({}) {}",s.id,n.id,s.pos,s.state==CampaignSite.QUEUED?"queued":"contested");
    }
    private static void open(ServerLevel l,CampaignSavedData d,CampaignSite s){
        s.state=CampaignSite.CONTESTED;s.animateTo(CampaignSite.CONTESTED_R,d.clock);startWave(l,d,s,1);updateHoles(d);
        all(l,"§6[战役] 据点 #"+s.id+"（"+(int)s.pos.x+", "+(int)s.pos.z+"）争夺开始！"+(s.zone+1)+" 区控制范围收缩。守住 "+CampaignSiege.WAVES
            +" 波即可占领：节点内要一直有人，击落敌方运输直升机，别让它放下物资托盘。");
    }
    private static void startWave(ServerLevel l,CampaignSavedData d,CampaignSite s,int wave){
        clearSide(l,d,s);s.nukeState=NukeMission.NONE;s.nukeUnit=null;
        s.wave=wave;s.phase=CampaignSite.WAVE;s.waveStart=d.clock;s.waveEnd=d.clock+CampaignSiege.waveTicks(s,d.config.ticks("capture_hold"));s.openSent=wave!=1;s.midSent=false;s.endSent=false;
        s.presence.clear();s.emptySince=-1;s.formation=0;s.formationDropped=false;s.nextFormation=d.clock;s.hover=0;s.slots.clear();Arrays.fill(s.ready,0);d.setDirty();
        if(wave>1)all(l,"§c[战役] 据点 #"+s.id+" 第 "+wave+"/"+CampaignSiege.WAVES+" 波开始（空中栏位 "+CampaignSiege.airCap(s)+"、轰炸机栏位 "+CampaignSiege.bomberCap(s)+"）。3 分钟内回到节点。");
    }

    /** （原 /campaign capture start，指令已删）把离玩家最近的 PAC/岸舰节点当场判毁（不给奖励）并开一个快速测试据点。 */
    public static String startTest(ServerLevel l,CampaignSavedData d,Vec3 at){
        CampaignNode best=null;for(CampaignNode n:d.nodes.values())if(!n.disabled&&(n.type.equals("PAC")||n.coastal())&&(best==null||n.pos.distanceToSqr(at)<best.pos.distanceToSqr(at)))best=n;
        if(best==null)return "§c没有可用的防空/岸舰节点";
        CampaignRuntime.scuttle(l,d,best);CampaignVehicles.abandon(l,d,best);best.disabled=true;best.recoverAt=d.clock+d.config.ticks("recovery");best.diagnostic="capture_test";
        contest(l,d,best);CampaignSite s=siteOfNode(d,best.id);if(s==null)return "§c开据点失败";fast(d,s);
        return "§a测试据点 #"+s.id+"（节点 "+best.id+"，"+(int)s.pos.x+", "+(int)s.pos.z+"）"+(s.state==CampaignSite.QUEUED?"排队中":"已开始")+"：快速节奏（波 3 分钟、悬停 10 秒、支线 2 分钟）";
    }
    /** （原 /campaign capture fast，指令已删）离玩家最近的据点改成快速测试节奏。 */
    public static String fastNearest(CampaignSavedData d,Vec3 at){
        CampaignSite s=nearest(d,at);if(s==null)return "§c附近没有据点";fast(d,s);return "§a据点 #"+s.id+" 已切到快速测试节奏";
    }
    private static void fast(CampaignSavedData d,CampaignSite s){
        s.fast=true;
        if(s.state==CampaignSite.CONTESTED){s.waveEnd=Math.min(s.waveEnd,s.waveStart+CampaignSiege.waveTicks(s,d.config.ticks("capture_hold")));s.sideEnd=Math.min(s.sideEnd,d.clock+CampaignSiege.sideTicks(s));s.repairAt=Math.min(s.repairAt,d.clock+(s.nukeState==NukeMission.FAILED?NukeMission.repair(true):CampaignSiege.repairTicks(s)));}
        d.setDirty();
    }
    /** （原 /campaign capture next，指令已删）跳过当前阶段（测试）：波次 → 当作结尾运输机被击落；支线 → 立即结算。 */
    public static String next(ServerLevel l,CampaignSavedData d){
        CampaignSite s=current(d);if(s==null)return "§c当前没有争夺中的据点";
        if(s.phase==CampaignSite.WAVE){waveCleared(l,d,s);return "§a已跳过第 "+s.wave+" 波";}
        if(s.phase==CampaignSite.SIDE&&NukeMission.active(s.nukeState)){nukeOver(l,d,s,"测试跳过");return "§a核弹机支线已跳过";}
        if(s.phase==CampaignSite.SIDE){s.sideEnd=d.clock;return "§a支线即将结算";}
        return "§e据点在修复中";
    }
    static CampaignSite nearest(CampaignSavedData d,Vec3 at){CampaignSite best=null;for(CampaignSite s:d.sites)if(s.active()&&(best==null||flat(s.pos,at)<flat(best.pos,at)))best=s;return best;}

    /** 每秒（CampaignRuntime）。 */
    public static void tick(ServerLevel l,CampaignSavedData d){
        // 旧版工兵夺回已取消：在途的工兵直升机返航。
        for(CampaignUnit u:d.units.values())if(u.alive()&&u.task.equals("RETAKE")){u.task="RETURN";d.setDirty();}
        for(CampaignSite s:new ArrayList<>(d.sites)){
            // Only retire a legacy contest with no disabled objective behind it.
            if(s.nodeType.equals("PAC")&&(s.state==CampaignSite.QUEUED||s.state==CampaignSite.CONTESTED)
                    && !retainedBattery(d.nodes.get(s.node))){
                destroyByNuke(l,d,s);clearPallet(l,s);
                CampaignNode n=d.nodes.get(s.node);if(n!=null){n.disabled=false;n.invulnUntil=0;n.pacRepairAt=d.clock+d.config.ticks("recovery");n.pacEmptyAt=-1;}
                d.setDirty();continue;
            }
            if(s.state==CampaignSite.CONTESTED)siege(l,d,s);
            else if(s.state==CampaignSite.CLOSING&&d.clock-s.changedAt>CampaignSite.ANIM_TICKS){clearPallet(l,s);d.sites.remove(s);d.setDirty();}
        }
        if(free(l,d))for(CampaignSite s:d.sites)if(s.state==CampaignSite.QUEUED){open(l,d,s);break;}
        CampaignHerald.tick(l,d); // CZ-3: inbound bearings from real hulls, stuck units rerolled / given up
        updateHoles(d);
    }
    /** 每 tick：托盘挂索下降（悬停进度的小数部分插值，展示实体逐 tick 移动）。 */
    public static void animate(ServerLevel l,CampaignSavedData d){
        for(CampaignSite s:d.sites){
            if(s.state!=CampaignSite.CONTESTED||s.transport==null||s.hover<=0)continue;
            CampaignUnit t=d.units.get(s.transport);if(t==null||!t.alive()||!t.live()||flat(t.pos,s.pos)>CampaignSiege.HOVER_RANGE)continue;
            // Runs on from the last counted second: (hover + clock%20) jumped back every second whenever the per-second tick did not fall on clock%20==0.
            Long at=HOVER_AT.get(s.id);double done=at==null?s.hover:s.hover-20+Math.min(20,d.clock-at);
            drop(l,s,t,Math.max(0,Math.min(1,done/(double)CampaignSiege.hoverTicks(s))));
        }
    }

    /** 控制区上的洞（服务器即时；CampaignRegion.contains 会避开它们：敌方不在占领区选址、不当作本区）。排队中的据点不挖洞。 */
    /**
     * 占领：据点这一侧整片脱离控制区（用户 10-24："不是中间挖个洞，而是让这片区域直接脱离控制区"）。沿控制区中心→据点的方向，在据点
     * CAPTURED_R 之前切一刀：越线的每一串顶点，首尾放到两条边与切线的交点上，中间的沿切线均分——正好是多边形与半平面的交（区域仍是
     * 12 个顶点，存档格式不变）。据点离中心太近时最多切掉 65%，剩下的仍靠洞盖住据点（返回 false）。只有一个顶点越线（12 个顶点切不准）、
     * 或切完有已布置/在打的节点、打击节点落到区外（搬不动）就不切，照旧挖洞；落到区外的只有未布置的节点则切，再把它们换址回本区。
     */
    static boolean detach(ServerLevel l,CampaignSavedData d,CampaignSite s){
        if(s.zone<0||s.zone>=d.regions.size())return false;CampaignRegion r=d.regions.get(s.zone);int n=r.x.length;
        double cx=0,cz=0;for(int i=0;i<n;i++){cx+=r.x[i];cz+=r.z[i];}cx/=n;cz/=n;
        double ax=s.pos.x-cx,az=s.pos.z-cz,al=Math.hypot(ax,az);if(al<1)return false;ax/=al;az/=al;
        double[] p=new double[n];double lo=Double.POSITIVE_INFINITY,hi=Double.NEGATIVE_INFINITY;
        for(int i=0;i<n;i++){p[i]=(r.x[i]-cx)*ax+(r.z[i]-cz)*az;lo=Math.min(lo,p[i]);hi=Math.max(hi,p[i]);}
        double floor=lo+(hi-lo)*.35,cut=Math.max(al-CampaignSite.CAPTURED_R,floor);
        int first=-1;for(int i=0;i<n;i++)if(p[i]<=cut&&p[(i+1)%n]>cut){first=(i+1)%n;break;} // the start of a run past the line
        if(first<0)return al-CampaignSite.CAPTURED_R>=floor; // nothing past the line (or all of it, impossible past the 35% floor)
        double[] nx=r.x.clone(),nz=r.z.clone();
        for(int k=0;k<n;){int i=(first+k)%n;if(p[i]<=cut){k++;continue;}
            int len=0;while(len<n&&p[(i+len)%n]>cut)len++;if(len<2)return false; // one vertex past the line: no exact cut with 12 vertices
            int a=(i-1+n)%n,b=(i+len-1)%n,c=(i+len)%n;
            double ta=(cut-p[a])/(p[i]-p[a]),tb=(cut-p[b])/(p[c]-p[b]);
            double axs=r.x[a]+(r.x[i]-r.x[a])*ta,azs=r.z[a]+(r.z[i]-r.z[a])*ta,bxs=r.x[b]+(r.x[c]-r.x[b])*tb,bzs=r.z[b]+(r.z[c]-r.z[b])*tb;
            for(int j=0;j<len;j++){double f=j/(double)(len-1);nx[(i+j)%n]=axs+(bxs-axs)*f;nz[(i+j)%n]=azs+(bzs-azs)*f;}
            k+=len;}
        List<CampaignNode> strand=new ArrayList<>();
        for(CampaignNode o:d.nodes.values()){if(o.zone!=s.zone||o.id==s.node||inside(nx,nz,o.pos.x,o.pos.z))continue;
            if(o.disabled&&o.blocks.isEmpty()&&!holdsNode(d,o.id))continue; // destroyed and cleared: CampaignRuntime.rebuild picks a new site inside the zone
            if(!CampaignRuntime.idle(o)||o.strike())return false; // a laid or fighting node (or a strike node) would be left outside its zone: keep the hole
            strand.add(o);}
        System.arraycopy(nx,0,r.x,0,n);System.arraycopy(nz,0,r.z,0,n);
        for(CampaignNode o:strand)CampaignRuntime.relocate(l,d,o,"zone_detached");
        d.setDirty();return al-CampaignSite.CAPTURED_R>=floor;
    }
    /** Point in polygon (same rule as CampaignRegion.contains, without its holes). */
    private static boolean inside(double[] x,double[] z,double px,double pz){boolean in=false;for(int i=0,j=x.length-1;i<x.length;j=i++)if((z[i]>pz)!=(z[j]>pz)&&px<(x[j]-x[i])*(pz-z[i])/(z[j]-z[i])+x[i])in=!in;return in;}
    public static void updateHoles(CampaignSavedData d){
        for(CampaignRegion r:d.regions)r.holes.clear();
        for(CampaignSite s:d.sites)if(s.active()&&s.radius>0&&s.zone>=0&&s.zone<d.regions.size())d.regions.get(s.zone).holes.add(new Vec3(s.pos.x,s.radius,s.pos.z));
    }

    // ---------------- 争夺 ----------------
    private static void siege(ServerLevel l,CampaignSavedData d,CampaignSite s){
        if(s.wave==0){startWave(l,d,s,1);s.openSent=false;} // an old hold-mode site carries on as wave 1
        if(s.phase==CampaignSite.REPAIR){if(d.clock>=s.repairAt)repaired(l,d,s);return;}
        if(s.phase==CampaignSite.SIDE){side(l,d,s);return;}
        List<ServerPlayer> in=holders(l,d,s);
        if(in.isEmpty()){
            // 开波后有 3 分钟回到节点（支线在外面打）；之后节点内无人超过宽限即失守。
            if(s.emptySince<0)s.emptySince=Math.max(d.clock,s.waveStart+returnTicks(s));
            else if(d.clock-s.emptySince>=CampaignSiege.graceTicks(s)){fail(l,d,s,"节点内无人坚守");return;}
        }else{s.emptySince=-1;for(ServerPlayer p:in)s.presence.merge(p.getUUID(),20L,Long::sum);}
        if(!transports(l,d,s,in))return;
        slots(l,d,s,in);
        formation(l,d,s,in);
        CampaignAce.site(l,d,s,in); // final wave: the named ace, outside the slots
        if(s.transport==null&&d.clock%100==0)sweepDisplays(l,s);
        d.setDirty();
    }
    /** A duration for the chat: whole minutes, or seconds under a minute (fast test timings said "延长 0 分钟"). */
    static String span(long ticks){long s=Math.max(0,ticks/20);return s>=60&&s%60==0?s/60+" 分钟":s>=60?s/60+" 分 "+s%60+" 秒":s+" 秒";}
    static long returnTicks(CampaignSite s){return s.fast?30*20:3*60*20;}

    /** 运输直升机：开场（第 1 波，带两架战斗机夺制空）、中段、结尾。返回 false = 本波已结束（守住或失守）。 */
    private static boolean transports(ServerLevel l,CampaignSavedData d,CampaignSite s,List<ServerPlayer> in){
        if(s.transport!=null){
            CampaignUnit t=d.units.get(s.transport);
            if(t==null||!t.alive()||!t.task.equals("SUPPLY")){
                boolean end=s.transportEnd,killed=t==null||t.destroyed||t.hp<=0;s.transport=null;s.hover=0;dropGone(l,s);d.setDirty();
                all(l,"§a[战役] 据点 #"+s.id+" 的敌方运输直升机"+(killed?"被击落":"撤离")+"，物资未能投放"+(end?"。第 "+s.wave+" 波守住！":"。"));
                if(end){waveCleared(l,d,s);return false;}
            }else if(s.hover==0&&d.clock-t.born>CampaignSiege.transportTimeout(s)){
                // Never got there (no live slot, a shell held out, stuck on terrain): replace it. Left alone it flew until its fuel ran out
                // (about an hour), then counted as withdrawn - for the end transport a free "wave held".
                boolean end=s.transportEnd;vanish(l,d,t);s.transport=null;s.hover=0;dropGone(l,s);d.setDirty();
                // The wave's last transport: it did not drop, so the wave is held. Sending another kept the clock on 00:00 for good while
                // nothing reached the site (10-24: "时间到0了也不会自动进入下一个波次").
                if(end){all(l,"§a[战役] 据点 #"+s.id+" 的敌方运输直升机迟迟未到，物资未能投放。第 "+s.wave+" 波守住！");waveCleared(l,d,s);return false;}
                all(l,"§4[战役] 据点 #"+s.id+" 的敌方运输直升机迟迟未到，敌方重新派出一架。");
                if(!spawnTransport(l,d,s,end)){if(end)s.endSent=false;else if(s.openSent)s.midSent=false;} // no source now: the wave's own schedule retries it
                return true;
            }else{
                t.lastKnown=approach(s,t); // a save from before the altitude fix carries the ground-level aim point
                // 只有实体化的运输机才算悬停（玩家看得见、打得着）；离开投放圈进度保留不清零。
                // Counts once it holds over the centre, settled to the drop height (CampaignHeliSteer flies it there).
                if(onStation(l,d,s,t)){
                    if(s.hover==0)all(l,"§c[战役] 敌方运输直升机正在据点 #"+s.id+" 上空投放物资托盘！"+CampaignSiege.hoverTicks(s)/20+" 秒内击落它！");
                    if(s.hover<=20)CampaignContestGround.airlift(l,d,s,t);
                    s.hover+=20;HOVER_AT.put(s.id,d.clock);
                    if(s.hover>=CampaignSiege.hoverTicks(s)){landPallet(l,s);fail(l,d,s,"敌方运输直升机放下了物资托盘");return false;}
                }
                return true;
            }
        }
        // Stronghold aircraft come in from a random bearing ENTRY_R out (entry), owned by the nearest intact node or else the site's own
        // node; only with neither can nothing come: the opening/middle transports are skipped and at the wave's end it is held (10-24:
        // "没有节点的话怎么飞"; before, the end transport was retried every tick and the clock sat on 00:00 for good).
        boolean none=owner(d,s)==null;
        if(!s.openSent){if(none)s.openSent=true;else if(spawnTransport(l,d,s,false)){s.openSent=true;for(int i=0;i<CampaignSiege.airCap(s);i++)spawnSlot(l,d,s,0,in);}} // opening: two fighters for air control
        else if(!s.midSent&&d.clock>=s.waveStart+CampaignSiege.waveTicks(s,d.config.ticks("capture_hold"))/2){if(none||spawnTransport(l,d,s,false))s.midSent=true;}
        else if(s.midSent&&!s.endSent&&d.clock>=s.waveEnd){
            if(none){all(l,"§a[战役] 敌方已无可出动的节点，据点 #"+s.id+" 第 "+s.wave+" 波守住！");waveCleared(l,d,s);return false;}
            if(spawnTransport(l,d,s,true))s.endSent=true;}
        return true;
    }
    private static boolean spawnTransport(ServerLevel l,CampaignSavedData d,CampaignSite s,boolean end){
        CampaignNode from=owner(d,s);if(from==null)return false;Vec3 at=entry(l,s);
        CampaignUnit u=CampaignRuntime.newUnit(d,from,CampaignKind.HELI,at.add(0,CampaignRuntime.HELI_ALT,0));u.blueprint="default:ch53-lift";
        u.hp=CampaignKind.HELI.hp*CampaignSiege.TRANSPORT_HP; // a CH-53, not a gunship: one missile leaves it about half, like TAOV's own bar (10-24: shot down "at half health")
        aim(d,u,s,null,"SUPPLY");s.transport=u.id;s.transportEnd=end;s.hover=0;
        // 最后一波的运输机带两架 FOX3 护航（不占栏位）。
        if(s.wave>=CampaignSiege.WAVES){UUID foe=anyHolder(l,d,s);for(int i=0;i<2&&foe!=null&&CampaignRuntime.room(d,CampaignKind.FIGHTER)>0&&d.air.fighterPermitted(l,d,null,l.getServer().getPlayerList().getPlayer(foe));i++){CampaignUnit e=CampaignRuntime.newUnit(d,from,CampaignKind.FIGHTER,at.add((i*2-1)*60,226,0));e.blueprint=CampaignSiege.BLUEPRINT[1];aim(d,e,s,foe,"REINFORCE");CampaignHerald.expect(l,d,s,e,CampaignHerald.ESCORT,null);}}
        // CZ-3 (user 11-05): no bearing yet. The unit is virtual at a planned entry point and may wait on the physics budget or fail to spawn;
        // CampaignHerald announces its bearing / distance / ETA from the real hull once it exists (the planned bearing was said here, and players
        // flew out to an empty sky).
        CampaignHerald.expect(l,d,s,u,CampaignHerald.TRANSPORT,"§4[战役] 敌方运输直升机正在向据点 #"+s.id+" 集结"+(end?"（第 "+s.wave+" 波最后一架）":"")+"，出现后报告方位。准备击落它！");
        d.setDirty();return true;
    }

    /** 栏位轮换：死亡后按机种冷却、返航（3 分钟无目标/失去目标）冷却减半；哪个机种先好刷哪个，同一机种同时只飞一架。 */
    private static void slots(ServerLevel l,CampaignSavedData d,CampaignSite s,List<ServerPlayer> in){
        for(SiegeSlot slot:new ArrayList<>(s.slots)){
            CampaignUnit u=slot.unit==null?null:d.units.get(slot.unit);
            if(u==null||!u.alive()){s.ready[slot.type]=d.clock+CampaignSiege.cooldown(s,slot.type);s.slots.remove(slot);continue;}
            boolean busy=u.task.equals("REINFORCE")||u.task.equals("ENGAGE")||u.task.equals("INVESTIGATE");
            if(busy&&slot.arrivedAt<0&&flat(u.pos,s.pos)<=CampaignSiege.ARRIVE){slot.arrivedAt=d.clock;slot.lastTarget=d.clock;}
            if(busy&&(u.hostile!=null&&d.clock-u.trackSeen<=200||CampaignAiPilots.hasTarget(u.shipId)))slot.lastTarget=d.clock; // a new-AI hull reports its own target (CZ-1)
            if(busy&&slot.arrivedAt>=0&&d.clock-slot.lastTarget>=CampaignSiege.noTargetTicks(s)){u.task="RETURN";u.hostile=null;busy=false;}
            if(!busy){s.ready[slot.type]=d.clock+CampaignSiege.cooldown(s,slot.type)/2;s.slots.remove(slot);if(!u.task.equals("RETURN"))u.task="RETURN";continue;}
            // Data link (user 10-25 log: a gunship held 350 blocks off a stale point, "track 564060 ticks old", and never saw the player it was
            // sent for): while players stand in the stronghold, an arrived slot aircraft without a fresh track of its own is vectored onto one of
            // them; it still has to see them itself (CampaignIntel.enemySees) before it attacks.
            if(u.kind==CampaignKind.HELI&&slot.arrivedAt>=0&&!in.isEmpty()&&d.clock-u.trackSeen>CampaignIntel.TRACK_HOLD){ // helicopters: the only ones that take on a person
                ServerPlayer target=null;for(ServerPlayer p:in)if(p.getUUID().equals(u.hostile))target=p;
                if(target==null){target=in.get(0);u.hostile=target.getUUID();}
                u.lastKnown=CampaignIntel.playerPos(target);u.lastSeen=d.clock;}
            // Inbound: keep the track fresh so lost_contact does not turn it around on a long flight from another node.
            if(slot.arrivedAt<0&&u.task.equals("REINFORCE")){u.lastSeen=d.clock;u.lastKnown=approach(s,u);if(u.hostile==null&&!in.isEmpty())u.hostile=in.get(0).getUUID();}
        }
        if(in.isEmpty())return;
        int air=0,bombers=0,roles=roles(l,d,s);for(SiegeSlot slot:s.slots)if(slot.bomber)bombers++;else air++;
        fill(l,d,s,in,false,CampaignSiege.airCap(s)-air,roles);
        fill(l,d,s,in,true,CampaignSiege.bomberCap(s)-bombers,roles);
    }
    // An unavailable interceptor must not block a gunship with a separate quota.
    private static void fill(ServerLevel l,CampaignSavedData d,CampaignSite s,List<ServerPlayer> in,boolean bomber,int left,int roles){
        if(in.isEmpty())return;
        int skipped=0;
        while(left>0){
            int t=pick(s,bomber,d.clock,roles,skipped);
            if(t<0)break;
            if(spawnSlot(l,d,s,t,in))left--;
            else skipped|=1<<t;
        }
    }
    /** Within ROLE_RANGE of the site now: players flying VS aircraft (ROLE_AIR), players on foot or in ground / sea VS vehicles (ROLE_GROUND). */
    static final double ROLE_RANGE=3000;
    static int roles(ServerLevel l,CampaignSavedData d,CampaignSite s){
        int r=0;
        for(ServerPlayer p:l.players()){
            if(CampaignIntel.exempt(d,p)||flat(CampaignIntel.playerPos(p),s.pos)>ROLE_RANGE)continue; // AIR-1: seated pilots ride in the shipyard
            r|=CampaignIntel.airborne(l,p)?CampaignSiege.ROLE_AIR:CampaignSiege.ROLE_GROUND;
        }
        return r;
    }
    /**
     * The next type for a free slot: among the types open this wave and off cooldown (one of each, unless there are more slots than open
     * types), one that can attack what is there now first (CZ-1, user 10-25: a fighter that left for want of an airborne player is
     * replaced by a ground-attack type; a player taking off brings fighters back), then the earliest ready. With nothing there
     * (roles 0) it is the earliest ready, as before.
     */
    /** How well type t answers the targets there now: 2 made for them (fighters for a player in the air), 1 can take them on too (rseji-aa), 0 not at all. */
    static int fit(int t,int roles){int r=CampaignSiege.ROLE[t];return (r&roles)==0?0:(r&~roles)==0?2:1;}
    static int pick(CampaignSite s,boolean bomber,long clock,int roles){
        return pick(s,bomber,clock,roles,0);
    }
    static int pick(CampaignSite s,boolean bomber,long clock,int roles,int skipped){
        int best=-1,open=0,used=0;
        for(int t=0;t<CampaignSiege.TYPES;t++)if(CampaignSiege.bomber(t)==bomber&&CampaignSiege.FROM_WAVE[t]<=s.wave)open++;
        for(SiegeSlot slot:s.slots)if(slot.bomber==bomber)used++;
        // More slots than types open this wave (a failed side mission's extra slot, e.g. wave 2 has only the bomb bomber): the extra slots
        // may fly a second of a type, else the penalty slot stood empty for good. Below that, one of each type, so a slot waits on a cooldown.
        boolean doubles=used>=open;
        for(int t=0;t<CampaignSiege.TYPES;t++){
            if((skipped&(1<<t))!=0||CampaignSiege.bomber(t)!=bomber||CampaignSiege.FROM_WAVE[t]>s.wave||s.ready[t]>clock)continue;
            boolean flying=false;for(SiegeSlot slot:s.slots)if(slot.type==t){flying=true;break;}
            int fit=fit(t,roles),bestFit=best<0?-1:fit(best,roles);
            if((!flying||doubles)&&(best<0||fit>bestFit||fit==bestFit&&s.ready[t]<s.ready[best]))best=t;
        }
        return best;
    }
    private static boolean spawnSlot(ServerLevel l,CampaignSavedData d,CampaignSite s,int type,List<ServerPlayer> in){
        if(in.isEmpty())return false;CampaignNode from=owner(d,s);if(from==null)return false;CampaignKind k=CampaignSiege.KIND[type];
        long contact=CampaignSavedData.PREFIX|d.nextId;
        if(CampaignRuntime.room(d,k)<=0||PatrolAir.blocked(d,CampaignSiege.blueprint(type,contact)))return false;
        ServerPlayer target=in.get((int)Math.floorMod(contact,(long)in.size()));
        if(k==CampaignKind.FIGHTER&&!d.air.fighterPermitted(l,d,null,target))return false;
        CampaignUnit u=CampaignRuntime.newUnit(d,from,k,entry(l,s).add(0,k==CampaignKind.HELI?CampaignRuntime.HELI_ALT:k==CampaignKind.BOMBER?200:220,0));u.blueprint=CampaignSiege.blueprint(type,u.contact);
        aim(d,u,s,target.getUUID(),"REINFORCE");
        SiegeSlot slot=new SiegeSlot();slot.bomber=CampaignSiege.bomber(type);slot.type=type;slot.unit=u.id;slot.lastTarget=d.clock;s.slots.add(slot);d.setDirty();
        CampaignHerald.expect(l,d,s,u,CampaignHerald.SLOT,null); // CZ-3: no chat; HUD/voice once real; given up (slot freed) if it never spawns
        return true;
    }
    static void aim(CampaignSavedData d,CampaignUnit u,CampaignSite s,UUID hostile,String task){
        u.group=group(s);u.battleNode=u.node;u.reinforcement=true;u.task=task;u.hostile=hostile;u.lastKnown=approach(s,u);u.lastSeen=d.clock;
        Vec3 dir=new Vec3(s.pos.x-u.pos.x,0,s.pos.z-u.pos.z);u.vel=(dir.lengthSqr()<1?new Vec3(0,0,1):dir.normalize()).scale(u.kind.speed);
    }

    /**
     * 飞向据点时瞄的点（10-23 实机：瞄据点地面高度 + 30/45 格，虚拟机在丘陵上卡 terrain_wait 到不了、低空刷出来掉进海里）。
     * 移动时还会再加机种高度：运输机 +40（悬停约离地 100），编队轰炸机 +160，栏位机按机种 +30/45。
     */
    static Vec3 approach(CampaignSite s,CampaignUnit u){
        double up=u.task.equals("SUPPLY")?60:u.task.equals("RAID")?0:u.kind==CampaignKind.HELI?70:180;
        return new Vec3(s.pos.x,s.pos.y+up,s.pos.z);
    }

    /** 第 2 波起的轰炸机编队（不占轰炸机栏位）：投弹不破坏地形，投完直飞 800 格消失；投弹成功本波延长，全员安全离开则立刻下一编队。 */
    private static void formation(ServerLevel l,CampaignSavedData d,CampaignSite s,List<ServerPlayer> in){
        if(s.wave<2)return;
        if(s.formation!=0){
            boolean up=false,killed=false;
            for(CampaignUnit u:d.units.values())if(u.group==s.formation){if(u.alive()&&(u.task.equals("RAID")||u.task.equals("EGRESS")))up=true;if(u.destroyed)killed=true;}
            if(up)return;
            s.nextFormation=s.formationDropped&&!killed?d.clock:d.clock+CampaignSiege.formationCooldown(s);s.formation=0;s.formationDropped=false;d.setDirty();
        }
        if(s.endSent||d.clock<s.nextFormation||in.isEmpty())return;
        CampaignNode from=owner(d,s);if(from==null)return;Vec3 at=entry(l,s);
        int count=Math.min(CampaignRuntime.room(d,CampaignKind.BOMBER),
                s.failures>0?CampaignSiege.FORMATION_PUNISHED:CampaignSiege.FORMATION);
        if(count<=0)return;
        int group=(int)d.nextId;
        for(int i=0;i<count;i++){CampaignUnit u=CampaignRuntime.newUnit(d,from,CampaignKind.BOMBER,at.add((i-1)*50,200+i*6,0));u.blueprint=CampaignRuntime.BOMBER_RAID;
            aim(d,u,s,in.get(0).getUUID(),"RAID");u.group=group;u.ammo=CampaignRaids.BOMBS;
            // CZ-3: the line is staged once per group with no bearing; CampaignHerald gives the bearing when the first bomber is real.
            CampaignHerald.expect(l,d,s,u,CampaignHerald.FORMATION,"§4[战役] 敌方轰炸机编队（"+count+" 架）正在集结，目标据点 #"+s.id+"，出现后报告方位。投弹成功本波延长 "+span(CampaignSiege.extendTicks(s))+"！");}
        s.formation=group;s.formationDropped=false;d.setDirty();
    }
    /** 编队第一次投弹命中据点（CampaignRaids.overTarget）：本波立刻延长。原来等全编队离场才延长，期间本波结尾运输机已出发就被吞掉。 */
    static void formationHit(ServerLevel l,CampaignSite s){
        if(s.formationDropped)return;s.formationDropped=true;if(s.endSent)return;
        s.waveEnd+=CampaignSiege.extendTicks(s);all(l,"§c[战役] 轰炸机编队对据点 #"+s.id+" 投弹成功，第 "+s.wave+" 波延长 "+span(CampaignSiege.extendTicks(s))+"。");
    }
    /** 编队轰炸机投完：不返航，沿航向直飞 800 格后消失（CampaignRuntime.move / CampaignBodies.update 调 vanish）。 */
    public static CampaignSite formationSite(CampaignSavedData d,CampaignUnit u){if(u.group==0)return null;for(CampaignSite s:d.sites)if(s.state==CampaignSite.CONTESTED&&s.formation==u.group)return s;return null;}
    public static void egress(CampaignUnit u){u.task="EGRESS";Vec3 h=new Vec3(u.vel.x,0,u.vel.z);if(h.lengthSqr()<1e-4)h=new Vec3(0,0,1);u.lastKnown=u.pos.add(h.normalize().scale(800));}
    public static void egressArrived(ServerLevel l,CampaignSavedData d,CampaignUnit u){if(u.task.equals("EGRESS")&&flat(u.pos,u.lastKnown)<80)vanish(l,d,u);}
    public static void vanish(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        if(u.air!=null&&u.shell){
            com.yourname.radaraddon.vs2.KinematicShipVelocity.remove(u.shipId);
            u.shell=false;
        }
        u.retired=true;u.task="RETURN";u.pending=new CompoundTag();
        if(u.shipId>0){long id=u.shipId;CampaignBodies.TEARDOWN.add(id);try{com.yourname.radaraddon.munitions.AiCombatMass.discardAi(l,id);com.yourname.radaraddon.vs2.VS2ShipOps.deleteShipById(l,id);}finally{CampaignBodies.TEARDOWN.remove(id);}
            if(com.yourname.radaraddon.vs2.VsPhysics.shipById(l,id)==null){u.shipId=0;d.shipsChanged();}}
        d.setDirty();
    }

    // ---------------- 结算 ----------------
    private static void waveCleared(ServerLevel l,CampaignSavedData d,CampaignSite s){
        recall(l,d,s);boolean last=s.wave>=CampaignSiege.WAVES;pay(d,s,last?CampaignSiege.FINAL_POOL:CampaignSiege.WAVE_POOL);
        if(last){
            s.state=CampaignSite.CAPTURED;s.phase=CampaignSite.WAVE;if(detach(l,d,s)){s.radius=0;s.fromRadius=0;s.changedAt=d.clock;}else s.animateTo(CampaignSite.CAPTURED_R,d.clock); // cut out of the zone: no hole ring left on the map (user 10-24: "结束了就不要那个蓝色圈"); kept only where the cut could not be madeclearSide(l,d,s);d.setDirty();
            all(l,"§a[战役] 据点 #"+s.id+" "+CampaignSiege.WAVES+" 波全部守住，已占领！"+(s.zone+1)+" 区控制范围进一步收缩，敌方无法夺回。奖励 "+CampaignSiege.FINAL_POOL+" 券按坚守时长分配。");
            if(!CampaignPacTest.active(d)) DispatchWire.report(l,"advance","capture:"+s.id+":"+d.clock,
                    DispatchWire.unit(l,s.presence,"我方守备队"),s.pos,"守住最后一波，占领据点 #"+s.id);
            RadarAddonMod.LOGGER.info("Campaign site {} captured",s.id);return;
        }
        if(s.wave==NukeMission.AT_WAVE){s.phase=CampaignSite.SIDE;nukeStart(l,d,s);d.setDirty();
            all(l,"§a[战役] 第 "+s.wave+" 波守住，"+CampaignSiege.WAVE_POOL+" 券按坚守时长分配。§c§l支线：敌方核弹机来袭！§r§c在敌机抛投核弹前将其击落，否则据点遭核打击、本次争夺失败。");return;}
        // Side missions take turns (user 10-26: the rally point, then "摧毁敌方火箭炮"); the first one at a site is a coin toss. No battery spot: the rally point.
        s.phase=CampaignSite.SIDE;boolean mlrs=s.wave==1?new Random(CampaignRuntime.mix(l.getSeed()^s.id^d.clock)).nextBoolean():s.sideKind!=CampaignSite.MLRS;
        s.sideKind=mlrs&&CampaignMlrs.spawn(l,d,s,host(d,s),group(s))?CampaignSite.MLRS:CampaignSite.RALLY;
        if(s.sideKind==CampaignSite.RALLY)spawnSide(l,d,s);
        boolean any=s.sideKind==CampaignSite.MLRS?!s.mlrs.isEmpty():!s.side.isEmpty();
        s.sideEnd=d.clock+(any?CampaignSiege.sideTicks(s):CampaignSiege.sideBreak(s));d.setDirty();
        all(l,"§a[战役] 第 "+s.wave+" 波守住，"+CampaignSiege.WAVE_POOL+" 券按坚守时长分配。"+(!any?"":s.sideKind==CampaignSite.MLRS
            ?"§c支线：敌方火箭炮营在据点"+bearing(s,s.sidePos.get(0))+"方约 "+Math.round(flat(s.sidePos.get(0),s.pos)/100)/10.0+" km 处展开（"+s.mlrs.size()+" 辆远程火箭炮），会定时齐射轰炸节点，"
              +span(CampaignSiege.sideTicks(s))+"内全部摧毁，否则下一波敌人更多。"
            :"§e支线：据点周边出现 "+s.side.size()+" 个敌方轰炸战区，"+span(CampaignSiege.sideTicks(s))+"内全部摧毁，否则下一波敌人更多。"));
    }
    private static void pay(CampaignSavedData d,CampaignSite s,int pool){pay(d,s,pool,"siege");}
    private static void pay(CampaignSavedData d,CampaignSite s,int pool,String tag){
        s.lastPay=new HashMap<>();s.lastPayWave=s.wave;long total=0;for(long v:s.presence.values())total+=v;if(total<=0)return;
        List<Map.Entry<UUID,Long>> rows=new ArrayList<>(s.presence.entrySet());rows.sort(Map.Entry.comparingByKey());int left=pool;
        for(int i=0;i<rows.size();i++){var e=rows.get(i);int m=i==rows.size()-1?left:(int)Math.floor(pool*(double)e.getValue()/total);left-=m;if(m<=0)continue;
            UUID id=UUID.nameUUIDFromBytes((tag+":"+s.id+":"+s.wave+":"+e.getKey()).getBytes(StandardCharsets.UTF_8));
            CompoundTag w=new CompoundTag();w.putUUID("player",e.getKey());w.putInt("money",m);w.putInt("rp",0);w.putBoolean("paid",false);d.rewards.putIfAbsent(id,w);s.lastPay.put(e.getKey(),m);}
        d.setDirty();
    }
    private static void fail(ServerLevel l,CampaignSavedData d,CampaignSite s,String why){
        // the nuke (CZ-1): the node rebuilds later (NukeMission.repair), user 10-25 "只不过会晚一点再重新建立PAC系统"
        long repair=s.nukeState==NukeMission.FAILED?NukeMission.repair(s.fast):CampaignSiege.repairTicks(s);
        recall(l,d,s);clearSide(l,d,s);s.phase=CampaignSite.REPAIR;s.repairAt=d.clock+repair;s.hover=0;d.setDirty();
        all(l,"§c[战役] 据点 #"+s.id+" 失守："+why+"。敌方节点武器 "+span(repair)+"后修复，控制区恢复。");
        RadarAddonMod.LOGGER.info("Campaign site {} lost: {}",s.id,why);
        if(!CampaignPacTest.active(d)) DispatchWire.report(l,"lost","lost:"+s.id+":"+d.clock,
                "敌军",s.pos,"夺回据点 #"+s.id+"，"+why);
    }
    private static void repaired(ServerLevel l,CampaignSavedData d,CampaignSite s){
        CampaignNode n=d.nodes.get(s.node);
        if(n!=null&&n.disabled&&!n.blocks.isEmpty())return; // the wreck is still being cleared (CampaignBases.destroy leases its chunk): next second
        if(n!=null&&n.disabled&&!n.nuked&&!CampaignNuke.ruined(d,s.pos.x,s.pos.z)){CampaignRuntime.reset(l,d,n,s.zone,s.pos,s.nodeType);n.invulnUntil=d.clock+CampaignSiege.invulnTicks(s);}
        clearPallet(l,s);close(d,s);s.nukeState=NukeMission.NONE;s.nukeUnit=null;
        all(l,"§c[战役] 敌方"+typeName(s.nodeType)+"节点在据点 #"+s.id+" 原址修复完毕，"+(s.zone+1)+" 区控制范围恢复；节点武器 "+span(CampaignSiege.invulnTicks(s))+"内无敌。");
    }
    /** 本据点在空中的敌机全部撤回（编队里已投完的继续直飞消失）。 */
    private static void recall(ServerLevel l,CampaignSavedData d,CampaignSite s){
        for(CampaignUnit u:d.units.values()){if(!u.alive()||!u.kind.mobile())continue;
            if(u.group==group(s)||s.formation!=0&&u.group==s.formation&&u.task.equals("RAID")){u.task="RETURN";u.hostile=null;}}
        s.slots.clear();s.formation=0;s.formationDropped=false;s.transport=null;s.hover=0;dropGone(l,s);d.setDirty();
    }
    private static void close(CampaignSavedData d,CampaignSite s){s.state=CampaignSite.CLOSING;s.phase=CampaignSite.WAVE;s.animateTo(0,d.clock);s.transport=null;s.hover=0;d.setDirty();}
    /** 核弹命中的据点：直接关闭（洞收回、敌机撤回、支线撤掉），之后该处是核污染区。 */
    static void destroyByNuke(ServerLevel l,CampaignSavedData d,CampaignSite s){recall(l,d,s);clearSide(l,d,s);close(d,s);}
    /** Test setup closes missions without synchronously tearing down their component blocks. */
    static void closeForPacTest(ServerLevel l,CampaignSavedData d,CampaignSite s){
        recall(l,d,s);for(int[] z:s.side)StrikeZoneOps.endCampaignZone(l,z[0]);
        s.side.clear();s.sidePos.clear();s.mlrs.clear();close(d,s);
    }
    /** A single closed site's small pallet per second; unloaded blocks use a bounded lease, never a synchronous read. */
    static boolean clearPacTestPallets(ServerLevel l,CampaignSavedData d){
        for(CampaignSite s:new ArrayList<>(d.sites))if(s.state==CampaignSite.CLOSING){
            UUID lease=UUID.nameUUIDFromBytes(("pac-test-pallet:"+s.id).getBytes(StandardCharsets.UTF_8));
            Block b=palletBlock();
            for(var it=s.pallet.iterator();it.hasNext();){BlockPos p=it.next();
                if(!CampaignChunks.loaded(l,p)){com.yourname.radaraddon.munition.terrain.AmmoChunkLeases.request(l,lease,new net.minecraft.world.level.ChunkPos(p),com.yourname.radaraddon.munition.terrain.LeasePurpose.EVENT,1);continue;}
                if(b!=null&&l.getBlockState(p).is(b))l.removeBlock(p,false);it.remove();
            }
            if(s.pallet.isEmpty()){com.yourname.radaraddon.munition.terrain.AmmoChunkLeases.release(l,lease);dropGone(l,s);d.sites.remove(s);updateHoles(d);}
            d.setDirty();return true;
        }
        return false;
    }

    // ---------------- 支线 ----------------
    private static void side(ServerLevel l,CampaignSavedData d,CampaignSite s){
        if(s.nukeState!=NukeMission.NONE){nukeSide(l,d,s);if(s.phase==CampaignSite.SIDE&&s.nukeState==NukeMission.DONE&&d.clock>=s.sideEnd)startWave(l,d,s,s.wave+1);return;}
        if(s.sideKind==CampaignSite.MLRS&&!s.mlrs.isEmpty()){
            if(CampaignMlrs.alive(d,s)==0){s.mlrs.clear();s.sidePos.clear();s.sideEnd=Math.min(s.sideEnd,d.clock+CampaignSiege.sideBreak(s));d.setDirty();
                all(l,"§a[战役] 支线完成：敌方火箭炮营全部摧毁！第 "+(s.wave+1)+" 波 "+Math.max(1,(s.sideEnd-d.clock)/20)+" 秒后开始。");}
            else if(d.clock>=s.sideEnd)penalize(l,d,s);
        }
        else if(!s.side.isEmpty()){
            boolean left=false;for(int[] z:s.side)if(StrikeZoneOps.campaignZoneAlive(l,z[0])){left=true;break;}
            if(!left){s.side.clear();s.sidePos.clear();s.sideEnd=Math.min(s.sideEnd,d.clock+CampaignSiege.sideBreak(s));d.setDirty();
                all(l,"§a[战役] 支线完成：轰炸战区全部摧毁！第 "+(s.wave+1)+" 波 "+Math.max(1,(s.sideEnd-d.clock)/20)+" 秒后开始。");}
            else if(d.clock>=s.sideEnd)penalize(l,d,s);
        }
        if(d.clock>=s.sideEnd)startWave(l,d,s,s.wave+1);
    }
    private static void penalize(ServerLevel l,CampaignSavedData d,CampaignSite s){
        s.failures++;String what;
        if(s.failures==1){s.airExtra=Math.min(8,s.airExtra+1);s.bomberExtra=Math.min(8,s.bomberExtra+1);what="空中栏位 +1、轰炸机栏位 +1";}
        else if(l.random.nextBoolean()){s.airExtra=Math.min(8,s.airExtra+1);what="空中栏位 +1";}
        else{s.bomberExtra=Math.min(8,s.bomberExtra+1);what="轰炸机栏位 +1";}
        s.lastPenalty=what;d.setDirty();
        all(l,"§c[战役] 支线失败："+(s.sideKind==CampaignSite.MLRS?"敌方火箭炮营没有全部摧毁":"轰炸战区没有全部摧毁")+"。下一波 "+what+"，轰炸机编队按可用席位出动、投弹延长 7 分钟。");
    }
    /** 2–3 个轰炸战区：在本控制区内、离据点 1200–4000 格的陆地；第一个配道尔，其余配猎豹（挂在最近的有雷达节点上，CampaignBases 按车自己的位置布置）。 */
    private static void spawnSide(ServerLevel l,CampaignSavedData d,CampaignSite s){
        s.side.clear();s.sidePos.clear();Random r=new Random(CampaignRuntime.mix(l.getSeed()^d.clock^s.id));int want=2+r.nextInt(2);
        CampaignRegion region=s.zone>=0&&s.zone<d.regions.size()?d.regions.get(s.zone):null;List<Vec3> taken=new ArrayList<>();
        for(int pass=0;pass<2&&taken.size()<want;pass++)for(int t=0;t<240&&taken.size()<want;t++){
            double a=r.nextDouble()*Math.PI*2,dist=CampaignSiege.SIDE_MIN+r.nextDouble()*(CampaignSiege.SIDE_MAX-CampaignSiege.SIDE_MIN),x=Math.floor(s.pos.x+Math.cos(a)*dist),z=Math.floor(s.pos.z+Math.sin(a)*dist);
            if(pass==0&&region!=null&&!region.contains(x,z))continue; // second pass: anywhere around the site
            if(!CampaignTerrain.dry(l,x,z)||CampaignNuke.ruined(d,x,z))continue;
            boolean crowded=false;for(Vec3 o:taken)if(Math.hypot(o.x-x,o.z-z)<CampaignSiege.SIDE_GAP){crowded=true;break;}if(crowded)continue;
            taken.add(new Vec3(x,0,z));
        }
        CampaignNode host=host(d,s);List<Vec3> parked=new ArrayList<>();
        for(int k=0;k<taken.size();k++){
            Vec3 p=taken.get(k);int id=SIDE_BASE+s.id*4+k;boolean tor=k==0;
            StrikeZoneOps.beginCampaignZone(l,id,p.x,p.z);s.side.add(new int[]{id,tor?1:0});s.sidePos.add(p);
            if(host==null)continue;Vec3 v=CampaignVehicles.spot(l,r,p,24,70,parked,30);if(v==null)continue;
            CampaignUnit u=CampaignRuntime.newUnit(d,host,tor?CampaignKind.TOR:CampaignKind.GEPARD,v);u.task="SIDE";u.group=group(s);u.reinforcement=true;
        }
        d.setDirty();
    }
    /** 支线结束：没打掉的战区撤掉（不给奖励），支线防空车原地报废。 */
    private static void clearSide(ServerLevel l,CampaignSavedData d,CampaignSite s){
        for(int[] z:s.side)StrikeZoneOps.endCampaignZone(l,z[0]);s.side.clear();s.sidePos.clear();s.mlrs.clear();
        for(CampaignUnit u:new ArrayList<>(d.units.values()))if(sideVehicle(u)&&u.group==group(s)&&u.alive()){if(CampaignSiegeTanks.siege(u))continue;u.hp=0;CampaignBases.destroy(l,d,u);} // PL-016 S5: site 1000+k's group -(2000+k) is a town's defenders'
        d.setDirty();
    }
    // ---------------- 拦截核弹机支线（CZ-1，NukeMission） ----------------
    /** 第 4 波守住后：一架 jh17-nuke 从 6 km 外进场（新 AI 驾驶：低空突防、过肩抛投据点中心）。 */
    private static void nukeStart(ServerLevel l,CampaignSavedData d,CampaignSite s){
        s.nukeState=NukeMission.INBOUND;s.nukeStart=d.clock;s.nukeImpact=0;s.nukeVirtual=false;s.nukeWon=false;s.nukeUnit=null;
        s.sideEnd=d.clock+NukeMission.timeout(s.fast)+NukeMission.TOF+NukeMission.DUD+CampaignSiege.sideBreak(s); // nukeSide ends it as it goes
        CampaignNode from=owner(d,s);
        if(from==null){nukeOver(l,d,s,"没有出发节点");return;}
        if(AirCommand.free(d)<1||PatrolAir.blocked(d,NukeMission.BLUEPRINT))return; // INBOUND with no contact waits for a free slot
        double a=l.random.nextDouble()*Math.PI*2;
        CampaignUnit u=CampaignRuntime.newUnit(d,from,CampaignKind.FIGHTER,new Vec3(s.pos.x+Math.cos(a)*NukeMission.ENTRY_R,s.pos.y+NukeMission.ENTRY_ALT,s.pos.z+Math.sin(a)*NukeMission.ENTRY_R));
        u.blueprint=NukeMission.BLUEPRINT;u.hp*=NukeMission.HP_SCALE;aim(d,u,s,anyHolder(l,d,s),"REINFORCE");s.nukeUnit=u.id;d.setDirty();
        RadarAddonMod.LOGGER.info("Campaign site {} nuke mission: bomber {} from {} km {}",s.id,u.contact,Math.round(NukeMission.ENTRY_R/100)/10.0,bearing(s,u.pos));
    }
    /** 每秒：按 NukeMission.step 推进，处理状态变化。 */
    private static void nukeSide(ServerLevel l,CampaignSavedData d,CampaignSite s){
        if(!NukeMission.active(s.nukeState))return;
        if(s.nukeState==NukeMission.INBOUND && s.nukeUnit==null){
            if(AirCommand.free(d)>0&&!PatrolAir.blocked(d,NukeMission.BLUEPRINT))nukeStart(l,d,s);
            return;
        }
        CampaignUnit u=s.nukeUnit==null?null:d.units.get(s.nukeUnit);
        boolean live=u!=null&&u.live();int ai=live?com.yourname.radaraddon.ai.tac.GaDriver.nukeStatus(u.shipId):-1;
        int was=s.nukeState,now=NukeMission.step(was,u!=null&&u.destroyed,u==null||!u.alive(),live,ai==2,ai==1,u==null?1e9:flat(u.pos,s.pos),d.clock,s.nukeStart,s.nukeImpact,s.nukeVirtual,s.fast);
        if(now==was)return;
        s.nukeState=now;d.setDirty();
        if(now==NukeMission.RUNIN&&was<NukeMission.RUNIN)all(l,"§c[战役] 核弹机转入低空突防，距据点 #"+s.id+" "+Math.round(flat(u.pos,s.pos)/100)/10.0+" km！");
        else if(now==NukeMission.AWAY){
            // The fall clock runs from the real release tick (nukeSide only looks once a second).
            long rel=live?com.yourname.radaraddon.ai.tac.GaDriver.nukeReleasedAt(u.shipId):-1,late=rel<0?0:Math.max(0,Math.min(NukeMission.TOF,l.getGameTime()-rel));
            s.nukeImpact=d.clock+NukeMission.TOF-late;s.nukeVirtual=!live;if(u!=null&&!live&&u.alive())egress(u);
            all(l,"§4§l[战役] 核弹已投下！§r§c约 "+(NukeMission.TOF-late+19)/20+" 秒后落在据点 #"+s.id+"。");
            RadarAddonMod.LOGGER.info("Campaign site {} nuke away ({})",s.id,live?"live toss":"virtual");}
        else if(now==NukeMission.FAILED)nukeFail(l,d,s,"敌方核弹在据点爆炸");
        else if(now==NukeMission.DONE){
            if(NukeMission.won(was,u!=null&&u.destroyed)){s.nukeWon=true;pay(d,s,NukeMission.POOL,"nuke");s.sideEnd=d.clock+CampaignSiege.sideBreak(s);
                all(l,"§a[战役] 支线完成："+(was==NukeMission.AWAY?"核弹未起爆！":"核弹机已击落！")+"奖励 "+NukeMission.POOL+" 券按坚守时长分配。第 "+(s.wave+1)+" 波 "+CampaignSiege.sideBreak(s)/20+" 秒后开始。");}
            else nukeOver(l,d,s,u==null||u.alive()?"核弹机撤离":"核弹机已离场");
        }
    }
    /** 支线结束、不给奖励（超时撤离、单位没了、测试跳过）：核弹机直飞离场。 */
    private static void nukeOver(ServerLevel l,CampaignSavedData d,CampaignSite s,String why){
        s.nukeState=NukeMission.DONE;s.sideEnd=d.clock+CampaignSiege.sideBreak(s);
        CampaignUnit u=s.nukeUnit==null?null:d.units.get(s.nukeUnit);if(u!=null&&u.alive()&&!u.task.equals("EGRESS"))egress(u);d.setDirty();
        all(l,"§e[战役] 拦截核弹机支线结束（"+why+"），无奖励。第 "+(s.wave+1)+" 波 "+CampaignSiege.sideBreak(s)/20+" 秒后开始。");
    }
    /** 核爆：本次争夺失败，PAC 晚一点重建（NukeMission.repair）；不走 CampaignNuke，不留核污染区。 */
    private static void nukeFail(ServerLevel l,CampaignSavedData d,CampaignSite s,String why){
        s.nukeState=NukeMission.FAILED;
        CampaignUnit u=s.nukeUnit==null?null:d.units.get(s.nukeUnit);if(u!=null&&u.alive()&&!u.task.equals("EGRESS"))egress(u);
        fail(l,d,s,why);
    }
    /**
     * The ground-attack AI's nuke aimed at a campaign node went off (TaovNukeStrike, AiNukeTag.NODE): the contest whose nuke mission is
     * running is lost. Not CampaignNuke.strike: no permanent ruin, the node rebuilds (user 10-25).
     */
    public static void nukeHit(ServerLevel l,Vec3 at){
        CampaignSavedData d=CampaignSavedData.get(l);
        for(CampaignSite s:d.sites)if(s.state==CampaignSite.CONTESTED&&NukeMission.active(s.nukeState)){
            RadarAddonMod.LOGGER.info("Campaign site {}: AI nuke went off at ({}, {}, {}), {} m from the node",s.id,Math.round(at.x),Math.round(at.y),Math.round(at.z),Math.round(flat(at,s.pos)));
            nukeFail(l,d,s,"敌方核弹在据点爆炸");d.setDirty();return;
        }
        RadarAddonMod.LOGGER.info("AI node nuke at ({}, {}, {}): no stronghold nuke mission running",Math.round(at.x),Math.round(at.y),Math.round(at.z));
    }
    /** The unit is a stronghold's nuke bomber (CampaignRewards: bounty x NukeMission.KILL_MULT; CampaignBodies: must become real). */
    public static boolean nukeBomber(CampaignSavedData d,CampaignUnit u){for(CampaignSite s:d.sites)if(s.nukeUnit!=null&&s.nukeUnit.equals(u.id))return true;return false;}
    /**
     * 据点支线防空车（CampaignRuntime.repairComponents 不补建、节点无敌和节点存活都不算它们）。按 group 认，不按 task：
     * 宿主雷达一看到玩家，CampaignRuntime.engage 就把固定单位的 task 改成 ENGAGE/INVESTIGATE，原来按 "SIDE" 认之后清不掉、还会被原地重建。
     */
    public static boolean sideVehicle(CampaignUnit u){return !u.kind.mobile()&&siegeUnit(u);}

    // ---------------- 托盘 ----------------
    private static void drop(ServerLevel l,CampaignSite s,CampaignUnit t,double f){
        BlockPos col=BlockPos.containing(s.pos.x,0,s.pos.z);if(!CampaignChunks.loaded(l,col))return;
        double ground=l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,col.getX(),col.getZ()),top=t.pos.y-6;
        Vec3 at=new Vec3(t.pos.x+(s.pos.x-t.pos.x)*f,top+(ground-top)*f,t.pos.z+(s.pos.z-t.pos.z)*f);
        UUID id=DROP.get(s.id);Entity e=id==null?null:l.getEntity(id);
        if(e==null){e=display(l,at);if(e==null)return;DROP.put(s.id,e.getUUID());}
        e.teleportTo(at.x,at.y,at.z);
        if(l.getGameTime()%4==0)for(int i=1;i<8;i++){Vec3 p=t.pos.add(0,-2,0).lerp(at.add(0,2,0),i/8.0);l.sendParticles(ParticleTypes.END_ROD,p.x,p.y,p.z,1,0,0,0,0);} // the sling line
    }
    private static Entity display(ServerLevel l,Vec3 at){
        CompoundTag tag=new CompoundTag();tag.putString("id","minecraft:block_display");
        CompoundTag state=new CompoundTag();state.putString("Name","radaraddon:supply_pallet");tag.put("block_state",state);
        ListTag tags=new ListTag();tags.add(StringTag.valueOf(PALLET_TAG));tag.put("Tags",tags);
        CompoundTag tf=new CompoundTag();tf.put("left_rotation",floats(0,0,0,1));tf.put("right_rotation",floats(0,0,0,1));tf.put("translation",floats(-1,0,-1));tf.put("scale",floats(2,2,2));tag.put("transformation",tf);
        Entity e=EntityType.loadEntityRecursive(tag,l,x->{x.moveTo(at.x,at.y,at.z,0,0);return x;});
        return e!=null&&l.addFreshEntity(e)?e:null;
    }
    private static ListTag floats(float... v){ListTag t=new ListTag();for(float f:v)t.add(FloatTag.valueOf(f));return t;}
    /** Level unload (CampaignRuntime.unload): site ids restart in another world, so per-site transient state must not carry over. */
    static void clearTransient(){DROP.clear();HOVER_AT.clear();STATION_AT.clear();CampaignHerald.clear();}
    private static void dropGone(ServerLevel l,CampaignSite s){HOVER_AT.remove(s.id);STATION_AT.remove(s.id);UUID id=DROP.remove(s.id);if(id!=null){Entity e=l.getEntity(id);if(e!=null)e.discard();}}
    /** 重启/崩溃留下的下落展示实体。 */
    private static void sweepDisplays(ServerLevel l,CampaignSite s){
        if(!CampaignChunks.loaded(l,BlockPos.containing(s.pos)))return;
        for(Display.BlockDisplay e:l.getEntitiesOfClass(Display.BlockDisplay.class,new AABB(s.pos.x-160,l.getMinBuildHeight(),s.pos.z-160,s.pos.x+160,l.getMaxBuildHeight(),s.pos.z+160)))
            if(e.getTags().contains(PALLET_TAG))e.discard();
    }
    /** 托盘落地：在节点中心铺 2×2 物资托盘（无敌，节点修复后拆掉）。 */
    private static void landPallet(ServerLevel l,CampaignSite s){
        dropGone(l,s);
        Block b=palletBlock();if(b==null)return;
        BlockPos c=BlockPos.containing(s.pos.x,0,s.pos.z);
        for(int dx=0;dx<2;dx++)for(int dz=0;dz<2;dz++){
            BlockPos col=c.offset(dx,0,dz);if(!CampaignChunks.loaded(l,col))continue;BlockPos p=new BlockPos(col.getX(),l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,col.getX(),col.getZ()),col.getZ());
            if(!l.getBlockState(p).canBeReplaced())continue;
            if(l.setBlock(p,b.defaultBlockState(),3))s.pallet.add(p);
        }
        l.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE,c.getX()+1,c.getY()+l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,c.getX(),c.getZ())+.5,c.getZ()+1,24,1.5,.3,1.5,.02);
        l.playSound(null,c.above(l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,c.getX(),c.getZ())),SoundEvents.WOOD_PLACE,SoundSource.BLOCKS,3f,.6f);
    }
    private static void clearPallet(ServerLevel l,CampaignSite s){
        Block b=palletBlock();for(BlockPos p:s.pallet)if(b!=null&&l.getBlockState(p).is(b))l.removeBlock(p,false);
        s.pallet.clear();dropGone(l,s);
    }
    private static Block palletBlock(){Block b=net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(new ResourceLocation("radaraddon","supply_pallet"));return b==null||b==Blocks.AIR?null:b;}
    /** 托盘方块（CampaignProtection：拆不掉、炸不掉）。 */
    public static boolean palletAt(Level world,BlockPos p){
        if(!(world instanceof ServerLevel l)||l.dimension()!=Level.OVERWORLD)return false;
        for(CampaignSite s:CampaignSavedData.get(l).sites)if(!s.pallet.isEmpty()&&s.pallet.contains(p))return true;return false;
    }

    // ---------------- 占领后：敌方向别处扩张 ----------------
    /** /campaign capture expand <据点> [格]：本区多边形背离据点的一侧向外推，原节点换址重建（据点洞保留）。 */
    public static String expand(ServerLevel l,CampaignSavedData d,int id,double dist){
        CampaignSite s=null;for(CampaignSite x:d.sites)if(x.id==id)s=x;
        if(s==null||s.state!=CampaignSite.CAPTURED)return "§c没有这个已占领的据点";
        if(s.zone<0||s.zone>=d.regions.size())return "§c据点控制区无效";
        CampaignRegion r=d.regions.get(s.zone);double cx=0,cz=0;for(int i=0;i<r.x.length;i++){cx+=r.x[i];cz+=r.z[i];}cx/=r.x.length;cz/=r.z.length;
        double ax=cx-s.pos.x,az=cz-s.pos.z,al=Math.hypot(ax,az);if(al<1){ax=1;az=0;}else{ax/=al;az/=al;}
        for(int i=0;i<r.x.length;i++){double vx=r.x[i]-cx,vz=r.z[i]-cz,vl=Math.hypot(vx,vz);if(vl<1)continue;double w=Math.max(0,(vx*ax+vz*az)/vl);r.x[i]+=vx/vl*dist*w;r.z[i]+=vz/vl*dist*w;}
        CampaignNode n=d.nodes.get(s.node);if(n!=null&&n.disabled){n.recoverAt=d.clock;n.nuked=false;}s.node=-1;d.setDirty();
        all(l,"§c[战役] 敌方 "+(s.zone+1)+" 区向另一侧扩张（约 "+(int)dist+" 格），失去的节点将在别处重建。");
        return "§a"+(s.zone+1)+" 区已扩张 "+(int)dist+" 格，据点 #"+s.id+" 的节点已释放";
    }

    // ---------------- 工具 ----------------
    /** 节点内（水平 capture_radius）的玩家；创造模式只在快速测试或 engage_creative=1 时计入。 */
    static List<ServerPlayer> holders(ServerLevel l,CampaignSavedData d,CampaignSite s){
        double r=d.config.get("capture_radius");List<ServerPlayer> out=new ArrayList<>();
        for(ServerPlayer p:l.players()){if(p.isSpectator()||p.isCreative()&&!s.fast&&d.config.get("engage_creative")<=0)continue;if(flat(CampaignIntel.playerPos(p),s.pos)<=r)out.add(p);}
        return out;
    }
    private static UUID anyHolder(ServerLevel l,CampaignSavedData d,CampaignSite s){List<ServerPlayer> in=holders(l,d,s);return in.isEmpty()?null:in.get(0).getUUID();}
    /** 敌机出发的节点：离据点最近的完好节点（不是据点本身、打击节点或工兵补给点）。 */
    /**
     * Where a stronghold aircraft appears: a random bearing ENTRY_R from the site (user 10-24: "随机方向驶来，不用等太久，也有随机性").
     * They used to take off from the nearest intact node, often 5+ km away or across the map, and the first of them took minutes to arrive.
     * Its home (RETURN, the hold axis) is this point. 10-25 (user "争夺的刷新距离改近一点"): 2600 -> 1500, inside `materialize` (1800),
     * so it is a real hull at once instead of flying the first 800 m as a virtual unit; still far past view range.
     */
    static Vec3 entry(ServerLevel l,CampaignSite s){double a=l.random.nextDouble()*Math.PI*2;return new Vec3(s.pos.x+Math.cos(a)*ENTRY_R,s.pos.y,s.pos.z+Math.sin(a)*ENTRY_R);}
    static final double ENTRY_R=1500;
    /** The node a stronghold aircraft belongs to (bookkeeping: faction, zone): the nearest intact one, else the site's own node. */
    static CampaignNode owner(CampaignSavedData d,CampaignSite s){CampaignNode n=source(d,s);return n!=null?n:d.nodes.get(s.node);}
    /** Compass word for where p lies from the site (north = -Z). */
    static String bearing(CampaignSite s,Vec3 p){double deg=Math.toDegrees(Math.atan2(p.x-s.pos.x,-(p.z-s.pos.z)));int i=(int)Math.floorMod(Math.round(deg/45),8);
        return new String[]{"北","东北","东","东南","南","西南","西","西北"}[i];}
    static CampaignNode source(CampaignSavedData d,CampaignSite s){
        CampaignNode best=null;for(CampaignNode n:d.nodes.values())if(!n.disabled&&!n.strike()&&!n.depot()&&n.id!=s.node&&(best==null||flat(n.pos,s.pos)<flat(best.pos,s.pos)))best=n;
        if(best==null)for(CampaignNode n:d.nodes.values())if(!n.disabled&&n.id!=s.node&&(best==null||flat(n.pos,s.pos)<flat(best.pos,s.pos)))best=n;
        return best;
    }
    /** 支线防空车挂靠的节点：已布置、雷达完好（道尔/猎豹要节点雷达才开火）。 */
    private static CampaignNode host(CampaignSavedData d,CampaignSite s){
        CampaignNode best=null;
        for(CampaignNode n:d.nodes.values())if(!n.disabled&&n.placed&&!n.strike()&&!n.depot()&&n.id!=s.node&&CampaignRuntime.componentAlive(d,n,CampaignKind.RADAR)&&(best==null||flat(n.pos,s.pos)<flat(best.pos,s.pos)))best=n;
        return best;
    }
    public static String status(CampaignSavedData d){
        if(d.sites.stream().noneMatch(CampaignSite::active))return "§7当前没有据点。";
        StringBuilder b=new StringBuilder();
        for(CampaignSite s:d.sites){if(!s.active())continue;b.append(b.length()>0?"\n":"").append("§e据点 #").append(s.id).append(" ").append(s.zone+1).append(" 区 (").append((int)s.pos.x).append(", ").append((int)s.pos.z).append(") ");
            if(s.state==CampaignSite.QUEUED)b.append("§7排队中");
            else if(s.state==CampaignSite.CAPTURED)b.append("§a已占领");
            else if(s.phase==CampaignSite.REPAIR)b.append("§c失守，节点 ").append(duration(Math.max(0,s.repairAt-d.clock))).append(" 后修复");
            else if(s.phase==CampaignSite.SIDE)b.append("§e第 ").append(s.wave).append(" 波已守住 · 支线剩 ").append(s.sideKind==CampaignSite.MLRS?CampaignMlrs.alive(d,s)+" 辆火箭炮":s.side.size()+" 个战区").append(" · ").append(duration(Math.max(0,s.sideEnd-d.clock)));
            else b.append("§c第 ").append(s.wave).append("/").append(CampaignSiege.WAVES).append(" 波 · 结尾运输机 ").append(s.endSent?"已出动":duration(Math.max(0,s.waveEnd-d.clock)))
                .append(" · 栏位 空").append(CampaignSiege.airCap(s)).append("/炸").append(CampaignSiege.bomberCap(s)).append(s.transport!=null?" · 运输机在途":"").append(s.formation!=0?" · 编队在空":"");
            if(s.fast)b.append(" §d[快速测试]");}
        return b.toString();
    }
    /** /campaign capture: the status line, then every unit a contested site sent and where it is stuck (10-24: "the transport and the rest never came"). */
    public static String status(ServerLevel l,CampaignSavedData d){
        StringBuilder b=new StringBuilder(status(d));
        for(CampaignSite s:d.sites){if(s.state!=CampaignSite.CONTESTED)continue;
            b.append("\n§7  #").append(s.id).append(" 节点内玩家 ").append(holders(l,d,s).size()).append(" · 实体生成 ").append(d.spawnWhy.isEmpty()?"可刷":d.spawnWhy);
            for(SiegeSlot slot:s.slots)unitLine(l,s,b,CampaignSiege.NAME[slot.type],d.units.get(slot.unit));
            if(s.transport!=null)unitLine(l,s,b,"运输直升机",d.units.get(s.transport));
            if(s.formation!=0)for(CampaignUnit u:d.units.values())if(u.alive()&&u.group==s.formation)unitLine(l,s,b,"编队"+u.kind,u);}
        return b.toString();
    }
    private static void unitLine(ServerLevel l,CampaignSite s,StringBuilder b,String name,CampaignUnit u){
        b.append("\n§7  · ").append(name).append(' ');
        if(u==null||!u.alive()){b.append("已毁");return;}
        b.append(u.representation).append(' ').append(u.task).append(" 距据点 ").append((int)flat(u.pos,s.pos)).append(" 距玩家 ").append((int)Math.min(99999,CampaignRuntime.near(l,u.pos)));
        if(!u.diagnostic.isEmpty())b.append(" §6").append(u.diagnostic);
        if(u.spawnFails>0)b.append(" §c生成失败×").append(u.spawnFails);
    }
    static String typeName(String t){return switch(t){case "PAC"->"防空";case "RADAR"->"雷达站";case "COASTAL"->"岸舰导弹";case "DEPOT"->"工兵补给点";default->"";};}
    static String duration(long ticks){long s=Math.max(0,ticks/20);return s>=3600?String.format(Locale.ROOT,"%d:%02d:%02d",s/3600,s/60%60,s%60):String.format(Locale.ROOT,"%d:%02d",s/60,s%60);}
    static double flat(Vec3 a,Vec3 b){return Math.hypot(a.x-b.x,a.z-b.z);}
    private static void all(ServerLevel l,String text){l.getServer().getPlayerList().broadcastSystemMessage(Component.literal(text),false);}
}
