package com.yourname.radaraddon.destruction;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.combat.LaunchIdentity;
import com.yourname.radaraddon.combat.ShipDamageEvent;
import com.yourname.radaraddon.combat.ShipDamageEvents;
import com.yourname.radaraddon.combat.ShipDamageKind;
import com.yourname.radaraddon.combat.TargetIff;
import com.yourname.radaraddon.eventplatform.EventPlatform;
import com.yourname.radaraddon.testflight.craft.CraftSessions;
import com.yourname.radaraddon.vehicle.wheel.TrackShellScope;
import com.yourname.radaraddon.munitions.WeaponFxGate;
import com.yourname.radaraddon.munitions.MissileBlast;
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
    /**
     * MAX_COMMITS: blocks committed per tick, all jobs. 2048 before BLAST-6; breaks no longer notify their neighbours one by one, and
     * the tick budget below is what bounds the time (50 he18 shells are ~90k commits: 45 ticks at 2048).
     */
    private static final int MAX_VISITS=131072,MAX_COMMITS=8192,ACTIVE_PER_DIMENSION=8,WAKE_LOOKS=64;
    /**
     * Wall-clock share per server tick: what is left of 45 ms in this tick, 2..15 ms (DestructionMath.budgetNanos).
     * A fixed 4 ms spread one bomb's crater over about three seconds. 0 = no tick start seen yet.
     */
    private static long tickStartNanos;
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.HIGHEST)
    public static void tickStart(TickEvent.ServerTickEvent event){
        if(event.phase==TickEvent.Phase.START)tickStartNanos=System.nanoTime();
    }
    private static int roundRobin;
    private static final DestructionCell EMPTY=new DestructionCell(new DamageCellRef("",0,0),Blocks.AIR.defaultBlockState(),0,0,List.of(),false);
    private static final DestructionCellIndex INDEX=new DestructionCellIndex();
    final ArrayDeque<DestructionJob> jobs=new ArrayDeque<>();
    final LinkedHashSet<UUID> completed=new LinkedHashSet<>();
    // Open contact job per cell. Fire/CIWS call every tick; one job accumulates instead of flooding the queue.
    private final Map<DamageCellRef,DestructionJob> pendingContacts=new HashMap<>();
    private final DestructionShipIndex shipIndex=new DestructionShipIndex();
    private final long[] timings=new long[512];
    private int timingCount,timingCursor;
    long submitted,finished,duplicates,unknown,applied,absolute,stale,lastNanos,maxNanos,lastVisits,lastCommits,maxDelay;
    private final Map<String,ServerLevel> levelCache=new HashMap<>();
    private CompoundTag foreign;
    /**
     * BLAST-3 scheduling (transient): F1 hold index, this tick's runnable jobs of this session (fresh) and from the save (old), held
     * jobs whose holder left the queue this tick (wake), arrival counter, pick positions, active slots, and jobs from the save holding leases.
     */
    private final DestructionHoldIndex hold=new DestructionHoldIndex();
    private final List<DestructionJob> fresh=new ArrayList<>(),old=new ArrayList<>();
    private final PriorityQueue<DestructionJob> wake=new PriorityQueue<>((a,b)->Long.compare(a.seq,b.seq));
    private long nextSeq;
    private int listed,freshCursor,oldCursor,freshSlots,oldSlots,leasing;
    /**
     * BLAST-6 wedge watchdog: last tick a job made progress (or the queue was empty), last tick a job finished, next watchdog look;
     * jobs expired by the stall timeout, by an OP (kicked), cells they skipped, expiries since the last watchdog line, logged expiries
     * in this watchdog period.
     */
    long lastProgress,lastFinish=Long.MIN_VALUE,nextWatch,expired,kicked,skippedCells;
    private int expiredSinceWatch,expireLines;

    public static WeaponDestructionService get(ServerLevel level){
        return LIVE.computeIfAbsent(level,l->l.getDataStorage().computeIfAbsent(n->load(n,l),WeaponDestructionService::new,KEY));
    }
    public static List<Object> shipCandidates(ServerLevel level,AABB area){return get(level).shipIndex.query(level,area);}

    public static void cookoff(ServerLevel level,BlockPos localOrigin,double power,double radius,int pulses,int gap){
        Vec3 world=Vec3.atCenterOf(localOrigin);Object ship=VsPhysics.shipAt(level,localOrigin);
        if(ship!=null){world=VsPhysics.pointToWorld(ship,world,false);if(world==null)return;}
        var service=get(level);
        for(int i=0;i<pulses;i++){
            UUID id=UUID.randomUUID();double blastRadius=Math.min(48,radius);
            var request=new DestructionRequest(id,null,null,id.getLeastSignificantBits(),world,Vec3.ZERO,
                new WarheadDestructionProfile(Math.min(40,Math.max(1,power)),blastRadius,DestructionSchedule.raysForRadius(blastRadius),0));
            var job=new DestructionJob(request,level.getGameTime());
            job.deferredCookoff=new DamageCellRef(level.dimension().location().toString(),ship==null?0:VsPhysics.shipId(ship),localOrigin.asLong());
            job.notBeforeTick=level.getGameTime()+1L+i*gap;service.enqueue(job);service.submitted++;service.setDirty();
        }
    }

    /** Exact-cell damage for a resolved weapon contact. Position is a storage cell,
     * never a guessed world coordinate. The caller owns penetration energy, this owns settlement. */
    public static boolean damageCell(ServerLevel level,BlockPos pos,double amount,boolean immediate){
        return contact(level,pos,amount,immediate,false,false,0,null)>=0;
    }

    public static boolean damageCell(ServerLevel level,BlockPos pos,double amount,boolean immediate,long source,UUID owner){
        if(!EventPlatform.active(level.getServer()))return damageCell(level,pos,amount,immediate);
        return contact(level,pos,amount,immediate,false,false,Math.max(0,source),owner)>=0;
    }

    /** Spreading fire uses the same block durability, but is not a weapon hit. */
    public static void heatCell(ServerLevel level,BlockPos pos,double amount){
        contact(level,pos,amount,false,false,false,-1,null);
    }

    /** Keep protection events, but let the shot's own packet supply all audiovisual feedback. */
    public static boolean cannonContact(ServerLevel level,BlockPos pos,double amount){
        return cannonPenetrate(level,pos,amount)>=0;
    }

    /** Read the active material rules, including resource reloads. No world or ship blast scaling. */
    public static double cannonIronHealth(ServerLevel level,BlockPos pos){
        if(!VsPhysics.isLiveLevel(level)||!level.getServer().isSameThread()
                ||level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4)==null)return 0;
        return fullHealth(level,pos,Blocks.IRON_BLOCK.defaultBlockState());
    }

    private static int fullHealth(ServerLevel level,BlockPos pos,net.minecraft.world.level.block.state.BlockState state){
        double t;
        WeaponFxGate.enterBlockFx();
        try{t=BlockArmorPropertiesHandler.getProperties(state).toughness(level,state,pos,true);}
        finally{WeaponFxGate.leaveBlockFx();}
        if(!(t>0))return 1;
        // Match the manager's floor(total * (1 / toughness)) >= 10, also at a rounding boundary.
        double inverse=1/t;
        int health=Math.max(1,(int)Math.ceil(10*t));
        if(health<Integer.MAX_VALUE && health*inverse<10)return health+1;
        return health>1 && (health-1)*inverse>=10 ? health-1 : health;
    }

    /** Settle once. A negative result stops the shot (including damage short of a breach).
     * A confirmed breach costs the remaining native durability of this storage cell. */
    public static double cannonPenetrate(ServerLevel level,BlockPos pos,double budget){
        return cannonPenetrate(level,pos,budget,false);
    }

    /** Only a newly cracked cell may defer one repair until the next shot. */
    public static double cannonPenetrate(ServerLevel level,BlockPos pos,double budget,boolean holdRepair){
        return cannonPenetrate(level,pos,budget,holdRepair,0,null);
    }

    public static double cannonPenetrate(ServerLevel level,BlockPos pos,double budget,boolean holdRepair,long ship,UUID shooter){
        return contact(level,pos,budget,true,true,holdRepair,ship,shooter);
    }

    private static double contact(ServerLevel level,BlockPos pos,double amount,boolean immediate,boolean customFeedback,boolean holdRepair,long launcher,UUID shooter){
        if(!VsPhysics.isLiveLevel(level))return -1;
        if(!level.getServer().isSameThread())throw new IllegalStateException("Contact damage requires server thread");
        if(amount<1||!Double.isFinite(amount)
            ||level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4)==null)return -1;
        Object ship=VsPhysics.shipAt(level,pos);Vec3 world=Vec3.atCenterOf(pos);
        if(ship!=null && EventPlatform.protectedHull(level,VsPhysics.shipId(ship),launcher,shooter))return -1;
        if(ship!=null){world=VsPhysics.pointToWorld(ship,world,false);if(world==null)return -1;}
        var id=UUID.randomUUID();var request=new DestructionRequest(id,null,shooter,id.getLeastSignificantBits(),world,Vec3.ZERO,WarheadDestructionProfile.he(1));
        var service=get(level);var job=new DestructionJob(request,level.getGameTime());
        var domain=ship==null?DestructionDomain.terrain(level,world):DestructionDomain.ship(level,ship,world);
        if(domain==null||!allowedContact())return -1;
        var key=new DamageCellRef(domain.dimension,domain.shipId,pos.asLong());
        if(!immediate){
            var open=service.pendingContacts.get(key);var queued=open==null?null:open.cells.get(key);
            // Keep environmental heat and weapon hits distinct even on the same cell.
            if(queued!=null&&open.weaponShip==launcher&&Objects.equals(open.request.owner(),shooter)
                    &&!queued.committed&&!queued.stale&&queued.state==level.getBlockState(pos)){
                queued.dose+=amount;service.setDirty();return 0;
            }
        }
        job.domains.add(domain);
        job.contact=true;job.customFeedback=customFeedback;job.weaponShip=launcher;
        var cell=service.sample(level,job,domain,pos);if(cell==null||cell==EMPTY||cell.hardness==Double.MAX_VALUE){INDEX.remove(job);return -1;}
        cell.dose=amount;cell.kinetic=true;job.ray=request.profile().rays();
        if(MinecraftForge.EVENT_BUS.post(new ExplosionEvent.Start(level,descriptor(level,request,domain.origin,customFeedback)))){INDEX.remove(job);return -1;}
        if(immediate){
            try{
                job.commits=new ArrayList<>(List.of(cell));
                boolean ready=service.filterEvents(level,job);
                int spent=0,prior=0;
                if(customFeedback){
                    if(!ready||cell.committed||cell.stale||!service.loadedNow(level,domain,pos))return -1;
                    prior=CbcDamageUnloaded.accumulated(CreateBigCannons.BLOCK_DAMAGE,level,pos);
                    spent=Math.max(1,fullHealth(level,pos,cell.state)-prior);
                }
                if(!cell.committed)service.commit(level,job,cell);
                if(holdRepair && prior==0 && job.broken==0 && !cell.stale && service.loadedNow(level,domain,pos))
                    CbcDamageUnloaded.holdRepair(level,pos,CbcDamageUnloaded.accumulated(CreateBigCannons.BLOCK_DAMAGE,level,pos));
                if(customFeedback && (job.broken==0||!service.loadedNow(level,domain,pos)))return -1;
                // One block, so its neighbours are told at once.
                if(level.getBlockState(pos)!=cell.state)settleBlock(level,pos,cell);
                return (!customFeedback||service.loadedNow(level,domain,pos)) && level.getBlockState(pos).isAir()?spent:-1;
            }finally{INDEX.remove(job);reportAirframe(level,job);}
        }
        service.enqueue(job);service.pendingContacts.put(key,job);service.submitted++;service.setDirty();return 0;
    }

    public boolean submit(ServerLevel level,DestructionRequest request){
        return submit(level,request,false,true);
    }
    boolean submit(ServerLevel level,DestructionRequest request,boolean startChecked,boolean blocksAllowed){
        return submit(level,request,startChecked,blocksAllowed,null);
    }
    boolean submit(ServerLevel level,DestructionRequest request,boolean startChecked,boolean blocksAllowed,Entity original){
        return submit(level,request,startChecked,blocksAllowed,original,false);
    }
    boolean submit(ServerLevel level,DestructionRequest request,boolean startChecked,boolean blocksAllowed,Entity original,boolean customFeedback){
        if(!level.getServer().isSameThread())throw new IllegalStateException("Destruction must be submitted on server thread");
        UUID id=request.id();
        if(completed.contains(id)||jobs.stream().anyMatch(j->j.request.id().equals(id))){duplicates++;TerminalDiag.note("service_duplicate","service duplicate blast id="+id.toString().substring(0,8)+" ignored (one main blast per round)");return false;}
        int rays=DestructionSchedule.throttleRays(request.profile().rays(),DestructionJob.blastBacklog(jobs));
        if(rays!=request.profile().rays()){
            // Fewer rays only: jet budget, FX-02 incident and snapshot tag ride along unchanged.
            var p=request.profile();
            request=new DestructionRequest(request.id(),request.source(),request.owner(),request.seed(),request.center(),request.direction(),
                new WarheadDestructionProfile(p.power(),p.radius(),rays,p.directional(),p.penetration()),request.incident(),request.snapshot());
        }
        if(!VsPhysics.isLiveLevel(level)){TerminalDiag.note("service_not_live","service blast refused: level is not a live VS level");return false;}
        // LIMB-4: a HEAT jet also meets assembled walker legs (part entities, not blocks): the same line, as far as the jet reaches
        if(request.profile().penetration()>0&&request.direction()!=null&&request.direction().lengthSqr()>1e-12)com.yourname.radaraddon.limb.damage.LimbArmor.heat(level,request.center(),request.direction(),Math.min(DestructionJob.JET_RANGE,request.profile().radius()));
        var explosion=descriptor(level,request,request.center());
        if(!startChecked&&MinecraftForge.EVENT_BUS.post(new ExplosionEvent.Start(level,explosion))){remember(request.id());setDirty();TerminalDiag.note("service_start_cancelled","service blast "+request.id().toString().substring(0,8)+" cancelled by an ExplosionEvent.Start listener");return false;}
        var job=new DestructionJob(request,level.getGameTime());job.domains.add(DestructionDomain.terrain(level,request.center()));
        job.customFeedback=customFeedback;
        // Keep launch identity, not the entity. It may no longer exist when a queued blast settles.
        Entity origin=original==null?attackerOf(level,request.source()):original;
        job.weaponShip=LAUNCH.getOrDefault(request.id(),0L);
        if(origin!=null){
            var key=net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getKey(origin.getType());
            job.missileSource=key!=null && (CraftSessions.missileSource(key.getPath())
                    || CraftSessions.missileSource(origin.getClass().getSimpleName())
                    || key.getPath().startsWith("agm")
                    || origin instanceof com.yourname.radaraddon.bread.entity.TvguidedtansheEntity);
            job.weaponType=key==null?"":key.toString();
            job.weaponIff=LaunchIdentity.stampCode(origin);
            if(job.weaponShip==0)job.weaponShip=launcher(origin);
        }
        job.secondaryPending=true;job.notBeforeTick=level.getGameTime()+1;
        if(!allowed()||!blocksAllowed){
            refusal(level,request,!allowed()?"CBC damageRestriction forbids explosive block damage":"no-grief / strike-zone protection at the weapon");
            job.ray=request.profile().rays();
        } else {
            captureShips(level,job);
            job.armAbsolute(DestructionMath.absoluteRadius(request.profile().power()));
        }
        enqueue(job);submitted++;setDirty();
        // Only accepted main events, after cancellation, UUID deduplication and conversion from shipyard space.
        if(job.missileSource && origin!=null && request.id().equals(WeaponDestruction.mainBlastId(origin.getUUID())))
            hitAircraft(level,job,origin);
        return true;
    }

    private static void hitAircraft(ServerLevel level,DestructionJob job,Entity source) {
        Vec3 center=job.request.center();
        double power=job.request.profile().power();
        UUID owner=job.request.owner();
        if(owner==null)owner=com.yourname.radaraddon.campaign.CampaignCombat.owner(source);
        for(Object ship:shipCandidates(level,new AABB(center,center).inflate(MissileBlast.reach(power)))) {
            long id=VsPhysics.shipId(ship);
            if(id<=0 || id==job.weaponShip || !CraftSessions.tracksDamage(level,id))continue;
            AABB bounds=VsPhysics.worldBounds(ship);
            if(bounds==null)continue;
            double amount=MissileBlast.hullDamage(power,bounds,center);
            if(!(amount>0) || !hostile(level,id,job) || !job.recordMissileHit(id))continue;
            CraftSessions.missileDamage(level,id,job.weaponShip,owner,job.weaponType,amount);
        }
    }

    /** Immediate mass receipts follow submission on the same server tick. Never coalesce separate rounds. */
    public static boolean airframeSettled(ServerLevel level,Entity source,long shipId) {
        return source!=null && hasReceipt(level,source.getUUID(),shipId,false);
    }

    public static boolean airframeSettled(ServerLevel level,UUID event,long shipId) {
        return event!=null && hasReceipt(level,event,shipId,true);
    }

    private static boolean hasReceipt(ServerLevel level,UUID key,long shipId,boolean byEvent) {
        var service=LIVE.get(level);
        if(service==null || shipId<=0)return false;
        long tick=level.getGameTime();
        for(var it=service.jobs.descendingIterator();it.hasNext();) {
            var job=it.next();
            if(job.createdTick!=tick)break;
            if(key.equals(byEvent?job.request.id():job.request.source()) && job.airframeSettled(shipId))return true;
        }
        return false;
    }

    /** BLAST-3: every job enters the queue here, in arrival order, and is listed in the F1 hold index. */
    void enqueue(DestructionJob job){job.seq=nextSeq++;jobs.add(job);hold.add(job);listed++;}

    // Snapshot once per ship, before breaking its seat, cargo or wheels. No distance exception.
    static DestructionDomain blastFrame(ServerLevel level,Object ship,Vec3 center) {
        var frame = DestructionDomain.ship(level,ship,center);
        if (frame == null || frame.shipId == 0) return frame;
        double threshold = com.yourname.radaraddon.vs2.VsAheadConfig.onSpeed();
        frame.suppressSpills = VsPhysics.linearVelocity(ship).lengthSqr() >= threshold * threshold;
        if (!frame.suppressSpills) {
            for (var player : level.players()) {
                if (VsPhysics.shipId(VsPhysics.seatedShip(player)) == frame.shipId) {
                    frame.suppressSpills = true;
                    break;
                }
            }
        }
        return frame;
    }

    private void captureShips(ServerLevel level,DestructionJob job){
        var request=job.request;
        AABB area=new AABB(request.center(),request.center()).inflate(request.profile().radius());
        for(Object ship:shipIndex.query(level,area)){
            AABB box=VsPhysics.worldBounds(ship);
            if(box==null){job.pendingShips.add(VsPhysics.shipId(ship));continue;}
            if(!box.intersects(area))continue;
            var frame=blastFrame(level,ship,request.center());
            if(frame!=null)job.domains.add(frame);
            else job.pendingShips.add(VsPhysics.shipId(ship));
        }
    }
    boolean prepareCookoff(ServerLevel root,DestructionJob job){
        var ref=job.deferredCookoff;ServerLevel level=dimension(root,ref.dimension());
        if(level==null){
            // BLAST-6: an expired pulse with no dimension to happen in is abandoned like one whose ship is gone.
            if(job.expired){job.deferredCookoff=null;job.ray=job.request.profile().rays();job.skipped++;skippedCells++;return true;}
            job.waitReason=DestructionJob.WAIT_DIMENSION;return false;
        }
        Vec3 center=Vec3.atCenterOf(ref.pos());
        if(ref.shipId()!=0){
            Object ship=VsPhysics.shipById(level,ref.shipId());
            if(ship==null){
                // Magazine's ship was destroyed/recycled: its remaining pulses have nowhere to happen.
                if(shipGone(level,job,ref.shipId())){job.deferredCookoff=null;job.ray=job.request.profile().rays();return true;}
                // BLAST-6: an unloaded ship waits for its reload only until the job expires.
                if(job.expired){job.deferredCookoff=null;job.ray=job.request.profile().rays();job.skipped++;skippedCells++;return true;}
                unknown++;job.waitReason=DestructionJob.WAIT_COOKOFF;return false;
            }
            center=VsPhysics.pointToWorld(ship,center,false);
            if(center==null){
                if(job.expired){job.deferredCookoff=null;job.ray=job.request.profile().rays();job.skipped++;skippedCells++;return true;}
                unknown++;job.waitReason=DestructionJob.WAIT_TRANSFORM;return false;
            }
        }
        var old=job.request;job.request=new DestructionRequest(old.id(),old.source(),old.owner(),old.seed(),center,old.direction(),old.profile(),old.incident(),old.snapshot());
        hold.add(job); // BLAST-3: it now holds overlapping blasts around its real centre
        job.domains.add(DestructionDomain.terrain(level,center));job.deferredCookoff=null;
        if(MinecraftForge.EVENT_BUS.post(new ExplosionEvent.Start(level,descriptor(level,job.request,center)))){job.ray=old.profile().rays();return true;}
        job.secondaryPending=true;
        if(allowed())captureShips(level,job);else job.ray=old.profile().rays();
        return true;
    }

    void secondary(ServerLevel level,DestructionJob job){
        Entity source=job.request.source()==null?null:level.getEntity(job.request.source());
        Long launch=LAUNCH.get(job.request.id());
        com.yourname.radaraddon.combat.MunitionAirburst.onBlast(level,job.request.center(),(float)job.request.profile().power(),source,launch==null?0L:launch,job.request.owner());
        com.yourname.radaraddon.strike.StrikeZoneOps.onForgeExplosion(level,descriptor(level,job.request,job.request.center()));
    }

    /** Ships that never become usable stop holding up the blast; terrain still breaks and the ship is skipped. */
    static final long SHIP_WAIT_TICKS=DestructionSchedule.SHIP_WAIT_TICKS;
    static boolean shipWaitOver(ServerLevel level,DestructionJob job){return DestructionSchedule.shipWaitOver(level.getGameTime(),job.createdTick);}

    boolean resolveDomains(ServerLevel level,DestructionJob job){
        var iterator=job.pendingShips.iterator();
        boolean over=shipWaitOver(level,job)||job.expired;
        job.waitReason=DestructionJob.WAIT_SHIPS;
        while(iterator.hasNext()){
            long id=iterator.next();Object ship=VsPhysics.shipById(level,id);
            if(ship==null){
                if(over||VsPhysics.allShips(level).stream().noneMatch(s->VsPhysics.shipId(s)==id)){if(over)job.droppedShips.add(id);iterator.remove();continue;}
                unknown++;return false;
            }
            if(!VsPhysics.isShipInDimension(level,ship)){job.droppedShips.add(id);iterator.remove();continue;}
            AABB bounds=VsPhysics.worldBounds(ship);
            if(bounds==null){if(over){job.droppedShips.add(id);iterator.remove();continue;}unknown++;return false;}
            if(bounds.intersects(new AABB(job.request.center(),job.request.center()).inflate(job.request.profile().radius()))){
                var frame=blastFrame(level,ship,job.request.center());
                if(frame==null){if(over){job.droppedShips.add(id);iterator.remove();continue;}unknown++;return false;}
                job.domains.add(frame);
            }
            iterator.remove();
        }
        return true;
    }

    /** True only when VS no longer lists the ship; an unloaded ship keeps waiting. */
    static boolean shipGone(ServerLevel level,DestructionJob job,long shipId){
        if(shipId==0)return false;
        if(job.goneShips.contains(shipId))return true;
        if(VsPhysics.shipById(level,shipId)!=null||VsPhysics.allShips(level).stream().anyMatch(s->VsPhysics.shipId(s)==shipId))return false;
        job.goneShips.add(shipId);return true;
    }

    /** Cached per service; an unloaded level is dropped from every cache (unload). A bad name still throws. */
    ServerLevel dimension(ServerLevel root,String name){
        ServerLevel cached=levelCache.get(name);
        if(cached!=null)return cached;
        ServerLevel found=root.dimension().location().toString().equals(name)?root
            :root.getServer().getLevel(ResourceKey.create(Registries.DIMENSION,new ResourceLocation(name)));
        if(found!=null)levelCache.put(name,found);
        return found;
    }

    DestructionCell sample(ServerLevel root,DestructionJob job,DestructionDomain domain,BlockPos pos){
        var ref=new DamageCellRef(domain.dimension,domain.shipId,pos.asLong());
        var cached=job.cells.get(ref);if(cached!=null)return cached;
        if(job.wasAir(domain,pos))return EMPTY;
        ServerLevel level=domain.bound!=null?domain.bound:dimension(root,domain.dimension);
        if(level!=null)domain.bound=level;
        if(level==null){
            if(job.expired){job.skipped++;skippedCells++;job.rememberAir(domain,pos);return EMPTY;}
            job.waitReason=DestructionJob.WAIT_DIMENSION;return null;
        }
        if(!level.isOutsideBuildHeight(pos)&&!ready(level,job,domain.shipId,pos)){
            // Ship chunks get no lease; after the wait an unloaded ship cell counts as empty instead of stalling.
            if(shipGone(level,job,domain.shipId)||domain.shipId!=0&&shipWaitOver(level,job)){job.rememberAir(domain,pos);return EMPTY;}
            // BLAST-6: an expired job reads what it still cannot reach as empty (counted) instead of waiting on it for ever.
            if(job.expired){job.skipped++;skippedCells++;job.rememberAir(domain,pos);return EMPTY;}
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
        double hardness=0,toughness=0;
        if(!boxes.isEmpty()){
            if(fluid)hardness=1.2; // Separate propagation attenuation, never an underwater cavity fill.
            else if(state.getDestroySpeed(level,pos)<0)hardness=Double.MAX_VALUE;
            else {
                WeaponFxGate.enterBlockFx();
                try{
                    var armor=BlockArmorPropertiesHandler.getProperties(state);
                    hardness=armor.hardness(level,state,pos,true);
                    toughness=armor.toughness(level,state,pos,true);
                }
                finally{WeaponFxGate.leaveBlockFx();}
                if(!Double.isFinite(hardness)||hardness<0)hardness=Math.max(.3,Math.max(state.getDestroySpeed(level,pos),state.getBlock().getExplosionResistance()/5));
                if(!Double.isFinite(toughness)||toughness<0)toughness=state.getBlock().getExplosionResistance();
                if(domain.shipId!=0)toughness*=DestructionMath.HULL_TOUGHNESS_SCALE; // ship hulls tear open (user 10-20)
                hardness=DestructionMath.blastHardness(hardness,toughness);
            }
        }
        var cell=new DestructionCell(ref,state,0,hardness,boxes,fluid,toughness);
        cell.suppressSpills=domain.suppressSpills;
        job.cells.put(ref,cell);
        INDEX.add(domain.dimension,pos.asLong(),cell,this);return cell;
    }

    /**
     * BLAST-5: the cell's 16^3 section is loaded and holds no block but air (LevelChunkSection.hasOnlyAir: no non-air block in it).
     * Never asks for a lease; a section not loaded is left to sample(), which waits for it.
     */
    boolean emptySection(ServerLevel root,DestructionDomain domain,int x,int y,int z){
        ServerLevel level=domain.bound!=null?domain.bound:dimension(root,domain.dimension);
        if(level==null||level.isOutsideBuildHeight(y))return false;
        domain.bound=level;
        net.minecraft.world.level.chunk.LevelChunk chunk=level.getChunkSource().getChunkNow(x>>4,z>>4);
        return chunk!=null&&chunk.getSection(level.getSectionIndex(y)).hasOnlyAir();
    }

    /** The cell's chunk is loaded right now; never asks for a lease (absolute zone: loaded chunks only). */
    boolean loadedNow(ServerLevel root,DestructionDomain domain,BlockPos pos){
        ServerLevel level=domain.bound!=null?domain.bound:dimension(root,domain.dimension);
        return level!=null&&!level.isOutsideBuildHeight(pos)&&level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4)!=null;
    }

    private boolean ready(ServerLevel level,DestructionJob job,long shipId,BlockPos pos){
        if(level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4)!=null)return true;
        if(job.contact&&job.customFeedback)return false; // A shot cannot wait for or lease a missing chunk.
        unknown++;
        job.waitReason=shipId!=0?DestructionJob.WAIT_SHIP:DestructionJob.WAIT_TERRAIN;
        // BLAST-6: an expired job skips the cell; parking it again would leave it unstepped (the wedge itself).
        if(shipId==0&&!job.expired){
            // BLAST-3: the job parks on this chunk. One already leasing adds it; one from the save waits for a lease slot.
            long chunk=ChunkPos.asLong(pos.getX()>>4,pos.getZ()>>4);
            String dim=level.dimension().location().toString();
            job.park(dim,chunk);
            if(!job.leased.isEmpty()||!job.background||leasing<DestructionSchedule.MAX_LEASING_JOBS){
                if(leaseChunk(level,job,chunk,level.getGameTime())&&job.background)leasing++;
            }
            var mine=job.leased.get(dim);
            job.waitReason=mine!=null&&mine.contains(chunk)?DestructionJob.WAIT_TERRAIN:DestructionJob.WAIT_LEASE;
        }
        return false;
    }

    /** EVENT lease on one chunk for this job, renewed with the rest of its leases. True when it is the job's first. */
    private static boolean leaseChunk(ServerLevel level,DestructionJob job,long chunk,long now){
        if(!AmmoChunkLeases.request(level,job.request.id(),new ChunkPos(chunk),LeasePurpose.EVENT))return false;
        boolean first=job.lease(level.dimension().location().toString(),chunk);
        if(first)job.leaseRenew=now+DestructionSchedule.LEASE_RENEW_TICKS;
        return first;
    }

    /** Every chunk the job leases, renewed before AmmoChunkLeases.OWNER_TTL runs out, until the job finishes. */
    private void renew(ServerLevel root,DestructionJob job,long now){
        job.leaseRenew=now+DestructionSchedule.LEASE_RENEW_TICKS;
        for(var entry:job.leased.entrySet()){
            ServerLevel level=dimension(root,entry.getKey());if(level==null)continue;
            for(long chunk:entry.getValue())AmmoChunkLeases.request(level,job.request.id(),new ChunkPos(chunk),LeasePurpose.EVENT);
        }
    }

    /** Still waiting: its chunk is not loaded. An unknown dimension unparks it (the step waits as it always did). */
    private boolean stillParked(ServerLevel root,DestructionJob job){
        ServerLevel level=dimension(root,job.parkedDim);
        if(level!=null&&level.getChunkSource().getChunkNow(ChunkPos.getX(job.parkedChunk),ChunkPos.getZ(job.parkedChunk))==null)return true;
        job.unpark();return false;
    }

    /**
     * BLAST-3: this tick's runnable jobs, in arrival order, split into this session's (fresh) and the save's (old). Not runnable: due
     * later, or parked on a chunk that is still not loaded (a step would only renew its lease and wait again; a parked job from the save
     * is looked at every PARK_POLL ticks, staggered). Every leasing job's leases are renewed here, not only when it is stepped; parked
     * jobs without one get a lease (from the save: up to MAX_LEASING_JOBS at once, in queue order).
     */
    private void plan(ServerLevel level){
        long now=level.getGameTime();
        int before=leasing;
        if(jobs.size()!=listed){
            // The queue was edited without enqueue (tests do): its order is the arrival order, the hold index is listed again.
            hold.clear();long i=0;for(var job:jobs){job.seq=i++;hold.add(job);}nextSeq=i;listed=jobs.size();
        }
        fresh.clear();old.clear();wake.clear();freshCursor=0;oldCursor=0;freshSlots=0;oldSlots=0;leasing=0;
        List<DestructionJob> unleased=null;
        for(var job:jobs){
            if(!job.leased.isEmpty()){if(job.background)leasing++;if(now>=job.leaseRenew)renew(level,job,now);}
            if(job.notBeforeTick>now)continue;
            if(job.parked()){
                boolean look=!job.background||((now+job.seq)&(DestructionSchedule.PARK_POLL-1))==0;
                // BLAST-6: a job from the save waiting for a lease slot is queueing, not stalled: its clock starts with its lease.
                if(job.background&&job.leased.isEmpty()&&before>=DestructionSchedule.MAX_LEASING_JOBS&&job.stallSince!=Long.MIN_VALUE)job.stallSince=now;
                if(!job.expired&&DestructionSchedule.stallOver(now,job.stallSince))expire(level,job,now,false); // unparked: it runs now and skips what it cannot reach
                else if(!look||stillParked(level,job)){
                    // From the save, only while last tick left a lease slot (the rest wait their turn).
                    if(job.leased.isEmpty()&&now>=job.leaseRenew&&(!job.background||before<DestructionSchedule.MAX_LEASING_JOBS)){if(unleased==null)unleased=new ArrayList<>();unleased.add(job);}
                    continue;
                }
            }
            (job.background?old:fresh).add(job);
        }
        if(unleased!=null)for(var job:unleased){
            if(job.background&&leasing>=DestructionSchedule.MAX_LEASING_JOBS)continue;
            job.leaseRenew=now+DestructionSchedule.LEASE_RENEW_TICKS; // a refused request is retried at this pace
            ServerLevel l=dimension(level,job.parkedDim);
            if(l!=null&&leaseChunk(l,job,job.parkedChunk,now)&&job.background)leasing++;
        }
    }

    /**
     * Fills free slots: this session's jobs in arrival order, then the save's. Each is looked at once a tick; one F1 holds is hung on
     * its holder and looked at again (wake, in arrival order, at most WAKE_LOOKS per fill) only when that holder leaves the queue: 2197
     * blasts on one spot cost one pass a tick, not one per settled blast. A job that waited this tick (benched) stays out until the next.
     */
    private void refill(ServerLevel level,long now,List<DestructionJob> activeFresh,List<DestructionJob> activeOld,Map<DestructionJob,ServerLevel> owners){
        int looks=0;
        while(freshSlots<ACTIVE_PER_DIMENSION){
            DestructionJob job;
            if(!wake.isEmpty()&&looks<WAKE_LOOKS){job=wake.poll();looks++;}
            else if(freshCursor<fresh.size())job=fresh.get(freshCursor++);
            else break;
            if(job.running||job.gone||job.benched==now||job.parked())continue;
            var holder=hold.holder(job,now);
            if(holder!=null){holder.waiter(job,now);if(holder.background)promote(level,now,holder,activeFresh,owners);continue;}
            job.running=true;activeFresh.add(job);owners.put(job,level);freshSlots++;
        }
        while(oldSlots<ACTIVE_PER_DIMENSION&&oldCursor<old.size()){
            var job=old.get(oldCursor++);
            if(job.running||job.gone||job.benched==now||job.parked()||hold.held(job,now))continue;
            job.running=true;activeOld.add(job);owners.put(job,level);oldSlots++;
        }
    }

    /** Its waiters are looked at again (refill): the hold they waited on is gone. */
    private void left(DestructionJob job,long now){
        if(job.waitTick==now&&job.waiters!=null)wake.addAll(job.waiters);
        job.waiters=null;
    }

    /**
     * A job of this session waits (F1) on {@code x} from the save: follow x's own holders to the one that can go and run it as urgent
     * in this session's slots, leasing its chunk past MAX_LEASING_JOBS if it is parked. Without this a stale blast on the node being
     * fought over ran only when nothing of this session could, and held the new hits on that node as long. Once per job a tick.
     */
    private void promote(ServerLevel level,long now,DestructionJob x,List<DestructionJob> activeFresh,Map<DestructionJob,ServerLevel> owners){
        for(int depth=0;;depth++){
            if(x.promoted==now)return;
            x.promoted=now;
            var next=hold.holder(x,now);
            if(next==null)break;
            if(depth==15)return;
            x=next;
        }
        if(!x.background||x.running||x.gone||x.benched==now)return;
        if(x.parked()){
            if(x.leased.isEmpty()&&now>=x.leaseRenew){
                x.leaseRenew=now+DestructionSchedule.LEASE_RENEW_TICKS;
                ServerLevel l=dimension(level,x.parkedDim);
                if(l!=null&&leaseChunk(l,x,x.parkedChunk,now))leasing++;
            }
            if(stillParked(level,x))return;
        }
        x.running=true;x.urgent=true;activeFresh.add(x);owners.put(x,level);freshSlots++;
    }

    private void retire(ServerLevel level,long now,List<DestructionJob> pool,int index,List<DestructionJob> activeFresh,List<DestructionJob> activeOld,Map<DestructionJob,ServerLevel> owners){
        var job=pool.remove(index);job.running=false;
        reportAirframe(level,job);
        if(job.urgent||!job.background)freshSlots--;else oldSlots--;
        job.urgent=false;
        refill(level,now,activeFresh,activeOld,owners);
    }

    boolean filterEvents(ServerLevel root,DestructionJob job){
        for(var cell:job.commits){
            if(cell.committed||cell.stale)continue;
            ServerLevel level=dimension(root,cell.ref.dimension());
            if(level==null){
                if(job.expired){cell.stale=true;job.skipped++;skippedCells++;continue;}
                job.waitReason=DestructionJob.WAIT_DIMENSION;return false;
            }
            if(!ready(level,job,cell.ref.shipId(),cell.ref.pos())){
                if(shipGone(level,job,cell.ref.shipId())||cell.ref.shipId()!=0&&shipWaitOver(level,job)){cell.stale=true;continue;}
                if(job.expired){cell.stale=true;job.skipped++;skippedCells++;continue;}
                return false;
            }
        }
        // Preserve Forge's affected-block filtering, including the order of all
        // cells within each dimension / VS hull. A blast touching several ships
        // previously scanned the entire (sometimes thousands-cell) commit table
        // three times *per domain*. Group references once; all mutations by
        // Forge listeners still land on these exact same DestructionCell objects.
        // Terrain-only explosions are the common case: keep their old direct
        // loop, allocating no index. Multi-ship blasts get the grouped path.
        DestructionFrameIndex<DestructionCell> frameCells =
                job.domains.size() > 1 ? new DestructionFrameIndex<>() : null;
        if (frameCells != null) for (var cell : job.commits) if (!cell.committed)
            frameCells.add(cell.ref.dimension(), cell.ref.shipId(), cell);
        for(var frame:job.domains){
            ServerLevel level=dimension(root,frame.dimension);if(level==null)continue;
            var matching=frameCells==null?job.commits:frameCells.at(frame.dimension,frame.shipId);
            if(frame.shipId>0 && EventPlatform.protectedHull(level,frame.shipId,job.weaponShip,job.request.owner())){
                for(var cell:matching)if(!cell.committed){job.filtered++;cell.committed=true;}
                continue;
            }
            var explosion=descriptor(level,job.request,frame.origin,job.customFeedback);
            for(var cell:matching)if((frameCells!=null||cell.ref.shipId()==frame.shipId&&cell.ref.dimension().equals(frame.dimension))&&!cell.committed)
                explosion.getToBlow().add(cell.ref.pos());
            MinecraftForge.EVENT_BUS.post(new ExplosionEvent.Detonate(level,explosion,new ArrayList<>()));
            Set<BlockPos> retained=new HashSet<>(explosion.getToBlow());
            for(var cell:matching)if((frameCells!=null||cell.ref.shipId()==frame.shipId&&cell.ref.dimension().equals(frame.dimension))&&!retained.contains(cell.ref.pos())){if(!cell.committed)job.filtered++;cell.committed=true;}
            // ServerEvents skips DestructionExplosion, so blast integrity damage (rotors) is applied here once.
            for(var cell:matching)if((frameCells!=null||cell.ref.shipId()==frame.shipId&&cell.ref.dimension().equals(frame.dimension))&&!cell.kinetic&&!cell.committed&&!cell.stale)
                com.yourname.radaraddon.ship.AirshipCombatHooks.onExplosionAffect(level,cell.ref.pos(),0.28f);
        }
        return true;
    }

    boolean commit(ServerLevel root,DestructionJob job,DestructionCell cell){
        if(cell.stale||!(cell.kinetic?allowedContact():allowed())){stale++;return true;}
        ServerLevel level=dimension(root,cell.ref.dimension());
        if(level==null){
            if(job.expired){stale++;job.skipped++;skippedCells++;return true;}
            job.waitReason=DestructionJob.WAIT_DIMENSION;return false;
        }
        BlockPos pos=cell.ref.pos();
        if(cell.ref.shipId()>0 && EventPlatform.protectedHull(level,cell.ref.shipId(),job.weaponShip,job.request.owner())){
            cell.committed=true;job.filtered++;return true;
        }
        if(!ready(level,job,cell.ref.shipId(),pos)){
            if(shipGone(level,job,cell.ref.shipId())){stale++;return true;}
            // BLAST-6: the ship wait (TK-001 invariant 3) filterEvents and sample apply to these cells; commit had none, so a hull
            // that unloaded mid-commit (still listed by VS) kept the job, its leases and its F1 hold for ever.
            if(cell.ref.shipId()!=0&&shipWaitOver(level,job)){stale++;return true;}
            if(job.expired){stale++;job.skipped++;skippedCells++;return true;}
            return false;
        }
        if(level.getBlockState(pos)!=cell.state){stale++;return true;}
        // TR-4 履带只吃穿甲：爆炸 / 破片 / 爆炸冲塞都不拆履带格；破甲射流打穿的格按破甲扣履带耐久
        if(com.yourname.radaraddon.vehicle.wheel.TrackArmor.isTrack(cell.state)){
            if(cell.bored)com.yourname.radaraddon.vehicle.wheel.TrackArmor.heat(level,pos,job.jetEntry(cell));
            cell.committed=true;return true;
        }
        // WD-1 车轮 / 汽车轮胎 / 起落架机轮同履带：受保护时不拆（下面 CBC damageBlock 也不走），射流按破甲打；打飞后剩下的支柱照常
        if(com.yourname.radaraddon.vehicle.wheel.WheelArmor.protects(level,pos)){
            if(cell.bored)com.yourname.radaraddon.vehicle.wheel.WheelArmor.heat(level,pos,job.jetEntry(cell));
            cell.committed=true;return true;
        }
        Vec3 world=Vec3.atCenterOf(pos);
        if(cell.ref.shipId()!=0){
            Object ship=VsPhysics.shipAt(level,pos);
            if(VsPhysics.shipId(ship)!=cell.ref.shipId()||!VsPhysics.isShipInDimension(level,ship)){stale++;return true;}
            world=VsPhysics.pointToWorld(ship,world,false);
            if(world==null){
                if(shipWaitOver(level,job)||job.expired){stale++;return true;} // BLAST-6: a hull with no transform, as an unloaded one
                job.waitReason=DestructionJob.WAIT_TRANSFORM;return false;
            }
        }
        if(!MiluStrikeOps.mayBreakAt(root,world)||StrikeZoneOps.protectsBlocks(root,world.x,world.z)
            ||cell.state.getDestroySpeed(level,pos)<0||cell.fluid||!cell.absolute&&cell.dose<1)return true;
        int added=DestructionMath.cbcDamage(cell.dose,cell.ref.shipId()!=0&&!cell.kinetic);
        WeaponFxGate.enterBlockFx();DestructionParticleBudget.enter();
        try{
            // Absolute zone: destroyed outright, no CBC health roll (and no magazine HP absorb on the CBC path).
            // Protection, Forge filtering and the stale check above still apply.
            if(cell.absolute){destroy(level,pos,job,cell);absolute++;}
            // CBC owns accumulated health, crack sync, restoration and recovery. Standard destroy
            // retains BE cleanup, neighbour notifications and VS collision updates.
            else CreateBigCannons.BLOCK_DAMAGE.damageBlock(pos,added,cell.state,level,(l,p)->destroy(l,p,job,cell));
            applied++;
            job.noteBlock(cell.ref.shipId());
        }finally{DestructionParticleBudget.leave();WeaponFxGate.leaveBlockFx();}
        return true;
    }

    private void destroy(net.minecraft.world.level.Level l,BlockPos p,DestructionJob job,DestructionCell cell){
        if(cell.kinetic)com.yourname.radaraddon.magazine.MagazineBreakCause.markAp(p);
        else com.yourname.radaraddon.magazine.MagazineBreakCause.markBlast(p);
        // Ground containers still spill. Ground block loot uses vanilla-like
        // explosion decay, capped per blast. Dropping every block left tens of thousands of items.
        if(cell.ref.shipId()==0&&l instanceof ServerLevel level)com.yourname.radaraddon.campaign.CampaignScars.noteBreak(level,p,cell.state); // craters at campaign nodes are put back later
        boolean drop=DestructionDrops.roll(cell.ref.shipId(),job.request.profile().power(),job.drops,l.random.nextDouble());
        if(drop)job.drops++;
        job.broken++;if(cell.ref.shipId()!=0)job.shipBroken++;
        boolean ship = cell.suppressSpills && !cell.kinetic;
        if (ship) DestructionDrops.enterShip();
        try {
            long id=cell.ref.shipId();
            // Native CBC shells are already observed by the shell scope, including our own
            // penetration adapter. Never count a synchronous break on both paths.
            boolean flight=id>0 && l instanceof ServerLevel sl && CraftSessions.tracksDamage(sl,id);
            boolean track=flight ? job.weaponShip>=0 && !TrackShellScope.active(l) : job.missileSource;
            Object hull=id>0 && track ? VsPhysics.loadedShipById(l,id):null;
            double before=hull==null?0:VsPhysics.inertiaMassOrNaN(hull);
            if (id == 0 && l instanceof ServerLevel terrain) TerrainRestoration.breakGround(terrain, p, cell.state, drop);
            else if(!DestructionBreaker.breakBlock(l,p,drop))return;
            if(hull!=null && l instanceof ServerLevel level && !l.getBlockState(p).equals(cell.state)){
                var loss=job.hullLoss.computeIfAbsent(id,k->new AirframeLoss(hull,before));
                if(flight && loss.hull==hull)loss.pendingBlocks++;
                if(loss.lost(hull,before,VsPhysics.inertiaMassOrNaN(hull))
                        && (!flight || hostile(level,id,job))){
                    if(flight)com.yourname.radaraddon.combat.HitMarkerServer.vehicle(level,job.request.owner(),job.weaponShip,id,true);
                    CraftSessions.lostHull(level,id,hull);
                }
            }
        } finally {
            if (ship) DestructionDrops.leaveShip();
        }
    }

    private static long launcher(Entity source){
        long ship=ShipDamageEvents.launchShipOf(source);
        return ship>0?ship:Math.max(0,LaunchIdentity.fromShip(source));
    }

    private static boolean hostile(ServerLevel level,long id,DestructionJob job){
        return job.weaponShip>=0 && (job.weaponIff==0 || !new TargetIff(job.weaponShip,job.weaponIff).friendly(level,id))
                && CraftSessions.hostileDamage(level,id,job.weaponShip,
                    job.request.owner()==null?null:level.getServer().getPlayerList().getPlayer(job.request.owner()));
    }

    // Send confirmed removals before the next server tick. The existing combat ledger counts
    // applied cells (including partial cracks) and may be drained long after this commit.
    static void reportAirframe(ServerLevel level,DestructionJob job){
        if(job.hullLoss.isEmpty())return;
        for(var entry:job.hullLoss.entrySet()){
            long id=entry.getKey();
            AirframeLoss loss=entry.getValue();
            int broken=loss.pendingBlocks;
            loss.pendingBlocks=0;
            if(broken<=0 || job.airframeSettled(id) || VsPhysics.loadedShipById(level,id)!=loss.hull || !hostile(level,id,job))continue;
            var owner=job.request.owner()==null?null:level.getServer().getPlayerList().getPlayer(job.request.owner());
            CraftSessions.damage(new ShipDamageEvent(level,id,job.weaponShip,owner,job.weaponType,
                    ShipDamageKind.BLOCKS,broken,level.getGameTime()));
        }
    }

    private static void settleBlock(ServerLevel level, BlockPos pos, DestructionCell cell) {
        boolean ship = cell.suppressSpills && !cell.kinetic;
        if (ship) DestructionDrops.enterShip();
        try {
            if (cell.ref.shipId() == 0) TerrainRestoration.lostSupport(level, pos);
            DestructionBreaker.settle(level,pos,cell.state);
        } finally {
            if (ship) DestructionDrops.leaveShip();
        }
    }

    /**
     * BLAST-6: the table cells this blast broke, by dimension: the block there is no longer the one the table holds. Cells in chunks
     * not loaded now are left out (never loaded to look).
     */
    Map<String,Set<Long>> brokenCells(ServerLevel root,DestructionJob job){
        Map<String,Set<Long>> out=new HashMap<>();
        for(var cell:job.commits){
            if(cell.fluid)continue;
            ServerLevel level=dimension(root,cell.ref.dimension());BlockPos pos=cell.ref.pos();
            if(level==null||level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4)==null||level.getBlockState(pos)==cell.state)continue;
            out.computeIfAbsent(cell.ref.dimension(),k->new HashSet<>()).add(cell.ref.position());
        }
        return out;
    }

    private static final int[][] SIDES={{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}};

    /**
     * BLAST-6: a broken cell with a loaded, non-air neighbour this blast did not break is at the crater's edge: its neighbours get
     * the updates its break skipped (DestructionBreaker.settle). Cells inside the crater are skipped.
     */
    void settle(ServerLevel root,DestructionCell cell,Map<String,Set<Long>> broken){
        Set<Long> set=broken.get(cell.ref.dimension());
        if(set==null||!set.contains(cell.ref.position()))return;
        ServerLevel level=dimension(root,cell.ref.dimension());if(level==null)return;
        BlockPos pos=cell.ref.pos();
        // Six offsets per broken surface block used to allocate six BlockPos
        // objects. The mutable probe is confined to this check and never
        // escapes to a cache, ticket or callback.
        BlockPos.MutableBlockPos q=new BlockPos.MutableBlockPos();
        for(int[] o:SIDES){
            q.set(pos.getX()+o[0],pos.getY()+o[1],pos.getZ()+o[2]);
            if(set.contains(q.asLong())||level.getChunkSource().getChunkNow(q.getX()>>4,q.getZ()>>4)==null||level.getBlockState(q).isAir())continue;
            settleBlock(level,pos,cell);
            return;
        }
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
            CbcDamageUnloaded.unload(level);
            var service=LIVE.remove(level);
            if(service!=null)for(var job:service.jobs){
                reportBlocks(level,job);
                INDEX.remove(job);
                AmmoChunkLeases.release(level,job.request.id(),LeasePurpose.EVENT);
            }
            // Other dimensions' services may have cached this level (levelCache, DestructionDomain.bound).
            for(var other:LIVE.values()){
                other.levelCache.values().removeIf(l->l==level);
                for(var job:other.jobs)for(var d:job.domains)if(d.bound==level)d.bound=null;
            }
        }
    }

    static boolean allowed(){return CBCConfigs.SERVER.munitions.damageRestriction.get().explosiveInteraction()!=Level.ExplosionInteraction.NONE;}
    static boolean allowedContact(){return CBCConfigs.SERVER.munitions.damageRestriction.get()!=rbasamoyai.createbigcannons.config.CBCCfgMunitions.GriefState.NO_DAMAGE;}
    static Explosion descriptor(ServerLevel level,DestructionRequest request,Vec3 center){
        return descriptor(level,request,center,false);
    }
    private static Explosion descriptor(ServerLevel level,DestructionRequest request,Vec3 center,boolean customFeedback){
        Entity source=request.source()==null?null:level.getEntity(request.source());
        return new DestructionExplosion(level,source,center,(float)request.profile().power(),customFeedback);
    }

    /** Called only for successful Level.setBlock. Snapshot geometry stays fixed; replacement loses old dose. */
    public static void blockChanged(Level level,BlockPos pos){
        if(level==null||level.isClientSide())return;
        if(level instanceof ServerLevel sl){
            CbcDamageUnloaded.changed(sl,pos);
            if(TrackShellScope.active()){
                Entity shell=TrackShellScope.broken(sl,pos);
                if(shell!=null)cbcBreak(sl,pos,shell);
            }
        }
        if(INDEX.isEmpty())return;
        String dim=level.dimension().location().toString();
        var list=INDEX.at(dim,pos.asLong());
        if(list==null||list.isEmpty())return;
        for(var hit:List.copyOf(list)){hit.cell.stale=true;hit.service.setDirty();}
    }

    private static void cbcBreak(ServerLevel level,BlockPos pos,Entity shell){
        if(!VsPhysics.isLiveLevel(level))return;
        long id=VsPhysics.shipId(VsPhysics.shipAt(level,pos));
        if(id<=0 || !CraftSessions.tracksDamage(level,id))return;
        long launch=launcher(shell);
        var shooter=com.yourname.radaraddon.campaign.CampaignCombat.owner(shell);
        var player=shooter==null?null:level.getServer().getPlayerList().getPlayer(shooter);
        if(new TargetIff(launch,LaunchIdentity.stampCode(shell)).friendly(level,id)
                || !CraftSessions.hostileDamage(level,id,launch,player))return;
        var key=net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getKey(shell.getType());
        CraftSessions.damage(new ShipDamageEvent(level,id,launch,player,key==null?"":key.toString(),
                ShipDamageKind.BLOCKS,1,level.getGameTime()));
    }

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
        long start=System.nanoTime();List<ServerLevel> levels=new ArrayList<>();
        for(ServerLevel level:event.getServer().getAllLevels())if(VsPhysics.isLiveLevel(level)){get(level);levels.add(level);}
        // BLAST-3: per dimension up to ACTIVE_PER_DIMENSION runnable jobs of this session and as many from the save; a slot freed by a
        // finished or waiting job is filled at once. The save's jobs are stepped only while no job of this session is. The queue keeps
        // arrival order (nothing rotates to the tail); jobs F1 holds back and jobs parked on unloaded chunks never take a slot.
        List<DestructionJob> activeFresh=new ArrayList<>(),activeOld=new ArrayList<>();Map<DestructionJob,ServerLevel> owners=new IdentityHashMap<>();
        for(var level:levels){var service=get(level);service.plan(level);service.refill(level,level.getGameTime(),activeFresh,activeOld,owners);}
        int visits=0,commits=0;long budget=DestructionMath.budgetNanos(tickStartNanos==0?-1:start-tickStartNanos);
        while(visits<MAX_VISITS&&commits<MAX_COMMITS&&System.nanoTime()-start<budget){
            List<DestructionJob> pool=!activeFresh.isEmpty()?activeFresh:activeOld;
            if(pool.isEmpty())break;
            int index=Math.floorMod(roundRobin++,pool.size());var job=pool.get(index);
            var level=owners.get(job);var service=get(level);long now=level.getGameTime();
            // Picked jobs are not held, and no other picked job can come to hold them this tick; checked again all the same.
            if(service.hold.held(job,now)){service.retire(level,now,pool,index,activeFresh,activeOld,owners);continue;}
            long waits=job.waits;
            int before=job.commit;
            boolean done;
            try{done=job.step(service,level);}
            catch(Exception t){
                // One broken job must not stop every other blast this tick. Ship blocks it already broke still count.
                reportBlocks(level,job);
                INDEX.drop(job,service.jobs,service.pendingContacts);service.hold.remove(job);service.listed--;job.gone=true;service.left(job,now);
                if(!job.contact)service.remember(job.request.id());
                RadarAddonMod.LOGGER.warn("破坏任务失败 id="+job.request.id(),t);
                for(var l:levels)AmmoChunkLeases.release(l,job.request.id(),LeasePurpose.EVENT);
                service.setDirty();service.retire(level,now,pool,index,activeFresh,activeOld,owners);continue;
            }
            visits++;if(job.commit>before)commits++;
            if(job.bfFire){job.bfFire=false;BackfaceEffect.fire(level,job);}
            service.setDirty();
            // BLAST-6: the stall clock runs over waiting steps only; one step of progress resets it.
            if(done||job.waits==waits){job.stallSince=Long.MIN_VALUE;job.waitReason=null;service.lastProgress=now;}
            else if(job.stallSince==Long.MIN_VALUE)job.stallSince=now;
            else if(!job.expired&&DestructionSchedule.stallOver(now,job.stallSince))service.expire(level,job,now,false);
            if(done){
                if(!job.contact)trace(level,job);
                reportBlocks(level,job);
                INDEX.remove(job);
                service.jobs.remove(job);service.hold.remove(job);service.listed--;service.finished++;job.gone=true;service.left(job,now);
                // Contact ids are random and never deduplicated; keeping them would evict terminal/nuke ids.
                if(job.contact)service.pendingContacts.values().remove(job);else service.remember(job.request.id());
                service.maxDelay=Math.max(service.maxDelay,level.getGameTime()-job.createdTick);service.lastFinish=now;
                for(var l:levels)AmmoChunkLeases.release(l,job.request.id(),LeasePurpose.EVENT);
                service.retire(level,now,pool,index,activeFresh,activeOld,owners);
            }else if(job.waits>waits){job.benched=now;service.retire(level,now,pool,index,activeFresh,activeOld,owners);} // next tick (on an unloaded terrain chunk it parks)
        }
        for(var job:activeFresh){job.running=false;job.urgent=false;reportAirframe(owners.get(job),job);}
        for(var job:activeOld){job.running=false;reportAirframe(owners.get(job),job);}
        for(var level:levels)get(level).watch(level,level.getGameTime());
        long elapsed=System.nanoTime()-start;
        for(var level:levels){var service=get(level);service.lastNanos=elapsed;service.maxNanos=Math.max(service.maxNanos,elapsed);service.lastVisits=visits;service.lastCommits=commits;if(visits>0){service.timings[service.timingCursor++%512]=elapsed;service.timingCount=Math.min(512,service.timingCount+1);}}
    }

    /**
     * BLAST-6: the job stops waiting. Whatever it still cannot reach is skipped and counted (sample/filterEvents/commit/prepareCookoff),
     * so it finishes within a few steps and releases its leases and its F1 hold. Cells it can reach still break exactly as before.
     */
    void expire(ServerLevel level,DestructionJob job,long now,boolean kick){
        if(job.expired)return;
        job.expired=true;job.unpark();
        if(kick)kicked++;else expired++;
        expiredSinceWatch++;
        if(expireLines<8){
            expireLines++;
            var c=job.request.center();
            RadarAddonMod.LOGGER.warn(String.format(Locale.ROOT,"[weapon-destruction] job %s %s at %.1f %.1f %.1f %s: waited %ds on %s (%s, age %ds); unreachable cells are skipped from now on",
                job.request.id().toString().substring(0,8),job.kind(),c.x,c.y,c.z,kick?"kicked":"stalled",
                job.stallSince==Long.MIN_VALUE?0:(now-job.stallSince)/20,job.waitReason==null?"held":job.waitReason,job.phase(),(now-job.createdTick)/20));
        }
    }

    /** BLAST-6 (/radar_destruction kick): expire every job that is waiting (or every job with {@code all}); returns how many. */
    public int kick(ServerLevel level,boolean all){
        long now=level.getGameTime();int n=0;
        for(var job:jobs)if(!job.expired&&(all||job.stallSince!=Long.MIN_VALUE||job.parked())){expire(level,job,now,true);n++;}
        if(n>0)setDirty();
        return n;
    }

    /** BLAST-6: one WARN a watchdog period when jobs are queued but none progressed for that long, or jobs were expired in it. */
    void watch(ServerLevel level,long now){
        if(jobs.isEmpty()||nextWatch==0)lastProgress=now; // nextWatch 0: first look of this session (jobs loaded from the save)
        if(nextWatch==0)nextWatch=now+DestructionSchedule.WATCH_TICKS;
        if(now<nextWatch)return;
        nextWatch=now+DestructionSchedule.WATCH_TICKS;
        boolean stuck=!jobs.isEmpty()&&now-lastProgress>=DestructionSchedule.WATCH_TICKS;
        if(stuck||expiredSinceWatch>0)
            RadarAddonMod.LOGGER.warn("[weapon-destruction] watchdog: "+(stuck?"no progress for "+(now-lastProgress)/20+"s, ":"")
                +expiredSinceWatch+" job(s) expired in the last "+DestructionSchedule.WATCH_TICKS/20+"s; "+status(level,now));
        expiredSinceWatch=0;expireLines=0;
    }

    /** BLAST-6: one-line queue state for the watchdog and /radar_destruction status. */
    public String status(ServerLevel level,long now){
        int fresh=0,saved=0,parked=0,held=0,waiting=0,expiring=0;Map<String,Integer> reasons=new TreeMap<>();DestructionJob oldest=null,stalled=null;
        for(var job:jobs){
            if(job.background)saved++;else fresh++;
            if(job.parked())parked++;
            if(job.expired)expiring++;
            String why=job.waitReason;
            if(job.stallSince!=Long.MIN_VALUE){waiting++;if(stalled==null||job.stallSince<stalled.stallSince)stalled=job;}
            else if(!job.contact&&hold.holder(job,now)!=null){held++;why="f1-hold";}
            if(why!=null)reasons.merge(why,1,Integer::sum);
            if(oldest==null||job.createdTick<oldest.createdTick)oldest=job;
        }
        StringBuilder b=new StringBuilder();
        b.append("queue=").append(jobs.size()).append(" fresh=").append(fresh).append(" saved=").append(saved).append(" parked=").append(parked)
            .append(" waiting=").append(waiting).append(" held=").append(held).append(" expiring=").append(expiring).append(" reasons=").append(reasons)
            .append(" submitted=").append(submitted).append(" finished=").append(finished).append(" expired=").append(expired).append(" kicked=").append(kicked)
            .append(" skippedCells=").append(skippedCells).append(" stallTimeout=").append(DestructionSchedule.stallTicks()/20).append('s')
            .append(" lastFinish=").append(lastFinish==Long.MIN_VALUE?"never":(now-lastFinish)/20+"s ago");
        if(oldest!=null)b.append(" oldest=").append(describe(oldest,now));
        if(stalled!=null&&stalled!=oldest)b.append(" longestWait=").append(describe(stalled,now));
        return b.toString();
    }
    private static String describe(DestructionJob job,long now){
        return job.request.id().toString().substring(0,8)+"("+job.kind()+" "+job.phase()+" age="+(now-job.createdTick)/20+"s"
            +(job.stallSince==Long.MIN_VALUE?"":" waiting="+(now-job.stallSince)/20+"s on "+job.waitReason)+(job.expired?" expired":"")+")";
    }

    /** One line when a blast reached a ship or broke nothing it dosed; see DestructionTrace. */
    private static void trace(ServerLevel level,DestructionJob job){
        int dosed=0,shipDosed=0,stale=0,sub=0;double peak=0,peakToughness=0;
        if(job.commits!=null)for(var c:job.commits){dosed++;if(c.ref.shipId()!=0)shipDosed++;if(c.stale)stale++;}
        // Peak over every dosed cell, not only commits: an all-faint iron blast must still show its dose and T.
        for(var c:job.cells.values()){
            if(c.state.isAir()||c.fluid||c.dose<=0)continue;
            if(c.dose>peak){peak=c.dose;peakToughness=c.toughness;}
            if(c.dose>=1&&!DestructionMath.worthCommit(c.dose,c.toughness,c.kinetic))sub++;
        }
        StringBuilder ships=new StringBuilder();
        for(var d:job.domains)if(d.shipId!=0){if(ships.length()>0)ships.append(',');ships.append(d.shipId);}
        StringBuilder dropped=new StringBuilder();
        for(long id:job.droppedShips){if(dropped.length()>0)dropped.append(',');dropped.append(id);}
        var r=job.request;var c=r.center();
        StringBuilder gone=new StringBuilder();
        for(long id:job.goneShips){if(gone.length()>0)gone.append(',');gone.append(id);}
        String line=DestructionTrace.line(r.id().toString().substring(0,8),c.x,c.y,c.z,r.profile().power(),r.profile().rays(),
            ships.toString(),dropped.toString(),dosed,shipDosed,job.filtered,stale,job.broken,job.shipBroken,level.getGameTime()-job.createdTick,
            peak,peakToughness,r.profile().penetration(),sub,job.bfFound?job.bfR:0,job.bfK,job.bfWhy,gone.toString());
        Vec3 inc=r.incident();
        line=DestructionTrace.withImpact(line,inc!=null,inc==null?0:inc.x,inc==null?0:inc.y,inc==null?0:inc.z,r.snapshot());
        // Tagged blasts (naval warheads, NG-N2) always log their crater: broken cells = volume in blocks.
        String tag=TaggedBlastTrace.take(r.id());
        if(tag!=null)RadarAddonMod.LOGGER.info(TaggedBlastTrace.line(tag,r.id().toString().substring(0,8),c.x,c.y,c.z,
            r.profile().power(),job.broken,job.shipBroken,job.absoluteCells,dosed,level.getGameTime()-job.createdTick));
        if(line==null)return;
        // Keep the projectile UUID, not attackerOf's owner fallback; join native impacts to bounded flight records.
        line+=" blastId="+r.id()+" sourceUuid="+(r.source()==null?"none":r.source());
        if(job.absoluteRadius>0)line+=String.format(java.util.Locale.ROOT," absR=%.1f abs=%d",job.absoluteRadius,job.absoluteCells);
        // An all-faint ground blast (no ship, nothing committed): at most one line a minute, like refusal().
        if(ships.length()==0&&dropped.length()==0&&dosed==0){
            long now=level.getGameTime();
            if(lastFaintLog!=Long.MIN_VALUE&&now>=lastFaintLog&&now-lastFaintLog<1200)return;
            lastFaintLog=now;
        }
        RadarAddonMod.LOGGER.info(line);
    }

    private static long lastFaintLog=Long.MIN_VALUE;
    /** A blast accepted but allowed to break nothing; at most one line a minute. */
    private static void refusal(ServerLevel level,DestructionRequest request,String why){
        // TC-1: per-reason throttle (DiagThrottle) instead of one line a minute for all reasons, and the source type.
        long dropped=DiagThrottle.allow("refusal:"+why);if(dropped<0)return;
        var c=request.center();
        Entity src=attackerOf(level,request.source());
        RadarAddonMod.LOGGER.info(String.format(Locale.ROOT,"[weapon-destruction] blast %s at %.1f %.1f %.1f breaks no blocks: %s source=%s (+%d similar)",
            request.id().toString().substring(0,8),c.x,c.y,c.z,why,src==null?"gone":src.getType().toShortString(),dropped));
    }

    private static void reportBlocks(ServerLevel level,DestructionJob job){
        if(job.appliedBlocks.isEmpty())return;
        Entity attacker=attackerOf(level,job.request.source());
        if(attacker==null)attacker=attackerOf(level,job.request.owner());
        Long launch=LAUNCH.get(job.request.id());
        for(var entry:job.appliedBlocks.entrySet()) {
            com.yourname.radaraddon.observer.ReplayCombatHooks.blocks(level,job.request.id(),
                    launch==null?0:launch,entry.getKey(),entry.getValue(),job.request.center());
            com.yourname.radaraddon.combat.ShipDamageEvents.blocks(level,entry.getKey(),attacker,entry.getValue(),launch==null?0L:launch,job.airframeSettled(entry.getKey()));
            // Never replace an expired munition's identity with its owner for learning credit.
            com.yourname.radaraddon.deadlystrike.DsLearnHits.shipBlocks(level,job.request.source(),entry.getKey(),entry.getValue());
        }
        job.appliedBlocks.clear();
    }

    /** The blast's source entity, or its owner once the source has exploded and been removed. */
    /** Launching ship of each blast's round, taken while the round still existed (not saved: kill credit only). */
    private static final Map<UUID,Long> LAUNCH=Collections.synchronizedMap(new LinkedHashMap<>(){@Override protected boolean removeEldestEntry(Map.Entry<UUID,Long> e){return size()>2048;}});
    static void rememberLaunch(UUID request,long ship){if(request!=null&&ship>0)LAUNCH.put(request,ship);}
    static Entity attackerOf(ServerLevel level,DestructionRequest request){
        Entity attacker=attackerOf(level,request.source());
        return attacker!=null?attacker:attackerOf(level,request.owner());
    }
    static Entity attackerOf(ServerLevel level,UUID id){
        if(level==null||id==null)return null;
        Entity found=level.getEntity(id);
        if(found!=null)return found;
        if(level.getServer()==null)return null;
        return level.getServer().getPlayerList().getPlayer(id);
    }

    private void remember(UUID id){completed.add(id);while(completed.size()>8192)completed.remove(completed.iterator().next());}
    public boolean claimTerminal(UUID id){if(completed.contains(id))return false;remember(id);setDirty();return true;}
    public boolean completed(UUID id){return completed.contains(id);}
    @SubscribeEvent public static void stop(ServerStoppedEvent event){LIVE.clear();roundRobin=0;INDEX.clear();}

    public String diagnostics(){long[] sorted=Arrays.copyOf(timings,timingCount);Arrays.sort(sorted);long p95=timingCount==0?0:sorted[(int)Math.ceil(timingCount*.95)-1];return "jobs="+jobs.size()+" submitted="+submitted+" finished="+finished+" duplicate="+duplicates+" unknown="+unknown+" applied="+applied+" absolute="+absolute+" stale="+stale+" visits="+lastVisits+" commits="+lastCommits+" globalUs="+lastNanos/1000+" activeP95Us="+p95/1000+" maxUs="+maxNanos/1000+" maxDelayTicks="+maxDelay;}

    @Override public CompoundTag save(CompoundTag n){
        if(foreign!=null){n.merge(foreign);return n;}
        n.putInt("schema",2);ListTag js=new ListTag();for(var job:jobs)js.add(job.save());n.put("jobs",js);
        long[] done=new long[completed.size()*2];int i=0;
        for(UUID id:completed){done[i++]=id.getMostSignificantBits();done[i++]=id.getLeastSignificantBits();}
        n.putLongArray("done",done);return n;
    }
    private static WeaponDestructionService load(CompoundTag n,ServerLevel level){
        int schema=n.getInt("schema");
        if(!DestructionSchedule.knownSchema(schema)){
            var kept=new WeaponDestructionService();kept.foreign=n.copy();return kept;
        }
        var service=new WeaponDestructionService();
        for(Tag a:n.getList("jobs",Tag.TAG_COMPOUND)){
            var job=DestructionJob.load((CompoundTag)a,level);job.background=true;service.enqueue(job);
            var key=job.contactKey();if(key!=null)service.pendingContacts.put(key,job);
        }
        if(schema==1){
            for(Tag a:n.getList("completed",Tag.TAG_COMPOUND))service.remember(((CompoundTag)a).getUUID("id"));
        }else{
            long[] done=n.getLongArray("done");
            for(int i=0;i+1<done.length;i+=2)service.remember(new UUID(done[i],done[i+1]));
        }
        for(var job:service.jobs)for(var cell:job.cells.values())INDEX.add(cell.ref.dimension(),cell.ref.position(),cell,service);
        return service;
    }
}
