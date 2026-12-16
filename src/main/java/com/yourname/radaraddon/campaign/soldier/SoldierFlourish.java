package com.yourname.radaraddon.campaign.soldier;

/** Last pose layer. Does not feed offsets back into the rig snapshot, path, hit box or animation clock. */
public final class SoldierFlourish {
    private SoldierFlourish() {}
    private static float wave(double phase) { return (float)Math.sin(phase); }
    private static float unit(float n) { return Math.min(1,Math.max(0,n)); }
    private static float smooth(float n) { n=unit(n);return n*n*(3-2*n); }
    private static float fade(float old,boolean wanted,float step) {
        return wanted ? Math.min(1,old+step) : Math.max(0,old-step);
    }
    private static void add(SoldierRigState r,int node,float x,float y,float z) {
        if(node<0)return;
        int i=node*9+3;
        r.frame[i]+=x;r.frame[i+1]+=y;r.frame[i+2]+=z;
    }
    // The five rigs have different resting shoulder/forearm angles. Interpolate in local bone space.
    private static void angle(SoldierRigState r,int node,int axis,float degrees,float weight) {
        if(node<0||weight<=0)return;
        int i=node*9+3+axis;
        float diff=degrees-r.rests[node*3+axis]-r.frame[i];
        r.frame[i]+=weight*(diff-360*Math.round(diff/360));
    }
    private static void arm(SoldierRigState r,int node,float x,float y,float z,float weight) {
        angle(r,node,0,x,weight);angle(r,node,1,y,weight);angle(r,node,2,z,weight);
    }
    private static float envelope(float t,float a,float b){
        float v=wave(Math.PI*unit((t-a)/(b-a)));
        return t<=a||t>=b?0:v*v;
    }

    public static void apply(SoldierRigState r,int outfit,int seed,int pose,boolean moving,float age,float dt,
                             float throwAge,float seat,int rope,float partial) {
        int[] bone=r.proneNodes;
        float step=dt<0?1:unit(dt/5);
        float breath=wave(age*.132+(seed&255)), glance=wave(age*.066+(seed&63));
        float beat=wave(2*Math.PI*r.phase);
        int group=outfit/2;
        boolean riding=seat>=0;
        if(dt<0 || riding) r.landingWeight=0;
        else if(r.onRope) r.landingWeight=1;
        else r.landingWeight=unit(r.landingWeight-step*.55f);
        r.onRope=rope>0;
        boolean free=!riding && r.flat<.05f && throwAge<0 && pose!=SoldierPose.DOWNED && pose!=SoldierPose.DRAG;
        r.restWeight=fade(r.restWeight,free&&!moving&&pose==SoldierPose.HOLD,step);
        r.kneeWeight=fade(r.kneeWeight,free&&!moving&&r.lowerClip==SoldierRigPlan.CROUCH,step);
        r.strideWeight=fade(r.strideWeight,free&&moving&&(pose==SoldierPose.WALK||pose==SoldierPose.RUSH),step);
        if(riding) {
            float sit=smooth((seat-.77f)/.23f), climb=smooth(seat/.16f)*(1-smooth((seat-.5f)/.3f));
            float line=smooth((rope+partial)/14f), swing=wave((rope+partial)*Math.PI/12);
            if(rope<=0)line=0;
            float weight=Math.max(climb,Math.max(sit,line));
            angle(r,r.torso,1,0,weight);
            angle(r,bone[7],1,0,weight);
            for(int i=0;i<2;i++){
                float side=i==0?-1:1;
                // Lead from the hips so the knees stay on their own sides when the legs swing up.
                angle(r,bone[i],1,-side*8,weight);
                angle(r,bone[i],2,side*4,weight);
                angle(r,bone[2+i],2,0,weight);
                float lift=119+side*wave(seat*5*Math.PI)*21;
                float reach=rope>=100?39:(i==0?131:65)+side*10*swing;
                float x=lift+(16-lift)*sit;
                arm(r,bone[4+i],x+(reach-x)*line,side*(6+18*line),side*(10-7*line),weight);
                arm(r,i==0?r.rightForearm:r.leftForearm,26-9*sit+line*(i==0?-3:36),side*10,-side*9,weight);
            }
            add(r,r.spine,breath*2,glance*3,2*glance);
            add(r,bone[7],-9*climb+line*10,glance*18*sit,0);
            // Stow the held prop while the hands are occupied.
            if(bone[6]>=0)for(int k=6;k<=8;k++)r.frame[bone[6]*9+k]*=1-smooth(weight*3);
            return;
        }
        if(throwAge>=0) {
            // Preserve the authored belt/hand rendezvous and exact release pose for both props.
            float wind=envelope(throwAge,SoldierGrenadePose.DRAW,SoldierGrenadePose.RELEASE);
            float settle=envelope(throwAge,SoldierGrenadePose.RELEASE,SoldierGrenadePose.LENGTH);
            boolean flash=group==SoldierOutfit.SPECIAL;
            add(r,r.spine,(flash?-6:-10)*wind+(flash?11:7)*settle,
                    (flash?12:6)*wind-9*settle,4*wind-3*settle);
            add(r,bone[7],4*wind+6*settle,-6*wind,flash?-8*settle:0);
            add(r,bone[5],0,5*wind,-10*settle);
            add(r,r.leftForearm,flash?22*settle:10*settle,0,0);
            return;
        }
        if(pose==SoldierPose.DOWNED || pose==SoldierPose.DRAG)return;
        if(r.flat>0){
            add(r,r.spine,-breath*r.flat,0,(moving?beat*3:breath)*r.flat);
            add(r,bone[7],breath*r.flat,glance*4*r.flat,0);
        }
        float knee=smooth(r.kneeWeight);
        if(knee>0) {
            // Lift the rear boot's toe clear of the ground as the lead foot plants.
            if(r.pelvis>=0)r.frame[r.pelvis*9+1]+=.046f*knee;
            int lead=seed&1,trail=1-lead;
            angle(r,bone[lead],0,71,knee);angle(r,bone[lead+2],0,-71,knee);
            angle(r,bone[trail],0,7,knee);angle(r,bone[trail+2],0,-108,knee);
            add(r,r.spine,3*knee,0,(lead==0?2:-2)*knee);
        }
        float idle=smooth(r.restWeight);
        float look=glance*glance*glance*idle;
        add(r,bone[0],-3*idle,7*idle,-4*idle);
        add(r,bone[1],3*idle,-7*idle,4*idle);
        add(r,bone[2],0,0,4*idle);
        add(r,bone[3],0,0,-4*idle);
        add(r,bone[7],1.7f*breath*idle,look*(group==SoldierOutfit.MOUNTAIN?24:15),-2*look);
        add(r,r.spine,breath*1.3f*idle,look*3,0);
        float walk=smooth(r.strideWeight);
        float rock=walk*beat, lean=pose==SoldierPose.RUSH?7:group==SoldierOutfit.AIRBORNE?4:2;
        add(r,r.spine,walk*(lean-1.7f*beat*beat),-3*rock,2.3f*rock);
        add(r,bone[7],-lean*.65f*walk,2*rock,-rock);
        float land=envelope(r.landingWeight,0,1);
        if(land>0 && free) {
            add(r,r.spine,14*land,0,0);
            if(r.pelvis>=0)r.frame[r.pelvis*9+1]-=.075f*land;
            for(int i=0;i<2;i++){add(r,bone[i],25*land,0,0);add(r,bone[2+i],-50*land,0,0);}
        }
    }
}
