package com.yourname.radaraddon.linecharge;

/**
 * UR-77 line charge numbers and corridor math (user 2026-10-26). No Minecraft types: tools/ai/test_ur77_line_charge.py
 * compiles this with javac. Gameplay values, not real device data.
 *
 * The rope runs straight in plan view from the launcher centre along the launcher's facing; "a" is the horizontal
 * distance along that line. 0-25 m is the uncharged tow lead, 25 m to the laid end is charged.
 */
public final class LineChargeGeometry {
    private LineChargeGeometry(){}
    public static final double RANGE=200,CHARGE_START=25,HALF_WIDTH=4;
    /** First terrain probe ahead of the launcher's front face, then one probe per metre. */
    public static final double PROBE_START=1.5,PROBE_STEP=1;
    /**
     * Probes folded into one stored control point: one per metre (UR77-2, user 10-26 "绳子很怪": three probes per point
     * with the window's top as the rope height floated the rope over every dip). 199 probes + origin + end.
     */
    public static final int PROBES_PER_POINT=1,MAX_POINTS=208;
    /** The rope drapes over wire and walls up to two blocks; a rise of three or more blocks stops it there. */
    public static final int MAX_STEP_UP=2;
    /** Vertical band of the corridor around the rope (below / above). */
    public static final double BELOW=3,ABOVE=5;
    public static final double DAMAGE_CENTER=40,DAMAGE_EDGE=15;
    /** One HE impulse per VS ship, TaovHeBlast.splashNearbyShips scale. */
    public static final float SHIP_POWER=8;
    /** Destruction-service dose for the ground layer and for obstacles standing on it (walls, wire). */
    public static final double SURFACE_DOSE=60,OBSTACLE_DOSE=120;
    /**
     * Timeline in ticks from the fire command (art: raise 0-2.2 s, motor lit 2.5 s and the rocket slides up its rails, off them
     * at 2.6 s, end at 200 m 13 s, blast 18-18.55 s).
     */
    public static final int IGNITE_TICKS=50,RELEASE_TICKS=52,ARRIVE_TICKS=260,DETONATE_TICKS=360,SWEEP_TICKS=11,FX_TICKS=200;
    /** An unloaded chunk on the path is waited for this long, then the rope is cut where it was last verified. */
    public static final int UNKNOWN_WAIT_TICKS=1200;
    /** Laid lead (0-25 m) stays visible this long after settlement, then fades out over FADE_TICKS and the record is dropped. */
    public static final int LINGER_TICKS=1200,FADE_TICKS=100;
    /** Display flight: a level 200 m flight peaks at APEX_SHARE of its length (28 m, UR77-2); paid-out rope sinks at ROPE_G m/s2
     *  (low: the hose trails the rocket along its arc and settles after it, as on UR-77 footage; 7 made a short tail). */
    public static final double APEX_SHARE=.14,ROPE_G=3.5;
    /** Corridor entity sweep is done in 16 m buckets along the rope. */
    public static final double BUCKET=16;
    /**
     * UR77-3 (user 10-28 "VS实体带有角度的时候他还是按照地面的发射角度"): the bay launches along its own axis, NOMINAL_CLIMB
     * (rise per metre, ~29 deg: the arc a level 200 m flight always had) above its deck; on a tilted ship that axis tilts with it.
     * The rocket flies a ballistic path whose level, ground-launched range is exactly RANGE (BALLISTIC = v^2/g); the hose stops
     * it at RANGE however far it could fly.
     */
    public static final double NOMINAL_CLIMB=4*APEX_SHARE;
    public static final double BALLISTIC=RANGE/Math.sin(2*Math.atan(NOMINAL_CLIMB));
    /** A rope launched off a ship stays on its bay until the bay has moved this far, then drops off it (UR77-3). */
    public static final double DETACH_DISTANCE=1;

    /**
     * Laid length of a rocket leaving at climb (tan of its elevation) from height metres above the ground it lands on: the
     * ballistic range, at most RANGE (the hose). Nose-down launches land short; under CHARGE_START nothing is laid to fire.
     */
    public static double range(double climb,double height){
        if(!Double.isFinite(climb))return 0;
        double c=1/Math.sqrt(1+climb*climb),s=climb*c,h=Math.max(0,height);
        double r=BALLISTIC*c*(s+Math.sqrt(s*s+2*h/BALLISTIC));
        return r>=RANGE-1e-6?RANGE:Math.max(0,r);
    }
    /**
     * Display flight height above the launch exit at a: it leaves at climb and comes down onto the landing point drop metres
     * below the exit (dy=-drop) after length metres; a parabola, never sagging below its launch line's curve (k >= 0).
     */
    public static double flight(double a,double length,double dy,double climb){
        if(!(length>0))return 0;
        double u=Math.max(0,Math.min(length,a));
        return u*climb-curve(length,dy,climb)*u*u;
    }
    /** Slope (rise per metre) of that flight at a. */
    public static double flightSlope(double a,double length,double dy,double climb){
        if(!(length>0))return 0;
        return climb-2*curve(length,dy,climb)*Math.max(0,Math.min(length,a));
    }
    private static double curve(double length,double dy,double climb){return Math.max(0,(length*climb-dy)/(length*length));}

