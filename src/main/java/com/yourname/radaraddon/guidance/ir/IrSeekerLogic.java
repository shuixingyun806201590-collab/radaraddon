package com.yourname.radaraddon.guidance.ir;

import net.minecraft.world.phys.Vec3;
import java.util.List;

/**
 * 红外导引头核心（纯逻辑，不碰世界）：导引头只看到视场里各热源的方向和视在热。
 * <ul>
 *   <li>搜索：光轴回到弹体正前方，搜索半角内最热且过门限的非太阳热源被锁定。</li>
 *   <li>跟踪：跟踪门内热源按视在热加权（干扰弹 ×(1-抗干扰)）求质心，光轴按跟踪速率限幅转过去；
 *       更强的干扰弹会把质心拉走，目标转得比光轴快或出偏转角就掉出跟踪门。</li>
 *   <li>太阳只在飞行中与同一真实目标视线连续重合 3 秒后参与竞争，发射前完全排除。</li>
 *   <li>门内热度低于半门限 → 记忆若干 tick → 丢锁回搜索（可能重新锁到任何热的东西）。</li>
 * </ul>
 * 输出只有视线方向、质心距离/速度，不含目标身份；转向用比例导引。
 */
public final class IrSeekerLogic {
    public static final double SUN_OVERLAP_DEG=2.0;
    public static final int SUN_DWELL_TICKS=60;
    /** Flight samples every 2 ticks; the initial stagger may add one, but a longer blind gap earns no dwell. */
    public static final int SUN_MAX_SAMPLE_GAP=3;
    private IrSeekerLogic(){}

    public static double angleDeg(Vec3 a,Vec3 b){
        if(a==null||b==null||a.lengthSqr()<1e-12||b.lengthSqr()<1e-12)return 180;
        double c=Math.max(-1,Math.min(1,a.normalize().dot(b.normalize())));return Math.toDegrees(Math.acos(c));
    }
    /** 把 from 朝 to 转最多 maxDeg 度（球面插值）。 */
    public static Vec3 rotateToward(Vec3 from,Vec3 to,double maxDeg){
        Vec3 a=from.normalize(),b=to.normalize();double ang=angleDeg(a,b);
        if(ang<=maxDeg||ang<1e-6)return b;
        double t=maxDeg/ang,omega=Math.toRadians(ang),s=Math.sin(omega);
        if(s<1e-6)return a;
        return a.scale(Math.sin((1-t)*omega)/s).add(b.scale(Math.sin(t*omega)/s)).normalize();
    }
    public static double weight(IrHeatSource h,IrSeekerSpec spec){return h.decoy()?h.apparent*(1-spec.ccm):h.apparent;}

    public static IrSeekerStep step(IrSeekerState s,IrSeekerSpec spec,Vec3 missilePos,Vec3 body,List<IrHeatSource> candidates,int dtTicks){
        return step(s,spec,missilePos,body,candidates,dtTicks,null);
    }

    /**
     * @param cage 未锁定时光轴回到的方向：null = 弹体/挂架正前方；雷达/HUD 提示或双模弹中制导时为提示方向
     *             （提示只决定往哪看，锁不锁仍看热点）。必须在偏转角内，否则按正前方。
     */
    public static IrSeekerStep step(IrSeekerState s,IrSeekerSpec spec,Vec3 missilePos,Vec3 body,List<IrHeatSource> candidates,int dtTicks,Vec3 cage){
        return stepAt(s,spec,missilePos,body,candidates,dtTicks,cage,Long.MIN_VALUE);
    }

    /** In-flight only: the actual game clock makes duplicate calls and unsampled gaps unable to buy sun dwell. */
    public static IrSeekerStep stepFlight(IrSeekerState s,IrSeekerSpec spec,Vec3 missilePos,Vec3 body,List<IrHeatSource> candidates,int dtTicks,Vec3 cage,long gameTick){
        return stepAt(s,spec,missilePos,body,candidates,dtTicks,cage,gameTick);
    }

