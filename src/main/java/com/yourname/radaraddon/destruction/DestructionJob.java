package com.yourname.radaraddon.destruction;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.*;
import net.minecraft.core.registries.Registries;

/** One event, with a resumable ray cursor followed by a resumable CBC commit cursor. */
public final class DestructionJob {
    DestructionRequest request;
    DamageCellRef deferredCookoff;
    final List<DestructionDomain> domains = new ArrayList<>();
    final List<Long> pendingShips = new ArrayList<>();
    final Map<DamageCellRef,DestructionCell> cells = new LinkedHashMap<>();
    // Empty geometry dominates distant/air blasts: one bit per voxel, not one object/NBT tag.
    final Map<DamageCellRef,BitSet> airSections = new HashMap<>();
    final List<DestructionRayHit> hits = new ArrayList<>();
    List<DestructionCell> commits;
    int ray,domain,commit;
    double t = -1, end;
    boolean eventsFiltered,secondaryPending;
    // Block settlement can finish many ticks after the dedicated impact packet.
    boolean customFeedback;
    /**
     * Shaped-charge / SAP jet still to trace: one line along the impact direction before the blast rays. It holes
     * the cells it can afford (toughness x path) and the blast then passes through that hole into the target.
     */
    boolean jetPending;
    /**
     * Direct-hit core still to settle (user 2026-10-16): inside {@link DestructionMath#coreRadius} of the impact the
     * exposed face always gets a pit; each deeper cell takes {@link DestructionMath#coreDose} minus the armour in
     * front of it along the shot line (10T x path per cell), so thick stacks resist. Cells that reach their break
     * line are holed and the blast passes through. Weapon impacts only (a source).
     */
    boolean corePending;
    int coreIndex;
    /**
     * Absolute zone (user 2026-10-25), settled before the core: every solid, breakable, non-fluid cell whose centre
     * is within {@code absoluteRadius} (world distance) of the blast in any domain is marked absolute and bored. Only
     * cells in chunks already loaded are looked at; no lease is asked. 0 = none (cook-offs, contacts, refused blasts).
     */
    double absoluteRadius;
    boolean absolutePending;
    int absoluteIndex,absoluteCells;
    private java.util.List<int[]> absoluteOffsets;
    /**
     * OP-01 backface effect (after core and through-phase, before rays): walk the incident axis through the stack;
     * if it stops in the stack, BFS the air behind it within R, dose low-toughness cells once (bfSoft), then the
     * service applies the entity part and broadcasts the effect (bfFire). bfAir is this run's visited set only.
     */
    boolean bfPending,bfFound,bfDone;
    long bfShip;
    Vec3 bfCenter;
    double bfR,bfK,bfRem;
    /** Why a candidate (sourced, power >= 13) did not trigger, for the trace line; "" = not a candidate or triggered. */
    String bfWhy="";
    final Map<DamageCellRef,BitSet> bfSoft=new HashMap<>();
    /** Transient: set when the BFS completes in this run; the service consumes it the same tick. */
    boolean bfFire;
    private ArrayDeque<BlockPos> bfQueue;
    private Set<Long> bfAir;
    private int bfVisits;
    private java.util.List<int[]> coreOffsets;
    /** Jet length cap in blocks; the toughness budget normally runs out first. */
    static final double JET_RANGE=16;
    /** Centre-to-far-corner of a unit cell, rounded up. */
    static final double BORED_CELL_REACH=.87;
    /**
     * Transient: farthest point (from the blast centre) of a cell the core or jet holed. A ray crosses a holed cell
     * at no energy cost, so the C4 travel cut (DestructionSchedule.maxRayTravel) is extended by this much.
     */
    double boredReach;
    // Single-cell heat/kinetic job; later contacts on the same cell add dose here instead of queueing.
    boolean contact,missileSource;
    // Exact per-burst receipts survive deferred block commits and reload, even after the round despawns.
    private Set<Long> missileHits;
    boolean recordMissileHit(long id) {
        if (missileHits == null) missileHits = new HashSet<>();
        return missileHits.add(id);
    }
    boolean airframeSettled(long id) {
        return missileHits != null && missileHits.contains(id);
    }
    // Physical weapon hits only. Negative excludes environmental heat and cook-off jobs.
    long weaponShip=-1;
    int weaponIff;
    String weaponType="";
    // Ships confirmed deleted during this event; their cells read as empty/stale. Rechecked after reload.
    final Set<Long> goneShips=new HashSet<>();
    final Map<Long,AirframeLoss> hullLoss=new HashMap<>();
    final Map<Long,Integer> appliedBlocks=new HashMap<>();
    long createdTick, waits, notBeforeTick;
    /**
     * BLAST-3 scheduling, all transient. seq: arrival order (the queue keeps it, nothing rotates to the tail). gridKeys: the hold-index
     * cells it is listed in. gone: left the queue. running: holds an active slot. benched: the tick its step last waited. background:
     * came out of the save; it runs only while no job of this session can, unless one of this session waits on it (urgent: it then
     * takes one of their slots). parked*: the terrain chunk its last step waited on; it is
     * not stepped again until that chunk is loaded (a step would only renew the lease and wait). leased: chunks it holds EVENT leases
     * on (dimension -> ChunkPos longs), all renewed every LEASE_RENEW_TICKS until it finishes.
     */
    long seq;
    long[] gridKeys;
    boolean gone,running,background,urgent;
    long benched=Long.MIN_VALUE;
    /** BLAST-3, this tick only (stamped): jobs of this session found held by this one, woken when it leaves the queue; promote() done. */
    List<DestructionJob> waiters;
    long waitTick=Long.MIN_VALUE,promoted=Long.MIN_VALUE;
    String parkedDim;
    long parkedChunk,leaseRenew;
    final Map<String,Set<Long>> leased=new HashMap<>();
    /** Item drops spawned by this blast; transient, a reload only allows a few more. */
    int drops;
    /** Blast trace only (DestructionTrace); transient. */
    int filtered, broken, shipBroken;
    final Set<Long> droppedShips=new HashSet<>();
    private final double[] directionBuffer = new double[3];
    private Vec3 worldDirection,localDirection;
    // Integer DDA cursor. Never re-derive the cell from origin+dir*t: at VS shipyard
    // coordinates (~2.8e7) that rounding stalls on a face. Transient; a reload restarts the ray.
    private int cellX,cellY,cellZ,cellSteps,cellLimit;
    /**
     * BLAST-5 blast-ray cursor, transient: the open ray walks every domain at once (one DDA per domain, cells taken in entry order,
     * ties to the lower domain: the stable sort of the hits it replaces), so its energy is known as it goes and it stops where the
     * energy does. Its doses wait in rayCells/rayDose until it ends: a checkpoint or reload mid-ray never holds half a ray.
     */
    private boolean rayOpen;
    private double rayEnergy,rayPrevious;
    private int[] rx,ry,rz,rSteps,rLimit;
    private double[] rt,rEnd;
    private Vec3[] rDir;
    private boolean[] rLive;
    private final List<DestructionCell> rayCells=new ArrayList<>();
    private double[] rayDose=new double[32];
    /** Voxels of the blast rays per step: one step was one voxel, and the scheduler's own work per step cost as much as the voxel. */
    static final int RAY_CELLS=256;
    /** Sampled cells of the absolute zone, or core cells, per step (one before BLAST-5; same cells, same order). */
    static final int PHASE_CELLS=64;
    /**
     * BLAST-6 edge pass after the last commit (settle), transient: the cells it broke by dimension, and the table cursor. A reload
     * runs the pass again from the start (a second notice to a neighbour changes nothing).
     */
    private Map<String,Set<Long>> brokenAt;
    private int settleIndex;
    private boolean settled;
    /**
     * BLAST-6 wedge watchdog, transient. stallSince: the tick the current run of waiting steps began (Long.MIN_VALUE: its last step
     * made progress). waitReason: what the last wait was on (WAIT_*). expired: the stall timeout ran out or an OP kicked it; from then
     * on a cell it cannot reach is skipped (counted in skipped) instead of waited on, so it finishes and releases its leases and F1 hold.
     */
    long stallSince=Long.MIN_VALUE;
    String waitReason;
    boolean expired;
    int skipped;
    static final String WAIT_TERRAIN="terrain-chunk",WAIT_LEASE="terrain-lease",WAIT_SHIP="ship-chunk",WAIT_TRANSFORM="ship-transform",
        WAIT_SHIPS="ship-domain",WAIT_COOKOFF="cookoff-ship",WAIT_DIMENSION="dimension";

