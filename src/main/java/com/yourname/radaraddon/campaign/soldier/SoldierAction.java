package com.yourname.radaraddon.campaign.soldier;

import static com.yourname.radaraddon.campaign.soldier.SoldierFlourish.*;

/** Transient client clocks. No bone data is accumulated between draws. */
public final class SoldierAction {
    // Soldier-local vanilla entity events. They are not replayed when tracking begins.
    public static final byte STOP=-114, ADVANCE=-113, FLANK=-112, RETURN=-111, POINT=-110;
    public static byte orderFor(int shout) {
        return switch(shout) {
            case SoldierShout.CONTACT, SoldierShout.ARTY, SoldierShout.DRONE -> STOP;
            case SoldierShout.MOVING, SoldierShout.SUPPRESS -> ADVANCE;
            case SoldierShout.FLANK -> FLANK;
            case SoldierShout.FALL_BACK -> RETURN;
            default -> 0;
        };
    }
    private int ordered=-1000, struck=-1000;
    private byte order;
    private float front=1, side, wound;
    private boolean bullet;

    public boolean busy(float age){return order!=0 && age-ordered<26 || age-struck<18;}

    public boolean receive(byte event,int tick) {
        if(event<STOP || event>POINT)return false;
        order=event;
        ordered=tick;
        return true;
    }

    /** Source vector in the local frame, positive toward the front and right. */
    public void impact(int tick,double dx,double dz,float yaw,boolean shot) {
        double length=Math.hypot(dx,dz);
        double a=Math.toRadians(yaw);
        front=length>.01?(float)((dz*Math.cos(a)-dx*Math.sin(a))/length):1;
        side=length>.01?(float)((-dx*Math.cos(a)-dz*Math.sin(a))/length):0;
        bullet=shot;
        struck=tick;
        // The first two ticks of impact ease the signalling hand back down.
    }

    private static float window(float t,float in,float peak,float out,float end) {
        return smooth((t-in)/(peak-in))*(1-smooth((t-out)/(end-out)));
    }

    /** Keep the firing hand and stock together. Sweep the free arm in body space,
     * cancelling the weapon clip's chest yaw before pointing. */
    private void gesture(SoldierRigState r,float t,float available) {
        float weight=window(t,0,5,19,26)*available;
        if(weight<=0 || r.torso<0)return;
        float sweep=smooth((t-5)/7);
        float beckon=window(t,4,9,11,16)+.8f*window(t,13,16,17,21);
        float pitch=76, outward=65, elbow=96;
        switch(order) {
            case POINT -> { pitch=94;outward=38-29*sweep;elbow=58-54*sweep; }
            case STOP -> { pitch=125+6*beckon;outward=81;elbow=48; }
            case ADVANCE -> { pitch+=24*sweep;outward-=49*sweep;elbow-=87*sweep; }
            case FLANK -> { pitch+=21*sweep;outward=19+72*sweep;elbow-=90*sweep; }
            case RETURN -> { pitch=94+28*beckon;outward=66+18*beckon;elbow=8+68*beckon; }
            default -> { return; }
        }
        int[] b=r.proneNodes;
        float yaw=r.rests[r.torso*3+1]+r.frame[r.torso*9+4];
        arm(r,b[5],pitch,-yaw-outward,0,weight);
        arm(r,r.leftForearm,elbow,0,0,weight);
        add(r,b[7],4*weight,-weight*(order==FLANK?28*sweep:17*(1-sweep)),4*weight);
        add(r,r.spine,3*weight,0,-4*weight);
        shift(r,b[6],0,-.055f*weight,.034f*weight);
        add(r,b[6],-12*weight,0,6*weight);
        add(r,b[4],-9*weight,0,0);
    }

    /** Called after the regular pose. The hurt impulse leads the head, then the
     * knees absorb the load. Continuing injury follows health, even after re-tracking. */
    public void apply(SoldierRigState r,int pose,float age,float dt,float health,boolean busy) {
        float severity=smooth((.70f-health)/.55f);
        if(dt<0)wound=severity;
        else if(dt>0)wound+=(severity-wound)*(1-(float)Math.exp(-dt/4));
        if(busy || pose==SoldierPose.DOWNED || pose==SoldierPose.DRAG ||
                pose==SoldierPose.THROW || pose==SoldierPose.RELOAD || r.landingWeight>0) {
            order=0;
            struck=-1000;
            return;
        }
        float t=age-struck;
        float impulse=window(t,0,1.45f,1.65f,5.5f)*(bullet?1:.72f);
        float fold=window(t,1.5f,5,6,14)*(bullet?1:.74f);
        float upright=1-smooth(r.flat);
        float free=1-smooth(r.shoulder);
        float relief=1-smooth(r.catchTime/9);
        float ready=window(t,5,10,13,18);
        float load=wound*(.5f+.5f*free);
        float pain=Math.max(fold,.66f*ready);
        if(r.flat>0 || age-ordered>=26 || (struck>=ordered && t>=2))order=0;
        float sign=side<0?-1:1;
        if(order!=0){
            float available=struck>=ordered?1-smooth(t/2):smooth((t-8)/4);
            gesture(r,age-ordered,available*upright);
        }
        if(impulse==0 && pain==0 && wound<.001f)return;
        int[] b=r.proneNodes;
        float jolt=impulse*(.2f+.8f*upright);
        float turn=side*impulse;
        float limp=wave(2*Math.PI*r.phase);
        float step=smooth(r.strideWeight)*wound*upright;
        float brace=(.12f*fold+.038f*load)*(1-smooth(r.kneeWeight))*upright;
        shift(r,r.pelvis,.078f*turn*upright+.029f*step*limp,-brace,
                .092f*front*impulse*upright);
        for(int i=0;i<2;i++){
            add(r,b[i],brace*130,0,0);
            add(r,b[i+2],-brace*233,0,0);
        }
        add(r,b[0],-9*step*limp,0,0);
        add(r,b[2],13*step*limp,0,0);
        float hunch=(19*fold+12*load+5*step*limp)*upright;
        add(r,r.spine,front*19*jolt-hunch,-17*turn*upright,
                -19*side*jolt+(7*sign*pain+6*load)*upright);
        add(r,b[7],-9*jolt-6*pain+4*load,-14*turn,7*sign*jolt);
        add(r,b[6],9*jolt-7*fold*upright+10*load*upright,0,-9*turn);
        shift(r,b[6],0,-.055f*impulse*upright,.045f*jolt);
        add(r,b[4],-12*jolt,0,-7*turn);
        add(r,b[5],-10*jolt,0,6*turn);
        // Cover the abdomen briefly after being struck. Grip returns to the
        // fore-end on aiming. A low-health low-ready keeps guarding the wound.
        float signing=order==0?0:window(age-ordered,0,5,19,26);
        float guard=pose==SoldierPose.SIGNAL?0:Math.max(pain,(1-signing)*wound*free)*upright*relief;
        arm(r,b[5],8,0,-10,guard);
        arm(r,r.leftForearm,47,35,-74,guard);
        shift(r,b[5],0,-.05f*guard,-.04f*guard);
    }
}