    /** A missing clock is the pre-launch path: no sun capture, weighting, or accumulated exposure. */
    private static IrSeekerStep stepAt(IrSeekerState s,IrSeekerSpec spec,Vec3 missilePos,Vec3 body,List<IrHeatSource> candidates,int dtTicks,Vec3 cage,long now){
        refreshSunState(s,now);
        Vec3 nose=body==null||body.lengthSqr()<1e-9?(s.axis==null?new Vec3(0,0,1):s.axis):body.normalize();
        if(s.axis==null)s.axis=nose;
        int dt=Math.max(1,dtTicks);
        boolean followingSun=s.sunCaptured;
        // Gimbal stop: the seeker head cannot look further off the nose than its gimbal limit.
        if(angleDeg(s.axis,nose)>spec.gimbalDeg)s.axis=rotateToward(nose,s.axis,spec.gimbalDeg);
        if(s.locked){
            IrHeatSource realPrimary=null,sun=null;double primaryWeight=0,sunWeight=0;
            for(IrHeatSource h:candidates){
                Vec3 to=h.pos.subtract(missilePos);if(to.lengthSqr()<1e-6||angleDeg(s.axis,to)>spec.gateHalfDeg)continue;
                double w=weight(h,spec);if(!(w>0)||!Double.isFinite(w))continue;
                if(h.kind==IrHeatSource.SUN){if(w>sunWeight){sun=h;sunWeight=w;}}
                else if(w>primaryWeight){realPrimary=h;primaryWeight=w;}
            }
            boolean allowSun=followingSun&&sun!=null;
            if(allowSun)s.sunSampleTick=now;
            else allowSun=updateSunWindow(s,spec,missilePos,realPrimary,sun,now);
            double wSum=0,range=0;Vec3 dir=Vec3.ZERO,vel=Vec3.ZERO;IrHeatSource primary=null;double best=0;
            for(IrHeatSource h:candidates){
                if(h.kind==IrHeatSource.SUN&&!allowSun)continue;
                Vec3 to=h.pos.subtract(missilePos);if(to.lengthSqr()<1e-6)continue;
                if(angleDeg(s.axis,to)>spec.gateHalfDeg)continue;
                double w=weight(h,spec);if(w<=0)continue;
                double d=to.length();dir=dir.add(to.scale(w/d));range+=w*d;vel=vel.add(h.vel.scale(w));wSum+=w;
                if(w>best){best=w;primary=h;}
            }
            if(wSum<spec.lockApparent*.5){
                s.clearSun();
                s.lostTicks+=dt;
                if(s.lostTicks>spec.memoryTicks){s.locked=false;s.lostTicks=0;s.key="";return new IrSeekerStep(IrSeekerStep.LOST,s.axis,0,Vec3.ZERO,null);}
                return new IrSeekerStep(IrSeekerStep.MEMORY,s.axis,s.aimRange,s.aimVel,null);
            }
            s.lostTicks=0;Vec3 centroid=dir.normalize();
            s.axis=rotateToward(s.axis,centroid,spec.trackRateDegPerTick*dt);
            if(angleDeg(s.axis,nose)>spec.gimbalDeg)s.axis=rotateToward(nose,s.axis,spec.gimbalDeg);
            s.key=primary==null?"":primary.key;
            if(primary!=null&&primary.kind==IrHeatSource.SUN)s.sunCaptured=allowSun;
            else updateSunWindow(s,spec,missilePos,primary,sun,now);
            return new IrSeekerStep(IrSeekerStep.TRACK,centroid,range/wSum,vel.scale(1/wSum),primary);
        }
        s.clearSun();
        // Search: caged back toward the nose (or slaved to a cue), lock the hottest source above threshold inside the search window.
        Vec3 home=cage!=null&&cage.lengthSqr()>1e-9&&angleDeg(nose,cage)<=spec.gimbalDeg?cage.normalize():nose;
        s.axis=rotateToward(s.axis,home,spec.trackRateDegPerTick*dt);
        // The aircraft rack searches the complete HUD bore circle, even while a cue moves the small ring.
        Vec3 searchAxis = spec == IrSeekerSpec.AIRCRAFT_RACK ? nose : s.axis;
        IrHeatSource pick=null;double best=0;
        for(IrHeatSource h:candidates){
            if(h.kind==IrHeatSource.SUN)continue;
            Vec3 to=h.pos.subtract(missilePos);if(to.lengthSqr()<1e-6)continue;
            if(angleDeg(searchAxis,to)>spec.searchHalfDeg||angleDeg(nose,to)>spec.gimbalDeg)continue;
            double w=weight(h,spec);if(h.apparent>=spec.lockApparent&&w>best){best=w;pick=h;}
        }
        if(pick==null)return new IrSeekerStep(IrSeekerStep.SEARCH,s.axis,0,Vec3.ZERO,null);
        Vec3 to=pick.pos.subtract(missilePos);
        s.locked=true;s.lostTicks=0;s.key=pick.key;s.axis=to.normalize();
        // This first genuine capture starts at now, with zero elapsed credit, even after a long dt.
        IrHeatSource sun=null;
        for(IrHeatSource h:candidates)if(h.kind==IrHeatSource.SUN
                &&angleDeg(s.axis,h.pos.subtract(missilePos))<=spec.gateHalfDeg){sun=h;break;}
        updateSunWindow(s,spec,missilePos,pick,sun,now);
        return new IrSeekerStep(IrSeekerStep.TRACK,s.axis,to.length(),pick.vel,pick);
    }

