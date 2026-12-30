package com.yourname.radaraddon.vessel;

import org.joml.Quaternionf;
import org.joml.Vector3d;

public final class PoseWindow {
    private static final double TICK=50_000_000, TAIL=80_000_000;
    public final Vector3d position=new Vector3d();
    public final Quaternionf rotation=new Quaternionf();
    private final Vector3d from=new Vector3d(), to=new Vector3d();
    private final Quaternionf first=new Quaternionf(), last=new Quaternionf();
    private VesselPose previous;
    private long start;
    private double window=TICK, interval, step, turnStep, startSpeed, endSpeed;
    private double entry, exit, linearLead, angularLead;
    private boolean turning;
    public double speed;

    public void accept(VesselPose pose,long now) {
        if (previous!=null && now<start) return;
        double dt=now-start;
        double distance=previous==null?0:pose.distance(previous);
        if (previous==null || distance>64) {
            pose.position(to);
            pose.rotation(last);
            from.set(to); position.set(to);
            first.set(last); rotation.set(last);
            window=TICK;
            interval=step=turnStep=0;
            startSpeed=endSpeed=speed=0;
            entry=exit=linearLead=angularLead=0;
            turning=false;
        } else {
            // Retarget from the exact on-screen pose, including any short prediction during jitter.
            sample(now);
            from.set(position);
            first.set(rotation);
            double oldSpanSquared=from.distanceSquared(to);
            pose.position(to);
            double turn=pose.angle(previous);
            turning=turn>=Math.toRadians(.5);
            pose.rotation(last);
            if (first.dot(last)<0) last.set(-last.x,-last.y,-last.z,-last.w);
            double angle=2*Math.acos(Math.min(1,first.dot(last)));

            // Filter time and distance together, then divide. A burst of packets in one
            // client frame must not turn a normal server tick into a huge measured speed.
            boolean continuous=interval>0 && interval<=5*TICK && dt<=5*TICK;
            interval=continuous ? .75*interval+.25*dt : dt;
            step=continuous ? .75*step+.25*distance : distance;
            turnStep=continuous ? .75*turnStep+.25*turn : turn;
            window=Math.max(TICK,Math.min(3*TICK,interval));
            startSpeed=speed;
            endSpeed=distance<.05?0:step*1e9/Math.max(TICK,interval);
            if (!continuous) startSpeed=endSpeed;

            double span=from.distance(to);
            // A late stop or slower packet may still be behind the prediction. Do not jerk
            // back at the old speed or project further in the direction of that correction.
            boolean correcting=span*span+distance*distance<=oldSpanSquared || distance<.05;
            if (correcting && !turning && span>.05) window=Math.max(window,4*TICK);
            if (continuous && (!correcting || turning)) {
                // Early packets leave a longer path. For a rotating part without translation
                // use the remaining arc instead, keeping both transforms on the same clock.
                double remaining=correcting?angle/turnStep:span/step;
                double travelTime=Math.max(.6*window,Math.min(1.5*window,remaining*Math.max(TICK,interval)));
                window+=.9*(travelTime-window);
            }
            double scale=span>1e-8?window*1e-9/span:0;
            // A monotone Hermite segment eases into a stop without overshooting the endpoint.
            entry=Math.min(1.5,startSpeed*scale);
            exit=Math.min(1.5,endSpeed*scale);
            if (correcting) entry=exit=0;
            linearLead=angularLead=0;
            if (dt<=5*TICK) {
                if (distance>=.10 && span>0)
                    linearLead=Math.min(exit*TAIL/(2*window),Math.min(4,distance*.5)/span);
                if (angle>.009 && turning)
                    angularLead=Math.min(TAIL/(2*window),Math.min(.5,Math.toRadians(4)/angle));
            }
        }
        previous=pose;
        start=now;
        speed=startSpeed;
    }
    public void sample(long now) {
        if (previous==null) return;
        double age=Math.max(0,now-start);
        double t=Math.min(1,age/window);
        double smooth=t*t*(3-2*t);
        double travel=smooth+t*(1-t)*((1-t)*entry-t*exit);
        // Absolute time, not accumulated frame deltas. Even a long packet gap has a fixed endpoint.
        double tail=Math.min(1,Math.max(0,(age-window)/TAIL));
        double lead=tail*(2-tail);
        from.lerp(to,travel+linearLead*lead,position);
        first.slerp(last,(float)((turning?t:smooth)+angularLead*lead),rotation).normalize();
        // Brief network jitter must not pulse the speed-driven effects.
        double stop=Math.min(1,Math.max(0,(age-window-TICK)/(3*TICK)));
        speed=(startSpeed+(endSpeed-startSpeed)*smooth)*(1-stop*stop*(3-2*stop));
    }
}
