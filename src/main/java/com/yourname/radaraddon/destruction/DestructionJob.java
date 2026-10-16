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
    // Single-cell heat/kinetic job; later contacts on the same cell add dose here instead of queueing.
    boolean contact;
    // Ships confirmed deleted during this event; their cells read as empty/stale. Rechecked after reload.
    final Set<Long> goneShips=new HashSet<>();
    final Map<Long,Integer> appliedBlocks=new HashMap<>();
    long createdTick, waits, notBeforeTick;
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

    DestructionJob(DestructionRequest request,long tick){
        this.request=request;createdTick=tick;
        jetPending=request.profile().penetration()>0&&request.direction()!=null&&request.direction().lengthSqr()>1e-12;
        corePending=request.source()!=null&&DestructionMath.coreRadius(request.profile().power())>0;
        boolean candidate=request.source()!=null&&request.profile().power()>=BackfaceMath.MIN_POWER;
        // FX-02: the backface follows the projectile's real travel (incident), never the cone/jet direction.
        bfPending=candidate&&request.incident()!=null&&request.incident().lengthSqr()>1e-12;
        if(candidate&&!bfPending)bfWhy="noincident";
    }

    /** One voxel visit, one ray reduction, or one commit. No unbounded world scan in a step. */
    boolean step(WeaponDestructionService service,ServerLevel level){
        if(deferredCookoff!=null&&!service.prepareCookoff(level,this)){waits++;return false;}
        if(!pendingShips.isEmpty()&&!service.resolveDomains(level,this)){waits++;return false;}
        if(secondaryPending){secondaryPending=false;service.secondary(level,this);return false;}
        if(ray>=request.profile().rays()) {
            if(commits==null){
                commits=new ArrayList<>();
                for(var cell:cells.values())if(DestructionMath.worthCommit(cell.dose,cell.toughness,cell.kinetic)&&!cell.state.isAir())commits.add(cell);
                commits.sort(Comparator.comparingDouble(this::distanceSquared)
                    .thenComparingLong(c->DestructionMath.mix(c.ref.position()^request.seed()^c.ref.shipId())));
            }
            if(!eventsFiltered){if(!service.filterEvents(level,this)){waits++;return false;}eventsFiltered=true;return false;}
            if(commit<commits.size()){
                var cell=commits.get(commit);
                if(!cell.committed&&!service.commit(level,this,cell)){waits++;return false;}
                cell.committed=true;commit++;
            }
            return commit>=commits.size();
        }
        if(corePending&&!core(service,level))return false;
        if(!jetPending&&bfPending&&!backface(service,level))return false;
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
        if(!cell.shape.isEmpty()&&next>t)hits.add(new DestructionRayHit(cell,t,next-t));
        t=next;cellSteps++;
        if(axis==0)cellX+=dir.x>0?1:-1;else if(axis==1)cellY+=dir.y>0?1:-1;else cellZ+=dir.z>0?1:-1;
        return false;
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
        if(!cell.shape.isEmpty()&&!cell.fluid&&!cell.state.isAir()&&cell.hardness<Double.MAX_VALUE){
            double d=Math.sqrt(centre.subtract(frame.origin).lengthSqr());
            // FX-02: the shot line is the projectile's real travel (incident), never the cone/jet direction, which
            // can point at a target ship's centre. Unknown incident: look back towards the impact point.
            Vec3 shot=request.incident()==null||request.incident().lengthSqr()<1e-12?null:frame.vector(request.incident().normalize());
            // Shot line known: walk back against it for up to r. Otherwise look back towards the impact point.
            Vec3 back=shot!=null?shot.scale(-1):(d<1e-6?null:frame.origin.subtract(centre).scale(1/d));
            double front=back==null?0:armourInFront(service,level,frame,centre,back,shot!=null?r:d);
            if(Double.isNaN(front)){waits++;return false;}
            cell.dose+=DestructionMath.coreLayerDose(request.profile().power(),d,r,front,cell.toughness);
            if(cell.dose>0&&cell.dose>=10*cell.toughness)cell.bored=true;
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
                if(!c.shape.isEmpty()&&!c.state.isAir()){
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
        if(bfQueue.isEmpty()||bfVisits>=BackfaceMath.MAX_VISITS){bfPending=false;bfDone=true;bfFire=true;return true;}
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
            if(budget>=cost){cell.dose+=10*tough+1;cell.bored=true;budget-=cost;}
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

    CompoundTag save(){
        CompoundTag n=new CompoundTag();var r=request;var p=r.profile();
        n.putUUID("id",r.id());if(r.source()!=null)n.putUUID("source",r.source());if(r.owner()!=null)n.putUUID("owner",r.owner());
        n.putLong("seed",r.seed());DestructionDomain.put(n,"center",r.center());DestructionDomain.put(n,"direction",r.direction());if(r.incident()!=null)DestructionDomain.put(n,"incident",r.incident());n.putString("snap",r.snapshot()==null?"none":r.snapshot());
        n.putDouble("power",p.power());n.putDouble("radius",p.radius());n.putInt("rays",p.rays());n.putDouble("directional",p.directional());
        n.putDouble("penetration",p.penetration());n.putBoolean("jet",jetPending);n.putBoolean("core",corePending);n.putInt("coreIndex",coreIndex);
        n.putBoolean("bf",bfPending);n.putBoolean("bfFound",bfFound);n.putBoolean("bfDone",bfDone);n.putLong("bfShip",bfShip);
        if(bfCenter!=null)DestructionDomain.put(n,"bfC",bfCenter);n.putDouble("bfR",bfR);n.putDouble("bfK",bfK);n.putDouble("bfRem",bfRem);n.putString("bfWhy",bfWhy);
        ListTag soft=new ListTag();for(var entry:bfSoft.entrySet()){
            CompoundTag a=new CompoundTag();a.putString("dim",entry.getKey().dimension());a.putLong("ship",entry.getKey().shipId());a.putLong("section",entry.getKey().position());a.putByteArray("bits",entry.getValue().toByteArray());soft.add(a);
        }n.put("bfSoft",soft);
        n.putInt("ray",ray);n.putBoolean("filtered",eventsFiltered);n.putLong("created",createdTick);n.putLong("waits",waits);n.putLong("notBefore",notBeforeTick);
        n.putBoolean("secondary",secondaryPending);n.putBoolean("contact",contact);
        if(deferredCookoff!=null){n.putString("cookoffDim",deferredCookoff.dimension());n.putLong("cookoffShip",deferredCookoff.shipId());n.putLong("cookoffPos",deferredCookoff.position());}
        ListTag ds=new ListTag();for(var d:domains)ds.add(d.save());n.put("domains",ds);
        ListTag ps=new ListTag();for(long id:pendingShips){CompoundTag a=new CompoundTag();a.putLong("id",id);ps.add(a);}n.put("pendingShips",ps);
        ListTag cs=new ListTag();for(var c:cells.values()){
            CompoundTag a=new CompoundTag();a.putString("dim",c.ref.dimension());a.putLong("ship",c.ref.shipId());a.putLong("pos",c.ref.position());
            a.put("state",NbtUtils.writeBlockState(c.state));a.putDouble("hardness",c.hardness);a.putBoolean("fluid",c.fluid);
            a.putDouble("toughness",c.toughness);a.putBoolean("bored",c.bored);
            a.putDouble("dose",c.dose);a.putBoolean("committed",c.committed);a.putBoolean("stale",c.stale);
            a.putBoolean("kinetic",c.kinetic);
            ListTag boxes=new ListTag();for(var b:c.shape){CompoundTag bn=new CompoundTag();DestructionDomain.put(bn,"a",new Vec3(b.minX,b.minY,b.minZ));DestructionDomain.put(bn,"b",new Vec3(b.maxX,b.maxY,b.maxZ));boxes.add(bn);}a.put("shape",boxes);cs.add(a);
        }n.put("cells",cs);
        ListTag air=new ListTag();for(var entry:airSections.entrySet()){
            CompoundTag a=new CompoundTag();a.putString("dim",entry.getKey().dimension());a.putLong("ship",entry.getKey().shipId());a.putLong("section",entry.getKey().position());a.putByteArray("bits",entry.getValue().toByteArray());air.add(a);
        }n.put("air",air);return n;
    }

    static DestructionJob load(CompoundTag n,ServerLevel level){
        var profile=new WarheadDestructionProfile(n.getDouble("power"),n.getDouble("radius"),n.getInt("rays"),n.getDouble("directional"),
            Math.max(0,Math.min(400,n.getDouble("penetration"))));
        var request=new DestructionRequest(n.getUUID("id"),n.hasUUID("source")?n.getUUID("source"):null,n.hasUUID("owner")?n.getUUID("owner"):null,n.getLong("seed"),DestructionDomain.get(n,"center"),DestructionDomain.get(n,"direction"),profile,n.contains("incidentX")?DestructionDomain.get(n,"incident"):null,n.contains("snap")?n.getString("snap"):"none");
        var job=new DestructionJob(request,n.getLong("created"));job.jetPending=n.getBoolean("jet");job.corePending=n.getBoolean("core");job.coreIndex=n.getInt("coreIndex");
        job.bfPending=n.getBoolean("bf");job.bfFound=n.getBoolean("bfFound");job.bfDone=n.getBoolean("bfDone");job.bfShip=n.getLong("bfShip");
        if(n.contains("bfCX"))job.bfCenter=DestructionDomain.get(n,"bfC");job.bfR=n.getDouble("bfR");job.bfK=n.getDouble("bfK");job.bfRem=n.getDouble("bfRem");if(n.contains("bfWhy"))job.bfWhy=n.getString("bfWhy");
        if(job.bfFound&&job.bfCenter==null){job.bfFound=false;job.bfPending=false;}
        for(Tag a:n.getList("bfSoft",Tag.TAG_COMPOUND)){CompoundTag c=(CompoundTag)a;job.bfSoft.put(new DamageCellRef(c.getString("dim"),c.getLong("ship"),c.getLong("section")),BitSet.valueOf(c.getByteArray("bits")));}job.ray=n.getInt("ray");job.eventsFiltered=n.getBoolean("filtered");job.waits=n.getLong("waits");job.notBeforeTick=n.getLong("notBefore");
        job.secondaryPending=n.getBoolean("secondary");job.contact=n.getBoolean("contact");
        if(n.contains("cookoffDim"))job.deferredCookoff=new DamageCellRef(n.getString("cookoffDim"),n.getLong("cookoffShip"),n.getLong("cookoffPos"));
        for(Tag a:n.getList("domains",Tag.TAG_COMPOUND))job.domains.add(DestructionDomain.load((CompoundTag)a));
        for(Tag a:n.getList("pendingShips",Tag.TAG_COMPOUND))job.pendingShips.add(((CompoundTag)a).getLong("id"));
        for(Tag a:n.getList("air",Tag.TAG_COMPOUND)){CompoundTag c=(CompoundTag)a;job.airSections.put(new DamageCellRef(c.getString("dim"),c.getLong("ship"),c.getLong("section")),BitSet.valueOf(c.getByteArray("bits")));}
        for(Tag a:n.getList("cells",Tag.TAG_COMPOUND)){
            CompoundTag c=(CompoundTag)a;List<AABB> boxes=new ArrayList<>();
            for(Tag b:c.getList("shape",Tag.TAG_COMPOUND))boxes.add(new AABB(DestructionDomain.get((CompoundTag)b,"a"),DestructionDomain.get((CompoundTag)b,"b")));
            var ref=new DamageCellRef(c.getString("dim"),c.getLong("ship"),c.getLong("pos"));
            var state=NbtUtils.readBlockState(level.registryAccess().lookupOrThrow(Registries.BLOCK),c.getCompound("state"));
            var cell=new DestructionCell(ref,state,0,c.getDouble("hardness"),boxes,c.getBoolean("fluid"),c.getDouble("toughness"));
            cell.bored=c.getBoolean("bored");cell.dose=c.getDouble("dose");cell.committed=c.getBoolean("committed");cell.stale=c.getBoolean("stale");job.cells.put(ref,cell);
            cell.kinetic=c.getBoolean("kinetic");
        }
        // An unfinished ray has not deposited any energy. Restart it against the saved snapshots.
        return job;
    }
}