    /**
     * TR-6 H R1 (track plates): where the jet line (request direction from this cell's domain origin) enters the cell, in that domain's
     * coordinates (shipyard for a ship); null when there is no jet line or it misses the cell (absolute-zone cells): the track then
     * takes the hit at the cell centre as before.
     */
    Vec3 jetEntry(DestructionCell cell){
        Vec3 wd=request.direction();
        if(wd==null||wd.lengthSqr()<1e-12)return null;
        BlockPos pos=cell.ref.pos();
        for(var frame:domains){
            if(frame.shipId!=cell.ref.shipId()||!frame.dimension.equals(cell.ref.dimension()))continue;
            Vec3 o=frame.origin,d=frame.vector(wd.normalize());
            double[] lo={pos.getX(),pos.getY(),pos.getZ()},od={o.x,o.y,o.z},dd={d.x,d.y,d.z};
            double t0=Double.NEGATIVE_INFINITY,t1=Double.POSITIVE_INFINITY;
            for(int a=0;a<3;a++){
                if(Math.abs(dd[a])<1e-12){if(od[a]<lo[a]||od[a]>lo[a]+1)return null;continue;}
                double ta=(lo[a]-od[a])/dd[a],tb=(lo[a]+1-od[a])/dd[a];
                t0=Math.max(t0,Math.min(ta,tb));t1=Math.min(t1,Math.max(ta,tb));
            }
            if(t1<Math.max(t0,0))return null;
            return o.add(d.scale(Math.max(t0,0)));
        }
        return null;
    }

    DestructionJob(DestructionRequest request,long tick){
        this.request=request;createdTick=tick;
        jetPending=request.profile().penetration()>0&&request.direction()!=null&&request.direction().lengthSqr()>1e-12;
        corePending=request.source()!=null&&DestructionMath.coreRadius(request.profile().power())>0;
        boolean candidate=request.source()!=null&&request.profile().power()>=BackfaceMath.MIN_POWER;
        // FX-02: the backface follows the projectile's real travel (incident), never the cone/jet direction.
        bfPending=candidate&&request.incident()!=null&&request.incident().lengthSqr()>1e-12;
        if(candidate&&!bfPending)bfWhy="noincident";
    }

    /**
     * EW-08 F1: overlapping blasts run in arrival order, whatever the queue order (a waiting job is moved to the
     * tail, so "ahead in the queue" is not "earlier"). A contact or started job is never held. Otherwise it waits
     * for every overlapping non-contact job that has started, was created in an earlier tick, or was created in
     * the same tick and sits ahead of it in the queue. Future cook-off pulses do not reserve the blast area.
     */
    static boolean heldBack(Collection<DestructionJob> queue,DestructionJob job,long now){
        if(job.contact||job.started())return false;
        double ar=job.request.profile().radius();Vec3 a=job.request.center();
        boolean ahead=true;
        for(DestructionJob x:queue){
            if(x==job){ahead=false;continue;}
            if(x.contact||x.notBeforeTick>now)continue;
            double br=x.request.profile().radius();Vec3 b=x.request.center();
            if(!DestructionSchedule.boxesOverlap(a.x,a.y,a.z,ar,b.x,b.y,b.z,br))continue;
            if(x.started()||x.createdTick<job.createdTick||x.createdTick==job.createdTick&&ahead)return true;
        }
        return false;
    }

    /**
     * BLAST-3: the rule of {@link #heldBack} for one queued holder x; DestructionHoldIndex finds the candidates. "Ahead in the queue"
     * is the earlier arrival: the queue keeps arrival order.
     */
    static boolean holds(DestructionJob x,DestructionJob job,long now){
        if(x==job||x.gone||x.contact||x.notBeforeTick>now)return false;
        double ar=job.request.profile().radius(),br=x.request.profile().radius();Vec3 a=job.request.center(),b=x.request.center();
        if(!DestructionSchedule.boxesOverlap(a.x,a.y,a.z,ar,b.x,b.y,b.z,br))return false;
        return x.started()||x.createdTick<job.createdTick||x.createdTick==job.createdTick&&x.seq<job.seq;
    }

    /** BLAST-6: status label. */
    String kind(){return contact?"contact":deferredCookoff!=null?"cookoff":background?"saved":"blast";}
    /** BLAST-6: status label: the phase and its cursor. */
    String phase(){
        if(deferredCookoff!=null)return "cookoff";
        if(!pendingShips.isEmpty())return "ships";
        if(ray<request.profile().rays())return "rays "+ray+"/"+request.profile().rays();
        if(commits==null||!eventsFiltered)return "filter";
        if(commit<commits.size())return "commit "+commit+"/"+commits.size();
        return "settle";
    }

    /** BLAST-3: waiting on terrain chunk {@code chunk} of {@code dim}; the scheduler leaves it alone until that chunk is loaded. */
    void park(String dim,long chunk){parkedDim=dim;parkedChunk=chunk;}
    void unpark(){parkedDim=null;}
    boolean parked(){return parkedDim!=null;}
    void waiter(DestructionJob job,long now){if(waitTick!=now){waitTick=now;waiters=new ArrayList<>(4);}waiters.add(job);}
    /** True when this is the job's first leased chunk. */
    boolean lease(String dim,long chunk){boolean first=leased.isEmpty();leased.computeIfAbsent(dim,k->new HashSet<>()).add(chunk);return first;}

    /** EW-08 F5: the open cell of a single-cell contact job (the pendingContacts key), else null. */
    DamageCellRef contactKey(){return contact&&cells.size()==1?cells.keySet().iterator().next():null;}

    /**
     * EW-08 F4: blasts waiting in the queue. Contact jobs (one per burning or struck cell) are not a backlog, nor (BLAST-3) jobs parked
     * on an unloaded chunk or left from the save: they never run ahead of a new blast, and 2000 of them (latest.log 10-27) cut every
     * new blast to the 128-ray floor.
     */
    static int blastBacklog(Collection<DestructionJob> queue){
        int n=0;for(var x:queue)if(!x.contact&&!x.parked()&&!x.background)n++;return n;
    }

    /**
     * Has looked at the world: a ray cursor or commit table (DestructionSchedule.started), or any sampled cell. The
     * last covers the core and backface phases, which sample before the first ray (they postdate C4).
     */
    boolean started(){return DestructionSchedule.started(ray,t,commits!=null)||!cells.isEmpty()||!airSections.isEmpty();}

    /** Weapon blasts only; set by the service at submit, never for cook-offs or contacts. */
    void armAbsolute(double radius){
        absoluteRadius=Double.isFinite(radius)&&radius>0?radius:0;
        absolutePending=absoluteRadius>0;absoluteIndex=0;absoluteCells=0;absoluteOffsets=null;
    }

