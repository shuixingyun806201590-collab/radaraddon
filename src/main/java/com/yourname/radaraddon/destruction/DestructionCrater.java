package com.yourname.radaraddon.destruction;

/**
 * BLAST-4 prefab crater (user 10-28: "直接预制挖形状吧", 50 blasts at once computed within 2 s). Replaces the ray phase with one
 * energy field per domain: every cell within {@link #radius} is visited once, nearest first, and gets the energy of its parent (the
 * cell one block back towards the centre) minus what the parent takes out of a ray of the ray model: .65 per block of air,
 * max(.3,h) per block of a solid or fluid, plus SHIELD*T while that solid holds (DestructionMath.holds); a holed cell (absolute,
 * core, jet) takes nothing and an unbreakable one stops it. Cells of the other domains at the same world point add their loss, as
 * a ship hull shields the ground under it from a ray. A solid takes the ray model's flux-integrated dose 48(E-h), capped by the
 * per-ray cap (5T, x(P/18)^2) times the RAY_DENSITY*rays/(4 pi d^2) rays that still reach a cell at that distance, times the
 * noise lobe. Fit to the ray model (tools/ai/proto_destruction_methods.py, card BLAST-4): broken totals within about 5% on dirt,
 * stone and an iron room (buried -15%), the same walls shield. Pure: no level and no tick budget.
 * {@code -Dradaraddon.blastModel=rays} keeps the ray model.
 */
public final class DestructionCrater {
    /** Not final: tests switch models. */
    static boolean enabled=!"rays".equalsIgnoreCase(System.getProperty("radaraddon.blastModel","crater"));
    /** Rays per unit of solid angle the per-ray cap is counted over; fit to the ray model's crater totals (CAPK, 10-28). */
    static final double RAY_DENSITY=1.5;
    /** Largest field radius in blocks (58k cells). The ray model's break line ends well inside it for every power up to 40. */
    static final int MAX_RADIUS=24;
    /** Cells visited per step. */
    static final int SLICE=2048;
    /** Cell kinds of a field read; WAIT = the chunk is not loaded yet. */
    static final int WAIT=-1,EMPTY=0,SOLID=1,FLUID=2,WALL=3;
    private static final DestructionCraterPlan[] PLANS=new DestructionCraterPlan[MAX_RADIUS+1];

    private DestructionCrater(){}

    /** How far a blast of {@code power} breaks a toughness-{@code toughness} solid in the ray model, plus half a cell. */
    static double breakRadius(double power,double toughness){
        double h=DestructionMath.blastHardness(.5,toughness);
        return Math.max(0,(power-h-10*toughness/48)/h)+.5;
    }

    /**
     * Field radius: the profile radius and the ray reach (both extended by the cells the core and jet holed, which cost nothing),
     * and 1.5x the dirt break radius of the strongest direction, where only faint cracks are left.
     */
    static int radius(WarheadDestructionProfile p,double boredReach){
        double gain=1+Math.min(1,Math.abs(p.directional()));
        double reach=Math.min(p.radius(),DestructionSchedule.maxRayTravel(p.power(),p.directional())+boredReach);
        double br=breakRadius(p.power()*gain,1.5);
        double shape=Math.max(1.5*br+1,br+boredReach+1);
        return (int)Math.max(0,Math.ceil(Math.min(MAX_RADIUS,Math.min(reach,shape))));
    }

    static DestructionCraterPlan plan(int radius){
        int r=Math.max(0,Math.min(MAX_RADIUS,radius));
        DestructionCraterPlan plan=PLANS[r];
        if(plan==null)PLANS[r]=plan=DestructionCraterPlan.build(r);
        return plan;
    }

    /** Dose of the ray model's rays through one solid cell at energy {@code e} and offset length {@code dist}, before the noise. */
    static double dose(double e,double h,double t,double dist,int rays,double power){
        if(!(e>h))return 0;
        double v=DestructionMath.CBC_DAMAGE_PER_ENERGY*(e-h);
        if(t<=0)return v; // DestructionMath.capRay: no cap without a toughness
        double scale=Double.isFinite(power)?Math.max(1,(power/18)*(power/18)):1;
        return Math.min(v,RAY_DENSITY*rays/(4*Math.PI*Math.max(.25,dist*dist))*5*t*scale);
    }

    /**
     * Energy one block of this cell takes out of a ray arriving with {@code e}; NaN for an empty cell (air costs .65 only where no
     * domain has a cell). A holed cell costs nothing, an unbreakable one everything.
     */
    static double loss(int kind,boolean bored,double e,double h,double t){
        return switch(kind){
            case SOLID->bored?0:Math.max(.3,h)+(DestructionMath.holds(e,h,t)?DestructionMath.SHIELD*t:0);
            case FLUID->Math.max(.3,h);
            case WALL->Double.POSITIVE_INFINITY;
            default->Double.NaN;
        };
    }
}