    /**
     * UR77-4 flight speed (user 10-28 "重置一下发射动画和飞行动画"): off the rails at LAUNCH_SPEED of its top speed, at top speed
     * within about a second (BOOST: share of the flight time), then slowing as the hose drags (DRAG: speed lost by the end).
     * Same start (2.6 s) and arrival (13 s) as the old constant 19 m/s: ~15 m/s off the rails, ~27 m/s top, ~11 m/s at the end.
     */
    public static final double LAUNCH_SPEED=.55,BOOST=.03,DRAG=.6;
    /** Distance flown by share u of the flight time, unscaled: integral of (1-(1-LAUNCH_SPEED)e^(-u/BOOST))(1-DRAG u). */
    private static double flown(double u){
        double b=BOOST,e=Math.exp(-u/b);
        return u-DRAG*u*u/2-(1-LAUNCH_SPEED)*(b*(1-e)-DRAG*(b*b-b*e*(u+b)));
    }
    private static final double FLOWN=flown(1);
    /** Ticks after the fire command when the rocket passed a, i.e. when that bit of rope was paid out (inverse of laid). */
    public static double paidOut(double a){
        if(!(a>0))return RELEASE_TICKS;
        if(a>=RANGE)return ARRIVE_TICKS;
        double lo=0,hi=1,want=a/RANGE*FLOWN;
        for(int i=0;i<40;i++){double m=(lo+hi)*.5;if(flown(m)<want)lo=m;else hi=m;}
        return RELEASE_TICKS+(ARRIVE_TICKS-RELEASE_TICKS)*(lo+hi)*.5;
    }
    /** How far a bit of rope paid out dt ticks ago has fallen since (m). */
    public static double fallen(double dtTicks){double t=Math.max(0,dtTicks)/20;return .5*ROPE_G*t*t;}
    /** Laid rope length at an elapsed tick count, not yet limited by verified terrain. */
    public static double laid(double ticksSinceFire){
        double u=(ticksSinceFire-RELEASE_TICKS)/(ARRIVE_TICKS-RELEASE_TICKS);
        if(!(u>0))return 0;
        return u>=1?RANGE:Math.min(RANGE,RANGE*flown(u)/FLOWN);
    }
    /** 40 at the rope, 15 at 4 blocks, linear; 0 outside. */
    public static double damage(double lateral){
        if(!(lateral>=0)||lateral>HALF_WIDTH)return 0;
        return DAMAGE_CENTER-(DAMAGE_CENTER-DAMAGE_EDGE)*lateral/HALF_WIDTH;
    }
    /** A rise past MAX_STEP_UP between neighbouring probes is a wall the rope cannot cross. */
    public static boolean blocked(double previousGround,double ground){return ground-previousGround>MAX_STEP_UP+1e-6;}
    /** Along-track distance of a world point from the origin. */
    public static double along(double ox,double oz,double dx,double dz,double x,double z){return (x-ox)*dx+(z-oz)*dz;}
    /** Horizontal distance of a world point from the rope's line. */
    public static double lateral(double ox,double oz,double dx,double dz,double x,double z){return Math.abs((x-ox)*-dz+(z-oz)*dx);}
    /** Detonation front at a tick after the blast: 25 m to the end over SWEEP_TICKS. */
    public static double front(double ticksSinceBlast,double end){
        if(ticksSinceBlast<0)return CHARGE_START-1e-6;
        return CHARGE_START+(end-CHARGE_START)*Math.min(1,ticksSinceBlast/SWEEP_TICKS);
    }
    /** Linear interpolation of y over sorted a[0..n). */
    public static double interpolate(double[] a,double[] y,int n,double at){
        if(n<=0)return Double.NaN;
        if(at<=a[0])return y[0];
        for(int i=1;i<n;i++)if(at<=a[i]){double f=(at-a[i-1])/Math.max(1e-9,a[i]-a[i-1]);return y[i-1]+(y[i]-y[i-1])*f;}
        return y[n-1];
    }
    /**
     * Along-track distance of the charged rope point closest to a box, or NaN when the box is farther than HALF_WIDTH
     * from the charged rope. Sampled every metre along the charged length (no gaps wider than the corridor).
     */
    public static double nearestToBox(LineChargeLine line,double minX,double minY,double minZ,double maxX,double maxY,double maxZ){
        double end=line.end;if(end<CHARGE_START)return Double.NaN;
        double best=Double.MAX_VALUE,bestA=Double.NaN;
        for(double a=CHARGE_START;a<=end+1e-9;a=Math.min(end,a+1)){
            double x=line.ox+line.dx*a,z=line.oz+line.dz*a,y=line.ropeY(a);
            double cx=Math.max(minX,Math.min(maxX,x)),cy=Math.max(minY,Math.min(maxY,y)),cz=Math.max(minZ,Math.min(maxZ,z));
            double h=Math.hypot(cx-x,cz-z),v=cy-y;
            // Same band as entities: horizontal corridor and BELOW/ABOVE around the rope.
            if(h<=HALF_WIDTH&&v>=-BELOW&&v<=ABOVE&&h<best){best=h;bestA=a;}
            if(a>=end)break;
        }
        return bestA;
    }
}