    /** A few cells of a phase (at most RAY_CELLS voxels of the rays), one jet voxel, or one commit. No unbounded world scan in a step. */
    boolean step(WeaponDestructionService service,ServerLevel level){
        if(deferredCookoff!=null&&!service.prepareCookoff(level,this)){waits++;return false;}
        if(!pendingShips.isEmpty()&&!service.resolveDomains(level,this)){waits++;return false;}
        if(secondaryPending){secondaryPending=false;service.secondary(level,this);return false;}
        if(ray>=request.profile().rays()) {
            if(commits==null)commits=commitTable();
            if(!eventsFiltered){if(!service.filterEvents(level,this)){waits++;return false;}eventsFiltered=true;return false;}
            if(commit<commits.size()){
                var cell=commits.get(commit);
                if(!cell.committed&&!service.commit(level,this,cell)){waits++;return false;}
                cell.committed=true;commit++;return false;
            }
            return settle(service,level);
        }
        if(absolutePending&&!absolute(service,level))return false;
        if(corePending&&!core(service,level))return false;
        // The step ends with the backface phase: a checkpoint between them is still a full snapshot (bfWhy, bfSoft).
        if(!jetPending&&bfPending){backface(service,level);return false;}
        if(!jetPending){blastRays(service,level);return false;}
        if(worldDirection==null)worldDirection=request.direction().normalize();
        if(domain>=domains.size()){
            hits.sort(Comparator.comparingDouble(DestructionRayHit::entry));
            bore();
            hits.clear();jetPending=false;domain=0;t=-1;worldDirection=null;localDirection=null;return false;
        }
        var frame=domains.get(domain);
        if(localDirection==null)localDirection=frame.vector(worldDirection);
        Vec3 dir=localDirection;
        if(t<0){
            double[] interval=interval(frame.origin,dir,frame.bounds,0,Math.min(JET_RANGE,request.profile().radius()));
            if(interval==null){domain++;localDirection=null;return false;}
            t=interval[0];end=interval[1];
            BlockPos start=BlockPos.containing(frame.origin.add(dir.scale(t+1e-7)));
            cellX=start.getX();cellY=start.getY();cellZ=start.getZ();cellSteps=0;
            // A segment of length L crosses at most |dx|+|dy|+|dz|+3 <= sqrt(3)L+3 cells.
            cellLimit=(int)Math.ceil((end-t)*1.75)+4;
        }
        // The jet is capped by JET_RANGE and its own budget, never by blast energy.
        if(t>=end-1e-8||cellSteps>cellLimit){domain++;t=-1;localDirection=null;return false;}
        BlockPos pos=new BlockPos(cellX,cellY,cellZ);
        double bx=DestructionMath.nextBoundary(frame.origin.x,dir.x,cellX),by=DestructionMath.nextBoundary(frame.origin.y,dir.y,cellY),
            bz=DestructionMath.nextBoundary(frame.origin.z,dir.z,cellZ);
        int axis=bx<=by&&bx<=bz?0:by<=bz?1:2;
        // Rounding may put a face at or behind t; the cell still advances, so progress is guaranteed.
        double next=Math.max(t,Math.min(end,Math.min(bx,Math.min(by,bz))));
        DestructionCell cell=service.sample(level,this,frame,pos);
        if(cell==null){waits++;return false;}
        // Whole cell, as vanilla explosions do: CBC removes a block whole, and VS hulls are mostly copycat layers and
        // slices. Clipping rays to those thin shapes gave the hull a fraction of the dose and let the blast pass
        // through it into the full blocks behind (interior parts broke, the hull stayed whole).
        if(!cell.shape.isEmpty()&&next>t){hits.add(new DestructionRayHit(cell,t,next-t));if(cell.bored)boredReach=Math.max(boredReach,next);}
        t=next;cellSteps++;
        if(axis==0)cellX+=dir.x>0?1:-1;else if(axis==1)cellY+=dir.y>0?1:-1;else cellZ+=dir.z>0?1:-1;
        return false;
    }

    /**
     * One absolute cell per step; true once every domain is settled. Offsets outside the sphere or the ship's box and
     * cells in unloaded chunks are skipped without a step and never wait. Air, fluids and unbreakables are left.
     */
    private boolean absolute(WeaponDestructionService service,ServerLevel level){
        double r=absoluteRadius;
        if(absoluteOffsets==null)absoluteOffsets=DestructionMath.coreOffsets(r);
        int per=absoluteOffsets.size(),total=per*domains.size(),budget=PHASE_CELLS;
        while(absoluteIndex<total&&absoluteCells<DestructionMath.ABSOLUTE_MAX_CELLS){
            var frame=domains.get(absoluteIndex/per);int[] o=absoluteOffsets.get(absoluteIndex%per);
            BlockPos pos=BlockPos.containing(frame.origin).offset(o[0],o[1],o[2]);
            Vec3 centre=Vec3.atCenterOf(pos);
            // World distance: the ship frame maps the blast centre into shipyard space, so the sphere is the world one.
            double d2=frame.worldOffset(centre).lengthSqr();
            if(d2>r*r||frame.bounds!=null&&!frame.bounds.inflate(1).contains(centre)||!service.loadedNow(level,frame,pos)){absoluteIndex++;continue;}
            DestructionCell cell=service.sample(level,this,frame,pos);
            absoluteIndex++;
            if(cell!=null&&!cell.absolute&&!cell.shape.isEmpty()&&!cell.fluid&&!cell.state.isAir()&&cell.hardness<Double.MAX_VALUE){
                cell.absolute=true;cell.bored=true;absoluteCells++;
                boredReach=Math.max(boredReach,Math.sqrt(d2)+BORED_CELL_REACH);
            }
            if(--budget==0)return false;
        }
        absolutePending=false;return true;
    }

    /** Up to PHASE_CELLS core cells per step; true once every domain's core is settled. Air, fluids and unbreakables are left. */
    private boolean core(WeaponDestructionService service,ServerLevel level){
        double r=DestructionMath.coreRadius(request.profile().power());
        if(coreOffsets==null)coreOffsets=DestructionMath.coreOffsets(r);
        int per=coreOffsets.size(),total=per*domains.size();
        for(int budget=PHASE_CELLS;budget>0;budget--){
            if(coreIndex>=total){corePending=false;return true;}
            var frame=domains.get(coreIndex/per);int[] o=coreOffsets.get(coreIndex%per);
            BlockPos pos=BlockPos.containing(frame.origin).offset(o[0],o[1],o[2]);
            Vec3 centre=Vec3.atCenterOf(pos);
            if(centre.subtract(frame.origin).lengthSqr()>r*r||frame.bounds!=null&&!frame.bounds.inflate(1).contains(centre)){coreIndex++;continue;}
            DestructionCell cell=service.sample(level,this,frame,pos);
            if(cell==null){waits++;return false;}
            if(!cell.absolute&&!cell.shape.isEmpty()&&!cell.fluid&&!cell.state.isAir()&&cell.hardness<Double.MAX_VALUE){
                double d=Math.sqrt(centre.subtract(frame.origin).lengthSqr());
                // FX-02: the shot line is the projectile's real travel (incident), never the cone/jet direction, which
                // can point at a target ship's centre. Unknown incident: look back towards the impact point.
                Vec3 shot=request.incident()==null||request.incident().lengthSqr()<1e-12?null:frame.vector(request.incident().normalize());
                // Shot line known: walk back against it for up to r. Otherwise look back towards the impact point.
                Vec3 back=shot!=null?shot.scale(-1):(d<1e-6?null:frame.origin.subtract(centre).scale(1/d));
                double front=back==null?0:armourInFront(service,level,frame,centre,back,shot!=null?r:d);
                if(Double.isNaN(front)){waits++;return false;}
                cell.dose+=DestructionMath.coreLayerDose(request.profile().power(),d,r,front,cell.toughness);
                if(cell.dose>0&&cell.dose>=10*cell.toughness){cell.bored=true;boredReach=Math.max(boredReach,d+BORED_CELL_REACH);}
            }
            coreIndex++;
        }
        return false;
    }

