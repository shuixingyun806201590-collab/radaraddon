package com.yourname.radaraddon.campaign.soldier;

import static com.yourname.radaraddon.campaign.soldier.SoldierFlourish.*;

/** Event clocks are in entity ticks. The world supplies events and support heights,
 * never bone rotations. The result only affects the current render pass. */
public final class SoldierField {
    public static final byte WHIZ=-105, PIN=-104, BLAST=-103, DIVE=-102, ROLL_L=-101, ROLL_R=-100,
        CANCEL_ROLL=-99, BLIND=-98, BLIND_HIGH=-97, COVER=-96, BOUND=-95, CROSS=-94,
        ACK=-93, LOSS=-92, RADIO=-91, AID=-90, PULLED=-89, VAULT=-88, LOSS_RIGHT=-87,
        STAGGER_BACK=-86, STAGGER_LEFT=-85, STAGGER_RIGHT=-84, AID_END=-83;
    private int whiz=-1000,pinStart=-1000,pin=-1000,blast=-1000,dive=-1000,roll=-1000,blind=-1000,cover=-1000,
        bound=-1000,cross=-1000,ack=-1000,loss=-1000,radio=-1000,aid=-1000,pulled=-1000,vault=-1000;
    private int direction,lossSide;
    private boolean high;
    private float fatigue,rest,overwatch,braced,crossing,drag,aimCover,blindHeight;
    public final SoldierFooting feet=new SoldierFooting();
    private int stagger=-1000, staggerSide;
    private boolean bleeding;
    private float towards, available=1;
    private boolean shielding;

    public void casualty(boolean down,float headDelta) {
        bleeding=down;
        towards=Math.max(-58,Math.min(58,headDelta));
    }

    public int actionKey(float age) {
        return (bleeding?1:0) | (age-aid<51?2:0) | (age-pulled<51?4:0)
                | (age-stagger<22?8:0) | (age-vault<14?16:0) | (age-dive<8?32:0)
                | (age-roll<14?64:0) | (shielding?128:0);
    }

    /** Separate from the cover-fire event clock. Subtract longs first to retain precision in old worlds. */
    public void flashClock(SoldierRigState r,long now,long until,float partial,float dt,int pose,boolean blocked) {
        float remaining=(until-now)-partial;
        shielding=remaining>0 && !blocked && !bleeding && !SoldierPose.flat(pose)
                && pose!=SoldierPose.CLIMB && pose!=SoldierPose.THROW && r.flat<.05f;
        if (!shielding) {
            r.flashWeight=0;
            return;
        }
        // A late tracker joins the held pose. Existing viewers lift over three ticks and release over five.
        r.flashWeight=Math.min(follow(r.flashWeight,1,dt,3),remaining/5f);
        blind=-1000;
        high=false;
        aimCover=blindHeight=0;
    }

    /** Aiming, kick and kit clips may have moved these pivots. Align in torso space, preserving scale. */
    private static void pivot(SoldierRigState r,int node,float x,float y,float z,float w) {
        if (node<0) return;
        int k=node*9;
        r.frame[k]+=(x-r.frame[k])*w;
        r.frame[k+1]+=(y-r.frame[k+1])*w;
        r.frame[k+2]+=(z-r.frame[k+2])*w;
    }

