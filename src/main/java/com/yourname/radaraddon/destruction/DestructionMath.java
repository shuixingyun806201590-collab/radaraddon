package com.yourname.radaraddon.destruction;

/** Pure deterministic sampling/attenuation; no level or tick budget enters these functions. */
public final class DestructionMath {
    // CBC breaks at ten toughness units. 2026-10-15 calibration (user: a plain bomb must hole iron to about r=5,
    // same blast range, every weapon scaled alike): 48 per energy with toughness-driven attenuation (blastHardness)
    // gives power 18 on iron r~5 depth 4, stone r~6, dirt r~9 (scratch sim). Rebalance here, not ray counts.
    public static final double CBC_DAMAGE_PER_ENERGY=48;
    /**
     * VS 船上方块的爆炸韧性倍率（用户 10-20：整合包的装甲块 T12-19，中型航弹/导弹打 AI 船平均只碎 12-14 块，地形一炸上千块；
     * 船体要能大面积撕开）。只作用于船域格子，地形校准不变；破碎线、遮挡、衰减都用缩放后的值，模型自洽。
     * 0.2：T19 的装甲按 T3.8 结算（接近石头），power 18 约 r6 的口子。
     */
    public static final double HULL_TOUGHNESS_SCALE=.2;
    /**
     * Blast sampling uses effective hull toughness, but CBC's accumulator always reads the material's original
     * toughness again. Convert the dose back to CBC units at that boundary, otherwise a jet that paid 10T for
     * a hole leaves the actual hull intact. Kinetic/contact inputs already use CBC units; terrain is unscaled.
     */
    public static int cbcDamage(double dose,boolean hullBlast){
        if(Double.isNaN(dose)||dose<=0)return 0;
        double nativeDose=hullBlast?dose/HULL_TOUGHNESS_SCALE:dose;
        return (int)Math.min(Integer.MAX_VALUE/4,Math.floor(nativeDose));
    }
    /**
     * Per-block blast attenuation from toughness, not from CBC's ricochet hardness alone: a cannon pack can raise
     * hardness for shells and silently make blasts stop at the first block. CBC hardness still counts, capped.
     */
    public static double blastHardness(double cbcHardness,double toughness){
        double h=Double.isFinite(cbcHardness)&&cbcHardness>0?Math.min(3,cbcHardness):0;
        double t=Double.isFinite(toughness)&&toughness>0?toughness:0;
        return Math.max(h,1.5+.25*t);
    }
    /**
     * One ray carries 4*pi*d^2/rays of the sphere: far out a single ray could hole an isolated block alone, which
     * peppered decks with lone holes well past the crater. A ray gives a block at most half its break line, scaled
     * by (power/18)^2 above the plain bomb (user 2026-10-15: crater radius grows with power). With 1536 rays the
     * last radius where two rays still reach a cell is sqrt(1536*c/(10*4pi)): c=5 gives 7.8 blocks, and c
     * proportional to power^2 makes that radius proportional to power (18 -> 7.8, 30 -> 13, 40 -> 17).
     */
    public static double capRay(double dose,double toughness,double power){
        if(toughness<=0)return dose;
        double scale=Double.isFinite(power)?Math.max(1,(power/18)*(power/18)):1;
        return Math.min(dose,5*toughness*scale);
    }
    /**
     * Destruction share of this server tick: what is left of 45 ms after the tick so far, between 2 and 15 ms
     * (user 2026-10-15: no spikes past the tick). {@code elapsedThisTickNanos < 0} = tick start unknown: 4 ms.
     */
    public static long budgetNanos(long elapsedThisTickNanos){
        if(elapsedThisTickNanos<0)return 4_000_000L;
        return Math.max(2_000_000L,Math.min(15_000_000L,45_000_000L-elapsedThisTickNanos));
    }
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
        return Math.max(0,energy-distance*.65-Math.max(.3,hardness)*Math.max(0,thickness));
    }
    public static double deposition(double energy,double hardness,double distance,double thickness,int rays){
        if(energy<=hardness)return 0;
        // Integrated angular flux; doubling identical samples leaves the sum unchanged.
        return CBC_DAMAGE_PER_ENERGY*(energy-hardness)*Math.max(0,thickness)*4*Math.PI*Math.max(.25,distance*distance)/rays;
    }
    /** Extra energy an intact armour block takes out of a ray, per block of path, per toughness unit. */
    public static final double SHIELD=.5;
    /**
     * A block this ray could not break even if every ray through it were as strong (20(E-h) under CBC's 10T
     * line) holds the blast behind it: an unbroken deck shields the hold, a broken one lets the blast in.
     */
    public static boolean holds(double energy,double hardness,double toughness){
        return toughness>0&&CBC_DAMAGE_PER_ENERGY*Math.max(0,energy-hardness)<10*toughness;
    }
    /** Jet cost of one cell: its toughness over the path length, never less than a third of a block. */
    public static double jetCost(double toughness,double length){
        return Math.max(1,toughness)*Math.max(.33,length);
    }
    /**
     * Extra dose for a direct-hit core cell at distance d (user 2026-10-16: "not certain to break, just very high").
     * 20p at the impact falling to 10p at the core edge: a p6 missile breaks toughness <=12 at the centre (iron 9,
     * plate 6) and <=6 at the edge; p18 breaks <=36 / <=18. Harder armour can survive.
     */
    public static double coreDose(double power,double distance,double radius){
        if(!Double.isFinite(power)||power<=0||radius<=0||distance>radius)return 0;
        double f=distance/radius;
        return 20*power*(1-.5*f*f);
    }
    /**
     * Core dose for one cell given the armour in front of it (10T x path, see DestructionJob.armourInFront):
     * the exposed face (nothing in front) always reaches its break line - the hit leaves a pit even in very tough
     * armour (bedrock-like blocks aside, never sampled here); deeper cells get coreDose minus that armour, so a thick
     * or tough stack stops the core after a few layers (p6: one iron layer, p18: about four).
     */
    public static double coreLayerDose(double power,double distance,double radius,double front,double toughness){
        double dose=coreDose(power,distance,radius);
        if(dose<=0)return 0;
        if(!(front>0))return Math.max(dose,10*Math.max(0,toughness)+1);
        return Math.max(0,dose-front);
    }
    /**
     * Direct-hit core radius (user 2026-10-16: what the warhead hits directly takes a very high dose).
     * 1.5+0.2p clamped 2..6: light rack missile p=6 -> 2.7, AGM p=12 -> 3.9, plain bomb p=18 -> 5.1, p>=22.5 -> 6.
     */
    public static double coreRadius(double power){
        if(!Double.isFinite(power)||power<=0)return 0;
        return Math.max(2,Math.min(6,1.5+.2*power));
    }
    /**
     * Absolute destruction radius (user 2026-10-25: PvP hulls must hole). Inside it every solid cell except
     * unbreakables (destroy speed < 0, bedrock-like) and fluids is destroyed, whatever its hardness, blast resistance
     * or CBC toughness; the rays and core keep the outer ring. 0.22p is 80% of the calibrated iron crater (p18 ~ r5);
     * the 5.5 cap keeps it under {@link #coreRadius} (1.5+0.2p) for every power up to 40.
     * p4 -> 1.0, p10 -> 2.2, p12 -> 2.6, p18 -> 4.0, p22 -> 4.8, p>=25 -> 5.5.
     */
    public static double absoluteRadius(double power){
        if(!Double.isFinite(power)||power<=0)return 0;
        return Math.max(ABSOLUTE_MIN,Math.min(ABSOLUTE_MAX,ABSOLUTE_PER_POWER*power));
    }
    public static final double ABSOLUTE_PER_POWER=.22,ABSOLUTE_MIN=1,ABSOLUTE_MAX=5.5;
    /** Per-event cap over all domains (a 5.5 sphere is ~700 cells; several ships overlap at most a few of those). */
    public static final int ABSOLUTE_MAX_CELLS=2048;
    /** Integer cell offsets whose centres can lie within r of a point inside the origin cell, nearest first. */
    public static java.util.List<int[]> coreOffsets(double r){
        int n=(int)Math.ceil(r)+1;java.util.List<int[]> out=new java.util.ArrayList<>();
        for(int x=-n;x<=n;x++)for(int y=-n;y<=n;y++)for(int z=-n;z<=n;z++)
            if((Math.abs(x)-1)*(Math.abs(x)-1)*(x!=0?1:0)+(Math.abs(y)-1)*(Math.abs(y)-1)*(y!=0?1:0)+(Math.abs(z)-1)*(Math.abs(z)-1)*(z!=0?1:0)<=r*r)out.add(new int[]{x,y,z});
        out.sort(java.util.Comparator.comparingInt(o->o[0]*o[0]+o[1]*o[1]+o[2]*o[2]));
        return out;
    }
    /** Commit floor: a blast dose under half a CBC crack stage is invisible and not worth a block update. */
    public static boolean worthCommit(double dose,double toughness,boolean kinetic){
        return dose>=1&&(kinetic||toughness<=0||dose>=toughness*.5);
    }
    public static double nextBoundary(double origin,double direction,int cell){
        if(Math.abs(direction)<1e-14)return Double.POSITIVE_INFINITY;
        return ((direction>0?cell+1.0:cell)-origin)/direction;
    }
}
