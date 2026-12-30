package com.yourname.radaraddon.campaign.soldier;

/** Last pose layer. Does not feed offsets back into the rig snapshot, path, hit box or animation clock. */
public final class SoldierFlourish {
    private SoldierFlourish() {}
    static float wave(double phase) { return (float)Math.sin(phase); }
    private static float unit(float n) { return Math.min(1,Math.max(0,n)); }
    public static float smooth(float n) { n=unit(n);return n*n*(3-2*n); }
    private static float fade(float old,boolean wanted,float step) {
        return wanted ? Math.min(1,old+step) : Math.max(0,old-step);
    }
    static void add(SoldierRigState r,int node,float x,float y,float z) {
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
    static void arm(SoldierRigState r,int node,float x,float y,float z,float weight) {
        angle(r,node,0,x,weight);angle(r,node,1,y,weight);angle(r,node,2,z,weight);
    }
    private static float envelope(float t,float a,float b){
        float v=wave(Math.PI*unit((t-a)/(b-a)));
        return t<=a||t>=b?0:v*v;
    }

    private static float signed(double x) {
        return (float)Math.max(-1, Math.min(1, x));
    }

    /** Local speed and its slower follower give the chest a short lead on acceleration, a check on stopping.
     * Sample only on a new frame. A shadow pass draws the same offsets; gaps discard old impulses. */
    public static void motion(SoldierRigState r, int pose, float dt, double f, double side, float look,
                              float pitch, boolean moving, boolean riding, boolean grenade) {
        boolean prone = pose == SoldierPose.PRONE;
        boolean ground = !riding && !grenade && pose != SoldierPose.DOWNED && pose != SoldierPose.DRAG;
        boolean free = ground && (pose == SoldierPose.WALK || pose == SoldierPose.HOLD ||
                pose == SoldierPose.CROUCH || pose == SoldierPose.RUSH);
        if (dt < 0 || !ground) {
            r.forward = r.lateral = r.drive = r.bank = r.rush = r.crawl = r.crawlPhase = 0;
            r.gaze = r.reach = 0;
        }
        if (!ground) return;
        if (dt > 0) {
            float fast = 1-(float)Math.exp(-dt/1.15);
            float slow = 1-(float)Math.exp(-dt/3.2);
            double speed = Math.hypot(f, side) / dt;
            if (speed > .85) speed = f = side = 0; // position correction
            float z = free ? signed(f/(dt*.23)) : 0;
            float x = free || pose == SoldierPose.AIM ? signed(side/(dt*.18)) : 0;
            r.forward += (z-r.forward)*fast;
            r.drive += (z-r.drive)*slow;
            r.lateral += (x-r.lateral)*fast;
            r.bank += (x-r.bank)*slow;
            r.rush += ((pose == SoldierPose.RUSH ? 1 : 0)-r.rush)*slow;
            float glance = free ? -14*signed(SoldierBlend.wrap(look)*.30/14) : 0;
            r.gaze += (glance-r.gaze)*fast;
            float reach = pose == SoldierPose.CROUCH && !moving ? unit(pitch/55) : 0;
            r.reach += (reach-r.reach)*slow;
            r.crawl += ((prone ? unit((float)speed/.055f) : 0)-r.crawl)*fast;
            if (prone) {
                double distance = Math.hypot(f,side);
                r.crawlPhase = (float)((r.crawlPhase + Math.copySign(distance, f)/.93) % 1);
            }
        }
        int[] b = r.proneNodes;
        float flat = smooth(r.flat), upright = 1-flat;
        float push = upright*(4*r.forward + 8*(r.forward-r.drive));
        float roll = upright*(2*r.lateral + 6*(r.lateral-r.bank));
        // Absorb a stop through both knees before settling onto the new stance.
        float stop = Math.max(0,r.drive-r.forward)*upright*(1-smooth(r.kneeWeight));
        if (r.pelvis>=0) r.frame[r.pelvis*9+1]-=.095f*stop;
        for (int i=0;i<2;i++) {
            add(r,b[i],30*stop,0,0);
            add(r,b[i+2],-56*stop,0,0);
        }
        float bend = r.reach*upright;
        add(r,r.spine,-push + 12*bend,0,-roll);
        add(r,b[7],push*.72f+16*bend,r.gaze*upright,roll*.70f);
        for(int i=4;i<=5;i++) add(r,b[i],-22*bend,0,0);
    }

    static void shift(SoldierRigState r,int bone,float x,float y,float z) {
        if(bone<0)return;
        int j=bone*9;
        r.frame[j]+=x;r.frame[j+1]+=y;r.frame[j+2]+=z;
    }

    // Ten samples per stride, starting at left heel contact.
    private static final float[] WALK_HIP={24,14,2,-10,-20,-14,2,18,30,28};
    private static final float[] WALK_KNEE={-12,-18,-14,-10,-22,-44,-52,-38,-18,-10};
    private static final float[] RUN_HIP={40,24,6,-12,-23,-12,14,39,52,48};
    private static final float[] RUN_KNEE={-18,-28,-22,-15,-28,-50,-61,-47,-29,-18};

    // Periodic cubic Hermite interpolation with shared tangents at the seam.
    private static float cycle(float[] keys,int i,float t) {
        float a=keys[i], b=keys[(i+1)%10];
        float v=.5f*(b-keys[(i+9)%10]), w=.5f*(keys[(i+2)%10]-a);
        return a+t*(v+t*(3*(b-a)-2*v-w+t*(v+w-2*(b-a))));
    }

    private static void stepLeg(SoldierRigState r,int i,float sprint,float weight) {
        if(weight<=0)return;
        double phase=r.lowerFrom!=null && r.lowerFromClip==SoldierRigPlan.RUN?r.lowerFromPhase:r.phase;
        double foot=phase+(i==0?.5:0);
        double p=10*(foot-Math.floor(foot));
        int k=(int)p;
        float t=(float)(p-k);
        float hip=cycle(WALK_HIP,k,t), knee=cycle(WALK_KNEE,k,t);
        hip+=(cycle(RUN_HIP,k,t)-hip)*sprint;
        knee+=(cycle(RUN_KNEE,k,t)-knee)*sprint;
        arm(r,r.proneNodes[i],hip,0,i==0?-4:4,weight);
        arm(r,r.proneNodes[i+2],knee,0,0,weight);
    }

    private static void grounded(SoldierRigState r,int lead,float breath,float glance,float upright,float dt) {
        int[] b=r.proneNodes;
        float delta=dt<0?1:unit(dt/5);
        r.shoulder=fade(r.shoulder,r.upperClip==SoldierRigPlan.AIM,delta);
        r.sidestepping=fade(r.sidestepping,r.lowerClip==SoldierRigPlan.STRAFE_L ||
                r.lowerClip==SoldierRigPlan.STRAFE_R,delta);
        float aim=smooth(r.shoulder), side=smooth(r.sidestepping);
        float knee=smooth(r.kneeWeight), run=smooth(r.strideWeight);
        float idle=smooth(r.restWeight), sprint=r.rush;
        float beat=wave(2*Math.PI*r.phase);
        float load=Math.max(0,r.drive-r.forward);
        float observe=glance*glance*glance*idle;
        float ready=aim+(1-aim)*knee;
        float set=unit(idle+ready+side+run);
        float spread=unit(idle+aim+knee)*(1-run)*(1-side);
        float planted=spread*upright;
        // The individual lead foot stays forward when kneeling. Hips settle back,
        // shoulders keep travelling forward. Do not reset the yaw of the legs.
        float sink=.008f+.05f*ready+.149f*knee+.118f*load;
        float height=.735f-.028f*beat*beat+.018f*sprint;
        if(r.pelvis>=0){
            int j=r.pelvis*9;
            float y=r.frame[j+1];
            y+=(-sink-y)*planted;
            y+=(-.089f-y)*side*upright;
            y+=(height-.75f-y)*run*upright;
            r.frame[j+1]=y;
            shift(r,r.pelvis,upright*(.038f*observe+.042f*beat*run-.13f*r.bank),
                    0,upright*(.062f*ready+.043f*knee-.08f*load));
        }
        for(int i=0;i<2;i++){
            float sign=i==0?-1:1;
            boolean rear=i!=lead;
            float thigh=rear?18-10*ready:29+18*ready;
            float shin=rear?-58-11*ready:-42-14*ready;
            thigh+=((rear?-5:72)-thigh)*knee;
            shin+=((rear?-91:-73)-shin)*knee;
            float settle=load*25*(1-knee);
            arm(r,b[i],thigh+settle,-sign*(6-4*knee),sign*(9-5*knee),planted);
            arm(r,b[i+2],shin-2*settle,0,-sign*4,planted);
            add(r,b[i],13*side*upright,0,sign*8*side*upright);
            add(r,b[i+2],-24*side*upright,0,0);
            stepLeg(r,i,sprint,run*upright);
        }

        // Pitch below the chest yaw. The head and gun cancel the pitch after
        // their authored counter-yaw, so the line of sight stays level.
        float sway=beat*run;
        float lean=(6*set+9*aim+6*knee+run*(4+2*sprint)+4*side+5*load)*upright;
        float roll=(-.58f*r.lastLean-10*r.bank+3*sway+2*knee+2*observe)*upright;
        float dash=sprint*run*upright;
        float twist=-5*sway*(1-dash)-4*beat*dash;
        add(r,r.spine,-lean+breath*idle-5*dash,twist+6*observe,roll);
        add(r,b[7],lean-6*aim*upright+2*breath*idle,23*observe+3*sway,-roll*.68f-6*aim*upright);
        float mount=aim*upright;
        boolean tube=SoldierKind.launcher(r.kind);
        if (dash>0) {
            float swing=beat*dash, bob=(2*beat*beat-1)*dash;
            add(r,b[7],5*dash,2*swing,-swing);
            float pitch=tube ? 12*dash+bob : -7*dash+2*bob;
            float turn=tube ? 2*swing : -11*dash+2*swing;
            float tilt=tube ? swing : 10*dash+2*swing;
            for (int i=4;i<=6;i++) {
                shift(r,b[i],.014f*swing,(tube?.008f:-.05f)*dash+.009f*bob,.019f*dash);
                add(r,b[i],pitch,turn,tilt);
            }
            if (!tube) {
                add(r,r.leftForearm,7*dash,3*swing,0);
                add(r,r.rightForearm,5*dash,-3*swing,0);
            }
        }
        boolean heavy=r.kind==SoldierKind.LMG;
        float up=(tube?.04f:heavy?.124f:.085f)*mount;
        shift(r,b[7],.072f*mount,-.075f*mount,-.035f*mount);
        shift(r,b[6],.024f*mount,up,-.012f*mount);
        add(r,b[6],lean*aim*(tube?.52f:1),0,0);
        if(!tube && !heavy)add(r,r.leftForearm,18*mount,0,-8*mount);
        for(int i=4;i<=5;i++){
            shift(r,b[i],.014f*mount,up*(i==5?.53f:.64f),-.01f*mount);
            add(r,b[i],(tube?2:i==5?6:9)*mount,0,0);
        }
    }

    // Clamp the displayed local pitch, including the bind pose, acceleration and residual blend.
    public static void sprintLimit(SoldierRigState r) {
        if(r.spine<0 || r.flat>0 || r.rush<=0)return;
        int i=r.spine*9+3;
        float angle=r.frame[i]+r.rests[r.spine*3];
        angle-=360*Math.round(angle/360);
        float correction=Math.max(0,-17-angle)*smooth(r.rush*2);
        r.frame[i]+=correction;
        add(r,r.proneNodes[7],-correction,0,0);
    }

    // Run to prone (01:51). Compress, catch the weight on the free hand,
    // then lower the chest. The rifle returns to the cheek after contact.
    public static float fall(float flat) {
        return smooth((flat-.16f)/.84f);
    }
    public static float hipHeight(float flat) {
        return .75f-.112f*smooth(flat/.39f)-.415f*smooth((flat-.42f)/.58f);
    }
    public static float hipTravel(float flat) {
        return -.12f*envelope(flat,0,.78f)+.20f*smooth((flat-.48f)/.52f);
    }

    private static void plant(SoldierRigState r,float dt,int pose) {
        float t=r.flat;
        if(dt<0 || pose!=SoldierPose.PRONE) r.catchTime=0;
        else if(t>0 && t<1) r.catchTime=13;
        else if(dt>0) r.catchTime=Math.max(0,r.catchTime-dt);
        if(t<=0)return;
        int[] b=r.proneNodes;
        float kneel=envelope(t,0,.76f);
        float reach=smooth((t-.21f)/.44f);
        float brace=reach*Math.max(envelope(t,.36f,1),smooth(r.catchTime/12));
        float catchHand=envelope(t,.32f,1);
        float square=smooth((t-.12f)/.55f);
        // Under the rotating parent, fold the shins before extending them
        // behind the body. Keep the support side lower than the gun side.
        if(r.pelvis>=0)for(int i=0;i<3;i++)r.frame[r.pelvis*9+i]*=1-smooth(t/.46f);
        arm(r,b[0],15,0,-11,kneel);
        arm(r,b[2],-87,0,0,kneel);
        arm(r,b[1],77,0,8,kneel);
        arm(r,b[3],-66,0,0,kneel);
        add(r,b[2],-25*catchHand,0,0);
        add(r,b[3],-39*catchHand,0,0);
        add(r,r.spine,-22*kneel-3*brace,0,5*catchHand);
        arm(r,r.torso,0,0,0,square);
        arm(r,b[7],35+27*reach,0,4,square*brace);
        arm(r,b[5],142-64*catchHand,5,19,brace);
        arm(r,r.leftForearm,59-46*catchHand,0,-18,brace);
        arm(r,b[4],140-41*catchHand,-8,-17,brace);
        arm(r,r.rightForearm,68-25*catchHand,0,16,brace);
        int prop=b[6];
        if(prop>=0){
            int j=prop*9;
            arm(r,prop,87-27*catchHand,-5,-21,brace);
            r.frame[j]+=(-.16f-r.frame[j])*brace;
            r.frame[j+1]+=(.285f-r.frame[j+1])*brace;
            r.frame[j+2]+=(.198f-r.frame[j+2])*brace;
        }
    }

    /** Support on one elbow and the opposite knee. Kick and reach decay in place on stopping. */
    private static void low(SoldierRigState r, float breath, float glance, boolean down) {
        int[] b = r.proneNodes;
        float flat = smooth(r.flat);
        float support = 4*flat*(1-flat);
        float stroke = down ? 0 : r.crawl*wave(2*Math.PI*r.crawlPhase);
        float roll = stroke*flat;
        // Square the shoulders to the ground. Applying pitch to the standing rig's
        // 40-70 degree torso yaw used to swing the muzzle across the supporting arm.
        float lift=down?10:10-breath-.8f*r.crawl;
        float kick=down?0:r.proneKick;
        add(r,r.spine,lift*flat-9*support,0,4*roll);
        arm(r,r.torso,0,0,0,flat);
        arm(r,b[7],down?36:73+breath,glance*4,-3*roll,flat);
        add(r,b[7],10*support,0,0);
        for (int i=0;i<2;i++) {
            float side = i==0 ? -1 : 1;
            float knee = (1+side*stroke)*.5f;
            add(r,b[i],30*support+4*flat,0,side*flat*(8+35*knee));
            add(r,b[i+2],-60*support-flat*(3+13*knee+25*r.crawl*knee),0,-side*flat*12*knee);
            int upper=b[i+4];
            arm(r,upper,i==0?111:135, i==0?-8:24, side*7,flat);
            add(r,upper,10*support,0,0);
            shift(r,upper,0,-.145f*side*roll,(i==0?.080f:.042f)*flat);
            arm(r,i==0?r.rightForearm:r.leftForearm,(i==0?94:35)+side*stroke*9,
                    i==0?-8:10,i==0?22:-48,flat);
        }
        int prop=b[6];
        if (prop>=0) {
            // Different prop pivots share the same forward axis. Carry the stock
            // into the shoulder and translate back along the prone body on recoil.
            arm(r,prop,90-lift+2.5f*kick-6*r.crawl,0,0,flat);
            boolean tube=r.kind==SoldierKind.RPG||r.kind==SoldierKind.VERBA;
            int j=prop*9;
            float x=tube?-.08f:r.kind==SoldierKind.SNIPER?.11f:r.kind==SoldierKind.LMG?.025f:0;
            float y=(tube?.40f:.29f)-.05f*kick+.13f*roll;
            float z=tube?.185f:r.kind==SoldierKind.LMG?.165f:.195f+.049f*r.crawl;
            r.frame[j]+=flat*(x-r.frame[j]);
            r.frame[j+1]+=flat*(y-r.frame[j+1]);
            r.frame[j+2]+=flat*(z-r.frame[j+2]);
        }
    }

    /** DESCENT is a stage marker. 16..39 wraps, 100 is held through touchdown. */
    public static void ropeClock(SoldierRigState r, int frame, float partial, float dt) {
        if (!r.onRope || dt < 0) {
            r.ropeTime = Math.min(14,frame-1+partial);
            r.brake = frame >= 100 ? 1 : 0;
        } else if (dt > 0) {
            r.ropeTime += dt;
            if (frame >= 100 && !r.bracing) r.brake = unit(partial/8);
            else r.brake = fade(r.brake,frame>=100,dt/8);
        }
        r.bracing = frame >= 100;
    }
    public static float line(SoldierRigState r) { return smooth(r.ropeTime/14); }
    public static float swing(SoldierRigState r) { return wave(r.ropeTime*Math.PI/12)*(1-r.brake); }

    public static void apply(SoldierRigState r,int outfit,int seed,int pose,boolean moving,float age,float dt,
                             float throwAge,float seat,int rope,float partial) {
        int[] bone=r.proneNodes;
        float step=dt<0?1:unit(dt/5);
        float breath=wave(age*.132+(seed&255)), glance=wave(age*.066+(seed&63));
        int group=outfit/2;
        boolean riding=seat>=0;
        if(dt<0 || riding || throwAge>=0 || SoldierPose.flat(pose) || pose==SoldierPose.DRAG)
            r.landingWeight=0;
        else if(r.onRope) { r.landingWeight=1; step=0; }
        else r.landingWeight=unit(r.landingWeight-dt/8);
        r.onRope=rope>0;
        boolean free=!riding && r.flat<.05f && throwAge<0 && pose!=SoldierPose.DOWNED && pose!=SoldierPose.DRAG;
        r.restWeight=fade(r.restWeight,free&&!moving&&pose==SoldierPose.HOLD,step);
        r.kneeWeight=fade(r.kneeWeight,free&&!moving&&r.lowerClip==SoldierRigPlan.CROUCH,step);
        r.strideWeight=fade(r.strideWeight,free&&moving&&(pose==SoldierPose.WALK||pose==SoldierPose.RUSH),step);
        if(riding || throwAge>=0)r.shoulder=r.sidestepping=r.catchTime=0;
        if(riding) {
            float sit=smooth((seat-.77f)/.23f), climb=smooth(seat/.16f)*(1-smooth((seat-.5f)/.3f));
            float line=rope>0?line(r):0, swing=swing(r);
            float brake=smooth(r.brake);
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
                float reach=(i==0?143:83)+side*10*swing;
                reach+=(49-reach)*brake;
                float x=lift+(16-lift)*sit;
                arm(r,bone[4+i],x+(reach-x)*line,side*(6+18*line),side*(10-7*line),weight);
                arm(r,i==0?r.rightForearm:r.leftForearm,26-9*sit+line*(i==0?-3:36),side*10,-side*9,weight);
            }
            float relax=1-line*brake;
            add(r,r.spine,breath*2*relax,glance*3*relax,2*glance*relax);
            add(r,bone[7],-9*climb+line*(-21+36*brake),glance*18*sit*(1-line),0);
            // Stow the held prop while the hands are occupied.
            if(bone[6]>=0)for(int k=6;k<=8;k++)r.frame[bone[6]*9+k]*=1-smooth(weight*3);
            if (r.onRope) {
                if (r.releasePose==null || r.releasePose.length!=r.frame.length)
                    r.releasePose=new float[r.frame.length];
                System.arraycopy(r.frame,0,r.releasePose,0,r.frame.length);
            }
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
            // Load the rear leg, follow through over the front one. Zero at both hand anchors.
            float flex=wind*12+settle*9;
            if(r.pelvis>=0) {
                r.frame[r.pelvis*9+1]-=.018f*wind+.012f*settle;
                r.frame[r.pelvis*9+2]+=.045f*wind-.06f*settle;
            }
            for (int i=0;i<2;i++) {
                add(r,bone[i],flex,0,0);
                add(r,bone[2+i],-2*flex,0,0);
            }
            return;
        }
        if(pose==SoldierPose.DOWNED || pose==SoldierPose.DRAG){
            if(r.flat>0) low(r,breath,glance,pose==SoldierPose.DOWNED);
            r.shoulder=r.sidestepping=r.catchTime=0;
            return;
        }
        grounded(r,seed&1,breath,glance,1-smooth(r.flat/.55f),dt);
        if(r.flat>0) low(r,breath,glance,false);
        plant(r,dt,pose);
        if(r.landingWeight>0 && r.releasePose!=null) {
            // Recover directly from the last displayed rope pose. Never dip a second time.
            SoldierGrenadePose.blend(r.releasePose,smooth(1-r.landingWeight),r.frame);
        } else r.releasePose=null;
    }
}
