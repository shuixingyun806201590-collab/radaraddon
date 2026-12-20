package com.yourname.radaraddon.campaign.soldier;

import static com.yourname.radaraddon.campaign.soldier.SoldierFlourish.*;

/** Local floor targets in blocks, sampled once per entity tick by the client.
 * Each leg has two 6-pixel links. There is no separate ankle node on this rig. */
public final class SoldierFooting {
    public int sampled=-1000;
    public boolean grounded;
    public float right,left,grade,passage,water;
    private float rFoot,lFoot,slope,narrow,wading,settle;
    private float landing=-1000;
    private boolean wasGround;
    public void advance(float age,float dt,float vertical){
        if(dt==0)return;
        if(dt<0){landing=-1000;settle=0;}
        else if(!wasGround && grounded && settle>.12f)landing=age;
        if(!grounded)settle=Math.max(settle,Math.min(1,-vertical*2.4f));
        else if(age-landing>9)settle=0;
        wasGround=grounded;
        float blend=dt<0?1:1-(float)Math.exp(-dt/1.45);
        rFoot+=(right-rFoot)*blend;
        lFoot+=(left-lFoot)*blend;
        slope+=(grade-slope)*blend;
        narrow+=(passage-narrow)*blend;
        wading+=(water-wading)*blend;
    }
    private static float angle(SoldierRigState r,int node){
        return r.frame[node*9+3]+r.rests[node*3];
    }
    public static float reach(SoldierRigState r,int i){
        int a=r.proneNodes[i],b=r.proneNodes[i+2];
        if(a<0||b<0)return 0;
        double hip=Math.toRadians(angle(r,a));
        return (float)(.375*(Math.sin(hip)+Math.sin(hip+Math.toRadians(angle(r,b)))));
    }
    private static void solve(SoldierRigState r,int i,float rise,float weight){
        if(Math.abs(rise)<.004f || weight<=0)return;
        int a=r.proneNodes[i],b=r.proneNodes[i+2];
        if(a<0 || b<0)return;
        double hip=Math.toRadians(angle(r,a)), shin=hip+Math.toRadians(angle(r,b));
        double forward=.375*(Math.sin(hip)+Math.sin(shin));
        double depth=Math.max(.19,.375*(Math.cos(hip)+Math.cos(shin))-rise);
        double flex=Math.acos(Math.min(1,Math.hypot(forward,depth)/.75));
        float target=(float)Math.toDegrees(Math.atan2(forward,depth)+flex);
        add(r,a,(target-angle(r,a))*weight,0,0);
        add(r,b,((float)Math.toDegrees(-2*flex)-angle(r,b))*weight,0,0);
    }
    public void apply(SoldierRigState r,float age,float free,boolean moving,float hands,float vaultAge){
        int[] b=r.proneNodes;
        float t=age-landing;
        float land=settle*smooth(t/2)*(1-smooth((t-2)/6))*free;
        float vault=smooth(vaultAge/3)*(1-smooth((vaultAge-6)/6))*free;
        float support=(1-vault)*free;
        float center=Math.min(.15f,Math.max(-.46f,Math.min(lFoot,rFoot)));
        shift(r,r.pelvis,0,center*support-.15f*land,.04f*land);
        for(int i=0;i<2;i++){
            float step=(i==0?rFoot:lFoot)-center;
            double p=(r.phase+(i==0?.5:0))%1;
            float swing=moving && p>.5?wave((p-.5)*Math.PI*2):0;
            solve(r,i,step,support*(1-swing*.8f));
            float lift=support*swing*(Math.abs(slope)*17+7*wading);
            add(r,b[i],lift+20*land,0,0);
            add(r,b[i+2],-1.26f*lift-39*land,0,0);
        }
        float pitch=(moving?11:4)*slope*support+14*land+24*vault;
        add(r,r.spine,-pitch,0,0);
        add(r,b[7],pitch*.72f,0,0);
        add(r,b[6],pitch*hands,0,0);
        float slip=narrow*hands*(moving?1:.42f);
        add(r,r.spine,0,29*slip,0);
        add(r,b[7],0,-26*slip,0);
        add(r,b[6],35*slip+22*wading*hands,-13*slip,-14*slip);
        shift(r,b[6],0,.16f*wading*hands,.115f*slip);
        for(int i=4;i<=5;i++){
            add(r,b[i],21*slip+16*wading*hands,0,0);
            shift(r,b[i],0,.07f*wading*hands,.05f*slip);
        }
        if(vault>0){
            arm(r,b[1],96,0,19,vault);
            arm(r,b[3],-86,0,0,vault);
            arm(r,b[0],-19,0,-9,vault);
            arm(r,b[2],-67,0,0,vault);
            arm(r,b[5],44,-38,5,vault);
            arm(r,r.leftForearm,9,0,-12,vault);
            shift(r,b[6],-.11f*vault,0,.08f*vault);
        }
    }
}