    private static boolean sunHistoryValid(IrSeekerState s,long now){
        return s.sunTargetKey!=null&&!s.sunTargetKey.isEmpty()&&!"sun".equals(s.sunTargetKey)
                &&s.sunOverlapSince>=0&&s.sunSampleTick>=s.sunOverlapSince
                &&now>=s.sunSampleTick&&now-s.sunSampleTick<=SUN_MAX_SAMPLE_GAP;
    }

    /** Called before cached steering too: a budget gap or clock rollback cannot keep flying an old sun sample. */
    public static void refreshSunState(IrSeekerState s,long now){
        boolean valid=now>=0&&sunHistoryValid(s,now);
        if("sun".equals(s.key)&&(!s.locked||!s.sunCaptured||!valid
                ||s.sunSampleTick-s.sunOverlapSince<SUN_DWELL_TICKS))s.clearSunLock();
        else if(!valid||s.sunCaptured&&!"sun".equals(s.key))s.clearSun();
    }

    private static boolean updateSunWindow(IrSeekerState s,IrSeekerSpec spec,Vec3 pos,IrHeatSource target,IrHeatSource sun,long now){
        double separation=target==null||sun==null?Double.NaN:angleDeg(target.pos.subtract(pos),sun.pos.subtract(pos));
        if(now<0||!s.locked||target==null||target.decoy()||target.key==null||target.key.isEmpty()
                ||!target.key.equals(s.key)||!(target.apparent>=spec.lockApparent*.5)
                ||sun==null||!(weight(sun,spec)>0)
                ||!Double.isFinite(separation)||separation>SUN_OVERLAP_DEG+1.0e-9){
            s.clearSun();return false;
        }
        if(!target.key.equals(s.sunTargetKey)||!sunHistoryValid(s,now)){
            s.clearSun();s.sunTargetKey=target.key;s.sunOverlapSince=now;
        }
        s.sunCaptured=false;s.sunSampleTick=now;
        return now-s.sunOverlapSince>=SUN_DWELL_TICKS;
    }

    /** 发射捕获 → 初始光轴：直接对准捕获到的热源（在偏转角内才算锁上）。 */
    public static void cue(IrSeekerState s,IrSeekerSpec spec,Vec3 missilePos,Vec3 body,Vec3 cuePos){
        s.clearSun();
        Vec3 nose=body==null||body.lengthSqr()<1e-9?null:body.normalize();
        if(cuePos==null){s.axis=nose;s.locked=false;return;}
        Vec3 to=cuePos.subtract(missilePos);if(to.lengthSqr()<1e-6){s.axis=nose;s.locked=false;return;}
        s.axis=to.normalize();s.locked=nose==null||angleDeg(nose,to)<=spec.gimbalDeg;
        if(!s.locked)s.axis=nose;
    }

    /** A launch bearing points the optical axis but grants neither TRACK nor a remembered target. */
    public static void searchCue(IrSeekerState s,IrSeekerSpec spec,Vec3 missilePos,Vec3 body,Vec3 cuePos){
        cue(s,spec,missilePos,body,cuePos);
        s.locked=false;s.lostTicks=0;s.key="";
    }
}