    /** Last local upper-body pass, including for a kit that supplies its own arm angles. */
    public void shieldEyes(SoldierRigState r,float age,int seed) {
        if (!shielding) return;
        float w=smooth(r.flashWeight);
        int[] b=r.proneNodes;
        float phase=age+Math.floorMod(seed,97);
        float breath=wave(phase*.31), sway=wave(phase*.17), tremor=wave(phase*1.83);
        // The spine, head and support arm share the same breathing movement, also when kneeling.
        add(r,r.spine,(-7+1.4f*breath)*w,(3+1.3f*sway)*w,(-3+.7f*sway)*w);
        shift(r,r.torso,0,.009f*breath*w,0);
        arm(r,r.torso,0,30,0,w);
        arm(r,b[7],-12+.4f*breath,-20+.6f*sway,-5,w);
        pivot(r,b[7],-.072f,-.032f,.024f,w);
        // The glove crosses both eyes in front of the nose. The upper arm stays outside the cheek.
        arm(r,b[5],81+.4f*tremor,-8,-2,w);
        arm(r,r.leftForearm,32,-10,-70+.5f*tremor,w);
        pivot(r,b[5],.032f,.066f,-.084f,w);
        pivot(r,r.leftForearm,0,0,0,w);
        // Open the elbow while the glove passes the cheek, then tuck it in at eye height.
        float outward=4*w*(1-w);
        shift(r,b[5],.052f*outward,0,-.032f*outward);
        shift(r,b[7],-.038f*outward,0,0);

        arm(r,b[4],23,-14,-12,w);
        arm(r,r.rightForearm,25,-10,12,w);
        pivot(r,b[4],0,0,0,w);
        pivot(r,r.rightForearm,0,0,0,w);
        // Each held mesh uses a different grip pivot. Bring all five back to the same low right hand.
        boolean tube=SoldierKind.launcher(r.kind);
        boolean longGun=r.kind==SoldierKind.SNIPER;
        boolean heavy=r.kind==SoldierKind.LMG;
        arm(r,b[6],(tube?-15:longGun?-22:heavy?-28:-37)+.8f*sway,-52,-6,w);
        pivot(r,b[6],tube?-.05f:longGun?0:heavy?-.0875f:-.1125f,
                tube?-.105f:heavy?-.29f:-.275f,tube?-.175f:heavy?-.1125f:longGun?-.0625f:-.05f,w);
    }

    private void stumble(SoldierRigState r,float t,float up) {
        int[] b=r.proneNodes;
        float catchStep=pulse(t,3,8,17)*up;
        float recover=pulse(t-7,5,7,15)*up;
        float guard=pulse(t,3,10,20)*up;
        float sway=staggerSide*(catchStep-.5f*recover);
        float beat=wave(t*Math.PI/5)*catchStep;
        bend(r,.84f*catchStep+.23f*recover);
        shift(r,r.pelvis,.102f*sway+.025f*beat,0,.067f*catchStep);
        for(int i=0;i<2;i++) {
            float step=pulse(t-((i==0)==(staggerSide>=0)?0:4.5f),2,3,7)*up;
            add(r,b[i],29*step,0,(i==0?-1:1)*step*11);
            add(r,b[i+2],-43*step,0,0);
        }
        add(r,r.spine,24*catchStep-18*recover,8*beat,-20*sway);
        add(r,b[7],-17*guard,8*sway,6*sway);
        arm(r,b[5],104,-27,-19,guard);
        arm(r,r.leftForearm,94,8,-48,guard);
        shift(r,b[5],0,.052f*guard,-.065f*guard);
        add(r,b[4],-22*guard,6*sway,5*guard);
        shift(r,b[6],0,-.14f*guard,.065f*guard);
        add(r,b[6],-31*guard,11*sway,-10*guard);
    }

    private float recline,restRoll;

    public float casualtyRoll(){return restRoll;}

