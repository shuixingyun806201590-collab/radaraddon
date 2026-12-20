package com.yourname.radaraddon.campaign.soldier;

/** Last pose layer. Does not feed offsets back into the rig snapshot, path, hit box or animation clock. */
public final class SoldierFlourish {
    private SoldierFlourish() {}
    private static float wave(double phase) { return (float)Math.sin(phase); }
    private static float unit(float n) { return Math.min(1,Math.max(0,n)); }
    public static float smooth(float n) { n=unit(n);return n*n*(3-2*n); }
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
        if (dt < 0 || riding || grenade) {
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

    /** Support on one elbow and the opposite knee. Kick and reach decay in place on stopping. */
    private static void low(SoldierRigState r, float breath, float glance, boolean down) {
        int[] b = r.proneNodes;
        float flat = smooth(r.flat);
        float support = 4*flat*(1-flat);
        float stroke = down ? 0 : r.crawl*wave(2*Math.PI*r.crawlPhase);
        float roll = stroke*flat;
        // Square the shoulders to the ground. Applying pitch to the standing rig's
        // 40-70 degree torso yaw used to swing the muzzle across the supporting arm.
        float lift=9-breath-.9f*r.crawl;
        float kick=down?0:r.proneKick;
        add(r,r.spine,lift*flat-9*support,0,4*roll);
        arm(r,r.torso,0,0,0,flat);
        arm(r,b[7],down?36:73+breath,glance*4,-3*roll,flat);
        add(r,b[7],10*support,0,0);
        for (int i=0;i<2;i++) {
            float side = i==0 ? -1 : 1;
            float knee = (1+side*stroke)*.5f;
            add(r,b[i],30*support,0,side*flat*(9+24*knee));
            add(r,b[i+2],-60*support-flat*(6+25*knee),0,-side*flat*12*knee);
            int upper=b[i+4];
            arm(r,upper,i==0?111:135, i==0?-8:24, side*7,flat);
            add(r,upper,10*support,0,0);
            if (upper>=0) r.frame[upper*9+1] -= .085f*side*roll;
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
            float y=(tube?.40f:.29f)-.05f*kick;
            float z=tube?.16f:r.kind==SoldierKind.LMG?.09f:.155f;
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
        float beat=wave(2*Math.PI*r.phase);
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
        if(r.flat>0) low(r,breath,glance,pose==SoldierPose.DOWNED);
        if(pose==SoldierPose.DOWNED || pose==SoldierPose.DRAG)return;
        float upright=1-smooth(r.flat);
        float knee=smooth(r.kneeWeight)*upright;
        if(knee>0) {
            // Lift the rear boot's toe clear of the ground as the lead foot plants.
            if(r.pelvis>=0)r.frame[r.pelvis*9+1]+=.046f*knee;
            int lead=seed&1,trail=1-lead;
            angle(r,bone[lead],0,71,knee);angle(r,bone[lead+2],0,-71,knee);
            angle(r,bone[trail],0,7,knee);angle(r,bone[trail+2],0,-108,knee);
            add(r,r.spine,3*knee,0,(lead==0?2:-2)*knee);
        }
        float idle=smooth(r.restWeight)*upright;
        float look=glance*glance*glance*idle;
        add(r,bone[0],-3*idle,7*idle,-4*idle);
        add(r,bone[1],3*idle,-7*idle,4*idle);
        add(r,bone[2],0,0,4*idle);
        add(r,bone[3],0,0,-4*idle);
        add(r,bone[7],1.7f*breath*idle,look*(group==SoldierOutfit.MOUNTAIN?24:15),-2*look);
        add(r,r.spine,breath*1.3f*idle,look*3,0);
        float walk=smooth(r.strideWeight)*upright;
        float rock=walk*beat, lean=(group==SoldierOutfit.AIRBORNE?3:1)+4*r.rush;
        // Shoulders counter the pelvis. Keep the head and held weapon quieter than the trunk.
        add(r,r.spine,-walk*(lean+1.7f*beat*beat),-4*rock,3*rock);
        add(r,r.torso,0,1.4f*rock,-rock);
        add(r,bone[7],lean*.65f*walk,2*rock,-1.6f*rock);
        if(r.landingWeight>0 && r.releasePose!=null) {
            // Recover directly from the last displayed rope pose. Never dip a second time.
            SoldierGrenadePose.blend(r.releasePose,smooth(1-r.landingWeight),r.frame);
        } else r.releasePose=null;
    }
}
