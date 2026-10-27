package com.yourname.radaraddon.destruction;

/** Pure deterministic sampling/attenuation; no level or tick budget enters these functions. */
public final class DestructionMath {
    // Initial game calibration: CBC breaks at ten toughness units. Rebalance only this scale/profiles, not ray counts.
    public static final double CBC_DAMAGE_PER_ENERGY=20;
    // Cheapest attenuation per unit of ray length: solids charge max(.3,hardness), gaps .65.
    static final double MIN_ATTENUATION=.3;
    private DestructionMath(){}
    public static long mix(long x){x=(x^(x>>>30))*0xbf58476d1ce4e5b9L;x=(x^(x>>>27))*0x94d049bb133111ebL;return x^(x>>>31);}
    public static double unit(long x){return (mix(x)>>>11)*0x1.0p-53;}
    public static void direction(int index,int count,long seed,double[] out){
        // Antipodal strata: no first/last hemisphere preference, including partial scheduling.
        int half=count/2,i=index/2;double y=1-2*(i+.5)/half;
        double a=i*2.399963229728653+unit(seed)*Math.PI*2;
        double r=Math.sqrt(Math.max(0,1-y*y)),s=(index&1)==0?1:-1;
        double x=Math.cos(a)*r,z=Math.sin(a)*r;
        double tilt=unit(seed+1)*Math.PI*2,c=Math.cos(tilt),t=Math.sin(tilt);
        out[0]=s*x;out[1]=s*(y*c-z*t);out[2]=s*(y*t+z*c);
    }
    public static double noise(double x,double y,double z,long seed){
        // Smooth directional lobe: does not depend on iteration order or random calls.
        return 1+.13*Math.sin(x*.37+unit(seed)*6.28)*Math.sin(y*.31+unit(seed+2)*6.28)*Math.sin(z*.29+unit(seed+3)*6.28);
    }
    public static double remaining(double energy,double distance,double hardness,double thickness){
        return Math.max(0,energy-distance*.65-Math.max(MIN_ATTENUATION,hardness)*Math.max(0,thickness));
    }
    /** Every unit of ray length up to a hit entry e costs at least MIN_ATTENUATION, so energy there is
     * at most initial-MIN_ATTENUATION*e and nothing at or past this distance deposits. Small fp margin. */
    public static double reach(double initialEnergy){
        return initialEnergy<=0?0:initialEnergy/MIN_ATTENUATION+1e-3;
    }
    public static double deposition(double energy,double hardness,double distance,double thickness,int rays){
        if(energy<=hardness)return 0;
        // Integrated angular flux; doubling identical samples leaves the sum unchanged.
        return CBC_DAMAGE_PER_ENERGY*(energy-hardness)*Math.max(0,thickness)*4*Math.PI*Math.max(.25,distance*distance)/rays;
    }
    public static double nextBoundary(double origin,double direction,int cell){
        if(Math.abs(direction)<1e-14)return Double.POSITIVE_INFINITY;
        return ((direction>0?cell+1.0:cell)-origin)/direction;
    }
}
