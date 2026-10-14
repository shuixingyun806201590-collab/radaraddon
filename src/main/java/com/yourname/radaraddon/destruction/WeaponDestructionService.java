package com.yourname.radaraddon.destruction;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.munitions.WeaponFxGate;
import com.yourname.radaraddon.munition.terrain.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.radionet.MiluStrikeOps;
import com.yourname.radaraddon.strike.StrikeZoneOps;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.*;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import rbasamoyai.createbigcannons.CreateBigCannons;
import rbasamoyai.createbigcannons.block_armor_properties.BlockArmorPropertiesHandler;
import rbasamoyai.createbigcannons.config.CBCConfigs;
import java.util.*;

/** Own-weapon block settlement. No entity damage and no secondary vanilla/CBC explosions. */
@Mod.EventBusSubscriber(modid=RadarAddonMod.MOD_ID)
public final class WeaponDestructionService extends SavedData {
    private static final Map<ServerLevel,WeaponDestructionService> LIVE=new IdentityHashMap<>();
    private static final String KEY="radaraddon_weapon_destruction_v1";
    private static final int MAX_VISITS=32768,MAX_COMMITS=384,ACTIVE_PER_DIMENSION=8;
    private static final long MAX_NANOS=4_000_000L;
    // Step attempts a listed ship may block an event without world bounds/transform before its domain is dropped.
    private static final long SHIP_FRAME_WAIT_LIMIT=100;
    private static int roundRobin;
    private static final DestructionCell EMPTY=new DestructionCell(new DamageCellRef("",0,0),Blocks.AIR.defaultBlockState(),0,0,List.of(),false);
    final ArrayDeque<DestructionJob> jobs=new ArrayDeque<>();
    final LinkedHashSet<UUID> completed=new LinkedHashSet<>();
    // Open contact job per cell. Fire/CIWS call every tick; one job accumulates instead of flooding the queue.
    private final Map<DamageCellRef,DestructionJob> pendingContacts=new HashMap<>();
    private final DestructionShipIndex shipIndex=new DestructionShipIndex();
    // Raw tag of a store this version cannot read; re-saved as-is so a newer mod version keeps its data.
    private CompoundTag unreadable;
    private final long[] timings=new long[512];
    private int timingCount,timingCursor;
    long submitted,finished,duplicates,unknown,applied,stale,shipTimeouts,faulted,lastNanos,maxNanos,lastVisits,lastCommits,maxDelay;

    public static WeaponDestructionService get(ServerLevel level){
        return LIVE.computeIfAbsent(level,l->l.getDataStorage().computeIfAbsent(n->load(n,l),WeaponDestructionService::new,KEY));
    }
    public static List<Object> shipCandidates(ServerLevel level,AABB area){return get(level).shipIndex.query(level,area);}

    public static void cookoff(ServerLevel level,BlockPos localOrigin,double power,double radius,int pulses,int gap){
        Vec3 world=Vec3.atCenterOf(localOrigin);Object ship=VsPhysics.shipAt(level,localOrigin);
        if(ship!=null){world=VsPhysics.pointToWorld(ship,world,false);if(world==null)return;}
        var service=get(level);
        for(int i=0;i<pulses;i++){
            UUID id=UUID.randomUUID();var request=new DestructionRequest(id,null,null,id.getLeastSignificantBits(),world,Vec3.ZERO,
                new WarheadDestructionProfile(Math.min(40,Math.max(1,power)),Math.min(48,radius),1536,0));
            var job=new DestructionJob(request,level.getGameTime());job.randomId=true;
            job.deferredCookoff=new DamageCellRef(level.dimension().location().toString(),ship==null?0:VsPhysics.shipId(ship),localOrigin.asLong());
            job.notBeforeTick=level.getGameTime()+1L+i*gap;service.jobs.add(job);service.submitted++;service.setDirty();
        }
    }

