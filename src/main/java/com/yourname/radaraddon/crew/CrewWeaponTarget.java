package com.yourname.radaraddon.crew;

import net.minecraft.world.phys.Vec3;

/** Confirmed coordinate programming capability of the selected physical weapon, never a radar lock. */
public record CrewWeaponTarget(boolean supported,Vec3 point,boolean locked) {
    public CrewWeaponTarget(boolean supported,Vec3 point) { this(supported,point,false); }
    public static final CrewWeaponTarget NONE=new CrewWeaponTarget(false,null);
    public static boolean valid(Vec3 p) { return p!=null && Double.isFinite(p.lengthSqr()) && Math.abs(p.x)<=30_000_000 && Math.abs(p.y)<=30_000_000 && Math.abs(p.z)<=30_000_000; }
}
