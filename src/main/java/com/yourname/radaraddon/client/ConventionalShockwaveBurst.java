package com.yourname.radaraddon.client;

import net.minecraft.world.phys.Vec3;

/** Cosmetic parameters, not damage radii or a physical blast simulation. */
public record ConventionalShockwaveBurst(Vec3 origin, long born, double power,
        int medium, double surfaceY, float light, long seed) {
    public static final int AIR=0, GROUND=1, WATER=2;
    public double strength(){return Math.max(0,Math.min(1,(power-4)/32));}
    public double radius(){return 4+power*.65;}
    public double frontLife(){return 8+strength()*8;}
    public double surfaceDelay(){return medium==WATER&&Double.isFinite(surfaceY)?Math.max(0,surfaceY-origin.y)*.16:0;}
    public double dustLife(){return 32+strength()*30;}
    public double life(){return medium==AIR||!Double.isFinite(surfaceY)?frontLife()+6:dustLife()+surfaceDelay();}
    public double front(double age){return radius()*(1-Math.pow(1-clamp(age/frontLife()),2.1));}
    public double dust(double age){return radius()*.88*(1-Math.exp(-3.2*clamp(age/dustLife())));}
    public static double clamp(double v){return Math.max(0,Math.min(1,v));}
    public static double smooth(double v){v=clamp(v);return v*v*(3-2*v);}
}