    private void distress(SoldierRigState r,float age,float flat,int seed,float dt) {
        int[] b=r.proneNodes;
        float t=age-pulled;
        recline=follow(recline,t>=0 && t<=52 ? 0 : 1,dt,16);
        float rest=smooth(recline),w=flat*rest,grip=flat*(1-rest);
        float lift=smooth((t-10)/40);
        float breath=wave(age*.16+Math.floorMod(seed,43));
        float ask=pulse((age+Math.floorMod(seed,112))%112,21,28,60);
        float look=wave(age*.045+Math.floorMod(seed,19));
        int variant=Math.floorMod(seed,4);
        restRoll=switch(variant){case 0 -> 162*w;case 1 -> 86*w;case 2 -> -168*w;default -> 0;};
        shift(r,r.torso,0,.002f*breath*w,.004f*breath*w);
        switch(variant){
            case 0 -> { // Supine, one hand on the abdomen.
                arm(r,r.spine,-5-breath,0,-4,w);
                arm(r,b[7],-11,12+5*look,3,w);
                arm(r,b[0],41,0,-7,w);arm(r,b[2],-78,0,0,w);
                arm(r,b[1],4,0,10,w);arm(r,b[3],-6,0,0,w);
                arm(r,b[4],24,-18,-6,w);arm(r,r.rightForearm,78,-32,49,w);
                arm(r,b[5],8+34*ask,6,30,w);arm(r,r.leftForearm,12+18*ask,0,-10,w);
            }
            case 1 -> { // Side curl.
                arm(r,r.spine,-17-breath,0,3,w);
                arm(r,b[7],-19,2*look,9,w);
                for(int i=0;i<2;i++){
                    arm(r,b[i],46-14*i,0,i==0?-4:3,w);
                    arm(r,b[i+2],-67+14*i,0,0,w);
                    arm(r,b[i+4],44+14*i,i==0?-8:8,0,w);
                    arm(r,i==0?r.rightForearm:r.leftForearm,89-8*i,0,i==0?34:-24,w);
                }
            }
            case 2 -> { // Sit back on the right elbow.
                arm(r,r.spine,-51-breath,4,9,w);
                arm(r,b[7],-23,16*look,-6,w);
                arm(r,b[0],5,0,-13,w);arm(r,b[2],-8,0,0,w);
                arm(r,b[1],49,0,8,w);arm(r,b[3],-93,0,0,w);
                arm(r,b[4],-65,4,-20,w);arm(r,r.rightForearm,38,0,9,w);
                arm(r,b[5],46,18,8,w);arm(r,r.leftForearm,111,16,-40,w);
            }
            default -> { // Prone, quiet reach without lifting the trunk.
                arm(r,r.spine,9+.7f*breath,0,3,w);
                arm(r,b[7],22+13*ask,towards*.25f+4*look,0,w);
                arm(r,b[5],124+35*ask,15,12,w);
                arm(r,r.leftForearm,37-18*ask,0,-19,w);
            }
        }
        if(variant!=3)shift(r,b[6],-.12f*w,-.15f*w,-.32f*w);
        // All four settle onto the same supporting elbow before rising.
        arm(r,r.spine,10+28*lift,0,-9*lift,grip);
        arm(r,b[7],39+6*lift,towards*.45f,0,grip);
        arm(r,b[5],144,-14+35*towards/58,0,grip);
        arm(r,r.leftForearm,33,0,-32,grip);
        arm(r,b[4],32,-32,-7,grip);
        arm(r,r.rightForearm,70,0,12,grip);
        shift(r,b[6],0,-.08f*lift*grip,.09f*lift*grip);
    }

    public boolean receive(byte cue,int tick){
        switch(cue){
            case WHIZ -> whiz=tick;
            case PIN -> {if(tick-pin>24)pinStart=whiz=tick;pin=tick;}
            case BLAST -> blast=tick;
            case DIVE -> dive=tick;
            case ROLL_L,ROLL_R -> {roll=tick;direction=cue==ROLL_L?-1:1;}
            case CANCEL_ROLL -> roll=-1000;
            case BLIND,BLIND_HIGH -> {blind=tick;high=cue==BLIND_HIGH;}
            case COVER -> cover=tick;
            case BOUND -> bound=tick;
            case CROSS -> cross=tick;
            case ACK -> ack=tick;
            case LOSS,LOSS_RIGHT -> {loss=tick;lossSide=cue==LOSS?1:-1;}
            case RADIO -> radio=tick;
            case AID -> aid=tick;
            case PULLED -> pulled=tick;
            case AID_END -> aid=pulled=-1000;
            case STAGGER_BACK, STAGGER_LEFT, STAGGER_RIGHT -> {
                stagger=tick;
                staggerSide=cue==STAGGER_LEFT?-1:cue==STAGGER_RIGHT?1:0;
                roll=-1000;
            }
            case VAULT -> vault=tick;
            default -> {return false;}
        }
        return true;
    }
    public static boolean closePass(double x,double y,double z,double dx,double dy,double dz){
        double d=dx*dx+dy*dy+dz*dz;
        if(!(d>.0001))return false;
        double t=(x*dx+y*dy+z*dz)/d;
        if(!(t>=0 && t<=1))return false;
        x-=t*dx;y-=t*dy;z-=t*dz;
        return x*x+y*y+z*z<1.55*1.55;
    }
    public static double rollStep(int i){
        return 1.24*(smooth(i/13f)-smooth((i-1)/13f));
    }
    private static float pulse(float t,float rise,float hold,float end){
        return smooth(t/rise)*(1-smooth((t-hold)/(end-hold)));
    }
    private static float follow(float current,float target,float dt,float ticks){
        if(dt<0)return target;
        float step=dt/ticks;
        return current+Math.max(-step,Math.min(step,target-current));
    }
    private static void bend(SoldierRigState r,float n){
        shift(r,r.pelvis,0,-.128f*n,.035f*n);
        for(int i=0;i<2;i++){
            add(r,r.proneNodes[i],23*n,0,0);
            add(r,r.proneNodes[i+2],-46*n,0,0);
        }
    }
    private static void tuck(SoldierRigState r,float n){
        int[] b=r.proneNodes;
        shift(r,b[6],0,-.098f*n,.068f*n);
        add(r,b[6],-23*n,-8*n,-8*n);
        add(r,b[4],-13*n,0,0);add(r,b[5],-18*n,0,0);
    }
    public float rollDegrees(float age){
        float t=age-roll;
        return t<0 || t>=14 ? 0 : 360*direction*smooth(t/13);
    }
    public float rollLift(float age){
        return .23f*pulse(age-roll,3,10,13);
    }

