package com.yourname.radaraddon.guidance.ir;

import com.yourname.radaraddon.guidance.aam.IrCaptureRules;
import net.minecraft.world.phys.Vec3;
import java.util.List;

/**
 * 发射前导引头的判定（纯逻辑，可替身测）：导引头连续 CAPTURE_OBS 次观测锁住同一热源才算捕获；
 * 友军船、本平台都不算；锁不上时区分"视场里有热但太冷"和"什么都没有"。雷达提示只决定光轴往哪看。
 */
public final class IrRackJudge {
    public static final int CAPTURE_OBS=2;
    /** 信号满格对应的视在热（锁定门限的倍数）。 */
    public static final double SIGNAL_FULL=3.0;
    private IrRackJudge(){}

    /** 推进一拍：跑导引头、计连续观测、给出判定码。friend=主热源是友军船。 */
    public static IrRackView observe(IrRackSeekerState st,IrSeekerSpec spec,Vec3 origin,Vec3 bore,Vec3 cueDir,List<IrHeatSource> seen,int dtTicks,boolean friend,long tick){
        IrSeekerStep step=IrSeekerLogic.step(st.seeker,spec,origin,bore,seen,dtTicks,cueDir);
        double hottest=0;
        double window=st.seeker.locked?spec.gateHalfDeg:spec.searchHalfDeg;
        Vec3 signalAxis = !st.seeker.locked && spec == IrSeekerSpec.AIRCRAFT_RACK ? bore : st.seeker.axis;
        for(IrHeatSource h:seen){if(h.kind==IrHeatSource.SUN)continue;Vec3 to=h.pos.subtract(origin);if(IrSeekerLogic.angleDeg(signalAxis,to)<=window+1)hottest=Math.max(hottest,h.apparent);}
        double signal=hottest/(spec.lockApparent*SIGNAL_FULL);
        int code;IrCue cue=null;
        if(step.outcome==IrSeekerStep.TRACK&&step.primary!=null){
            if (friend || step.primary.friendlyToRack) {
                st.goodObs = 0;
                st.goodKey = "";
                code = IrCaptureRules.FRIEND;
                if (step.primary.friendlyToRack) {
                    // A friendly-only view reports its IFF. Search the full rack circle again on the next sample.
                    st.seeker.locked = false;
                    st.seeker.key = "";
                }
            }
            else{
                if(step.primary.key.equals(st.goodKey))st.goodObs=Math.min(CAPTURE_OBS,st.goodObs+1);else{st.goodKey=step.primary.key;st.goodObs=1;}
                code=st.goodObs>=CAPTURE_OBS?IrCaptureRules.CAPTURED:IrCaptureRules.WARMUP;
                if(code==IrCaptureRules.CAPTURED)cue=IrCue.of(step.primary);
            }
        }else{
            st.goodObs=0;st.goodKey="";
            code=step.outcome==IrSeekerStep.MEMORY?IrCaptureRules.LOST:hottest>0?IrCaptureRules.COLD:IrCaptureRules.NONE;
        }
        String detail=com.yourname.radaraddon.guidance.aam.IrCaptureDetail.shortCode(code)+" S"+Math.round(Math.min(1,signal)*100);
        IrRackView v=new IrRackView(code,detail,st.seeker.axis,st.seeker.locked,signal,cue,tick);
        st.last=v;st.lastScanTick=tick;return v;
    }
    /** 没观测太久（断拍）就把导引头放回挂架正前方，重新搜索。 */
    public static void resetIfStale(IrRackSeekerState st,long now,int maxGap){
        if(st.lastObsTick==Long.MIN_VALUE||now-st.lastObsTick>maxGap){
            st.seeker.axis=null;st.seeker.locked=false;st.seeker.lostTicks=0;st.seeker.key="";st.goodObs=0;st.goodKey="";st.last=null;st.lastScanTick=Long.MIN_VALUE;
        }
        st.lastObsTick=now;
    }
}