    /**
     * Armour between a core cell and the shot: 10T x path over the solid cells met walking from the cell centre along
     * {@code back} for {@code limit} blocks (the cell itself excluded). NaN = a cell is not loaded yet (wait);
     * +inf = an unbreakable block is in front.
     */
    private double armourInFront(WeaponDestructionService service,ServerLevel level,DestructionDomain frame,Vec3 from,Vec3 back,double limit){
        int cx=(int)Math.floor(from.x),cy=(int)Math.floor(from.y),cz=(int)Math.floor(from.z);
        double t=0,sum=0;boolean first=true;
        for(int steps=0;steps<64&&t<limit-1e-9;steps++){
            double bx=DestructionMath.nextBoundary(from.x,back.x,cx),by=DestructionMath.nextBoundary(from.y,back.y,cy),bz=DestructionMath.nextBoundary(from.z,back.z,cz);
            int axis=bx<=by&&bx<=bz?0:by<=bz?1:2;
            double next=Math.max(t,Math.min(limit,Math.min(bx,Math.min(by,bz))));
            if(!first&&next>t){
                DestructionCell c=service.sample(level,this,frame,new BlockPos(cx,cy,cz));
                if(c==null)return Double.NaN;
                // An absolute cell is gone at commit: it is no armour in front of the core.
                if(!c.absolute&&!c.shape.isEmpty()&&!c.state.isAir()){
                    if(c.hardness>=Double.MAX_VALUE)return Double.POSITIVE_INFINITY;
                    sum+=(c.fluid?10:10*Math.max(.3,c.toughness))*(next-t);
                }
            }
            first=false;t=next;
            if(axis==0)cx+=back.x>0?1:-1;else if(axis==1)cy+=back.y>0?1:-1;else cz+=back.z>0?1:-1;
        }
        return sum;
    }

    /** The domain the backface effect lives in: the found one, else the first ship whose bounds hold the centre. */
    DestructionDomain bfFrame(){
        if(bfFound){for(var d:domains)if(d.shipId==bfShip)return d;return null;}
        for(var d:domains)if(d.shipId!=0&&d.bounds!=null&&d.bounds.inflate(1).contains(d.origin))return d;
        for(var d:domains)if(d.shipId==0)return d;
        return domains.isEmpty()?null:domains.get(0);
    }
    Set<Long> bfAirCells(){return bfAir==null?Set.of():bfAir;}
    private boolean softDosed(DestructionDomain frame,BlockPos pos){var bits=bfSoft.get(section(frame,pos));return bits!=null&&bits.get(offset(pos));}
    private void markSoft(DestructionDomain frame,BlockPos pos){bfSoft.computeIfAbsent(section(frame,pos),k->new BitSet(4096)).set(offset(pos));}

    /** One unit of the backface phase per step; true once it is finished (or not triggered). */
    private boolean backface(WeaponDestructionService service,ServerLevel level){
        DestructionDomain frame=bfFrame();
        if(frame==null){bfPending=false;bfWhy="noframe";return true;}
        if(!bfFound){
            int r=backfaceWalk(service,level,frame);
            if(r<0){waits++;return false;}
            if(r==0){bfPending=false;return true;}
            return false;
        }
        if(bfQueue==null){
            bfQueue=new ArrayDeque<>();bfAir=new HashSet<>();bfVisits=0;
            BlockPos b=BlockPos.containing(bfCenter);bfQueue.add(b);bfAir.add(b.asLong());
        }
        // A compact reload re-runs the BFS for its doses; an effect that already fired (bfDone) never fires again.
        if(bfQueue.isEmpty()||bfVisits>=BackfaceMath.MAX_VISITS){bfPending=false;bfFire=!bfDone;bfDone=true;return true;}
        BlockPos cur=bfQueue.peek();
        BlockPos[] around={cur.offset(1,0,0),cur.offset(-1,0,0),cur.offset(0,1,0),cur.offset(0,-1,0),cur.offset(0,0,1),cur.offset(0,0,-1)};
        DestructionCell[] near=new DestructionCell[6];double[] dist=new double[6];
        for(int i=0;i<6;i++){
            dist[i]=Math.sqrt(Vec3.atCenterOf(around[i]).subtract(bfCenter).lengthSqr());
            if(dist[i]>bfR)continue; // outside R: never sampled, never waited on
            near[i]=service.sample(level,this,frame,around[i]);if(near[i]==null){waits++;return false;}
        }
        bfQueue.poll();bfVisits++;
        for(int i=0;i<6;i++){
            DestructionCell c=near[i];BlockPos np=around[i];double d=dist[i];
            if(c==null||c.fluid)continue; // water fills the space: no air path through it
            if(c.shape.isEmpty()||c.state.isAir()){if(bfAir.add(np.asLong()))bfQueue.add(np);continue;}
            if(c.hardness>=Double.MAX_VALUE||c.toughness>BackfaceMath.SOFT_TOUGHNESS||softDosed(frame,np))continue;
            c.dose+=BackfaceMath.softDose(d,bfR,bfK);markSoft(frame,np);
        }
        return false;
    }

    /**
     * Walk from the centre along the incident axis (DDA, as armourInFront). 1 = back point found (bf* set),
     * 0 = no effect (through, liquid, unbreakable, too thick or too weak), -1 = a cell is not loaded yet.
     */
    private int backfaceWalk(WeaponDestructionService service,ServerLevel level,DestructionDomain frame){
        Vec3 dir=frame.vector(request.incident().normalize());
        if(dir.lengthSqr()<1e-12){bfWhy="nodir";return 0;}
        dir=dir.normalize();
        Vec3 from=frame.origin;
        int cx=(int)Math.floor(from.x),cy=(int)Math.floor(from.y),cz=(int)Math.floor(from.z);
        double t=0,rem=0;int solids=0;boolean open=false;
        for(int steps=0;steps<BackfaceMath.MAX_STACK*2+4;steps++){
            double bx=DestructionMath.nextBoundary(from.x,dir.x,cx),by=DestructionMath.nextBoundary(from.y,dir.y,cy),bz=DestructionMath.nextBoundary(from.z,dir.z,cz);
            int axis=bx<=by&&bx<=bz?0:by<=bz?1:2;
            double next=Math.max(t,Math.min(bx,Math.min(by,bz)));
            DestructionCell c=service.sample(level,this,frame,new BlockPos(cx,cy,cz));
            if(c==null)return -1;
            if(c.fluid){bfWhy="liquid";return 0;}
            if(c.shape.isEmpty()||c.state.isAir()){
                if(solids>0){
                    if(!open){bfWhy="through";return 0;} // every solid cell on the axis is holed: the blast went through
                    double k=BackfaceMath.k(rem,request.profile().power()),r=BackfaceMath.radius(request.profile().power(),k);
                    if(r<.5){bfWhy="weak";return 0;}
                    bfFound=true;bfShip=frame.shipId;bfCenter=new Vec3(cx+.5,cy+.5,cz+.5);bfK=k;bfR=r;bfRem=rem;
                    return 1;
                }
            }else{
                if(c.hardness>=Double.MAX_VALUE){bfWhy="unbreakable";return 0;}
                if(++solids>BackfaceMath.MAX_STACK){bfWhy="thick";return 0;}
                if(!c.bored){open=true;rem+=c.toughness*Math.max(0,next-t);}
            }
            t=next;
            if(axis==0)cx+=dir.x>0?1:-1;else if(axis==1)cy+=dir.y>0?1:-1;else cz+=dir.z>0?1:-1;
        }
        bfWhy="nostack";
        return 0;
    }