    public void apply(SoldierRigState r,int pose,int seed,float age,float dt,boolean moving,
                      boolean busy,boolean handsBusy,float health){
        restRoll=0;
        if(!bleeding || pose!=SoldierPose.DOWNED)recline=0;
        if (shielding) return;
        boolean blocked=busy || pose==SoldierPose.THROW || r.landingWeight>0;
        available=follow(available,blocked?0:1,dt,4);
        if(blocked){
            fatigue=follow(fatigue,0,dt,4);
            rest=follow(rest,0,dt,4);
            overwatch=follow(overwatch,0,dt,4);
            braced=follow(braced,0,dt,4);
            crossing=follow(crossing,0,dt,4);
            drag=follow(drag,0,dt,4);
            aimCover=follow(aimCover,0,dt,4);
            blindHeight=follow(blindHeight,0,dt,4);
            if(available<=0)return;
            dt=0;
        }
        int[] b=r.proneNodes;
        float flat=smooth(r.flat), up=(1-flat)*available;
        boolean sprint=pose==SoldierPose.RUSH && moving;
        if(dt<0)fatigue=0;
        else fatigue=follow(fatigue,sprint?1:0,dt,sprint?63:89);
        boolean quiet=pose==SoldierPose.HOLD && !moving && !handsBusy && health>.6f;
        rest=follow(rest,quiet?1:0,dt,6);
        float alert=pulse(age-whiz,1.6f,2,10)*available;
        float press=smooth((age-pinStart)/3)*(1-smooth((age-pin-20)/12))*available;
        float concussion=pulse(age-blast,2,4,18)*available;
        float danger=Math.max(concussion,Math.max(press,alert));
        float crouch=smooth(r.kneeWeight);
        float idle=smooth(rest)*up*(1-danger);
        float clock=(age+Math.floorMod(seed,197))%182;
        float look=pulse(clock-14,8,19,32)-pulse(clock-92,12,25,37);
        float breath=idle*smooth(fatigue*1.6f);
        float pant=wave(age*.53);
        add(r,b[7],breath*(6-3*pant),idle*32*look,2*look*idle);
        add(r,r.spine,-breath*(15+3*pant),idle*9*look,2*pant*breath);
        shift(r,r.torso,0,.025f*pant*breath,0);
        tuck(r,breath*.66f);
        // Accelerated dive uses the same root curve as the original prone pose.
        float drop=pulse(age-dive,2.4f,4,8)*available;
        add(r,r.spine,-15*drop,0,-5*drop);
        add(r,b[7],10*drop,0,0);
        if(pose==SoldierPose.DOWNED){
            if(bleeding){
                distress(r,age,flat*available,seed,dt);
                return;
            }
            float carried=pulse(age-pulled,2,12,17)*flat;
            arm(r,b[5],120,32,15,carried);
            arm(r,r.leftForearm,48,0,-35,carried);
            add(r,b[7],14*carried,9*carried,7*carried);
            return;
        }
        if(pose!=SoldierPose.PRONE)roll=-1000;
        if(age>=stagger && age-stagger<22){
            stumble(r,age-stagger,up);
            return;
        }
        if(age-aid<51 && pose==SoldierPose.CROUCH){
            team(r,pose,age,dt,seed,up);
            return;
        }
        if(rollDegrees(age)!=0){
            float n=pulse(age-roll,2,11,14)*available;
            for(int i=0;i<2;i++){
                arm(r,b[i],0,0,i==0?-4:4,n);
                arm(r,b[i+2],-9,0,0,n);
            }
            shift(r,b[6],0,-.25f*n,.03f*n);
            arm(r,b[5],100,33,0,n);
            arm(r,r.leftForearm,91,0,-67,n);
            add(r,b[7],-24*n,0,0);
            return;
        }
        if(pose==SoldierPose.RELOAD){
            float t=r.lastUpperTick;
            if(r.upperClip==SoldierRigPlan.RELOAD && !SoldierKind.launcher(r.kind)){
                // Preserve the authored magazine and hand path. Tilt their common parent.
                float work=pulse(t-2,9,45,60);
                float seat=pulse(t-38,2,3,8);
                add(r,r.spine,-8*work+4*seat,7*work,-9*work);
                add(r,b[7],-17*work,14*work,6*work);
                shift(r,r.torso,0,.044f*work+.029f*seat,.04f*work);
                bend(r,.22f*work*(1-crouch));
            }
            return;
        }
        // The support elbow folds in as the rifle changes from low ready to the shoulder.
        float mount=smooth(r.shoulder);
        float tuckIn=4*mount*(1-mount)*up*(handsBusy?0:1);
        shift(r,b[6],.044f*tuckIn,-.043f*tuckIn,.087f*tuckIn);
        add(r,b[6],-8*tuckIn,3*tuckIn,-15*tuckIn);
        add(r,b[5],-11*tuckIn,6*tuckIn,-7*tuckIn);
        add(r,r.leftForearm,16*tuckIn,0,0);
        add(r,b[4],-7*tuckIn,0,-5*tuckIn);
        float recoil=r.lastKick;
        float kick=switch(r.kind){case SoldierKind.SNIPER->1.2f;case SoldierKind.LMG->.55f;
            case SoldierKind.RPG->.84f;case SoldierKind.VERBA->-.35f;default->0;};
        add(r,r.spine,3*recoil*kick,0,-1.6f*recoil*kick);
        shift(r,r.torso,0,0,.04f*recoil*kick);
        add(r,b[6],3*kick*r.proneKick*flat,0,0);

        // Flinch first, fold and protect the face, then return the support hand.
        float reflex=Math.max(alert,concussion);
        float low=Math.max(reflex,press*.81f)*up;
        add(r,r.spine,(-12*press-10*alert+14*concussion)*up,8*concussion,-9*reflex);
        add(r,b[7],-18*danger,-11*alert,6*reflex);
        shift(r,b[7],0,-.106f*danger*up,0);
        bend(r,low*(1-crouch));
        tuck(r,low*(1-recoil));
        float shield=concussion*up;
        arm(r,b[5],82,-25,-18,shield);
        arm(r,r.leftForearm,87,8,-41,shield);
        shift(r,r.pelvis,.083f*concussion*up,0,.12f*concussion*up);
        if(up<.001f)return;
        float control=handsBusy?0:up*(1-danger);
        stance(r,pose,age,dt,moving,crouch,control);
        team(r,pose,age,dt,seed,control);
        feet.apply(r,age,up*(1-crouch),moving,control,age-vault);
    }

