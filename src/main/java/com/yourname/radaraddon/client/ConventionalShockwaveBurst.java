package com.yourname.radaraddon.client;

import net.minecraft.world.phys.Vec3;

/** Cosmetic parameters, not damage radii or a physical blast simulation. */
public record ConventionalShockwaveBurst(Vec3 origin, long born, double power,
        int medium, double surfaceY, float light, long seed) {
    public static final int AIR=0, GROUND=1, WATER=2;
    public double strength(){return Math.max(0,Math.min(1,(power-4)/32));}
    public double radius(){return 10+power*1.4+power*power*.022;}
    public double frontLife(){return 14+strength()*16;}
    public double surfaceDelay(){return medium==WATER&&Double.isFinite(surfaceY)?Math.max(0,surfaceY-origin.y)*.16:0;}
    public double dustLife(){return 200+strength()*60;}
    public double life(){return dustLife()+surfaceDelay();}
    public double front(double age){return radius()*(1-Math.pow(1-clamp(age/frontLife()),2.1));}
    public double dust(double age){return radius()*.72*(1-Math.exp(-3.6*clamp(age/dustLife())));}
    public static double clamp(double v){return Math.max(0,Math.min(1,v));}
    public static double smooth(double v){v=clamp(v);return v*v*(3-2*v);}
}