    /**
     * BLAST-5: the blast rays, up to RAY_CELLS voxels per step. The rule is the per-voxel walk's (hits in entry order lose .65 per
     * block of air between them; a solid takes its dose, then attenuates and shields; a bored cell costs nothing; a domain's walk ends
     * at the radius, the ship box, the C4 travel cut or its cell limit), and so is every dose. What changed: the cells past the point
     * where a ray has no energy left are no longer read. They took no dose, but each was sampled, kept and waited on (a ray into the
     * ground used to walk the whole radius through solid rock).
     */
    private void blastRays(WeaponDestructionService service,ServerLevel level){
        var p=request.profile();
        double cut=DestructionSchedule.maxRayTravel(p.power(),p.directional());
        int budget=RAY_CELLS;
        while(ray<p.rays()){
            if(!rayOpen)openRay();
            while(true){
                int d=-1;double at=Double.POSITIVE_INFINITY;
                for(int i=0;i<rLive.length;i++)if(rLive[i]&&rt[i]<at){at=rt[i];d=i;}
                // Nothing left to walk, or the air before the next cell takes what energy is left (the cells further on take none).
                if(d<0||rayEnergy-Math.max(0,at-rayPrevious)*.65<=0)break;
                if(budget--<=0)return;
                // C4: past this a ray has no energy left, even through every cell the core and jet holed.
                if(at>=cut+boredReach||at>=rEnd[d]-1e-8||rSteps[d]>rLimit[d]){rLive[d]=false;continue;}
                var frame=domains.get(d);Vec3 dir=rDir[d];
                double bx=DestructionMath.nextBoundary(frame.origin.x,dir.x,rx[d]),by=DestructionMath.nextBoundary(frame.origin.y,dir.y,ry[d]),
                    bz=DestructionMath.nextBoundary(frame.origin.z,dir.z,rz[d]);
                int axis=bx<=by&&bx<=bz?0:by<=bz?1:2;
                // Rounding may put a face at or behind t; the cell still advances, so progress is guaranteed.
                double next=Math.max(at,Math.min(rEnd[d],Math.min(bx,Math.min(by,bz))));
                boolean air=knownAir(service,level,frame,rx[d],ry[d],rz[d]);
                DestructionCell cell=air?null:service.sample(level,this,frame,new BlockPos(rx[d],ry[d],rz[d]));
                if(!air&&cell==null){waits++;return;}
                // Whole cell, as vanilla explosions do: CBC removes a block whole, and VS hulls are mostly copycat layers and
                // slices. Clipping rays to those thin shapes gave the hull a fraction of the dose and let the blast pass
                // through it into the full blocks behind (interior parts broke, the hull stayed whole).
                if(cell!=null&&!cell.shape.isEmpty()&&next>at){
                    if(cell.bored)boredReach=Math.max(boredReach,next);
                    hit(cell,at,next-at);
                }
                rt[d]=next;rSteps[d]++;
                if(axis==0)rx[d]+=dir.x>0?1:-1;else if(axis==1)ry[d]+=dir.y>0?1:-1;else rz[d]+=dir.z>0?1:-1;
                if(rayEnergy<=0)break;
            }
            for(int i=0;i<rayCells.size();i++)rayCells.get(i).dose+=rayDose[i];
            rayCells.clear();rayOpen=false;ray++;t=-1;worldDirection=null;
        }
    }

    private void openRay(){
        var p=request.profile();int n=domains.size();
        DestructionMath.direction(ray,p.rays(),request.seed(),directionBuffer);
        worldDirection=new Vec3(directionBuffer[0],directionBuffer[1],directionBuffer[2]);
        rayEnergy=p.power()*(1+p.directional()*worldDirection.dot(request.direction().normalize()));rayPrevious=0;
        if(rLive==null||rLive.length!=n){rx=new int[n];ry=new int[n];rz=new int[n];rSteps=new int[n];rLimit=new int[n];rt=new double[n];rEnd=new double[n];rDir=new Vec3[n];rLive=new boolean[n];}
        for(int d=0;d<n;d++){
            var frame=domains.get(d);Vec3 dir=frame.vector(worldDirection);rDir[d]=dir;
            double[] interval=interval(frame.origin,dir,frame.bounds,0,p.radius());
            rLive[d]=interval!=null;
            if(interval==null)continue;
            rt[d]=interval[0];rEnd[d]=interval[1];
            BlockPos start=BlockPos.containing(frame.origin.add(dir.scale(rt[d]+1e-7)));
            rx[d]=start.getX();ry[d]=start.getY();rz[d]=start.getZ();rSteps[d]=0;
            // A segment of length L crosses at most |dx|+|dy|+|dz|+3 <= sqrt(3)L+3 cells.
            rLimit[d]=(int)Math.ceil((rEnd[d]-rt[d])*1.75)+4;
        }
        rayCells.clear();rayOpen=true;t=0;
    }

    /** One hit of the open ray, in entry order: the air gap before it, its dose (held until the ray ends), then its attenuation. */
    private void hit(DestructionCell cell,double entry,double length){
        var p=request.profile();
        rayEnergy=Math.max(0,rayEnergy-Math.max(0,entry-rayPrevious)*.65);
        if(rayEnergy<=0)return;
        if(!cell.fluid){
            Vec3 at=worldDirection.scale(entry);
            double dose=DestructionMath.deposition(rayEnergy,cell.hardness,entry,length,p.rays());
            double v=DestructionMath.capRay(dose*DestructionMath.noise(at.x,at.y,at.z,request.seed()),cell.toughness,p.power());
            if(v!=0){
                int i=rayCells.size();
                if(i==rayDose.length)rayDose=Arrays.copyOf(rayDose,i*2);
                rayCells.add(cell);rayDose[i]=v;
            }
        }
        rayPrevious=Math.max(rayPrevious,entry+length);
        if(cell.bored)return; // the jet's hole: the blast goes through it
        double before=rayEnergy;
        rayEnergy=DestructionMath.remaining(rayEnergy,0,cell.hardness,length);
        if(!cell.fluid&&DestructionMath.holds(before,cell.hardness,cell.toughness))
            rayEnergy=Math.max(0,rayEnergy-DestructionMath.SHIELD*cell.toughness*length);
    }

    /**
     * The cells to commit, nearest the blast first, ties in a fixed hashed order. Each cell's distance is worked out once (it was
     * worked out again in every comparison: up to 12.7 ms in one step, card BLAST-3 §7); the stable sort keeps the order identical.
     */
    private List<DestructionCell> commitTable(){
        List<DestructionCell> table=new ArrayList<>();
        for(var cell:cells.values())if((cell.absolute||DestructionMath.worthCommit(cell.dose,cell.toughness,cell.kinetic))&&!cell.state.isAir())table.add(cell);
        int m=table.size();double[] d2=new double[m];long[] tie=new long[m];Integer[] order=new Integer[m];
        for(int i=0;i<m;i++){
            var c=table.get(i);order[i]=i;d2[i]=distanceSquared(c);
            tie[i]=DestructionMath.mix(c.ref.position()^request.seed()^c.ref.shipId());
        }
        Arrays.sort(order,(a,b)->{int c=Double.compare(d2[a],d2[b]);return c!=0?c:Long.compare(tie[a],tie[b]);});
        List<DestructionCell> sorted=new ArrayList<>(m);
        for(int i:order)sorted.add(table.get(i));
        return sorted;
    }