    private void stance(SoldierRigState r,int pose,float age,float dt,boolean moving,float knee,float available){
        int[] b=r.proneNodes;
        boolean aim=pose==SoldierPose.AIM;
        float holding=(!moving && aim && age-bound<21)?1:0;
        overwatch=follow(overwatch,holding,dt,6);
        braced=follow(braced,age-cover<18?1:0,dt,5);
        crossing=follow(crossing,age-cross<12 && age-blind>10?1:0,dt,3);
        aimCover=follow(aimCover,aim && age-blind<11?1:0,dt,3.6f);
        blindHeight=follow(blindHeight,high?1:0,dt,4);
        float raise=smooth(aimCover)*available;
        float expose=smooth(braced)*available*(1-raise);
        float duck=smooth(overwatch)*available*(1-knee)*(1-raise);
        bend(r,.55f*expose*(1-knee)+.34f*duck);
        add(r,r.spine,-7*expose,0,-5*expose);
        add(r,b[7],6*expose,0,4*expose);
        add(r,b[6],7*expose,0,0);
        tuck(r,smooth(crossing)*available);
        if(duck>0){
            shift(r,r.pelvis,0,-.15f*duck,.076f*duck);
            arm(r,b[0],-5,0,-5,duck);arm(r,b[2],-91,0,0,duck);
            arm(r,b[1],72,0,5,duck);arm(r,b[3],-73,0,0,duck);
        }
        if(raise>0){
            float h=smooth(blindHeight);
            bend(r,(1-knee)*raise*(1.23f-.6f*h));
            add(r,r.spine,(-13+7*h)*raise,0,-8*raise);
            add(r,b[7],-8*raise,-12*raise,0);
            shift(r,b[7],0,-.12f*raise,0);
            float lift=(.23f+.455f*h)*raise;
            shift(r,b[6],(-.07f+.17f*h)*raise,lift,(.17f-.12f*h)*raise);
            add(r,b[6],(13-7*h)*raise,0,4*raise);
            shift(r,b[4],.055f*h*raise,(.065f+.081f*h)*raise,-.044f*h*raise);
            shift(r,b[5],.035f*h*raise,(.09f+.083f*h)*raise,-.048f*h*raise);
            arm(r,b[4],53+58*h,-62,0,raise);
            arm(r,r.rightForearm,117-71*h,0,0,raise);
            arm(r,b[5],78+58*h,46-20*h,0,raise);
            arm(r,r.leftForearm,72-69*h,0,0,raise);
        }
    }

