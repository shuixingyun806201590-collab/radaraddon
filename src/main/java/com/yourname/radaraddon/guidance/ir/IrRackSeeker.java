package com.yourname.radaraddon.guidance.ir;

import com.yourname.radaraddon.guidance.aam.IrCaptureKey;
import com.yourname.radaraddon.guidance.aam.IrCaptureRules;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 发射前红外导引头（IR-R2，用户 10-19）：挂架/单兵的导引头和弹上导引头用同一套 IrSceneScan + IrSeekerLogic，
 * 能锁任何够热的东西（船/飞机、玩家、生物、着火实体、干扰弹、战役单位、太阳）。
 * 光轴默认锁在挂架正前方，有雷达/HUD 提示时转到提示方向——提示只决定往哪看，锁不锁看热点。
 * 每 STEP_TICKS 采样一次且吃全局预算；同一 tick 多次调用复用结果。键 = 玩家 + 挂架（红石/AI 玩家为 0）。
 */
public final class IrRackSeeker {
    public static final int STEP_TICKS=2;
    /** 断拍超过这么多 tick 就重新搜索。 */
    public static final int STALE_TICKS=10;
    /** 捕获结果在这么多 tick 内可用于发射。 */
    public static final int FRESH_TICKS=4;
    private static final Map<IrCaptureKey,IrRackSeekerState> LIVE=new ConcurrentHashMap<>();
    private IrRackSeeker(){}

    public static IrRackView observe(ServerLevel l,IrCaptureKey key,Vec3 origin,Vec3 bore,Vec3 cueDir,IrSeekerSpec spec,long ownShip,UUID ownEntity){
        return observe(l,key,origin,bore,cueDir,spec,ownShip,ownEntity,false);
    }

    /** @param airOnly AIR-GND-1：机载空空挂架只截获空中热源（单兵传 false）。 */
    public static IrRackView observe(ServerLevel l,IrCaptureKey key,Vec3 origin,Vec3 bore,Vec3 cueDir,IrSeekerSpec spec,long ownShip,UUID ownEntity,boolean airOnly){
        long now=l.getGameTime();
        if(origin==null||bore==null||bore.lengthSqr()<1e-8)return new IrRackView(IrCaptureRules.DENIED,"DENY no-bore",null,false,0,null,now);
        IrRackSeekerState st=LIVE.computeIfAbsent(key,k->new IrRackSeekerState());
        synchronized(st){
            IrRackJudge.resetIfStale(st,now,STALE_TICKS);
            if (st.last != null) {
                boolean betweenScans = now - st.lastScanTick < STEP_TICKS;
                if (betweenScans || !IrScanBudget.tryAcquire(l)) {
                    IrProbeSample probe = IrProbeSample.current();
                    if (probe != null) probe.reuse = betweenScans ? "采样间隔" : "本刻预算耗尽";
                    return st.last;
                }
            }
            int dt=st.lastScanTick==Long.MIN_VALUE?STEP_TICKS:(int)Math.min(20,now-st.lastScanTick);
            Vec3 axis=st.seeker.axis==null?bore.normalize():st.seeker.axis;
            double half=(st.seeker.locked?spec.gateHalfDeg:spec.searchHalfDeg)+spec.trackRateDegPerTick*dt;
            if (spec == IrSeekerSpec.AIRCRAFT_RACK && !st.seeker.locked) {
                axis = bore.normalize();
                half = spec.searchHalfDeg;
            }
            List<IrHeatSource> seen=IrSceneScan.scan(l,origin,axis,half,spec,ownShip,ownEntity,airOnly);
            IrProbeSample sample = IrProbeSample.current();
            if (sample != null && spec == IrSeekerSpec.AIRCRAFT_RACK && !st.seeker.locked) sample.searchWindow(bore, spec);
            IrRackView prev=st.last;
            IrRackView v=IrRackJudge.observe(st,spec,origin,bore.normalize(),cueDir,seen,dt,false,now);
            // Friendly ships are visible heat but never a launch solution.
            if(v.cue!=null&&v.cue.kind==IrHeatSource.SHIP&&ownShip!=0&&com.yourname.radaraddon.IffRegistry.isFriend(l,ownShip,v.cue.shipId)){
                st.goodObs=0;st.goodKey="";
                v=new IrRackView(IrCaptureRules.FRIEND,"FRND",v.axis,v.locked,v.signal,null,now);st.last=v;
            }
            if (sample != null) sample.judged(v.axis, st.seeker.locked ? spec.gateHalfDeg : spec.searchHalfDeg,
                    spec.lockApparent, st.goodObs, st.seeker.key);
            if(prev==null||prev.code!=v.code)com.yourname.radaraddon.RadarAddonMod.LOGGER.debug("[ir-capture] {} {} owner={} source={}",
                    key.rack,v.detail,key.player,st.seeker.key);
            return v;
        }
    }
    /** 发射：最近 FRESH_TICKS 内捕获到才给热源，否则 null（调用方按无锁发射或拒绝处理）。 */
    public static IrRackView consume(ServerLevel l,IrCaptureKey key){
        IrRackSeekerState st=LIVE.get(key);if(st==null)return null;
        synchronized(st){IrRackView v=st.last;return v!=null&&v.captured()&&l.getGameTime()-v.tick<=FRESH_TICKS?v:null;}
    }
    public static IrRackView last(IrCaptureKey key){IrRackSeekerState st=LIVE.get(key);return st==null?null:st.last;}
    /** 过期会话清理（每秒一次即可）。 */
    public static void prune(long now){LIVE.entrySet().removeIf(e->e.getValue().lastObsTick!=Long.MIN_VALUE&&now-e.getValue().lastObsTick>200);}
    public static void clear(){LIVE.clear();}
}