    /**
     * BLAST-6: the blast broke its blocks without neighbour updates (DestructionBreaker); now the ones at the crater's edge tell the
     * neighbours still standing, up to PHASE_CELLS table cells per step, in table order. True once done.
     */
    private boolean settle(WeaponDestructionService service,ServerLevel level){
        if(settled)return true;
        if(brokenAt==null){brokenAt=service.brokenCells(level,this);settleIndex=0;}
        for(int budget=PHASE_CELLS;budget>0&&settleIndex<commits.size();budget--)service.settle(level,commits.get(settleIndex++),brokenAt);
        if(settleIndex<commits.size())return false;
        brokenAt=null;settled=true;return true;
    }

    /** Jet pass over the sorted hits of one line: hole what the budget pays for, scar the cell where it stops. */
    private void bore(){
        double budget=request.profile().penetration();
        for(var hit:hits){
            var cell=hit.cell();
            // Already holed by the direct-hit core: the jet passes through without paying for it again.
            if(cell.bored)continue;
            if(cell.fluid){budget-=2*hit.length();if(budget<=0)break;continue;}
            if(cell.hardness>=Double.MAX_VALUE)break;
            double tough=Math.max(1,cell.toughness),cost=DestructionMath.jetCost(cell.toughness,hit.length());
            if(budget>=cost){cell.dose+=10*tough+1;cell.bored=true;budget-=cost;boredReach=Math.max(boredReach,hit.entry()+hit.length());}
            else{cell.dose+=10*tough*budget/cost;break;}
        }
    }

    private double distanceSquared(DestructionCell cell){
        for(var d:domains)if(d.shipId==cell.ref.shipId()&&d.dimension.equals(cell.ref.dimension()))
            return d.worldOffset(Vec3.atCenterOf(cell.ref.pos())).lengthSqr();
        return Double.POSITIVE_INFINITY;
    }

    private DamageCellRef section(DestructionDomain frame,BlockPos pos){
        return new DamageCellRef(frame.dimension,frame.shipId,new BlockPos(pos.getX()>>4,pos.getY()>>4,pos.getZ()>>4).asLong());
    }
    private static int offset(BlockPos p){return ((p.getY()&15)<<8)|((p.getZ()&15)<<4)|(p.getX()&15);}
    boolean wasAir(DestructionDomain frame,BlockPos pos){var bits=airBits(frame,pos.getX(),pos.getY(),pos.getZ(),false);return bits!=null&&bits.get(offset(pos));}
    void rememberAir(DestructionDomain frame,BlockPos pos){airBits(frame,pos.getX(),pos.getY(),pos.getZ(),true).set(offset(pos));}

    /**
     * BLAST-5: the air bitset of the cell's 16^3 section, through a one-section memo: a ray stays in one section for many cells in a
     * row, and every cell used to build a section key and probe the map. airSections stays the record (snapshots save it).
     */
    private BitSet airBits(DestructionDomain frame,int x,int y,int z,boolean create){
        int sx=x>>4,sy=y>>4,sz=z>>4;
        if(frame!=airFrame||sx!=airX||sy!=airY||sz!=airZ){
            airMemo=airSections.get(new DamageCellRef(frame.dimension,frame.shipId,new BlockPos(sx,sy,sz).asLong()));
            airFrame=frame;airX=sx;airY=sy;airZ=sz;airAsked=false;
        }
        if(create&&airMemo==null)airMemo=airSections.computeIfAbsent(new DamageCellRef(frame.dimension,frame.shipId,new BlockPos(sx,sy,sz).asLong()),k->new BitSet(4096));
        return airMemo;
    }
    private DestructionDomain airFrame;
    private int airX,airY,airZ;
    private BitSet airMemo;
    /** The service was asked whether the memo's section is all air since the memo moved there (asked once per entry). */
    private boolean airAsked;

    /**
     * BLAST-5: the cell is air in this event's record, or its whole section is loaded and holds no block but air, which is then
     * recorded for every cell of it (as if each had been sampled now). A ray crosses open sky without reading a cell; Lithium skips
     * explosion air the same way. The ray still steps every cell (cell limit, C4 cut and energy as before).
     */
    private boolean knownAir(WeaponDestructionService service,ServerLevel level,DestructionDomain frame,int x,int y,int z){
        BitSet bits=airBits(frame,x,y,z,false);
        if(bits!=null&&bits.get(((y&15)<<8)|((z&15)<<4)|(x&15)))return true;
        if(airAsked)return false;
        airAsked=true;
        if(!service.emptySection(level,frame,x,y,z))return false;
        airBits(frame,x,y,z,true).set(0,4096);
        return true;
    }
    void noteBlock(long shipId){if(shipId>0)appliedBlocks.merge(shipId,1,Integer::sum);}

    static double[] interval(Vec3 o,Vec3 v,AABB b,double lo,double hi){
        if(b==null)return new double[]{lo,hi};
        double[] origins={o.x,o.y,o.z},dirs={v.x,v.y,v.z},mins={b.minX,b.minY,b.minZ},maxs={b.maxX,b.maxY,b.maxZ};
        for(int i=0;i<3;i++){
            if(Math.abs(dirs[i])<1e-14){if(origins[i]<mins[i]||origins[i]>maxs[i])return null;continue;}
            double a=(mins[i]-origins[i])/dirs[i],c=(maxs[i]-origins[i])/dirs[i];
            lo=Math.max(lo,Math.min(a,c));hi=Math.min(hi,Math.max(a,c));if(hi<=lo)return null;
        }
        return new double[]{lo,hi};
    }

    /**
     * Checkpoint (service schema 2). Until the first ray is finished (core, backface, a job waiting at ray 0) the
     * full snapshot is kept as before: those phases resume against the saved cells (coreIndex, bfSoft). Once rays
     * are under way only the request, frames and side-effect guards are kept ("fmt" 2): a reload re-runs core, jet,
     * backface and rays from the request (C4: a ray-phase snapshot costs far more to store than to redo), and bfDone
     * keeps an effect that already fired from firing again. Once the commit table exists, or for an open contact
     * cell, only that table is kept, with per-cell committed/stale flags.
     */
    CompoundTag save(){
        boolean raysDone=ray>=request.profile().rays();
        // Contact jobs never enter the ray phase; keep the open cell so accumulated dose survives reload.
        List<DestructionCell> table=commits!=null?commits:contact&&!cells.isEmpty()?new ArrayList<>(cells.values()):null;
        if(table==null&&!raysDone&&ray==0)return snapshot();
        CompoundTag n=header();
        n.putInt("fmt",2);n.putBoolean("bfDone",bfDone);
        // A refused or empty blast is finished with no cells: it must stay finished, never become a live blast.
        boolean keep=table!=null||raysDone&&cells.isEmpty();
        n.putInt("ray",keep?ray:0);
        n.putBoolean("commitPhase",table!=null);
        if(keep)putBackface(n);
        if(table==null)return n;
        n.putInt("commit",commit);n.putBoolean("filtered",eventsFiltered);
        int m=table.size();
        long[] pos=new long[m],ship=new long[m];int[] doseBits=new int[m],toughBits=new int[m],dimIndex=new int[m];
        List<String> dims=new ArrayList<>();ListTag states=new ListTag();
        byte[] kinetic=new byte[m],committed=new byte[m],stale=new byte[m],fluid=new byte[m],absolute=new byte[m];
        for(int i=0;i<m;i++){
            DestructionCell c=table.get(i);
            pos[i]=c.ref.position();ship[i]=c.ref.shipId();doseBits[i]=Float.floatToIntBits((float)c.dose);
            toughBits[i]=Float.floatToIntBits((float)c.toughness);
            dimIndex[i]=dimIndex(dims,c.ref.dimension());
            states.add(NbtUtils.writeBlockState(c.state));
            kinetic[i]=c.kinetic?(byte)1:0;
            committed[i]=c.committed?(byte)1:0;
            stale[i]=c.stale?(byte)1:0;
            // commit() never breaks a fluid cell (a contact on water); the flag must survive the reload.
            fluid[i]=c.fluid?(byte)1:0;
            absolute[i]=c.absolute?(byte)1:0;
        }
        n.putLongArray("pos",pos);n.putLongArray("ship",ship);n.putIntArray("doseBits",doseBits);n.putIntArray("toughBits",toughBits);n.putIntArray("dimIndex",dimIndex);
        ListTag dimTags=new ListTag();for(String dim:dims){CompoundTag a=new CompoundTag();a.putString("dim",dim);dimTags.add(a);}n.put("dims",dimTags);
        n.put("state",states);n.putByteArray("kinetic",kinetic);n.putByteArray("committed",committed);n.putByteArray("stale",stale);n.putByteArray("fluid",fluid);n.putByteArray("absolute",absolute);return n;
    }

