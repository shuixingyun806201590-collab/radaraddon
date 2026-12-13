package com.yourname.radaraddon.linecharge;

import java.util.LinkedHashSet;
import java.util.UUID;

/**
 * One fired line charge: the server's single persistent record (never 200 entities). Pure data, no Minecraft types;
 * LineChargeLineNbt stores it, LineChargeRun advances it.
 */
public final class LineChargeLine {
    public static final int DEPLOYING=0,READY=1,DETONATING=2,SETTLING=3,DONE=4,ABORTED=5;
    public static final int CUT_NONE=0,CUT_OBSTACLE=1,CUT_UNKNOWN=2;
    /** Dedupe sets keep at most this many ids (a 200 m corridor never holds more targets than this). */
    public static final int MAX_HITS=4096;

    public UUID id;
    public String dimension="";
    public long fireTick;
    /** World origin (launcher centre, rope exit height) and unit horizontal direction. */
    public double ox,oy,oz,dx,dz;
    /** Ship the charge was fired from (never hit by its own charge); 0 = ground. */
    public long launchShip;
    /**
     * UR77-3: the rocket's launch climb (tan of its world elevation: the bay's axis, tilted with its ship) and the length it can
     * lay (ballistic range, at most RANGE). Saves from before UR77-3 load with NOMINAL_CLIMB and RANGE.
     */
    public double climb=LineChargeGeometry.NOMINAL_CLIMB,range=LineChargeGeometry.RANGE;
    /** UR77-3: the ship-launched rope has dropped off its bay (the ship moved away); its first point lies on the ground. */
    public boolean detached;
    public UUID owner;
    /** Root cell of the launcher that fired it (BlockPos.asLong, shipyard cell on a ship); Long.MIN_VALUE unknown. */
    public long launcher=Long.MIN_VALUE;
    /** Optional exact moving launcher identity; server entity numbers are deliberately not persisted. */
    public UUID launcherEntity;
    public long launcherLocal=Long.MIN_VALUE;
    /** When the rope started fading out (launcher broken, or the linger after the blast ran out); 0 = not fading. */
    public long fadeTick;
    public int state=DEPLOYING;
    public int cut=CUT_NONE;
    /** Verified laid length; final length once deploying ends. */
    public double probedTo,end;
    /** The path is fully verified (to 200 m) or cut; end is final. */
    public boolean probed;
    /** Last probe's ground, carried between probes for the step-up test. */
    public double lastGround;
    /** Pending probe window folded into the next control point. */
    public int windowCount;
    public double windowA,windowTop,windowLow;
    /** Control points: along-track a, rope height (drapes over obstacles), ground contact height (window minimum). */
    public final double[] pa=new double[LineChargeGeometry.MAX_POINTS],py=new double[LineChargeGeometry.MAX_POINTS],pg=new double[LineChargeGeometry.MAX_POINTS];
    public int points;
    public long waitSince;
    public long readyTick,detonateTick,doneTick;
    public long seed;
    public UUID eventId;
    /** Detonation progress: ships and ghost mines once, entity buckets, then corridor columns. */
    public boolean shipsDone,ghostsDone;
    public int bucketCursor;
    public long columnCursor;
    public int skippedColumns;
    public final LinkedHashSet<UUID> hitEntities=new LinkedHashSet<>();
    public final LinkedHashSet<Long> hitShips=new LinkedHashSet<>();
    /** Transient: a client snapshot is due. */
    public transient boolean dirty=true;

    public static LineChargeLine create(UUID id,String dimension,long now,double ox,double oy,double oz,double dx,double dz,double groundY){
        LineChargeLine l=new LineChargeLine();
        double len=Math.hypot(dx,dz);
        if(!(len>1e-6))throw new IllegalArgumentException("line charge needs a horizontal direction");
        l.id=id;l.dimension=dimension;l.fireTick=now;l.ox=ox;l.oy=oy;l.oz=oz;l.dx=dx/len;l.dz=dz/len;
        l.lastGround=groundY;l.probedTo=0;l.end=LineChargeGeometry.RANGE;
        l.seed=id.getMostSignificantBits()^Long.rotateLeft(id.getLeastSignificantBits(),17)^now;
        l.eventId=UUID.nameUUIDFromBytes((id+":line-charge-blast").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        l.addPoint(0,oy,groundY);
        return l;
    }
    void addPoint(double a,double y,double g){
        if(points>=LineChargeGeometry.MAX_POINTS)return;
        pa[points]=a;py[points]=y;pg[points]=g;points++;dirty=true;
    }
    /** Fold one verified probe into the pending window; every PROBES_PER_POINT probes become one control point. */
    void probe(double a,double ground){
        if(windowCount==0){windowTop=ground;windowLow=ground;}
        else{windowTop=Math.max(windowTop,ground);windowLow=Math.min(windowLow,ground);}
        windowA=a;windowCount++;probedTo=a;lastGround=ground;
        if(windowCount>=LineChargeGeometry.PROBES_PER_POINT)flush();
    }
    void flush(){
        if(windowCount==0)return;
        addPoint(windowA,windowTop,windowLow);windowCount=0;
    }
    public double ropeY(double a){return LineChargeGeometry.interpolate(pa,py,points,a);}
    public double groundY(double a){return LineChargeGeometry.interpolate(pa,pg,points,a);}
    public double x(double a){return ox+dx*a;}
    public double z(double a){return oz+dz*a;}
    public boolean truncated(){return cut!=CUT_NONE;}
    public double chargedLength(){return Math.max(0,end-LineChargeGeometry.CHARGE_START);}
    public int buckets(){return (int)Math.ceil(chargedLength()/LineChargeGeometry.BUCKET);}
    public boolean rememberEntity(UUID id){
        if(hitEntities.contains(id))return false;
        if(hitEntities.size()>=MAX_HITS)hitEntities.remove(hitEntities.iterator().next());
        hitEntities.add(id);return true;
    }
    public boolean rememberShip(long id){
        if(hitShips.contains(id))return false;
        if(hitShips.size()>=MAX_HITS)hitShips.remove(hitShips.iterator().next());
        hitShips.add(id);return true;
    }
    /** Horizontal box of the whole laid rope, corridor margin included: {minX,minZ,maxX,maxZ}. */
    public double[] bounds(){
        double e=Math.max(end,1),m=LineChargeGeometry.HALF_WIDTH+1;
        double x1=ox,z1=oz,x2=x(e),z2=z(e);
        return new double[]{Math.min(x1,x2)-m,Math.min(z1,z2)-m,Math.max(x1,x2)+m,Math.max(z1,z2)+m};
    }
}
