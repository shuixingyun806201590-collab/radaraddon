package com.yourname.radaraddon.munitions.heavy;

import com.yourname.radaraddon.munition.BombBallistics;

/**
 * Stylized, unpowered Minecraft glide. Units: blocks/tick; these are gameplay settings, not weapon specifications.
 * Move with the incoming velocity, then call step, exactly as AbstractArrow/BombAero do. Gravity alone can add speed;
 * a steering rotation preserves speed, drag/cap can only remove it. No engine or minimum-speed clamp.
 */
public final class UmpkGlideMath {
    public static final double GLIDE_RATIO = 7.5;
    public static final double CRUISE_MPS = 80.0, MAX_MPS = 95.0;
    public static final double MAX_TURN_G = 3.0;
    /** Wings gain useful control well below cruise; using cruise here consumed almost all of a low release's height. */
    public static final double CONTROL_MPS = 30.0;
    public static final double TERMINAL_RATIO = 2.5;
    private static final double CRUISE = CRUISE_MPS / 20.0;
    private static final double CONTROL = CONTROL_MPS / 20.0;
    private static final double G = BombBallistics.G;
    private UmpkGlideMath() {}

    public static double speed(double[] v) { return Math.sqrt(v[0]*v[0] + v[1]*v[1] + v[2]*v[2]); }

    /** Fin authority vanishes at zero airspeed; lateral acceleration, not fixed degrees per tick. */
    public static double maxTurn(double speed) {
        if (speed < 1e-9) return 0;
        double lift = MAX_TURN_G * G * Math.min(1.0, speed*speed/(CONTROL*CONTROL));
        return lift / speed;
    }

    /** In-place, speed-preserving rotation toward a direction, bounded by maxTurn. */
    public static void turn(double[] v, double wx, double wy, double wz) {
        double s = speed(v), w = Math.sqrt(wx*wx + wy*wy + wz*wz);
        if (s < 1e-9 || w < 1e-9) return;
        double ax=v[0]/s, ay=v[1]/s, az=v[2]/s;
        wx/=w; wy/=w; wz/=w;
        double dot=Math.max(-1, Math.min(1, ax*wx+ay*wy+az*wz));
        double angle=Math.acos(dot), limit=maxTurn(s);
        if (angle <= limit) { v[0]=wx*s; v[1]=wy*s; v[2]=wz*s; return; }
        double px=wx-ax*dot, py=wy-ay*dot, pz=wz-az*dot, pn=Math.sqrt(px*px+py*py+pz*pz);
        if (pn < 1e-9) return; // no invented turn plane for an exactly backwards cue
        double c=Math.cos(limit), sn=Math.sin(limit)/pn;
        v[0]=(ax*c+px*sn)*s; v[1]=(ay*c+py*sn)*s; v[2]=(az*c+pz*sn)*s;
    }

    /**
     * dx/dy/dz point from the CURRENT (already advanced) position to the fixed GPS point.
     * No target: use the saved release heading, never an implicit (0,0,0) goal.
     */
    public static void step(double[] v, boolean target, double dx, double dy, double dz, double headingX, double headingZ) {
        double horiz = Math.hypot(dx,dz), currentHoriz = Math.hypot(v[0],v[2]);
        boolean finite = Double.isFinite(dx) && Double.isFinite(dy) && Double.isFinite(dz);
        // Do not chase a point already passed or far behind the release trajectory.
        boolean forward = currentHoriz < 1e-8 || horiz < 1e-8 || (dx*v[0]+dz*v[2]) >= -.25*horiz*currentHoriz;
        double wx=headingX, wz=headingZ, wy=-Math.hypot(wx,wz)/GLIDE_RATIO;
        if (target && finite && forward) {
            wx=dx; wz=dz; wy=-horiz/GLIDE_RATIO;
            if (dy < 0 && horiz <= Math.max(40, -dy*TERMINAL_RATIO)) wy=dy;
        }
        v[1] -= G;
        turn(v, wx, wy, wz);
        double s=speed(v);
        if (s < 1e-12) return;
        // A game-scale wing drag curve gives ~80 m/s at the configured descent ratio, independent of map altitude.
        double loss=G/GLIDE_RATIO * s*s/(CRUISE*CRUISE);
        double next=Math.min(MAX_MPS/20.0, Math.max(0, s-loss));
        double factor=next/s;
        v[0]*=factor; v[1]*=factor; v[2]*=factor;
    }
}