    private void team(SoldierRigState r,int pose,float age,float dt,int seed,float available){
        int[] b=r.proneNodes;
        float reply=pulse(age-ack-3-Math.floorMod(seed,6),3,4,9)*available;
        float glance=pulse(age-loss,4,9,20)*available;
        float call=pulse(age-radio,5,24,31)*available;
        int side=(seed&1)==0?1:-1;
        add(r,b[7],-13*reply-9*call-6*glance,side*15*reply+lossSide*42*glance,8*call);
        add(r,r.spine,-5*glance-6*call,lossSide*13*glance,0);
        tuck(r,call*.9f);
        arm(r,b[5],54,0,16,call);
        arm(r,r.leftForearm,145,0,0,call);
        shift(r,b[5],0,.064f*call,0);
        float treating=pulse(age-aid,4,47,51)*available;
        float pull=smooth((age-aid-24)/26)*treating;
        drag=follow(drag,pose==SoldierPose.DRAG?1:0,dt,3);
        float back=smooth(drag)*available;
        float reach=Math.max(treating,back);
        if(reach>0){
            float tug=wave(age*.69)*back;
            bend(r,.84f*back);
            add(r,r.spine,-29*treating+18*pull-21*back+4*tug,0,-6*reach);
            add(r,b[0],23*treating,0,-6*treating);
            add(r,b[2],-34*treating,0,0);
            add(r,b[7],-14*reach,0,0);
            float yaw=r.torso<0?0:r.rests[r.torso*3+1]+r.frame[r.torso*9+4];
            for(int i=0;i<2;i++){
                arm(r,b[i+4],54+9*back-7*tug,-yaw+(i==0?-12:12),0,reach);
                arm(r,i==0?r.rightForearm:r.leftForearm,18+10*tug+39*pull,0,0,reach);
            }
            // The weapon stays slung behind the pack while both hands are occupied.
            shift(r,b[6],0,-.13f*reach,.66f*reach);
            add(r,b[6],-62*reach,30*reach,0);
        }
    }
}
