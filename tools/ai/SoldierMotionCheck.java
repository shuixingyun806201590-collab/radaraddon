import com.yourname.radaraddon.ai.coordination.DeckMotion;
import com.yourname.radaraddon.campaign.soldier.*;
import java.util.Arrays;

/** Run with -ea. Simulates presentation frames, including repeat passes and off-screen gaps. */
public final class SoldierMotionCheck {
    static SoldierRigState rig() {
        SoldierRigState r = new SoldierRigState();
        r.frame = new float[18*9];
        r.rests = new float[18*3];
        r.pelvis=1; r.spine=6; r.torso=7; r.rightForearm=13; r.leftForearm=15;
        System.arraycopy(new int[]{2,4,3,5,12,14,16,9},0,r.proneNodes,0,8);
        return r;
    }
    static void base(SoldierRigState r) {
        Arrays.fill(r.frame,0);
        for(int i=0;i<18;i++) Arrays.fill(r.frame,i*9+6,i*9+9,1);
    }
    static void ride(SoldierRigState r, int frame, float age, float dt) {
        base(r);
        DeckMotion.pose(r.frame,1,6,r.proneNodes,1);
        SoldierFlourish.ropeClock(r,frame,age%1,dt);
        DeckMotion.rappel(r.frame,1,6,r.proneNodes,SoldierFlourish.line(r),r.brake,SoldierFlourish.swing(r));
        SoldierFlourish.apply(r,8,47,SoldierPose.HOLD,false,age,dt,-1,1,frame,age%1);
    }
    static float[] simulate(int samples) {
        float dt=1f/samples;
        SoldierRigState r=rig();
        float[] trace=new float[75*18*9];
        for(int i=0;i<75*samples;i++) {
            int tick=i/samples;
            float age=i*dt;
            float[] last=r.frame.clone();
            if(tick<59) {
                int marker=tick<14?tick+1:tick<50?16+(tick+7)%24:100;
                ride(r,marker,age,i==0?-1:dt);
                float[] original=r.frame.clone();
                ride(r,marker,age,0);
                assert Arrays.equals(original,r.frame):"shadow changed the rope";
                assert r.frame[16*9+6]==0;
                if(tick>=50) assert r.frame[10]<=last[10]+1e-5;
            } else {
                base(r);
                SoldierFlourish.apply(r,8,47,SoldierPose.RUSH,true,age,dt,-1,-1,0,age%1);
                if(i==59*samples) for(int j=0;j<last.length;j++) assert Math.abs(last[j]-r.frame[j])<.001:"release "+j;
                assert r.frame[10]>=last[10]-1e-5:"second dip";
                if(tick>=68) assert r.releasePose==null && r.frame[16*9+6]==1;
            }
            if(i>0) for(int j=0;j<last.length;j++) {
                assert Float.isFinite(r.frame[j]);
                if(j%9>=3 && j%9<=5) assert Math.abs(r.frame[j]-last[j])<=19*dt+.002:age+" bone "+j;
            }
            if(i%samples==0) System.arraycopy(r.frame,0,trace,tick*162,162);
        }
        return trace;
    }
    static float[] advance(int samples) {
        float dt=1f/samples;
        SoldierRigState r=rig();
        for(int i=0;i<24*samples;i++) {
            int t=i/samples;
            base(r);
            SoldierFlourish.motion(r,SoldierPose.RUSH,dt,t<12?.22*dt:0,t<8?.09*dt:0,45,0,true,false,false);
            if(t==7) assert r.frame[57]<-3 && r.gaze<0 && r.frame[59]<0;
            if(t==14) assert r.frame[57]>0:"braking";
            float[] pass=r.frame.clone();
            base(r);
            SoldierFlourish.motion(r,SoldierPose.RUSH,0,0,0,45,0,true,false,false);
            assert Arrays.equals(pass,r.frame);
        }
        r.flat=1;
        for(int i=0;i<20*samples;i++) {
            base(r);
            SoldierFlourish.motion(r,SoldierPose.PRONE,dt,.0465*dt,0,0,0,true,false,false);
            SoldierFlourish.apply(r,0,0,SoldierPose.PRONE,true,(i+1)*dt,dt,-1,-1,0,0);
            float right=-r.frame[23],left=r.frame[41];
            assert right>0 && left>0;
            if(i+1==5*samples) assert left>right+20 && r.frame[109]>0 && r.frame[127]<0;
            if(i+1==15*samples) assert right>left+20 && r.frame[109]<0 && r.frame[127]>0;
        }
        float[] last=r.frame.clone();
        // Standing aim stores yaw on the chest and cancels it at the weapon.
        // Prone squares both to the floor even while the old clips blend.
        r.rests[7*3+1]=55;r.rests[16*3+1]=-55;
        base(r);
        SoldierFlourish.apply(r,0,0,SoldierPose.PRONE,true,20,0,-1,-1,0,0);
        assert Math.abs(r.frame[7*9+4]+55)<.001;
        assert Math.abs(r.frame[16*9+4]-55)<.001;
        float gun=r.frame[16*9+3], position=r.frame[16*9+1];
        r.proneKick=1;
        base(r);
        SoldierFlourish.apply(r,0,0,SoldierPose.PRONE,true,20,0,-1,-1,0,0);
        assert r.frame[16*9+3]>gun && r.frame[16*9+1]<position;
        SoldierFlourish.motion(r,SoldierPose.HOLD,-1,10,10,0,0,false,false,false);
        assert r.drive==0 && r.crawl==0 && r.gaze==0;
        return last;
    }
    static void combat(int samples) {
        SoldierRigState r=rig();
        float dt=1f/samples;
        r.upperClip=SoldierRigPlan.AIM;
        r.lowerClip=SoldierRigPlan.STAND;
        for(int i=0;i<45*samples;i++) {
            float time=i*dt;
            int pose=time<6?SoldierPose.AIM:time<14?SoldierPose.CROUCH:SoldierPose.PRONE;
            if(time>=6) r.lowerClip=time<14?SoldierRigPlan.CROUCH:SoldierRigPlan.STAND;
            r.flat=SoldierRig.flatStep(r.flat,pose,dt,false);
            base(r);
            SoldierFlourish.apply(r,0,1,pose,false,time,dt,-1,-1,0,0);
            float[] snapshot=r.frame.clone();
            base(r);
            SoldierFlourish.apply(r,0,1,pose,false,time,0,-1,-1,0,0);
            assert Arrays.equals(snapshot,r.frame):"second pass at "+time;
            if(i==5*samples) {
                assert r.frame[57]<-12 && r.frame[147]>12 && r.frame[145]>.07f && r.frame[145]<.10f
                        && r.frame[127]>.03f && r.frame[127]<.06f:"lowered stock and support shoulder";
                assert r.frame[39]-r.frame[21]>30:"stagger";
            }
            if(i==13*samples) assert r.frame[39]>65 && r.frame[30]<-80 && r.frame[10]<-.19f:"kneel";
            if(i==26*samples) assert r.catchTime>10 && r.frame[146]>.16f:"brace";
            if(i==42*samples) assert r.catchTime==0 && r.frame[147]>74:"remount";
        }
        assert SoldierFlourish.fall(.1f)==0 && SoldierFlourish.fall(1)==1;
        assert SoldierFlourish.hipHeight(.4f)<.65f && SoldierFlourish.hipHeight(1)<.25f;
        r.flat=0;
        r.lowerClip=SoldierRigPlan.RUN;
        r.rush=1;
        r.phase=.25;
        base(r);
        SoldierFlourish.apply(r,0,0,SoldierPose.RUSH,true,50,-1,-1,-1,0,0);
        assert r.frame[30]<r.frame[48]-35:"recovery foot must fold";
        assert r.frame[57]<-18:"drive";
        for(int i=0;i<=100;i++) {
            float hip=r.frame[21], shin=r.frame[30];
            base(r);
            r.phase=(.25+i*.045)%1;
            SoldierFlourish.apply(r,0,0,SoldierPose.RUSH,true,50+i/3f,1f/3,-1,-1,0,0);
            assert Math.abs(r.frame[21]-hip)<22 && Math.abs(r.frame[30]-shin)<27:"swing spike";
        }
    }
    static void reactions(int samples) {
        SoldierRigState r=rig();
        SoldierAction a=new SoldierAction();
        assert !a.receive((byte)2,0);
        assert SoldierAction.orderFor(SoldierShout.CONTACT)==SoldierAction.STOP;
        assert SoldierAction.orderFor(SoldierShout.COVERING)==0;
        assert SoldierAction.orderFor(SoldierShout.FLANK)==SoldierAction.FLANK;
        assert SoldierAction.orderFor(SoldierShout.MOVING)==SoldierAction.ADVANCE;
        assert SoldierAction.orderFor(SoldierShout.FALL_BACK)==SoldierAction.RETURN;
        float dt=1f/samples;
        for(byte event=SoldierAction.STOP;event<=SoldierAction.RETURN;event++){
            assert a.receive(event,0);
            for(int i=0;i<=27*samples;i++){
                base(r);
                a.apply(r,SoldierPose.HOLD,i*dt,dt,1,false);
                if(i==13*samples){
                    if(event==SoldierAction.STOP)assert r.frame[129]>120;
                    if(event==SoldierAction.ADVANCE)assert r.frame[130]>-25 && r.frame[138]<15;
                    if(event==SoldierAction.FLANK)assert r.frame[130]<-85;
                    if(event==SoldierAction.RETURN)assert r.frame[138]>30;
                }
                float[] frame=r.frame.clone();
                base(r);
                a.apply(r,SoldierPose.HOLD,i*dt,0,1,false);
                assert Arrays.equals(frame,r.frame);
            }
            assert r.frame[129]==0 && r.frame[138]==0:"gesture ended";
        }
        for(int side:new int[]{-1,1}){
            a.impact(100,-side,0,0,true);
            for(int i=0;i<=20*samples;i++){
                base(r);
                a.apply(r,SoldierPose.AIM,100+i*dt,dt,1,false);
                if(i==2*samples)assert side*r.frame[59]<-14 && side*r.frame[9]>0:"impact side";
                if(i==6*samples)assert r.frame[57]<-15 && r.frame[10]<-.1f:"fold";
            }
            assert r.frame[57]==0 && r.frame[129]==0:"recovered";
        }
        base(r);
        a.apply(r,SoldierPose.HOLD,150,-1,.2f,false);
        assert r.frame[57]<-10 && r.frame[140]<-55:"guard";
        base(r);r.shoulder=1;
        a.apply(r,SoldierPose.AIM,151,dt,.2f,false);
        assert r.frame[140]==0:"support hand back";
        for(int pose:new int[]{SoldierPose.THROW,SoldierPose.DOWNED,SoldierPose.DRAG,SoldierPose.RELOAD,SoldierPose.HOLD}){
            base(r);float[] initial=r.frame.clone();
            a.receive(SoldierAction.STOP,154);a.impact(160,0,1,0,true);
            a.apply(r,pose,162,dt,.15f,pose==SoldierPose.HOLD);
            assert Arrays.equals(initial,r.frame):"protected pose";
        }
        for(int i=0;i<=40*samples;i++){
            base(r);a.apply(r,SoldierPose.HOLD,170+i*dt,dt,1,false);
        }
        assert r.frame[57]==0:"healed";
    }
    public static void main(String[] args) {
        if(!SoldierMotionCheck.class.desiredAssertionStatus()) throw new IllegalStateException("use -ea");
        for(int n:new int[]{1,2,3,6,12}){combat(n);reactions(n);}
        float[] ref=simulate(1), crawl=advance(1);
        for(int n:new int[]{2,3,6,12}) {
            float[] a=simulate(n), b=advance(n);
            for(int i=0;i<a.length;i++) assert Math.abs(a[i]-ref[i])<.002:"rope rate "+n+" "+i+" "+a[i]+" "+ref[i];
            for(int i=0;i<b.length;i++) assert Math.abs(b[i]-crawl[i])<.002:"crawl rate";
        }
        System.out.println("PASS 20/40/60/120/240 fps, repeated passes, brake, rope wrap, landing, crawl, gaps, shoulder, stride, kneel, brace, orders, hits, injury, healing");
    }
}
