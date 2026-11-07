package com.yourname.radaraddon.gps;

import net.minecraft.world.level.levelgen.DensityFunction;

/** Stops unknown implementations and unreasonably large router graphs before off-thread use. */
final class GpsDensityReview implements DensityFunction.Visitor {
    String unknownClass;int visited;
    @Override public DensityFunction apply(DensityFunction f){
        String name=f==null?"":f.getClass().getName();
        if(++visited>16_384)throw new IllegalArgumentException("GPS density graph budget");
        boolean vanilla=name.startsWith("net.minecraft.world.level.levelgen.DensityFunctions")
                ||name.startsWith("net.minecraft.world.level.levelgen.synth.")
                ||name.equals("net.minecraft.world.level.levelgen.Beardifier");
        if(!vanilla&&unknownClass==null)unknownClass=name;
        return f;
    }
}
