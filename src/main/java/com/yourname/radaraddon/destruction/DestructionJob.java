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
    // Single-cell heat/kinetic job; later contacts on the same cell add dose here instead of queueing.
    boolean contact;
    // Ships confirmed deleted during this event; their cells read as empty/stale. Rechecked after reload.
    final Set<Long> goneShips=new HashSet<>();
    final Map<Long,Integer> shipWaits=new HashMap<>();
    long createdTick, waits, notBeforeTick;
    private final double[] directionBuffer = new double[3];
    private Vec3 worldDirection,localDirection;
    // Integer DDA cursor. Never re-derive the cell from origin+dir*t: at VS shipyard
    // coordinates (~2.8e7) that rounding stalls on a face. Transient; a reload restarts the ray.
    private int cellX,cellY,cellZ,cellSteps,cellLimit;

    DestructionJob(DestructionRequest request,long tick){this.request=request;createdTick=tick;}

    /** Later overlapping blast waits until every earlier job has left the queue. */
    static boolean heldBack(ArrayDeque<DestructionJob> queue,DestructionJob job){
        if(job.ray>0||job.t>=0||job.commits!=null)return false;
        double ar=job.request.profile().radius();Vec3 a=job.request.center();
        for(DestructionJob earlier:queue){
            if(earlier==job)return false;
            double br=earlier.request.profile().radius();Vec3 b=earlier.request.center();
            if(DestructionSchedule.boxesOverlap(a.x,a.y,a.z,ar,b.x,b.y,b.z,br))return true;
        }
        return false;
    }

    /** One voxel visit, one ray reduction, or one commit. No unbounded world scan in a step. */
    boolean step(WeaponDestructionService service,ServerLevel level){
        if(deferredCookoff!=null&&!service.prepareCookoff(level,this)){waits++;return false;}
        if(!pendingShips.isEmpty()&&!service.resolveDomains(level,this)){waits++;return false;}
        if(secondaryPending){secondaryPending=false;service.secondary(level,this);return false;}
        if(ray>=request.profile().rays()) {
            if(commits==null){
                commits=new ArrayList<>();
                for(var cell:cells.values())if(cell.dose>=1&&!cell.state.isAir())commits.add(cell);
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
        if(worldDirection==null){
            DestructionMath.direction(ray,request.profile().rays(),request.seed(),directionBuffer);
            worldDirection=new Vec3(directionBuffer[0],directionBuffer[1],directionBuffer[2]);
        }
        Vec3 direction=worldDirection;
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
                    cell.dose+=dose*DestructionMath.noise(p.x,p.y,p.z,request.seed());
                }
                energy=DestructionMath.remaining(energy,0,cell.hardness,hit.length());
                previous=Math.max(previous,hit.entry()+hit.length());
            }
            hits.clear();ray++;domain=0;t=-1;worldDirection=null;localDirection=null;return false;
        }
        var frame=domains.get(domain);
        if(localDirection==null)localDirection=frame.vector(direction);
        Vec3 dir=localDirection;
        if(t<0){
            double[] interval=interval(frame.origin,dir,frame.bounds,0,request.profile().radius());
            if(interval==null){domain++;localDirection=null;return false;}
            t=interval[0];end=interval[1];
            BlockPos start=BlockPos.containing(frame.origin.add(dir.scale(t+1e-7)));
            cellX=start.getX();cellY=start.getY();cellZ=start.getZ();cellSteps=0;
            // A segment of length L crosses at most |dx|+|dy|+|dz|+3 <= sqrt(3)L+3 cells.
            cellLimit=(int)Math.ceil((end-t)*1.75)+4;
        }
        if(t>=DestructionSchedule.maxRayTravel(request.profile().power(),request.profile().directional())){domain++;t=-1;localDirection=null;return false;}
        if(t>=end-1e-8||cellSteps>cellLimit){domain++;t=-1;localDirection=null;return false;}
        BlockPos pos=new BlockPos(cellX,cellY,cellZ);
        double bx=DestructionMath.nextBoundary(frame.origin.x,dir.x,cellX),by=DestructionMath.nextBoundary(frame.origin.y,dir.y,cellY),
            bz=DestructionMath.nextBoundary(frame.origin.z,dir.z,cellZ);
        int axis=bx<=by&&bx<=bz?0:by<=bz?1:2;
        // Rounding may put a face at or behind t; the cell still advances, so progress is guaranteed.
        double next=Math.max(t,Math.min(end,Math.min(bx,Math.min(by,bz))));
        DestructionCell cell=service.sample(level,this,frame,pos);
        if(cell==null){waits++;return false;}
        for(AABB box:cell.shape){
            if(box.minX==0&&box.minY==0&&box.minZ==0&&box.maxX==1&&box.maxY==1&&box.maxZ==1){
                hits.add(new DestructionRayHit(cell,t,next-t));continue;
            }
            double[] clip=interval(frame.origin,dir,box.move(pos),t,next);
            if(clip!=null&&clip[1]>clip[0])hits.add(new DestructionRayHit(cell,clip[0],clip[1]-clip[0]));
        }
        t=next;cellSteps++;
        if(axis==0)cellX+=dir.x>0?1:-1;else if(axis==1)cellY+=dir.y>0?1:-1;else cellZ+=dir.z>0?1:-1;
        return false;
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
        CompoundTag n=header();
        n.putInt("fmt",2);
        // Contact jobs never enter the ray phase; keep the open cell so accumulated dose survives reload.
        List<DestructionCell> table=commits!=null?commits:contact&&!cells.isEmpty()?new ArrayList<>(cells.values()):null;
        boolean commitPhase=table!=null;
        n.putBoolean("commitPhase",commitPhase);
        if(!commitPhase){n.putInt("ray",0);return n;}
        n.putInt("ray",ray);n.putInt("commit",commit);n.putBoolean("filtered",eventsFiltered);
        int m=table.size();
        long[] pos=new long[m],ship=new long[m];int[] doseBits=new int[m],dimIndex=new int[m];
        List<String> dims=new ArrayList<>();ListTag states=new ListTag();byte[] kinetic=new byte[m],committed=new byte[m],stale=new byte[m];
        for(int i=0;i<m;i++){
            DestructionCell c=table.get(i);
            pos[i]=c.ref.position();ship[i]=c.ref.shipId();doseBits[i]=Float.floatToIntBits((float)c.dose);
            dimIndex[i]=dimIndex(dims,c.ref.dimension());
            states.add(NbtUtils.writeBlockState(c.state));
            kinetic[i]=c.kinetic?(byte)1:0;
            committed[i]=c.committed?(byte)1:0;
            stale[i]=c.stale?(byte)1:0;
        }
        n.putLongArray("pos",pos);n.putLongArray("ship",ship);n.putIntArray("doseBits",doseBits);n.putIntArray("dimIndex",dimIndex);
        ListTag dimTags=new ListTag();for(String dim:dims){CompoundTag a=new CompoundTag();a.putString("dim",dim);dimTags.add(a);}n.put("dims",dimTags);
        n.put("state",states);n.putByteArray("kinetic",kinetic);n.putByteArray("committed",committed);n.putByteArray("stale",stale);return n;
    }

    private CompoundTag header(){
        CompoundTag n=new CompoundTag();var r=request;var p=r.profile();
        n.putUUID("id",r.id());if(r.source()!=null)n.putUUID("source",r.source());if(r.owner()!=null)n.putUUID("owner",r.owner());
        n.putLong("seed",r.seed());DestructionDomain.put(n,"center",r.center());DestructionDomain.put(n,"direction",r.direction());
        n.putDouble("power",p.power());n.putDouble("radius",p.radius());n.putInt("rays",p.rays());n.putDouble("directional",p.directional());
        n.putLong("created",createdTick);n.putLong("waits",waits);n.putLong("notBefore",notBeforeTick);
        n.putBoolean("secondary",secondaryPending);n.putBoolean("contact",contact);
        if(deferredCookoff!=null){n.putString("cookoffDim",deferredCookoff.dimension());n.putLong("cookoffShip",deferredCookoff.shipId());n.putLong("cookoffPos",deferredCookoff.position());}
        ListTag ds=new ListTag();for(var d:domains)ds.add(d.save());n.put("domains",ds);
        ListTag ps=new ListTag();for(long id:pendingShips){CompoundTag a=new CompoundTag();a.putLong("id",id);ps.add(a);}n.put("pendingShips",ps);
        return n;
    }

    private static int dimIndex(List<String> dims,String dim){
        int at=dims.indexOf(dim);if(at>=0)return at;dims.add(dim);return dims.size()-1;
    }

    static DestructionJob load(CompoundTag n,ServerLevel level){
        if(n.getInt("fmt")==2)return loadCompact(n,level);
        return loadSnapshots(n,level);
    }

    private static DestructionJob loadCompact(CompoundTag n,ServerLevel level){
        DestructionJob job=blank(n,level);
        for(Tag a:n.getList("domains",Tag.TAG_COMPOUND))job.domains.add(DestructionDomain.load((CompoundTag)a));
        for(Tag a:n.getList("pendingShips",Tag.TAG_COMPOUND))job.pendingShips.add(((CompoundTag)a).getLong("id"));
        if(!n.getBoolean("commitPhase")){job.ray=0;return job;}
        job.ray=n.getInt("ray");job.commit=n.getInt("commit");job.eventsFiltered=n.getBoolean("filtered");
        long[] pos=n.getLongArray("pos"),ship=n.getLongArray("ship");int[] doseBits=n.getIntArray("doseBits"),dimIndex=n.getIntArray("dimIndex");
        ListTag dims=n.getList("dims",Tag.TAG_COMPOUND),states=n.getList("state",Tag.TAG_COMPOUND);byte[] kinetic=n.getByteArray("kinetic");
        job.commits=new ArrayList<>(pos.length);
        byte[] committed=n.getByteArray("committed"),stale=n.getByteArray("stale");
        for(int i=0;i<pos.length;i++){
            String dim=i<dimIndex.length&&dimIndex[i]>=0&&dimIndex[i]<dims.size()?dims.getCompound(dimIndex[i]).getString("dim"):"";
            var ref=new DamageCellRef(dim,i<ship.length?ship[i]:0,pos[i]);
            var state=NbtUtils.readBlockState(level.registryAccess().lookupOrThrow(Registries.BLOCK),i<states.size()?states.getCompound(i):new CompoundTag());
            var cell=new DestructionCell(ref,state,0,0,List.of(),false);
            cell.dose=i<doseBits.length?Float.intBitsToFloat(doseBits[i]):0;
            cell.kinetic=i<kinetic.length&&kinetic[i]!=0;
            // Per-cell flags: plugin-filtered cells sit past the cursor and must not become a live blast after reload.
            cell.committed=committed.length==pos.length?committed[i]!=0:i<job.commit;
            cell.stale=stale.length==pos.length&&stale[i]!=0;
            job.commits.add(cell);job.cells.put(ref,cell);
        }
        return job;
    }

    private static DestructionJob loadSnapshots(CompoundTag n,ServerLevel level){
        DestructionJob job=blank(n,level);
        job.ray=n.getInt("ray");job.eventsFiltered=n.getBoolean("filtered");
        if(n.contains("cookoffDim"))job.deferredCookoff=new DamageCellRef(n.getString("cookoffDim"),n.getLong("cookoffShip"),n.getLong("cookoffPos"));
        for(Tag a:n.getList("domains",Tag.TAG_COMPOUND))job.domains.add(DestructionDomain.load((CompoundTag)a));
        for(Tag a:n.getList("pendingShips",Tag.TAG_COMPOUND))job.pendingShips.add(((CompoundTag)a).getLong("id"));
        for(Tag a:n.getList("air",Tag.TAG_COMPOUND)){CompoundTag c=(CompoundTag)a;job.airSections.put(new DamageCellRef(c.getString("dim"),c.getLong("ship"),c.getLong("section")),BitSet.valueOf(c.getByteArray("bits")));}
        for(Tag a:n.getList("cells",Tag.TAG_COMPOUND)){
            CompoundTag c=(CompoundTag)a;List<AABB> boxes=new ArrayList<>();
            for(Tag b:c.getList("shape",Tag.TAG_COMPOUND))boxes.add(new AABB(DestructionDomain.get((CompoundTag)b,"a"),DestructionDomain.get((CompoundTag)b,"b")));
            var ref=new DamageCellRef(c.getString("dim"),c.getLong("ship"),c.getLong("pos"));
            var state=NbtUtils.readBlockState(level.registryAccess().lookupOrThrow(Registries.BLOCK),c.getCompound("state"));
            var cell=new DestructionCell(ref,state,0,c.getDouble("hardness"),boxes,c.getBoolean("fluid"));
            cell.dose=c.getDouble("dose");cell.committed=c.getBoolean("committed");cell.stale=c.getBoolean("stale");job.cells.put(ref,cell);
            cell.kinetic=c.getBoolean("kinetic");
        }
        return job;
    }

    private static DestructionJob blank(CompoundTag n,ServerLevel level){
        var profile=new WarheadDestructionProfile(n.getDouble("power"),n.getDouble("radius"),n.getInt("rays"),n.getDouble("directional"));
        var request=new DestructionRequest(n.getUUID("id"),n.hasUUID("source")?n.getUUID("source"):null,n.hasUUID("owner")?n.getUUID("owner"):null,n.getLong("seed"),DestructionDomain.get(n,"center"),DestructionDomain.get(n,"direction"),profile);
        var job=new DestructionJob(request,n.getLong("created"));
        job.waits=n.getLong("waits");job.notBeforeTick=n.getLong("notBefore");
        job.secondaryPending=n.getBoolean("secondary");job.contact=n.getBoolean("contact");
        if(n.contains("cookoffDim"))job.deferredCookoff=new DamageCellRef(n.getString("cookoffDim"),n.getLong("cookoffShip"),n.getLong("cookoffPos"));
        return job;
    }
}
