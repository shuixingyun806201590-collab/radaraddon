package com.yourname.radaraddon.vehicle.wheel;

/** Per-hull physics state. Only consumes the wheel solver's immutable snapshots. */
public final class TrackStability {
    private double tipped;
    private boolean recovering;
    private WheelVec axis;

    public WheelStepResult step(WheelBodyState body, WheelSpec[] specs, WheelStepResult result, double dt, long now) {
        if (!(body.mass()>=TrackCrush.REF_MASS) || specs.length<4 || !(dt>0 && dt<=.1)) return reset(result);
        for (WheelSpec spec:specs) {
            if (!spec.kind().isTrack() || spec.deckId()>0 || WheelTuning.lagging(spec.refreshNanos(),now))
                return reset(result);
        }
        double mass=body.mass(), gravity=WheelTuning.G;
        WheelVec f=result.force(), t=result.torque();
        double vy=body.vel().y;
        if (f.y>0) {
            // Preserve landing stroke and static support. Reduce only upwards rebound and pitch/roll leverage.
            double cap=mass*(gravity*2.65+Math.min(6,Math.max(0,-vy))*7);
            double next=Math.min(f.y,cap);
            if (vy>0) next=Math.max(0,next-mass*Math.min(vy*2.4,gravity));
            if (next<f.y) {
                double scale=next/f.y;
                f=new WheelVec(f.x,next,f.z);
                t=new WheelVec(t.x*scale,t.y,t.z*scale);
            }
        }
        WheelVec up=body.rot().apply(WheelVec.UP);
        WheelVec tilt=up.cross(WheelVec.UP);
        WheelVec spin=new WheelVec(body.omega().x,0,body.omega().z);
        if (up.y>.92 || Math.abs(vy)>4) {
            tipped=0;
            recovering=false;
            axis=null;
        }
        if (!recovering) {
            if (up.y<.36 && Math.abs(vy)<1.25 && spin.length()<1.4 && body.vel().length()<4) tipped+=dt;
            else tipped=0;
            recovering=tipped>1.1;
        }
        if (recovering) {
            tipped+=dt;
            // Cross product vanishes on a flat roof. Hold a deterministic roll axis through that singularity.
            if (axis==null) axis=body.rot().apply(specs[0].forwardShip()).reject(WheelVec.UP).normalize(new WheelVec(1,0,0));
            if (tilt.length()>.08) axis=tilt.normalize(axis);
            double angle=Math.atan2(tilt.length(),up.y);
            double ramp=Math.min(1,(tipped-1.1)/.75);
            double rate=Math.min(1.1,angle*1.45);
            double accel=Math.max(-10,Math.min(10,10*(rate-spin.dot(axis))));
            t=t.addScaled(axis,ramp*accel*inertia(body,axis));
        } else if (result.contacts()>0 && spin.length()>.035) {
            WheelVec damping=spin.normalize(WheelVec.ZERO);
            t=t.addScaled(damping,-Math.min(4,spin.length()*1.75)*inertia(body,damping));
        }
        if (f==result.force() && t==result.torque()) return result;
        return new WheelStepResult(f,t,result.compression(),result.normalLoad(),result.steerAngle(),result.rollSpeed(),
                result.contacts(),result.saturated(),result.demandDrive(),result.deliverDrive(),result.wheelForce(),result.wheelPoint());
    }

    private static double inertia(WheelBodyState body, WheelVec axis) {
        WheelVec local=body.dirToShip(axis);
        double inverse=local.dot(body.applyInvInertia(local));
        return inverse>0 ? Math.min(body.mass()*60,1/inverse) : body.mass()*3;
    }

    private WheelStepResult reset(WheelStepResult result) {
        tipped=0;
        recovering=false;
        axis=null;
        return result;
    }
}