    /** Full snapshot ("fmt" absent): request, phase cursors, every sampled cell and the air bitsets. */
    private CompoundTag snapshot(){
        CompoundTag n=header();
        n.putBoolean("jet",jetPending);n.putBoolean("core",corePending);n.putInt("coreIndex",coreIndex);
        n.putBoolean("abs",absolutePending);n.putInt("absIndex",absoluteIndex);n.putInt("absCells",absoluteCells);
        n.putBoolean("bf",bfPending);n.putBoolean("bfDone",bfDone);putBackface(n);
        ListTag soft=new ListTag();for(var entry:bfSoft.entrySet()){
            CompoundTag a=new CompoundTag();a.putString("dim",entry.getKey().dimension());a.putLong("ship",entry.getKey().shipId());a.putLong("section",entry.getKey().position());a.putByteArray("bits",entry.getValue().toByteArray());soft.add(a);
        }n.put("bfSoft",soft);
        n.putInt("ray",ray);n.putBoolean("filtered",eventsFiltered);
        ListTag cs=new ListTag();for(var c:cells.values()){
            CompoundTag a=new CompoundTag();a.putString("dim",c.ref.dimension());a.putLong("ship",c.ref.shipId());a.putLong("pos",c.ref.position());
            a.put("state",NbtUtils.writeBlockState(c.state));a.putDouble("hardness",c.hardness);a.putBoolean("fluid",c.fluid);
            a.putDouble("toughness",c.toughness);a.putBoolean("bored",c.bored);
            a.putDouble("dose",c.dose);a.putBoolean("committed",c.committed);a.putBoolean("stale",c.stale);
            a.putBoolean("kinetic",c.kinetic);if(c.absolute)a.putBoolean("absolute",true);
            ListTag boxes=new ListTag();for(var b:c.shape){CompoundTag bn=new CompoundTag();DestructionDomain.put(bn,"a",new Vec3(b.minX,b.minY,b.minZ));DestructionDomain.put(bn,"b",new Vec3(b.maxX,b.maxY,b.maxZ));boxes.add(bn);}a.put("shape",boxes);cs.add(a);
        }n.put("cells",cs);
        ListTag air=new ListTag();for(var entry:airSections.entrySet()){
            CompoundTag a=new CompoundTag();a.putString("dim",entry.getKey().dimension());a.putLong("ship",entry.getKey().shipId());a.putLong("section",entry.getKey().position());a.putByteArray("bits",entry.getValue().toByteArray());air.add(a);
        }n.put("air",air);return n;
    }

    /** Request, frames and the guards both formats share. */
    private CompoundTag header(){
        CompoundTag n=new CompoundTag();var r=request;var p=r.profile();
        n.putUUID("id",r.id());if(r.source()!=null)n.putUUID("source",r.source());if(r.owner()!=null)n.putUUID("owner",r.owner());
        n.putLong("seed",r.seed());DestructionDomain.put(n,"center",r.center());DestructionDomain.put(n,"direction",r.direction());if(r.incident()!=null)DestructionDomain.put(n,"incident",r.incident());n.putString("snap",r.snapshot()==null?"none":r.snapshot());
        n.putDouble("power",p.power());n.putDouble("radius",p.radius());n.putInt("rays",p.rays());n.putDouble("directional",p.directional());
        n.putDouble("penetration",p.penetration());
        if(absoluteRadius>0)n.putDouble("absR",absoluteRadius);
        n.putLong("created",createdTick);n.putLong("waits",waits);n.putLong("notBefore",notBeforeTick);
        n.putBoolean("secondary",secondaryPending);n.putBoolean("contact",contact);
        if(customFeedback)n.putBoolean("customFeedback",true);
        if(missileSource)n.putBoolean("missileSource",true);
        if(missileHits!=null)n.putLongArray("missileHits",missileHits.stream().mapToLong(Long::longValue).toArray());
        if(weaponShip>=0)n.putLong("weaponShip",weaponShip);
        if(weaponIff!=0)n.putInt("weaponIff",weaponIff);
        if(!weaponType.isEmpty())n.putString("weaponType",weaponType);
        if(deferredCookoff!=null){n.putString("cookoffDim",deferredCookoff.dimension());n.putLong("cookoffShip",deferredCookoff.shipId());n.putLong("cookoffPos",deferredCookoff.position());}
        ListTag ds=new ListTag();for(var d:domains)ds.add(d.save());n.put("domains",ds);
        ListTag ps=new ListTag();for(long id:pendingShips){CompoundTag a=new CompoundTag();a.putLong("id",id);ps.add(a);}n.put("pendingShips",ps);
        return n;
    }

    /** Backface result (trace line and the found point); bfSoft and the pending flag belong to the snapshot only. */
    private void putBackface(CompoundTag n){
        n.putBoolean("bfFound",bfFound);n.putLong("bfShip",bfShip);
        if(bfCenter!=null)DestructionDomain.put(n,"bfC",bfCenter);n.putDouble("bfR",bfR);n.putDouble("bfK",bfK);n.putDouble("bfRem",bfRem);n.putString("bfWhy",bfWhy);
    }
    private void readBackface(CompoundTag n){
        bfFound=n.getBoolean("bfFound");bfShip=n.getLong("bfShip");
        if(n.contains("bfCX"))bfCenter=DestructionDomain.get(n,"bfC");bfR=n.getDouble("bfR");bfK=n.getDouble("bfK");bfRem=n.getDouble("bfRem");if(n.contains("bfWhy"))bfWhy=n.getString("bfWhy");
    }

    private static int dimIndex(List<String> dims,String dim){
        int at=dims.indexOf(dim);if(at>=0)return at;dims.add(dim);return dims.size()-1;
    }

    static DestructionJob load(CompoundTag n,ServerLevel level){
        return n.getInt("fmt")==2?loadCompact(n,level):loadSnapshots(n,level);
    }