    /** Exact-cell damage for heat and a resolved kinetic contact. Position is a storage cell,
     * never a guessed world coordinate. The caller owns penetration energy, this owns settlement. */
    public static boolean damageCell(ServerLevel level,BlockPos pos,double amount,boolean immediate){
        if(!level.getServer().isSameThread())throw new IllegalStateException("Contact damage requires server thread");
        if(amount<1||!Double.isFinite(amount)||!VsPhysics.isLiveLevel(level)
            ||level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4)==null)return false;
        Object ship=VsPhysics.shipAt(level,pos);Vec3 world=Vec3.atCenterOf(pos);
        if(ship!=null){world=VsPhysics.pointToWorld(ship,world,false);if(world==null)return false;}
        var id=UUID.randomUUID();var request=new DestructionRequest(id,null,null,id.getLeastSignificantBits(),world,Vec3.ZERO,WarheadDestructionProfile.he(1));
        var service=get(level);var job=new DestructionJob(request,level.getGameTime());
        var domain=ship==null?DestructionDomain.terrain(level,world):DestructionDomain.ship(level,ship,world);
        if(domain==null||!allowedContact())return false;
        var key=new DamageCellRef(domain.dimension,domain.shipId,pos.asLong());
        if(!immediate){
            var open=service.pendingContacts.get(key);var queued=open==null?null:open.cells.get(key);
            if(queued!=null&&!queued.committed&&!queued.stale&&queued.state==level.getBlockState(pos)){
                queued.dose+=amount;service.setDirty();return true;
            }
        }
        job.domains.add(domain);
        var cell=service.sample(level,job,domain,pos);if(cell==null||cell==EMPTY||cell.hardness==Double.MAX_VALUE)return false;
        cell.dose=amount;cell.kinetic=true;job.ray=request.profile().rays();job.contact=true;
        if(MinecraftForge.EVENT_BUS.post(new ExplosionEvent.Start(level,descriptor(level,request,domain.origin))))return false;
        if(immediate){
            job.commits=new ArrayList<>(List.of(cell));service.filterEvents(level,job);
            if(!cell.committed)service.commit(level,job,cell);
            return level.getBlockState(pos).isAir();
        }
        service.jobs.add(job);service.pendingContacts.put(key,job);service.submitted++;service.setDirty();return true;
    }

    public boolean submit(ServerLevel level,DestructionRequest request){
        return submit(level,request,false,true,false);
    }
    /** randomId: the id was generated for this call and is never resubmitted, so it is not remembered. */
    boolean submit(ServerLevel level,DestructionRequest request,boolean startChecked,boolean blocksAllowed,boolean randomId){
        if(!level.getServer().isSameThread())throw new IllegalStateException("Destruction must be submitted on server thread");
        if(completed.contains(request.id())||jobs.stream().anyMatch(j->j.request.id().equals(request.id()))){duplicates++;return false;}
        if(!VsPhysics.isLiveLevel(level))return false;
        var explosion=descriptor(level,request,request.center());
        if(!startChecked&&MinecraftForge.EVENT_BUS.post(new ExplosionEvent.Start(level,explosion))){if(!randomId){remember(request.id());setDirty();}return false;}
        var job=new DestructionJob(request,level.getGameTime());job.randomId=randomId;job.domains.add(DestructionDomain.terrain(level,request.center()));
        job.secondaryPending=true;job.notBeforeTick=level.getGameTime()+1;
        if(!allowed()||!blocksAllowed){job.ray=request.profile().rays();jobs.add(job);submitted++;setDirty();return true;}
        captureShips(level,job);
        jobs.add(job);submitted++;setDirty();return true;
    }

    private void captureShips(ServerLevel level,DestructionJob job){
        var request=job.request;
        AABB area=new AABB(request.center(),request.center()).inflate(request.profile().radius());
        for(Object ship:shipIndex.query(level,area)){
            AABB box=DestructionShipIndex.bounds(ship);
            if(box==null){job.pendingShips.add(VsPhysics.shipId(ship));continue;}
            if(!box.intersects(area))continue;
            var frame=DestructionDomain.ship(level,ship,request.center());
            if(frame!=null)job.domains.add(frame);
            else job.pendingShips.add(VsPhysics.shipId(ship));
        }
    }
    boolean prepareCookoff(ServerLevel root,DestructionJob job){
        var ref=job.deferredCookoff;ServerLevel level=dimension(root,ref.dimension());
        if(level==null)return false;
        Vec3 center=Vec3.atCenterOf(ref.pos());
        if(ref.shipId()!=0){
            Object ship=VsPhysics.shipById(level,ref.shipId());
            if(ship==null){
                // Magazine's ship was destroyed/recycled: its remaining pulses have nowhere to happen.
                if(shipGone(level,job,ref.shipId())){job.deferredCookoff=null;job.ray=job.request.profile().rays();return true;}
                unknown++;return false;
            }
            center=VsPhysics.pointToWorld(ship,center,false);if(center==null){unknown++;return false;}
        }
        var old=job.request;job.request=new DestructionRequest(old.id(),old.source(),old.owner(),old.seed(),center,old.direction(),old.profile());
        job.domains.add(DestructionDomain.terrain(level,center));job.deferredCookoff=null;
        if(MinecraftForge.EVENT_BUS.post(new ExplosionEvent.Start(level,descriptor(level,job.request,center)))){job.ray=old.profile().rays();return true;}
        job.secondaryPending=true;
        if(allowed())captureShips(level,job);else job.ray=old.profile().rays();
        return true;
    }

    void secondary(ServerLevel level,DestructionJob job){
        Entity source=job.request.source()==null?null:level.getEntity(job.request.source());
        com.yourname.radaraddon.combat.MunitionAirburst.onBlast(level,job.request.center(),(float)job.request.profile().power(),source);
        com.yourname.radaraddon.strike.StrikeZoneOps.onForgeExplosion(level,descriptor(level,job.request,job.request.center()));
    }

    boolean resolveDomains(ServerLevel level,DestructionJob job){
        var iterator=job.pendingShips.iterator();
        while(iterator.hasNext()){
            long id=iterator.next();Object ship=VsPhysics.shipById(level,id);
            if(ship==null){
                if(VsPhysics.allShips(level).stream().noneMatch(s->VsPhysics.shipId(s)==id)){iterator.remove();continue;}
                unknown++;return false;
            }
            AABB bounds=DestructionShipIndex.bounds(ship);
            if(bounds==null){if(frameWaitExpired(level,job,id,"world bounds")){iterator.remove();continue;}unknown++;return false;}
            if(bounds.intersects(new AABB(job.request.center(),job.request.center()).inflate(job.request.profile().radius()))){
                var frame=DestructionDomain.ship(level,ship,job.request.center());
                if(frame==null){if(frameWaitExpired(level,job,id,"transform")){iterator.remove();continue;}unknown++;return false;}
                job.domains.add(frame);
            }
            iterator.remove();job.shipWaitFrom=-1;
        }
        return true;
    }

    /** A loaded ship that never yields bounds/transform must not hold the whole blast (terrain too) forever. */
    private boolean frameWaitExpired(ServerLevel level,DestructionJob job,long shipId,String missing){
        if(job.shipWaitFrom<0){job.shipWaitFrom=job.waits;return false;}
        if(job.waits-job.shipWaitFrom<SHIP_FRAME_WAIT_LIMIT)return false;
        RadarAddonMod.LOGGER.warn("[weapon-destruction] event {} in {}: ship {} has no {} after {} attempts; settling without that ship",
            job.request.id(),level.dimension().location(),shipId,missing,job.waits-job.shipWaitFrom);
        job.shipWaitFrom=-1;shipTimeouts++;return true;
    }

    /** True only when VS no longer lists the ship; an unloaded ship keeps waiting. */
    static boolean shipGone(ServerLevel level,DestructionJob job,long shipId){
        if(shipId==0)return false;
        if(job.goneShips.contains(shipId))return true;
        if(VsPhysics.shipById(level,shipId)!=null||VsPhysics.allShips(level).stream().anyMatch(s->VsPhysics.shipId(s)==shipId))return false;
        job.goneShips.add(shipId);return true;
    }

    static ServerLevel dimension(ServerLevel root,String name){
        return root.getServer().getLevel(ResourceKey.create(Registries.DIMENSION,new ResourceLocation(name)));
    }

    DestructionCell sample(ServerLevel root,DestructionJob job,DestructionDomain domain,BlockPos pos){
        var ref=new DamageCellRef(domain.dimension,domain.shipId,pos.asLong());
        var cached=job.cells.get(ref);if(cached!=null)return cached;
        if(job.wasAir(domain,pos))return EMPTY;
        ServerLevel level=dimension(root,domain.dimension);
        if(level==null)return null;
        if(!level.isOutsideBuildHeight(pos)&&!ready(level,job,domain.shipId,pos)){
            if(shipGone(level,job,domain.shipId)){job.rememberAir(domain,pos);return EMPTY;}
            return null;
        }
        var state=level.isOutsideBuildHeight(pos)?Blocks.AIR.defaultBlockState():level.getBlockState(pos);
        // Ship storage voxels are sampled only in their explicit ship domain.
        if(domain.shipId==0&&VsPhysics.shipAt(level,pos)!=null)state=Blocks.AIR.defaultBlockState();
        if(state.isAir()){job.rememberAir(domain,pos);return EMPTY;}
        List<AABB> boxes=state.getCollisionShape(level,pos).toAabbs();
        boolean fluid=!state.getFluidState().isEmpty()&&boxes.isEmpty();
        if(fluid&&boxes.isEmpty())boxes=List.of(new AABB(0,0,0,1,1,1));
        else if(!state.isAir()&&boxes.isEmpty())boxes=state.getShape(level,pos).toAabbs();
        double hardness=0;
        if(!boxes.isEmpty()){
            if(fluid)hardness=1.2; // Separate propagation attenuation, never an underwater cavity fill.
            else if(state.getDestroySpeed(level,pos)<0)hardness=Double.MAX_VALUE;
            else {
                WeaponFxGate.enterBlockFx();
                try{hardness=BlockArmorPropertiesHandler.getProperties(state).hardness(level,state,pos,true);}
                finally{WeaponFxGate.leaveBlockFx();}
                if(!Double.isFinite(hardness)||hardness<0)hardness=Math.max(.3,Math.max(state.getDestroySpeed(level,pos),state.getBlock().getExplosionResistance()/5));
            }
        }
        var cell=new DestructionCell(ref,state,0,hardness,boxes,fluid);job.cells.put(ref,cell);return cell;
    }

    private boolean ready(ServerLevel level,DestructionJob job,long shipId,BlockPos pos){
        if(level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4)!=null)return true;
        unknown++;
        if(shipId==0)AmmoChunkLeases.request(level,job.request.id(),new ChunkPos(pos),LeasePurpose.EVENT);
        return false;
    }

    boolean filterEvents(ServerLevel root,DestructionJob job){
        for(var cell:job.commits){
            if(cell.committed||cell.stale)continue;
            ServerLevel level=dimension(root,cell.ref.dimension());
            if(level==null)return false;
            if(!ready(level,job,cell.ref.shipId(),cell.ref.pos())){
                if(shipGone(level,job,cell.ref.shipId())){cell.stale=true;continue;}
                return false;
            }
        }
        // Preserve Forge's affected-block filtering; never execute explode()/finalizeExplosion().
        for(var frame:job.domains){
            ServerLevel level=dimension(root,frame.dimension);if(level==null)continue;
            var explosion=descriptor(level,job.request,frame.origin);
            for(var cell:job.commits)if(cell.ref.shipId()==frame.shipId&&cell.ref.dimension().equals(frame.dimension)&&!cell.committed)
                explosion.getToBlow().add(cell.ref.pos());
            MinecraftForge.EVENT_BUS.post(new ExplosionEvent.Detonate(level,explosion,new ArrayList<>()));
            Set<BlockPos> retained=new HashSet<>(explosion.getToBlow());
            for(var cell:job.commits)if(cell.ref.shipId()==frame.shipId&&cell.ref.dimension().equals(frame.dimension)&&!retained.contains(cell.ref.pos()))cell.committed=true;
            // ServerEvents skips DestructionExplosion, so blast integrity damage (rotors) is applied here once.
            for(var cell:job.commits)if(!cell.kinetic&&!cell.committed&&!cell.stale&&cell.ref.shipId()==frame.shipId&&cell.ref.dimension().equals(frame.dimension))
                com.yourname.radaraddon.ship.AirshipCombatHooks.onExplosionAffect(level,cell.ref.pos(),0.28f);
        }
        return true;
    }

    boolean commit(ServerLevel root,DestructionJob job,DestructionCell cell){
        if(cell.stale||!(cell.kinetic?allowedContact():allowed())){stale++;return true;}
        ServerLevel level=dimension(root,cell.ref.dimension());if(level==null)return false;
        BlockPos pos=cell.ref.pos();
        if(!ready(level,job,cell.ref.shipId(),pos)){
            if(shipGone(level,job,cell.ref.shipId())){stale++;return true;}
            return false;
        }
        if(level.getBlockState(pos)!=cell.state){stale++;return true;}
        Vec3 world=Vec3.atCenterOf(pos);
        if(cell.ref.shipId()!=0){
            Object ship=VsPhysics.shipAt(level,pos);
            if(VsPhysics.shipId(ship)!=cell.ref.shipId()){stale++;return true;}
            world=VsPhysics.pointToWorld(ship,world,false);if(world==null)return false;
        }
        if(!MiluStrikeOps.mayBreakAt(root,world)||StrikeZoneOps.protectsBlocks(root,world.x,world.z)
            ||cell.state.getDestroySpeed(level,pos)<0||cell.fluid||cell.dose<1)return true;
        int added=(int)Math.min(Integer.MAX_VALUE/4,Math.floor(cell.dose));
        WeaponFxGate.enterBlockFx();DestructionParticleBudget.enter();
        try{
            // CBC owns accumulated health, crack sync, restoration and recovery. Standard destroy
            // retains BE cleanup, container drops, neighbour notifications and VS collision updates.
            CreateBigCannons.BLOCK_DAMAGE.damageBlock(pos,added,cell.state,level,(l,p)->{
                if(cell.kinetic)com.yourname.radaraddon.magazine.MagazineBreakCause.markAp(p);
                else com.yourname.radaraddon.magazine.MagazineBreakCause.markBlast(p);
                l.destroyBlock(p,true);
            });
            applied++;
        }finally{DestructionParticleBudget.leave();WeaponFxGate.leaveBlockFx();}
        return true;
    }

    /** Shared protection check for fire/poison surface state changes. */
    public static boolean mayAlterSurface(ServerLevel level,BlockPos pos){
        if(!allowedContact()||!VsPhysics.isLiveLevel(level)||level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4)==null)return false;
        Object ship=VsPhysics.shipAt(level,pos);Vec3 world=Vec3.atCenterOf(pos);
        if(ship!=null){world=VsPhysics.pointToWorld(ship,world,false);if(world==null)return false;}
        return level.getBlockState(pos).getDestroySpeed(level,pos)>=0
            &&MiluStrikeOps.mayBreakAt(level,world)&&!StrikeZoneOps.protectsBlocks(level,world.x,world.z);
    }
    @SubscribeEvent public static void unload(net.minecraftforge.event.level.LevelEvent.Unload event){
        if(event.getLevel() instanceof ServerLevel level){
            var service=LIVE.remove(level);
            if(service!=null)for(var job:service.jobs)AmmoChunkLeases.release(level,job.request.id(),LeasePurpose.EVENT);
        }
    }

    static boolean allowed(){return CBCConfigs.SERVER.munitions.damageRestriction.get().explosiveInteraction()!=Level.ExplosionInteraction.NONE;}
    static boolean allowedContact(){return CBCConfigs.SERVER.munitions.damageRestriction.get()!=rbasamoyai.createbigcannons.config.CBCCfgMunitions.GriefState.NO_DAMAGE;}
    static Explosion descriptor(ServerLevel level,DestructionRequest request,Vec3 center){
        Entity source=request.source()==null?null:level.getEntity(request.source());
        return new DestructionExplosion(level,source,center,(float)request.profile().power());
    }

    /** Called only for successful Level.setBlock. Snapshot geometry stays fixed; replacement loses old dose. */
    public static void blockChanged(Level level,BlockPos pos){
        if(level.isClientSide())return;
        String dim=null;long packed=0;
        for(var service:LIVE.values())if(!service.jobs.isEmpty())for(var job:service.jobs)for(var frame:job.domains){
            // Every server setBlock lands here: allocate only when some job is actually queued.
            if(dim==null){dim=level.dimension().location().toString();packed=pos.asLong();}
            if(!dim.equals(frame.dimension))continue;
            var cell=job.cells.get(new DamageCellRef(dim,frame.shipId,packed));
            if(cell!=null){cell.stale=true;service.setDirty();}
        }
    }

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
        long start=System.nanoTime();List<ServerLevel> levels=new ArrayList<>();
        for(ServerLevel level:event.getServer().getAllLevels())if(VsPhysics.isLiveLevel(level)){get(level);levels.add(level);}
        List<DestructionJob> active=new ArrayList<>();Map<DestructionJob,ServerLevel> owners=new IdentityHashMap<>();
        for(var level:levels){int count=0;for(var job:get(level).jobs){if(job.notBeforeTick>level.getGameTime())continue;if(count++>=ACTIVE_PER_DIMENSION)break;active.add(job);owners.put(job,level);}}
        Set<DestructionJob> blocked=Collections.newSetFromMap(new IdentityHashMap<>());
        int visits=0,commits=0;
        while(!active.isEmpty()&&visits<MAX_VISITS&&commits<MAX_COMMITS&&System.nanoTime()-start<MAX_NANOS){
            int index=Math.floorMod(roundRobin++,active.size());var job=active.get(index);
            if(blocked.size()>=active.size())break;
            if(blocked.contains(job))continue;
            var level=owners.get(job);var service=get(level);long waits=job.waits;
            int before=job.commit;
            boolean done;
            try{done=job.step(service,level);}
            catch(RuntimeException e){
                // A persisted job that throws would crash the server again on every reload. Quarantine it
                // (removed, id remembered like a finished event) and keep the cause with its stack.
                RadarAddonMod.LOGGER.error("[weapon-destruction] event {} in {} threw at ray {}/{} commit {}; job dropped",
                    job.request.id(),level.dimension().location(),job.ray,job.request.profile().rays(),job.commit,e);
                service.faulted++;service.retire(job,levels);active.remove(index);blocked.remove(job);continue;
            }
            visits++;if(job.commit>before)commits++;
            service.setDirty();if(job.waits>waits){blocked.add(job);service.jobs.remove(job);service.jobs.addLast(job);}
            if(done){
                service.finished++;service.retire(job,levels);
                service.maxDelay=Math.max(service.maxDelay,level.getGameTime()-job.createdTick);
                active.remove(index);blocked.remove(job);
            }
        }
        long elapsed=System.nanoTime()-start;
        for(var level:levels){var service=get(level);service.lastNanos=elapsed;service.maxNanos=Math.max(service.maxNanos,elapsed);service.lastVisits=visits;service.lastCommits=commits;if(visits>0){service.timings[service.timingCursor++%512]=elapsed;service.timingCount=Math.min(512,service.timingCount+1);}}
    }

    private void retire(DestructionJob job,List<ServerLevel> levels){
        jobs.remove(job);setDirty();
        // Contact/cookoff/sourceless ids are random and never resubmitted; keeping them would evict terminal/nuke ids.
        if(job.contact)pendingContacts.values().remove(job);
        if(!job.contact&&!job.randomId)remember(job.request.id());
        for(var l:levels)AmmoChunkLeases.release(l,job.request.id(),LeasePurpose.EVENT);
    }

    private void remember(UUID id){completed.add(id);while(completed.size()>8192)completed.remove(completed.iterator().next());}
    public boolean claimTerminal(UUID id){if(completed.contains(id))return false;remember(id);setDirty();return true;}
    public boolean completed(UUID id){return completed.contains(id);}
    @SubscribeEvent public static void stop(ServerStoppedEvent event){LIVE.clear();roundRobin=0;}

    public String diagnostics(){long[] sorted=Arrays.copyOf(timings,timingCount);Arrays.sort(sorted);long p95=timingCount==0?0:sorted[(int)Math.ceil(timingCount*.95)-1];return "jobs="+jobs.size()+" submitted="+submitted+" finished="+finished+" duplicate="+duplicates+" unknown="+unknown+" applied="+applied+" stale="+stale+" shipTimeouts="+shipTimeouts+" faulted="+faulted+" visits="+lastVisits+" commits="+lastCommits+" globalUs="+lastNanos/1000+" activeP95Us="+p95/1000+" maxUs="+maxNanos/1000+" maxDelayTicks="+maxDelay;}

    @Override public CompoundTag save(CompoundTag n){
        // Unreadable (newer/unknown) schema: write the original back untouched instead of an empty store.
        if(unreadable!=null)return unreadable.copy();
        n.putInt("schema",1);ListTag js=new ListTag();for(var job:jobs)js.add(job.save());n.put("jobs",js);
        ListTag ids=new ListTag();for(UUID id:completed){CompoundTag a=new CompoundTag();a.putUUID("id",id);ids.add(a);}n.put("completed",ids);return n;
    }
    private static WeaponDestructionService load(CompoundTag n,ServerLevel level){
        var service=new WeaponDestructionService();
        if(n.getInt("schema")!=1){
            // Throwing here makes vanilla log, start empty and overwrite the file: pending jobs and nuke terminal ids lost.
            RadarAddonMod.LOGGER.error("[weapon-destruction] {} has unsupported schema {}; keeping the saved data unchanged and not resuming its jobs this session",
                level.dimension().location(),n.getInt("schema"));
            service.unreadable=n.copy();return service;
        }
        int index=0;
        for(Tag a:n.getList("jobs",Tag.TAG_COMPOUND)){
            try{
                var job=DestructionJob.load((CompoundTag)a,level);service.jobs.add(job);
                if(job.contact&&job.cells.size()==1)service.pendingContacts.put(job.cells.keySet().iterator().next(),job);
            }catch(RuntimeException e){
                RadarAddonMod.LOGGER.error("[weapon-destruction] {} saved job #{} unreadable; skipped",level.dimension().location(),index,e);
            }
            index++;
        }
        for(Tag a:n.getList("completed",Tag.TAG_COMPOUND))if(((CompoundTag)a).hasUUID("id"))service.remember(((CompoundTag)a).getUUID("id"));return service;
    }
}
