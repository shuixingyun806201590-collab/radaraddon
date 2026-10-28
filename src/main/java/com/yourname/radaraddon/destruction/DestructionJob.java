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
    boolean contact;
    // Ships confirmed deleted during this event; their cells read as empty/stale. Rechecked after reload.
    final Set<Long> goneShips=new HashSet<>();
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
    /** BLAST-4 field cursor (DestructionCrater), transient: once it runs ray > 0, so a checkpoint is compact and a reload re-runs it. */
    private DestructionCraterRun craterRun;
    /** A snapshot taken mid-ray (saves from before C4): its cells hold the dose of the rays already cast, so it finishes with rays. */
    boolean rayResume;
    private final double[] directionBuffer = new double[3];
    private Vec3 worldDirection,localDirection;
    // Integer DDA cursor. Never re-derive the cell from origin+dir*t: at VS shipyard
    // coordinates (~2.8e7) that rounding stalls on a face. Transient; a reload restarts the ray.
    private int cellX,cellY,cellZ,cellSteps,cellLimit;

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

    /** One voxel visit, one ray reduction, or one commit. No unbounded world scan in a step. */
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
                cell.committed=true;commit++;
            }
            return commit>=commits.size();
        }
        if(absolutePending&&!absolute(service,level))return false;
        if(corePending&&!core(service,level))return false;
        if(!jetPending&&bfPending&&!backface(service,level))return false;
        if(!jetPending&&DestructionCrater.enabled&&!rayResume){
            // BLAST-4: one energy field per domain instead of the rays. ray > 0 from here on: a checkpoint is compact and a reload
            // re-runs the field from the request, so no cell is dosed twice.
            if(ray==0)ray=1;
            if(!crater(service,level))return false;
            ray=request.profile().rays();return false;
        }
        if(worldDirection==null){
            if(jetPending)worldDirection=request.direction().normalize();
            else{
                DestructionMath.direction(ray,request.profile().rays(),request.seed(),directionBuffer);
                worldDirection=new Vec3(directionBuffer[0],directionBuffer[1],directionBuffer[2]);
            }
        }
        Vec3 direction=worldDirection;
        if(domain>=domains.size()&&jetPending){
            hits.sort(Comparator.comparingDouble(DestructionRayHit::entry));
            bore();
            hits.clear();jetPending=false;domain=0;t=-1;worldDirection=null;localDirection=null;return false;
        }
        if(domain>=domains.size()){
            hits.sort(Comparator.comparingDouble(DestructionRayHit::entry));
            double factor=1+request.profile().directional()*direction.dot(request.direction().normalize());
            double energy=request.profile().power()*factor,previous=0;
            for(var hit:hits){
                double travel=Math.max(0,hit.entry()-previous);
                energy=Math.max(0,energy-travel*.65);
                if(energy<=0)break;
                var cell=hit.cell();
                if(!cell.fluid){
                    Vec3 p=direction.scale(hit.entry());
                    double dose=DestructionMath.deposition(energy,cell.hardness,hit.entry(),hit.length(),request.profile().rays());
                    cell.dose+=DestructionMath.capRay(dose*DestructionMath.noise(p.x,p.y,p.z,request.seed()),cell.toughness,request.profile().power());
                }
                previous=Math.max(previous,hit.entry()+hit.length());
                if(cell.bored)continue; // the jet's hole: the blast goes through it
                double before=energy;
                energy=DestructionMath.remaining(energy,0,cell.hardness,hit.length());
                if(!cell.fluid&&DestructionMath.holds(before,cell.hardness,cell.toughness))
                    energy=Math.max(0,energy-DestructionMath.SHIELD*cell.toughness*hit.length());
            }
            hits.clear();ray++;domain=0;t=-1;worldDirection=null;localDirection=null;return false;
        }
        var frame=domains.get(domain);
        if(localDirection==null)localDirection=frame.vector(direction);
        Vec3 dir=localDirection;
        if(t<0){
            double[] interval=interval(frame.origin,dir,frame.bounds,0,jetPending?Math.min(JET_RANGE,request.profile().radius()):request.profile().radius());
            if(interval==null){domain++;localDirection=null;return false;}
            t=interval[0];end=interval[1];
            BlockPos start=BlockPos.containing(frame.origin.add(dir.scale(t+1e-7)));
            cellX=start.getX();cellY=start.getY();cellZ=start.getZ();cellSteps=0;
            // A segment of length L crosses at most |dx|+|dy|+|dz|+3 <= sqrt(3)L+3 cells.
            cellLimit=(int)Math.ceil((end-t)*1.75)+4;
        }
        // C4: past this a ray has no energy left, even through every cell the core and jet holed. The jet itself is
        // capped by JET_RANGE and its own budget, never by blast energy.
        if(!jetPending&&t>=DestructionSchedule.maxRayTravel(request.profile().power(),request.profile().directional())+boredReach){domain++;t=-1;localDirection=null;return false;}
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
        int per=absoluteOffsets.size(),total=per*domains.size();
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
            return false;
        }
        absolutePending=false;return true;
    }

    /** One core cell per step; true once every domain's core is settled. Air, fluids and unbreakables are left. */
    private boolean core(WeaponDestructionService service,ServerLevel level){
        double r=DestructionMath.coreRadius(request.profile().power());
        if(coreOffsets==null)coreOffsets=DestructionMath.coreOffsets(r);
        int per=coreOffsets.size(),total=per*domains.size();
        if(coreIndex>=total){corePending=false;return true;}
        var frame=domains.get(coreIndex/per);int[] o=coreOffsets.get(coreIndex%per);
        BlockPos pos=BlockPos.containing(frame.origin).offset(o[0],o[1],o[2]);
        Vec3 centre=Vec3.atCenterOf(pos);
        if(centre.subtract(frame.origin).lengthSqr()>r*r||frame.bounds!=null&&!frame.bounds.inflate(1).contains(centre)){coreIndex++;return false;}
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
        coreIndex++;return false;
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
     * BLAST-4: up to SLICE field cells per step, every domain in turn (DestructionCrater); true once all are done. A cell is read
     * from the cells the job holds, else the world; a chunk not loaded yet waits as a ray does (terrain parks and leases it). All of
     * a cell's reads come before its dose, so a cell met again after a wait is never dosed twice. Cells outside a ship's box are
     * empty there, as rays are clipped to it. Only doses worth a commit open a new cell; held cells take any dose.
     */
    private boolean crater(WeaponDestructionService service,ServerLevel level){
        var run=craterRun;
        if(run==null)run=craterRun=new DestructionCraterRun(domains,cells.values());
        var p=request.profile();
        int budget=DestructionCrater.SLICE;
        while(run.domain<domains.size()){
            var frame=domains.get(run.domain);
            if(run.plan==null)run.begin(DestructionCrater.plan(DestructionCrater.radius(p,boredReach)),frame,request.direction(),p.directional());
            var plan=run.plan;var held=run.held[run.domain];AABB box=frame.bounds==null?null:frame.bounds.inflate(1);
            for(;run.node<plan.size;run.node++){
                if(budget--<=0)return false;
                int q=run.node,parent=plan.parent[q];
                float lost=q==0?0:run.lost[parent]+run.rate[parent]*plan.step[q];
                double gain=run.dir==null||q==0?1:1+p.directional()*(plan.x[q]*run.dir.x+plan.y[q]*run.dir.y+plan.z[q]*run.dir.z)/plan.dist[q];
                double e=p.power()*gain-lost;
                if(!(e>0)){run.lost[q]=Float.POSITIVE_INFINITY;continue;}
                BlockPos pos=new BlockPos(run.baseX+plan.x[q],run.baseY+plan.y[q],run.baseZ+plan.z[q]);
                Vec3 centre=Vec3.atCenterOf(pos);
                DestructionCell cell=held.get(pos.asLong());
                int kind;double h=0,t=0;
                if(cell!=null){kind=craterKind(cell);h=cell.hardness;t=cell.toughness;}
                else if(box!=null&&!box.contains(centre))kind=DestructionCrater.EMPTY;
                else{
                    kind=service.craterCell(level,this,frame,pos,run.out);
                    if(kind==DestructionCrater.WAIT){waits++;return false;}
                    h=run.out[0];t=run.out[1];
                }
                double rate=kind==DestructionCrater.EMPTY?0:DestructionCrater.loss(kind,cell!=null&&cell.bored,e,h,t);
                boolean any=kind!=DestructionCrater.EMPTY;
                if(domains.size()>1){
                    // Other domains' cells at this world point take their share of the ray (a hull shields the ground under it).
                    Vec3 world=frame.worldOffset(centre);
                    for(int g=0;g<domains.size();g++){
                        if(g==run.domain)continue;
                        var other=domains.get(g);Vec3 local=other.origin.add(other.vector(world));
                        if(other.bounds!=null&&!other.bounds.inflate(1).contains(local))continue;
                        BlockPos at=BlockPos.containing(local);
                        DestructionCell c=run.held[g].get(at.asLong());
                        int k;double oh,ot;
                        if(c!=null){k=craterKind(c);oh=c.hardness;ot=c.toughness;}
                        else{k=service.craterCell(level,this,other,at,run.out);if(k==DestructionCrater.WAIT){waits++;return false;}oh=run.out[0];ot=run.out[1];}
                        if(k!=DestructionCrater.EMPTY){any=true;rate+=DestructionCrater.loss(k,c!=null&&c.bored,e,oh,ot);}
                    }
                }
                if(kind==DestructionCrater.SOLID){
                    double v=DestructionCrater.dose(e,h,t,plan.dist[q],p.rays(),p.power());
                    if(v>0){
                        v*=DestructionMath.noise(centre.x-frame.origin.x,centre.y-frame.origin.y,centre.z-frame.origin.z,request.seed());
                        if(cell==null&&DestructionMath.worthCommit(v,t,false)){
                            cell=service.sample(level,this,frame,pos);
                            if(cell==null){waits++;return false;}
                            if(craterKind(cell)==DestructionCrater.SOLID)held.put(pos.asLong(),cell);else cell=null;
                        }
                        if(cell!=null&&!cell.fluid)cell.dose+=v;
                    }
                }
                run.lost[q]=lost;run.rate[q]=(float)(any?rate:.65);
            }
            run.plan=null;run.domain++;
        }
        craterRun=null;return true;
    }

    private static int craterKind(DestructionCell cell){
        if(cell.shape.isEmpty()||cell.state.isAir())return DestructionCrater.EMPTY;
        if(cell.fluid)return DestructionCrater.FLUID;
        return cell.hardness>=Double.MAX_VALUE?DestructionCrater.WALL:DestructionCrater.SOLID;
    }

    /**
     * The cells to commit, nearest the blast first, ties in a fixed hashed order. Each cell's distance is worked out once (it was
     * worked out again in every comparison: 12 ms single steps, card BLAST-3 §7); the stable sort keeps the order identical.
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
    boolean wasAir(DestructionDomain frame,BlockPos pos){var bits=airSections.get(section(frame,pos));return bits!=null&&bits.get(offset(pos));}
    void rememberAir(DestructionDomain frame,BlockPos pos){airSections.computeIfAbsent(section(frame,pos),k->new BitSet(4096)).set(offset(pos));}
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

    private static DestructionJob loadSnapshots(CompoundTag n,ServerLevel level){
        DestructionJob job=blank(n);job.jetPending=n.getBoolean("jet");job.corePending=n.getBoolean("core");job.coreIndex=n.getInt("coreIndex");
        job.bfPending=n.getBoolean("bf");job.bfDone=n.getBoolean("bfDone");job.readBackface(n);
        // Saves from before the absolute zone have no "abs": that job resumes without it.
        job.absolutePending=job.absoluteRadius>0&&n.getBoolean("abs");job.absoluteIndex=n.getInt("absIndex");job.absoluteCells=n.getInt("absCells");
        if(job.bfFound&&job.bfCenter==null){job.bfFound=false;job.bfPending=false;}
        for(Tag a:n.getList("bfSoft",Tag.TAG_COMPOUND)){CompoundTag c=(CompoundTag)a;job.bfSoft.put(new DamageCellRef(c.getString("dim"),c.getLong("ship"),c.getLong("section")),BitSet.valueOf(c.getByteArray("bits")));}
        job.ray=n.getInt("ray");job.eventsFiltered=n.getBoolean("filtered");
        job.rayResume=job.ray>0&&job.ray<job.request.profile().rays();
        for(Tag a:n.getList("air",Tag.TAG_COMPOUND)){CompoundTag c=(CompoundTag)a;job.airSections.put(new DamageCellRef(c.getString("dim"),c.getLong("ship"),c.getLong("section")),BitSet.valueOf(c.getByteArray("bits")));}
        for(Tag a:n.getList("cells",Tag.TAG_COMPOUND)){
            CompoundTag c=(CompoundTag)a;List<AABB> boxes=new ArrayList<>();
            for(Tag b:c.getList("shape",Tag.TAG_COMPOUND))boxes.add(new AABB(DestructionDomain.get((CompoundTag)b,"a"),DestructionDomain.get((CompoundTag)b,"b")));
            var ref=new DamageCellRef(c.getString("dim"),c.getLong("ship"),c.getLong("pos"));
            var state=NbtUtils.readBlockState(level.registryAccess().lookupOrThrow(Registries.BLOCK),c.getCompound("state"));
            var cell=new DestructionCell(ref,state,0,c.getDouble("hardness"),boxes,c.getBoolean("fluid"),c.getDouble("toughness"));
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
        // Compact reloads re-run the phases from the request; loadSnapshots narrows this to the saved cursor.
        if(!job.contact)job.armAbsolute(n.getDouble("absR"));
        if(n.contains("cookoffDim"))job.deferredCookoff=new DamageCellRef(n.getString("cookoffDim"),n.getLong("cookoffShip"),n.getLong("cookoffPos"));
        for(Tag a:n.getList("domains",Tag.TAG_COMPOUND))job.domains.add(DestructionDomain.load((CompoundTag)a));
        for(Tag a:n.getList("pendingShips",Tag.TAG_COMPOUND))job.pendingShips.add(((CompoundTag)a).getLong("id"));
        return job;
    }
}