    private static DestructionJob loadCompact(CompoundTag n,ServerLevel level){
        DestructionJob job=blank(n);
        // The constructor re-arms core, jet and backface from the request; a fired backface stays fired.
        job.bfDone=n.getBoolean("bfDone");
        job.ray=Math.max(0,n.getInt("ray"));
        if(job.ray>=job.request.profile().rays()){job.jetPending=false;job.corePending=false;job.bfPending=false;job.absolutePending=false;job.readBackface(n);}
        if(!n.getBoolean("commitPhase"))return job;
        job.commit=n.getInt("commit");job.eventsFiltered=n.getBoolean("filtered");
        long[] pos=n.getLongArray("pos"),ship=n.getLongArray("ship");int[] doseBits=n.getIntArray("doseBits"),toughBits=n.getIntArray("toughBits"),dimIndex=n.getIntArray("dimIndex");
        ListTag dims=n.getList("dims",Tag.TAG_COMPOUND),states=n.getList("state",Tag.TAG_COMPOUND);
        byte[] kinetic=n.getByteArray("kinetic"),committed=n.getByteArray("committed"),stale=n.getByteArray("stale"),fluid=n.getByteArray("fluid"),absolute=n.getByteArray("absolute");
        job.commits=new ArrayList<>(pos.length);
        for(int i=0;i<pos.length;i++){
            String dim=i<dimIndex.length&&dimIndex[i]>=0&&dimIndex[i]<dims.size()?dims.getCompound(dimIndex[i]).getString("dim"):"";
            var ref=new DamageCellRef(dim,i<ship.length?ship[i]:0,pos[i]);
            var state=NbtUtils.readBlockState(level.registryAccess().lookupOrThrow(Registries.BLOCK),i<states.size()?states.getCompound(i):new CompoundTag());
            // Hardness and shape are not kept: commit() reads neither (reload restores dose, flags and state only).
            var cell=new DestructionCell(ref,state,0,0,List.of(),i<fluid.length&&fluid[i]!=0,i<toughBits.length?Float.intBitsToFloat(toughBits[i]):0);
            cell.suppressSpills=job.suppressSpills(ref);
            cell.dose=i<doseBits.length?Float.intBitsToFloat(doseBits[i]):0;
            cell.kinetic=i<kinetic.length&&kinetic[i]!=0;
            cell.absolute=i<absolute.length&&absolute[i]!=0;
            // Per-cell flags: plugin-filtered cells sit past the cursor and must not become a live blast after reload.
            cell.committed=committed.length==pos.length?committed[i]!=0:i<job.commit;
            cell.stale=stale.length==pos.length&&stale[i]!=0;
            job.commits.add(cell);job.cells.put(ref,cell);
        }
        return job;
    }

    private boolean suppressSpills(DamageCellRef ref) {
        if (ref.shipId() == 0) return false;
        for (var d : domains)
            if (d.shipId == ref.shipId() && d.dimension.equals(ref.dimension())) return d.suppressSpills;
        return false;
    }

    private static DestructionJob loadSnapshots(CompoundTag n,ServerLevel level){
        DestructionJob job=blank(n);job.jetPending=n.getBoolean("jet");job.corePending=n.getBoolean("core");job.coreIndex=n.getInt("coreIndex");
        job.bfPending=n.getBoolean("bf");job.bfDone=n.getBoolean("bfDone");job.readBackface(n);
        // Saves from before the absolute zone have no "abs": that job resumes without it.
        job.absolutePending=job.absoluteRadius>0&&n.getBoolean("abs");job.absoluteIndex=n.getInt("absIndex");job.absoluteCells=n.getInt("absCells");
        if(job.bfFound&&job.bfCenter==null){job.bfFound=false;job.bfPending=false;}
        for(Tag a:n.getList("bfSoft",Tag.TAG_COMPOUND)){CompoundTag c=(CompoundTag)a;job.bfSoft.put(new DamageCellRef(c.getString("dim"),c.getLong("ship"),c.getLong("section")),BitSet.valueOf(c.getByteArray("bits")));}
        job.ray=n.getInt("ray");job.eventsFiltered=n.getBoolean("filtered");
        for(Tag a:n.getList("air",Tag.TAG_COMPOUND)){CompoundTag c=(CompoundTag)a;job.airSections.put(new DamageCellRef(c.getString("dim"),c.getLong("ship"),c.getLong("section")),BitSet.valueOf(c.getByteArray("bits")));}
        for(Tag a:n.getList("cells",Tag.TAG_COMPOUND)){
            CompoundTag c=(CompoundTag)a;List<AABB> boxes=new ArrayList<>();
            for(Tag b:c.getList("shape",Tag.TAG_COMPOUND))boxes.add(new AABB(DestructionDomain.get((CompoundTag)b,"a"),DestructionDomain.get((CompoundTag)b,"b")));
            var ref=new DamageCellRef(c.getString("dim"),c.getLong("ship"),c.getLong("pos"));
            var state=NbtUtils.readBlockState(level.registryAccess().lookupOrThrow(Registries.BLOCK),c.getCompound("state"));
            var cell=new DestructionCell(ref,state,0,c.getDouble("hardness"),boxes,c.getBoolean("fluid"),c.getDouble("toughness"));
            cell.suppressSpills=job.suppressSpills(ref);
            cell.bored=c.getBoolean("bored");cell.dose=c.getDouble("dose");cell.committed=c.getBoolean("committed");cell.stale=c.getBoolean("stale");job.cells.put(ref,cell);
            cell.kinetic=c.getBoolean("kinetic");cell.absolute=c.getBoolean("absolute");
            if(cell.bored)job.boredReach=Math.max(job.boredReach,Math.sqrt(job.distanceSquared(cell))+BORED_CELL_REACH);
        }
        // An unfinished ray has not deposited any energy. Restart it against the saved snapshots.
        return job;
    }

    /** Request, cursors and frames from the shared header; the constructor arms the phases for this request. */
    private static DestructionJob blank(CompoundTag n){
        var profile=new WarheadDestructionProfile(n.getDouble("power"),n.getDouble("radius"),n.getInt("rays"),n.getDouble("directional"),
            Math.max(0,Math.min(400,n.getDouble("penetration"))));
        var request=new DestructionRequest(n.getUUID("id"),n.hasUUID("source")?n.getUUID("source"):null,n.hasUUID("owner")?n.getUUID("owner"):null,n.getLong("seed"),DestructionDomain.get(n,"center"),DestructionDomain.get(n,"direction"),profile,n.contains("incidentX")?DestructionDomain.get(n,"incident"):null,n.contains("snap")?n.getString("snap"):"none");
        var job=new DestructionJob(request,n.getLong("created"));
        job.waits=n.getLong("waits");job.notBeforeTick=n.getLong("notBefore");
        job.secondaryPending=n.getBoolean("secondary");job.contact=n.getBoolean("contact");
        job.customFeedback=n.getBoolean("customFeedback");
        job.missileSource=n.getBoolean("missileSource");
        for(long ship:n.getLongArray("missileHits"))job.recordMissileHit(ship);
        if(n.contains("weaponShip"))job.weaponShip=n.getLong("weaponShip");
        else if(job.missileSource)job.weaponShip=0;
        job.weaponIff=n.getInt("weaponIff");
        job.weaponType=n.getString("weaponType");
        // Compact reloads re-run the phases from the request; loadSnapshots narrows this to the saved cursor.
        if(!job.contact)job.armAbsolute(n.getDouble("absR"));
        if(n.contains("cookoffDim"))job.deferredCookoff=new DamageCellRef(n.getString("cookoffDim"),n.getLong("cookoffShip"),n.getLong("cookoffPos"));
        for(Tag a:n.getList("domains",Tag.TAG_COMPOUND))job.domains.add(DestructionDomain.load((CompoundTag)a));
        for(Tag a:n.getList("pendingShips",Tag.TAG_COMPOUND))job.pendingShips.add(((CompoundTag)a).getLong("id"));
        return job;
    }
}
