package com.yourname.radaraddon.destruction;

/** Gameplay units, not TNT kilograms. Samples change precision, never total angular energy. */
public record WarheadDestructionProfile(double power, double radius, int rays, double directional) {
    public WarheadDestructionProfile {
        if(!Double.isFinite(power)||power<=0||power>40||!Double.isFinite(radius)||radius<=0||radius>48
            ||rays<2||rays>8192||(rays&1)!=0||!Double.isFinite(directional)||Math.abs(directional)>1)
            throw new IllegalArgumentException("Invalid destruction profile");
    }
    public static WarheadDestructionProfile he(double power) {
        if(!Double.isFinite(power)||power<=0)throw new IllegalArgumentException("Invalid blast power");
        double p=Math.min(40,power);
        double radius=Math.min(48,p*1.6);
        return new WarheadDestructionProfile(p,radius,DestructionSchedule.raysForRadius(radius),0);
    }
    public WarheadDestructionProfile directed(){return new WarheadDestructionProfile(power,radius,rays,.8);}
}
