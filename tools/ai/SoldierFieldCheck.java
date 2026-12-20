import com.yourname.radaraddon.campaign.soldier.*;
import java.util.Arrays;
import static com.yourname.radaraddon.campaign.soldier.SoldierField.*;
import static com.yourname.radaraddon.campaign.soldier.SoldierPose.*;

/** Run with -ea. Each render starts from a fresh animation sample, including shadow passes. */
public final class SoldierFieldCheck {
    static void check(boolean b){if(!b)throw new AssertionError();}
    static void draw(SoldierField f,SoldierRigState r,int pose,float age,float dt){
        SoldierMotionCheck.base(r);
        r.flat=SoldierPose.flat(pose)?1:0;
        r.upperClip=pose==RELOAD?SoldierRigPlan.RELOAD:SoldierRigPlan.AIM;
        r.lastUpperTick=age%64;
        f.feet.advance(age,dt,-.36f);
        f.apply(r,pose,6,age,dt,pose==RUSH,false,false,1);
        for(float x:r.frame)check(Float.isFinite(x));
    }
    static void timing(int subsamples,int kind){
        SoldierField f=new SoldierField();
        SoldierRigState r=SoldierMotionCheck.rig();
        r.kind=kind;
        int tick=100;
        for(byte e=WHIZ;e<=LOSS_RIGHT;e++,tick+=38){
            check(f.receive(e,tick));
            int pose=switch(e){
                case ROLL_L,ROLL_R,DIVE->PRONE;
                case AID->CROUCH;
                case PULLED->DOWNED;
                case VAULT->RUSH;
                default->AIM;
            };
            boolean changed=false;
            SoldierMotionCheck.base(r);
            float[] neutral=r.frame.clone();
            for(int j=0;j<38*subsamples;j++){
                float age=tick+(float)j/subsamples;
                draw(f,r,pose,age,1f/subsamples);
                float[] pass=r.frame.clone();
                changed|=!Arrays.equals(pass,neutral);
                draw(f,r,pose,age,0);
                check(Arrays.equals(pass,r.frame));
            }
            if(e!=CANCEL_ROLL && e!=ROLL_L && e!=ROLL_R)check(changed);
        }
        for(int p=HOLD;p<=LAST;p++){
            for(int j=0;j<65;j++)draw(f,r,p,tick++,1);
        }
    }
    public static void main(String[] args){
        check(closePass(2,.45,.3,5,0,0) && !closePass(2,1.56,0,5,0,0));
        check(!closePass(1,0,0,0,0,0) && !closePass(-.1,0,0,2,0,0) && !closePass(2.1,0,0,2,0,0));
        check(!closePass(Double.NaN,0,0,2,0,0));
        double travel=0;
        for(int i=1;i<=13;i++){double d=rollStep(i);check(d>=0 && d<.15);travel+=d;}
        check(Math.abs(travel-1.24)<.00001 && rollStep(0)==0 && rollStep(14)==0);
        SoldierField f=new SoldierField();
        check(!f.receive((byte)2,50) && !f.receive(SoldierAction.POINT,51));
        f.receive(ROLL_R,10);check(f.rollDegrees(16.5f)==180 && f.rollLift(16)>.18);
        f.receive(ROLL_L,10);check(f.rollDegrees(16.5f)==-180);
        f.receive(CANCEL_ROLL,17);check(f.rollDegrees(17)==0 && f.rollLift(17)==0);
        SoldierRigState r=SoldierMotionCheck.rig();
        f.feet.left=.35f;f.feet.grounded=true;
        draw(f,r,AIM,150,-1);
        double[] foot=SoldierIk.foot(.375,.375,r.frame[4*9+3],r.frame[5*9+3]);
        check(Math.abs(foot[0])<.001 && Math.abs(foot[1]-.40)<.001 && r.frame[2*9+3]==0 && r.frame[10]==0);
        f.feet.left=0;f.feet.grounded=false;
        draw(f,r,AIM,160,10);f.feet.grounded=true;draw(f,r,AIM,161,1);draw(f,r,AIM,163,2);
        check(r.frame[10]<-.1);
        draw(f,r,AIM,178,15);check(r.frame[10]==0);
        f.receive(PIN,180);
        draw(f,r,AIM,193,1);
        float crouched=r.frame[10];
        f.receive(PIN,194);
        draw(f,r,AIM,194,1);
        check(crouched<0 && crouched==r.frame[10]);
        draw(f,r,AIM,227,1);
        check(r.frame[10]==0);
        for(int k=0;k<SoldierKind.COUNT;k++)for(int rate:new int[]{1,2,3,6,12})timing(rate,k);
        System.out.println("PASS field cues, 5 weapon rigs, 20/40/60/120/240 fps, shadow passes, segment bounds, roll, foot support, landing");
    }
}
