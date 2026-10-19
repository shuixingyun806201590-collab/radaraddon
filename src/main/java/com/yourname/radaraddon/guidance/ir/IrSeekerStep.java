package com.yourname.radaraddon.guidance.ir;

import net.minecraft.world.phys.Vec3;

/** 一次导引头评估的结果。 */
public final class IrSeekerStep {
    public static final int SEARCH=0,TRACK=1,MEMORY=2,LOST=3;
    public final int outcome;public final Vec3 aimDir,aimVel;public final double range;public final IrHeatSource primary;
    public IrSeekerStep(int outcome,Vec3 aimDir,double range,Vec3 aimVel,IrHeatSource primary){this.outcome=outcome;this.aimDir=aimDir;this.range=range;this.aimVel=aimVel==null?Vec3.ZERO:aimVel;this.primary=primary;}
}
