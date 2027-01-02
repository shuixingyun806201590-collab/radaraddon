package com.yourname.radaraddon.munition.runtime;

import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.flight.*;
import com.yourname.radaraddon.munition.terrain.*;
import com.yourname.radaraddon.munition.runtime.net.MunitionNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import java.util.*;

/** Per-level single-writer authority. Prototype admission is off until enabled by an operator. */
public final class MunitionRuntime {
    private static final Map<ServerLevel,MunitionRuntime> LEVELS=new IdentityHashMap<>();
    private final ServerLevel level;
    private final MunitionSavedData data;
    public final MunitionMetrics metrics=new MunitionMetrics();
    private final ArrayList<MunitionRecord> tickRecords=new ArrayList<>();
    private final MunitionInteractionFrame interactionFrame=new MunitionInteractionFrame();
    private final ArrayList<com.yourname.radaraddon.vs2.WorldShipRayTarget> shipCandidates=new ArrayList<>();
    private long lastTick=Long.MIN_VALUE;
    private int emptyTicks;
    static final int WAIT_LIMIT_TICKS=200;
    static final int EVENT_WAIT_LIMIT_TICKS=40;
    private static final int HEIGHT_IDLE_TICKS=100;
    /** FX-02: impact snapshots frozen at contact, released at the terminal commit. Memory only, never saved. */
    private final java.util.IdentityHashMap<MunitionRecord,com.yourname.radaraddon.destruction.ImpactSnapshot> frozenImpacts=new java.util.IdentityHashMap<>();
    private MunitionRuntime(ServerLevel level) { this.level=level; data=MunitionSavedData.get(level); }
    public static MunitionRuntime get(ServerLevel level) { return LEVELS.computeIfAbsent(level,MunitionRuntime::new); }
    public static MunitionRuntime find(ServerLevel level) { return LEVELS.get(level); }
    public static void clear(ServerLevel level) { LEVELS.remove(level); }
    public static void clearAll() {
        LEVELS.clear();
        CloseMissileCommand.clear();
        AmmoBaseHeightService.setEnabled(false);
    }
    public void campaignIntercept(UUID id){MunitionRecord r=data.records.get(id);if(r==null||r.terminated)return;terminate(r);data.setDirty();}
    public Collection<MunitionRecord> records() { return Collections.unmodifiableCollection(data.records.values()); }
    public boolean enabled() { return MunitionPresentationPolicy.enabled(data.enabled, data.operatorOff, MunitionRuntimeConfig.defaultEnabled()); }
    public void enabled(boolean value) { data.enabled=value; data.operatorOff=!value; data.setDirty(); }
    public MunitionHandle handle(UUID id) { MunitionRecord r=data.records.get(id); return r==null||r.terminated?null:r.handle(); }
    public Entity resolve(UUID id) {
        MunitionRecord r=data.records.get(id);
        return r==null||r.terminated ? null : r.representation;
    }
    public static boolean managed(Entity e) { return e!=null && e.getPersistentData().getBoolean(RepresentationAdapter.LOGICAL); }

    /** Live logical record for this entity, or null when the runtime does not own it. */
    public static MunitionRecord live(Entity entity) {
        if (!managed(entity) || !(entity.level() instanceof ServerLevel level)) return null;
        MunitionRuntime runtime = find(level);
        if (runtime == null) return null;
        MunitionRecord record = runtime.data.records.get(entity.getUUID());
        return record == null || record.terminated ? null : record;
    }

    public static boolean admissionEnabled(Entity entity) {
        return entity!=null && entity.tickCount<=1 && entity.level() instanceof ServerLevel sl
            && com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(sl) && get(sl).enabled();
    }

    /** Called before either original entity's tick. A managed entity never advances its own trajectory. */
    public static boolean entityTick(Entity e) {
        if(e.level().isClientSide()) {
            return com.yourname.radaraddon.munition.runtime.net.MunitionClientBridge.apply(e);
        }
        if(!(e.level() instanceof ServerLevel sl) || !com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(sl))return false;
        MunitionRuntime runtime=get(sl);
        MunitionRecord r=runtime.data.records.get(e.getUUID());
        if(r!=null) {
            if(r.representation==null) { r.representation=e; r.virtual=false; e.getPersistentData().putBoolean(RepresentationAdapter.LOGICAL,true); }
            else if(r.representation!=e) { e.getPersistentData().putBoolean(RepresentationAdapter.TRANSFER,true); e.discard(); }
            return true;
        }
        MunitionDefinition pending=MunitionTypes.CATALOG.byEntity(e);
        if(!runtime.enabled() || e.tickCount>1 || pending==null) {
            return false;
        }
        runtime.adopt(e);
        return true;
    }
    boolean admitDetached(Entity e) {
        if (e == null || !e.isAlive() || e.level()!=level || !e.isAddedToWorld()
                || managed(e) || !enabled() || e.tickCount != 0
                || data.records.containsKey(e.getUUID()) || MunitionTypes.CATALOG.byEntity(e)==null
                || level.isPositionEntityTicking(e.blockPosition())) return false;
        adopt(e);
        MunitionRecord record = data.records.get(e.getUUID());
        if (record == null) return false;
        if (RepresentationAdapter.change(level,record,true)) metrics.transitions++;
        metrics.spawnAdmissions++;
        return true;
    }
    void adopt(Entity e) {
        MunitionDefinition definition=MunitionTypes.CATALOG.byEntity(e);
        if(definition==null)throw new IllegalArgumentException("Unregistered munition");
        MunitionRecord r=new MunitionRecord(e.getUUID(),definition.kind(),e.saveWithoutId(new CompoundTag()));
        BreadMissileVsSafety.applyLaunchInertia(e);
        Vec3 p=MunitionKinematics.worldPos(e),v=MunitionKinematics.worldDelta(e).scale(20);
        r.state.positionX=p.x; r.state.positionY=p.y; r.state.positionZ=p.z;
        r.state.velocityX=v.x; r.state.velocityY=v.y; r.state.velocityZ=v.z;
        // Projectile yaw/pitch have the opposite X/Y signs to Entity.getLookAngle().
        double yaw=Math.toRadians(e.getYRot()),pitch=Math.toRadians(e.getXRot());
        Vec3 axis=MunitionKinematics.toWorldDir(e,new Vec3(Math.sin(yaw)*Math.cos(pitch),Math.sin(pitch),Math.cos(yaw)*Math.cos(pitch)));
        if(axis.lengthSqr()<1e-8)axis=new Vec3(0,0,1);
        Quaterniond q=new Quaterniond().rotationTo(new Vector3d(0,0,1),new Vector3d(axis.x,axis.y,axis.z));
        r.state.quaternionX=q.x; r.state.quaternionY=q.y; r.state.quaternionZ=q.z; r.state.quaternionW=q.w;
        r.initialAge=e.tickCount;
        if(e instanceof Projectile projectile && projectile.getOwner()!=null)r.owner=projectile.getOwner().getUUID();
        BreadMissileVsSafety.rememberLaunchContext(e);
        r.representation=e;
        e.getPersistentData().putBoolean(RepresentationAdapter.LOGICAL,true);
        r.entityData=e.saveWithoutId(new CompoundTag());
        data.records.put(r.id,r); data.setDirty();
        com.yourname.radaraddon.WeaponFlightChunkSupport.forget(level,r.id);
        ActiveMissileIndex.put(level,r.id,p);
    }

    public void tick() {
        long now=level.getGameTime();
        if(lastTick==now) { metrics.duplicateTicks++; return; }
        lastTick=now;
        if(data.records.isEmpty()) {
            // Once per idle spell: discarding every tick fought AmmoChunkLeases, which re-binds the dimension each tick (spark rQynPgudQC).
            if(!com.yourname.radaraddon.campaign.CampaignRuntime.enabled(level)&&emptyTicks<HEIGHT_IDLE_TICKS&&++emptyTicks==HEIGHT_IDLE_TICKS) {
                AmmoBaseHeightService.discard(level);
            }
            MunitionNetwork.sync(level,data.records.values(),metrics); return;
        }
        emptyTicks=0;
        long started=System.nanoTime(),physics=0,collision=0;
        int flightSteps=0;
        if(!AmmoBaseHeightService.enabled())AmmoBaseHeightService.setEnabled(true);
        interactionFrame.capture(level);
        tickRecords.clear(); tickRecords.addAll(data.records.values());
        var flightScale = MissileTuning.get(level);
        for(MunitionRecord r:tickRecords) {
            if(r.terminated)continue;
            if(r.lastTick==now) { metrics.duplicateTicks++; continue; }
            r.lastTick=now;
            if(r.representation==null)RepresentationAdapter.change(level,r,true);
            if(r.representation==null)continue;
            if(r.representation.isRemoved()) { terminate(r); continue; }
            if(CloseMissileCommand.dud(r)) {
                CloseMissileCommand.freezeDud(r);
                r.state.elapsedSeconds+=.05;
                if(++r.dudTicks>=com.yourname.radaraddon.AamDropSafe.GROUND_DESPAWN_TICKS) { terminate(r); continue; }
                RepresentationAdapter.apply(r.representation,r);
                ActiveMissileIndex.remove(level,r.id);
                AmmoChunkLeases.release(level,r.id);
                updateRepresentation(r);
                continue;
            }
            if(r.pendingImpact) { commitImpact(r); continue; }
            if(r.state.elapsedSeconds>=r.profile.lifetimeSeconds || r.state.positionY<level.getMinBuildHeight()-256) {
                com.yourname.radaraddon.destruction.TerminalDiag.declined(r.representation,
                        r.state.positionY<level.getMinBuildHeight()-256?"runtime_below_world":"runtime_lifetime",
                        new Vec3(r.state.positionX,r.state.positionY,r.state.positionZ));
                terminate(r); continue; }
            long pt=System.nanoTime();
            FlightKernel.sampleEnvironment(level.getSeed(),now,r.state.positionY,r.environment);
            CloseMissileCommand.arm(r);
            // Motor timing is per physics tick, independent of staggered seeker observations.
            if(r.kind==com.yourname.radaraddon.ordnance.OrdinanceAssembly.KIND)
                com.yourname.radaraddon.ordnance.OrdinanceIgnition.observe(level,r.representation,r.state,r.command);
            boolean optical=com.yourname.radaraddon.eo.OpticalWeaponService.owns(r.representation);
            int observationPeriod=optical?com.yourname.radaraddon.eo.OpticalSeekerAdapter.runtimePeriod(r.representation):4;
            if((r.definition.guidance()!=MunitionGuidanceAdapter.NONE || optical) && (!r.guidanceObserved
                    || Math.floorMod(now,observationPeriod)==Math.floorMod(r.id.hashCode(),observationPeriod))) {
                r.command.guidance.clear();
                if(optical)
                    com.yourname.radaraddon.eo.OpticalSeekerAdapter.observe(level,r.representation,r.state,r.command);
                else r.definition.guidance().observe(level,r.representation,r.state,r.command);
                r.guidanceObserved=true;
            }
            CloseMissileCommand.consumeIrcm(level,r);
            FlightKernel.step(r.flightProfile(flightScale.speed(),flightScale.acceleration()),r.state,r.command,r.environment,r.result,r.scratch);
            if (r.representation != null && now % 20L == 0L) {
                long irShot = r.representation.getPersistentData().getLong(
                        com.yourname.radaraddon.guidance.aam.IrLaunchCueService.NBT_SHOT);
                if (irShot != 0L) {
                    com.yourname.radaraddon.guidance.aam.IrShotTrace.note(irShot, "physics",
                            "lift=" + r.scratch.diagLiftN + " thrust=" + r.scratch.diagThrustN
                                    + " drag=" + r.scratch.diagZeroDragN + " induced=" + r.scratch.diagInducedN
                                    + " cross=" + r.scratch.diagCrossflowN);
                }
            }
            long simulationNs=System.nanoTime()-pt;
            physics+=simulationNs;
            flightSteps++;
            if(!r.result.valid) { metrics.invalidSteps++; stall(r); continue; }
            long ct=System.nanoTime();
            boolean clear=collide(r);
            long collisionNs=System.nanoTime()-ct;
            collision+=collisionNs;
            if(r.definition.entityClass()==com.yourname.radaraddon.bread.entity.GlidebombtansheEntity.class)
                com.yourname.radaraddon.munition.BombTickCost.MANAGED_GLIDE.record(level,simulationNs,collisionNs);
            if(r.terminated)continue;
            if(clear) {
                r.state.copyFrom(r.result.nextState); r.waitingTerrain=false; metrics.steps++;
                r.terrainWaitStreak=0; r.waitTicks=0; r.eventWaitTicks=0;
                AmmoChunkLeases.release(level,r.id,LeasePurpose.COLLISION);
            }
            RepresentationAdapter.apply(r.representation,r);
            ActiveMissileIndex.put(level,r.id,r.position());
            if(!r.pendingImpact)updateRepresentation(r);
        }
        data.records.values().removeIf(r->r.terminated);
        data.setDirty();
        MunitionNetwork.sync(level,records(),metrics);
        com.yourname.radaraddon.debug.CombatPerfProbe.simulated(flightSteps,physics,collision);
        metrics.physics.add(physics); metrics.collision.add(collision); metrics.total.add(System.nanoTime()-started);
    }

    private boolean collide(MunitionRecord r) {
        double[] xs=r.result.pathX,ys=r.result.pathY,zs=r.result.pathZ;
        AABB box=new AABB(xs[0],ys[0],zs[0],xs[4],ys[4],zs[4]);
        for(int i=1;i<4;i++)box=box.minmax(new AABB(xs[i],ys[i],zs[i],xs[i],ys[i],zs[i]));
        List<Entity> candidates=level.getEntities((Entity)null,box.inflate(1),e->e!=r.representation && !managed(e) && !BreadMissileVsSafety.isVsCollider(e) && e.isAlive() && e.isPickable());
        Vec3 ahead=r.position().add(r.velocity().scale(2)).add(0,2*r.environment.gravityY,0);
        AABB preparationSweep=box.minmax(new AABB(r.position(),ahead));
        // Only the final battlefield sweep requires an exact surface. Leave the rest
        // of an unobserved flight on its existing chunk-free server trajectory.
        boolean battlefield=com.yourname.radaraddon.campaign.RegionOrders.fieldContact(level,box);
        boolean precise=battlefield || interactionFrame.precise(box,r.preciseTerrain) || r.inFluid || !candidates.isEmpty() || com.yourname.radaraddon.campaign.CampaignCollision.nearby(level,box);
        boolean chunkFree = !battlefield && com.yourname.radaraddon.world.ChunkFreeWeapons.supportsLogicalFlight(r.representation)
                && (r.virtual || !level.isPositionEntityTicking(r.representation.blockPosition()));
        if(r.lastPreparationTick==Long.MIN_VALUE || level.getGameTime()-r.lastPreparationTick>=5 || precise!=r.preciseTerrain) {
            // The look-ahead can include a rider more than a thousand blocks from this step.
            // Prepare their future encounter without blocking the current, distant sweep on entity chunks.
            boolean preparePrecise=precise || interactionFrame.precise(preparationSweep,false);
            AmmoFlightPreparation.prepare(level,r.id,r.position(),r.velocity(),r.environment.gravityY,!preparePrecise,chunkFree);
            r.lastPreparationTick=level.getGameTime();
        }
        r.preciseTerrain=precise;
        interactionFrame.candidates(box,shipCandidates);
        boolean approximate=false, inFluid=r.inFluid;
        int fluidEntries=0;
        // Entity queries are only authoritative after every swept column has restored its entities.
        if(precise) {
            boolean ready=true;
            int minX=(int)Math.floor(box.minX-1)>>4,maxX=(int)Math.floor(box.maxX+1)>>4;
            int minZ=(int)Math.floor(box.minZ-1)>>4,maxZ=(int)Math.floor(box.maxZ+1)>>4;
            if((long)(maxX-minX+1)*(maxZ-minZ+1)>256) {
                waitTerrain(r,TerrainWaitReason.PRECISE_REGION); return false;
            }
            for(int x=minX;x<=maxX;x++)for(int z=minZ;z<=maxZ;z++) {
                ChunkPos cp=new ChunkPos(x,z);
                if(level.getChunkSource().getChunkNow(x,z)==null || !level.areEntitiesLoaded(cp.toLong())) {
                    if (chunkFree && com.yourname.radaraddon.world.ChunkDemand.ungeneratedForFlight(level,x,z)) continue;
                    AmmoChunkLeases.request(level,r.id,cp,LeasePurpose.COLLISION); ready=false;
                }
            }
            if(!ready) { waitTerrain(r,TerrainWaitReason.PRECISE_REGION); return false; }
        }
        long skipShip=BreadMissileVsSafety.launchShipId(r.representation);
        for(int i=0;i<4;i++) {
            Vec3 from=new Vec3(xs[i],ys[i],zs[i]),to=new Vec3(xs[i+1],ys[i+1],zs[i+1]);
            TerrainResult terrain=chunkFree ? AmmoTerrainProvider.queryChunkFree(level,from,to,skipShip,!precise,shipCandidates)
                    : AmmoTerrainProvider.queryFlight(level,from,to,skipShip,!precise,shipCandidates);
            Vec3 hit=terrain.hasHit()?terrain.hit().location():null;
            if(hit!=null && BreadMissileVsSafety.shouldIgnoreImpact(r.representation,terrain.hit().toBlockHit()))hit=null;
            Entity entityHit=null;
            double best=hit==null?Double.POSITIVE_INFINITY:from.distanceToSqr(hit);
            for(Entity candidate:candidates) {
                if(candidate.getUUID().equals(r.owner) && r.state.elapsedSeconds<.5)continue;
                if(BreadMissileVsSafety.skipLaunchHit(r.representation,new net.minecraft.world.phys.EntityHitResult(candidate)))continue;
                Optional<Vec3> intercept=candidate.getBoundingBox().inflate(.15).clip(from,terrain.exact()?to:terrain.knownEnd());
                if(intercept.isPresent() && intercept.get().distanceToSqr(from)<best) { hit=intercept.get(); best=from.distanceToSqr(hit); entityHit=candidate; }
            }
            var campaignHit=com.yourname.radaraddon.campaign.CampaignCollision.trace(level,from,to);
            var proxy=com.yourname.radaraddon.farshell.FarTargets.get(level,
                    com.yourname.radaraddon.farshell.FarTargets.pick(level,from,to));
            if(proxy!=null&&proxy.faction<0){
                Vec3 at=from.lerp(to,proxy.entry(from,to));
                double d=from.distanceToSqr(at);
                if(d<best&&(campaignHit==null||d<from.distanceToSqr(campaignHit.point()))){
                    if(!terrain.exact()){for(ChunkPos cp:terrain.requiredChunks())AmmoChunkLeases.request(level,r.id,cp,LeasePurpose.COLLISION);waitTerrain(r,TerrainWaitReason.PRECISE_REGION);return false;}
                    if(r.definition.blocksDetonation().test(r.representation)||CloseMissileCommand.coldContact(r))return false;
                    com.yourname.radaraddon.farshell.ShellServer.impact(level,proxy.id,at,(float)Math.max(1,r.definition.eventRadius()/3));
                    r.state.copyFrom(r.result.nextState);
                    r.state.positionX=at.x;r.state.positionY=at.y;r.state.positionZ=at.z;
                    r.impactEntity=null;r.contact=null;metrics.steps++;requestImpact(r,at);return false;
                }
            }
            if(campaignHit!=null&&from.distanceToSqr(campaignHit.point())<best){
                if(!terrain.exact()){for(ChunkPos cp:terrain.requiredChunks())AmmoChunkLeases.request(level,r.id,cp,LeasePurpose.COLLISION);waitTerrain(r,TerrainWaitReason.PRECISE_REGION);return false;}
                if(r.definition.blocksDetonation().test(r.representation)||CloseMissileCommand.coldContact(r))return false;
                if(battlefield){
                    // Use the registered warhead and its normal receipt at a confirmed
                    // contact. Do not also debit a direct hit using the preparation radius.
                    Vec3 at=campaignHit.point();r.state.copyFrom(r.result.nextState);
                    r.state.positionX=at.x;r.state.positionY=at.y;r.state.positionZ=at.z;
                    r.impactEntity=null;r.contact=null;metrics.steps++;requestImpact(r,at);
                    return false;
                }
                double damage=Math.max(5,r.definition.eventRadius()*4);
                com.yourname.radaraddon.campaign.CampaignCollision.commit(level,r.id,campaignHit.unit(),damage,r.owner,campaignHit.point());
                terminate(r);data.setDirty();return false;
            }
            if(hit!=null) {
                // Retain armed-flight time/fuel from this tick, but stop at the swept hit, never past it.
                r.state.copyFrom(r.result.nextState);
                r.state.positionX=hit.x; r.state.positionY=hit.y; r.state.positionZ=hit.z;
                metrics.steps++;
                if(entityHit==null && CloseMissileCommand.coldContact(r))return false;
                r.contact=entityHit==null?new MunitionContact(from,to,terrain.hit()):null;
                r.impactEntity=entityHit==null?null:entityHit.getUUID(); requestImpact(r,hit);
                if(entityHit==null && terrain.exact() && r.definition.contactHandler()==MunitionContactHandler.DETONATE)
                    com.yourname.radaraddon.observer.ReplayCombatHooks.hull(level,r.representation,r.contact.hit());
                return false;
            }
            if (terrain.waitReason() == TerrainWaitReason.UNGENERATED_SURFACE) {
                // Only a visual contact exists at this approximate surface. Never apply block/entity damage here.
                if (!r.definition.blocksDetonation().test(r.representation) && !CloseMissileCommand.coldContact(r)) {
                    r.impact = terrain.knownEnd();
                    emitTerminalFx(r);
                }
                terminate(r);
                return false;
            }
            boolean usable=terrain.exact() || ((!precise || chunkFree) && terrain.confidence()==TerrainConfidence.APPROXIMATE
                    && terrain.waitReason()==TerrainWaitReason.NONE);
            if(!usable) {
                waitTerrain(r,terrain.waitReason());
                // A bounded grace lets queued base samples finish; rejection/failure falls back locally.
                boolean prepareExact=precise || terrain.waitReason()!=TerrainWaitReason.NO_DATA
                        || r.terrainWaitStreak>=20 || !AmmoBaseHeightService.supported(level);
                for(ChunkPos cp:terrain.requiredChunks()) {
                    AmmoBaseHeightService.offer(level,cp.x,cp.z);
                    if(prepareExact)AmmoChunkLeases.request(level,r.id,cp,LeasePurpose.COLLISION);
                }
                return false;
            }
            approximate |= !terrain.exact();
            if(terrain.fluidEntry()!=null && !inFluid)fluidEntries++;
            inFluid=terrain.endInFluid();
        }
        if(approximate)metrics.approximateTicks++;
        metrics.fluidEntries+=fluidEntries; r.inFluid=inFluid;
        return true;
    }
    private void waitTerrain(MunitionRecord r,TerrainWaitReason reason) {
        r.terrainWaitStreak++; metrics.unknownTerrainTicks++;
        switch(reason) {
            case SHIP_GEOMETRY -> metrics.shipWaits++;
            case PRECISE_REGION -> metrics.preciseWaits++;
            default -> metrics.noDataWaits++;
        }
        stall(r);
    }
    private boolean stall(MunitionRecord r) {
        r.waitingTerrain=true;
        r.waitTicks++;
        if(r.waitTicks<WAIT_LIMIT_TICKS) return false;
        isolateWait(r);
        return true;
    }
    private void isolateWait(MunitionRecord r) {
        metrics.waitTimeouts++;
        com.yourname.radaraddon.destruction.TerminalDiag.declined(r.representation,"runtime_wait_timeout",
                new Vec3(r.state.positionX,r.state.positionY,r.state.positionZ));
        if(r.kind==CloseMissileCommand.KIND && r.representation!=null) {
            if(!com.yourname.radaraddon.AamDropSafe.isDud(r.representation))
                com.yourname.radaraddon.AamDropSafe.becomeDud(r.representation);
            CloseMissileCommand.freezeDud(r);
            return;
        }
        terminate(r);
    }
    private boolean eventAreaReady(Vec3 impact, int radius) {
        int minX=(int)Math.floor(impact.x-radius)>>4,maxX=(int)Math.floor(impact.x+radius)>>4;
        int minZ=(int)Math.floor(impact.z-radius)>>4,maxZ=(int)Math.floor(impact.z+radius)>>4;
        for(int x=minX;x<=maxX;x++) for(int z=minZ;z<=maxZ;z++) {
            ChunkPos cp=new ChunkPos(x,z);
            if(level.getChunkSource().getChunkNow(x,z)==null || !level.areEntitiesLoaded(cp.toLong())) return false;
        }
        return true;
    }
    private boolean eventWaitExpired(MunitionRecord r) {
        if(r.eventWaitTicks>=EVENT_WAIT_LIMIT_TICKS) return true;
        r.waitingTerrain=true;
        metrics.eventWaits++;
        r.eventWaitTicks++;
        if(r.eventWaitTicks<EVENT_WAIT_LIMIT_TICKS) return false;
        metrics.eventTimeouts++;
        return true;
    }
    private void updateRepresentation(MunitionRecord r) {
        double distance=Double.POSITIVE_INFINITY;
        for(var player:level.players())distance=Math.min(distance,player.position().distanceToSqr(r.position()));
        boolean virtual=r.virtual?distance>256*256:distance>384*384;
        if(!virtual && !level.isPositionEntityTicking(BlockPos.containing(r.position())))virtual=true;
        if(RepresentationAdapter.change(level,r,virtual)) {
            metrics.transitions++;
        }
    }
    private void requestImpact(MunitionRecord r,Vec3 pos) {
        if(r.terminated || r.pendingImpact)return;
        r.pendingImpact=true; r.impact=pos; r.pendingSince=level.getGameTime(); data.setDirty();
        if(r.contactState.sequence==Long.MAX_VALUE-1)throw new IllegalStateException("Munition contact sequence exhausted");
        r.contactState.sequence++;
        freezeImpact(r);
    }
    /**
     * FX-02 (Astra B2): freeze the impact data in the ship frame of THIS tick. The commit may wait several ticks for
     * event chunks while the ship moves; recomputing then would use the new transform. Memory only: an impact
     * restored from a save commits with its current velocity and no face (RuntimeImpactFreeze.release).
     */
    private void freezeImpact(MunitionRecord r) {
        MunitionContact c=r.contact;
        frozenImpacts.put(r,com.yourname.radaraddon.destruction.RuntimeImpactFreeze.freeze(level,
            new Vec3(r.state.velocityX/20,r.state.velocityY/20,r.state.velocityZ/20),
            c==null?null:c.from(),c==null?null:c.to(),c==null?null:c.hit(),level.getGameTime()));
    }
    /** All legacy detonation entrypoints converge here. A stale representation cannot detonate a new generation. */
    public static boolean interceptImpact(Entity e,Vec3 pos) {
        if(!managed(e) || !(e.level() instanceof ServerLevel sl))return false;
        MunitionRuntime runtime=get(sl); MunitionRecord r=runtime.data.records.get(e.getUUID());
        // TC-1: a logical-tagged entity with no record swallows its impact; it was silent.
        // TC-2 G5: no record = no runtime owner. Drop the stale logical tag and let the caller burst normally (was swallowed).
        if(r==null){com.yourname.radaraddon.destruction.TerminalDiag.declined(e,"runtime_no_record_fallthrough",pos);e.getPersistentData().remove(RepresentationAdapter.LOGICAL);return false;}
        if(r.committing)return false;
        if(r.representation==e)runtime.requestImpact(r,pos);
        return true;
    }
    private void commitImpact(MunitionRecord r) {
        if(r.terminated || r.impact==null)return;
        if(r.impactEntity==null && CloseMissileCommand.coldContact(r))return;
        if(r.definition.blocksDetonation().test(r.representation)) {
            r.state.elapsedSeconds+=.05;
            RepresentationAdapter.apply(r.representation,r);
            return;
        }
        // One ticket at the impact chunk; wait until every eventRadius chunk is present. Blast math is unchanged.
        int radius=r.definition.eventRadius();
        BlockPos impactBlock=BlockPos.containing(r.impact);
        ChunkPos impactChunk=new ChunkPos(impactBlock.getX()>>4,impactBlock.getZ()>>4);
        AmmoChunkLeases.request(level,r.id,impactChunk,LeasePurpose.EVENT,AmmoChunkLeases.eventTicketRadius(radius));
        boolean ready=eventAreaReady(r.impact,radius);
        // A provisional contact handled by a custom penetration callback is not a confirmed explosion.
        // Only definite terminal ground contacts are eligible for the early cosmetic event.
        if (!ready && r.impactEntity==null && r.contact!=null
                && r.contact.hit().kind()==com.yourname.radaraddon.vs2.WorldShipRayKind.BLOCK
                && r.definition.contactHandler()==MunitionContactHandler.DETONATE)
            emitTerminalFx(r);
        if(!ready && !eventWaitExpired(r)) return;
        if(r.contact!=null && r.definition.contactHandler()!=MunitionContactHandler.DETONATE) {
            interactionFrame.candidates(new AABB(r.contact.from(),r.contact.to()),shipCandidates);
            TerrainResult exact=AmmoTerrainProvider.queryFlight(level,r.contact.from(),r.contact.to(),BreadMissileVsSafety.launchShipId(r.representation),false,shipCandidates);
            if(!exact.exact()) {
                for(ChunkPos cp:exact.requiredChunks()) {
                    if(level.getChunkSource().getChunkNow(cp.x,cp.z)==null)
                        AmmoChunkLeases.request(level,r.id,cp,LeasePurpose.COLLISION);
                }
                if(!eventWaitExpired(r)) return;
            }
            if(exact.exact()) {
            if(!exact.hasHit()) { resumeAfterContact(r); return; }
            r.contact=new MunitionContact(r.contact.from(),r.contact.to(),exact.hit());
            freezeImpact(r); // re-confirmed contact: segment, cell, transform and time move together
            // Preserve a changed surface as a new preparation location before touching the world.
            if(r.impact.distanceToSqr(exact.hit().location())>1e-8) {
                r.impact=exact.hit().location(); r.state.positionX=r.impact.x; r.state.positionY=r.impact.y; r.state.positionZ=r.impact.z;
                return;
            }
            // Only the terminal explosion callback may bypass interceptImpact's guard.
            var cell=exact.hit().blockPos();
            if(cell!=null && level.getChunkSource().getChunkNow(cell.getX()>>4,cell.getZ()>>4)==null
                    && !eventWaitExpired(r)) return;
            MunitionContactDecision decision=Objects.requireNonNull(
                r.definition.contactHandler().commit(level,r.representation,r.contact,r.contactState));
            if(!r.contactState.valid())throw new IllegalStateException("Invalid contact state");
            if(decision==MunitionContactDecision.WAIT && !eventWaitExpired(r)) return;
            if(decision==MunitionContactDecision.PENETRATE || decision==MunitionContactDecision.DETONATE)
                com.yourname.radaraddon.observer.ReplayCombatHooks.hull(level,r.representation,r.contact.hit());
            if(decision==MunitionContactDecision.PENETRATE) {
                r.state.velocityX*=.92; r.state.velocityY*=.92; r.state.velocityZ*=.92;
            }
            if(decision==MunitionContactDecision.CONTINUE || decision==MunitionContactDecision.PENETRATE) { resumeAfterContact(r); return; }
            }
        }
        r.committing=true; r.terminated=true; // Guard precedes any reentrant explosion callbacks.
        emitTerminalFx(r);
        // Record commit-tick suppression even when an early cosmetic event was sent on a previous tick.
        com.yourname.radaraddon.weaponecho.FarExplosionEcho.noteLogical(level,r.id,r.impact);
        // FX-02: hand over the snapshot frozen at contact, before the state is written back and the entity's own
        // onHitEntity (refused hurt reverses the velocity) runs inside the impact callback.
        com.yourname.radaraddon.destruction.ImpactSnapshots.putRuntime(r.representation,
            com.yourname.radaraddon.destruction.RuntimeImpactFreeze.release(frozenImpacts.remove(r),
                new Vec3(r.state.velocityX/20,r.state.velocityY/20,r.state.velocityZ/20),level.getGameTime(),EVENT_WAIT_LIMIT_TICKS+1));
        RepresentationAdapter.apply(r.representation,r);
        Vec3 p=r.impact;
        try {
            Entity target=r.impactEntity==null?null:level.getEntity(r.impactEntity);
            r.definition.impact().commit(level,r.representation,p,target!=null&&target.isAlive()?target:null);
            metrics.impacts++;
            com.yourname.radaraddon.guidance.aam.IrShotTrace.noteEntity(r.representation, "result", "impact");
        } finally {
            r.committing=false; cleanup(r);
        }
    }
    private void emitTerminalFx(MunitionRecord r) {
        if (r.visualEventSent || r.impact==null) return;
        r.visualEventSent = true;
        com.yourname.radaraddon.weaponecho.FarExplosionEcho.noteLogical(level,r.id,r.impact);
        MunitionNetwork.sendEvent(level, r.owner, BreadMissileVsSafety.launchShipId(r.representation), new com.yourname.radaraddon.munition.runtime.net.MunitionEventPacket(
                level.dimension().location(), level.getGameTime(), r.id, r.kind,
                (byte)1, r.impact.x, r.impact.y, r.impact.z, r.definition.eventRadius()));
    }
    private void resumeAfterContact(MunitionRecord r) {
        frozenImpacts.remove(r); // flight resumes: that contact's frozen data is not this round's next impact
        r.contactState.appliedSequence=r.contactState.sequence;
        r.pendingImpact=false; r.impact=null; r.impactEntity=null; r.contact=null; r.waitingTerrain=false;
        r.eventWaitTicks=0; r.waitTicks=0;
        AmmoChunkLeases.release(level,r.id,LeasePurpose.EVENT);
        RepresentationAdapter.apply(r.representation,r);
    }
    private void terminate(MunitionRecord r) {
        if (r.terminated) return;
        if (r.representation != null) {
            com.yourname.radaraddon.guidance.aam.IrShotTrace.noteEntity(r.representation, "result", "terminate");
        }
        r.terminated = true;
        cleanup(r);
    }
    private void cleanup(MunitionRecord r) {
        frozenImpacts.remove(r);
        if(r.kind==CloseMissileCommand.KIND)com.yourname.radaraddon.heliircm.HeliIrcmAutoDispense.release(level,r.id);
        CloseMissileCommand.forget(r.id);
        ActiveMissileIndex.remove(level,r.id); AmmoChunkLeases.release(level,r.id);
        // A virtual representation never leaves the world, so tell the in-flight lists here.
        com.yourname.radaraddon.network.MitlRosterNotice.gone(level,r.id,r.representation,r.owner);
        if(r.representation!=null && !r.representation.isRemoved())r.representation.discard();
        data.setDirty();
    }
    public void onLeave(Entity entity) {
        if(entity.getPersistentData().getBoolean(RepresentationAdapter.TRANSFER))return;
        MunitionRecord r=data.records.get(entity.getUUID());
        if(r==null || r.representation!=entity || r.terminated)return;
        if(entity.getRemovalReason()==Entity.RemovalReason.UNLOADED_TO_CHUNK || entity.getRemovalReason()==Entity.RemovalReason.UNLOADED_WITH_PLAYER) {
            r.entityData=entity.saveWithoutId(new CompoundTag()); r.representation=null; r.virtual=true; r.generation++; data.setDirty();
        } else terminate(r);
    }
    public String report() { return metrics.report(data.records.size(),(int)data.records.values().stream().filter(r->r.virtual).count(),data.unread.size())+
        "; "+AmmoChunkLeases.report(level)+"/排队"+AmmoChunkLeases.pending(level)+"/拒绝重试"+AmmoChunkLeases.rejected(level)+
        "; 高度缓存="+AmmoBaseHeightService.cached(level)+"/排队"+AmmoBaseHeightService.pending(level)+"/拒绝"+AmmoBaseHeightService.rejected(level)+"/丢弃"+AmmoBaseHeightService.discarded(level)+"; 新弹接入="+enabled()+" / spawnAdmissions="+metrics.spawnAdmissions+" / spawnOverflow="+metrics.spawnAdmissionOverflow; }
    public void resetMetrics() {
        metrics.physics.clear();metrics.collision.clear();metrics.total.clear();
        metrics.steps=metrics.duplicateTicks=metrics.unknownTerrainTicks=metrics.approximateTicks=metrics.impacts=metrics.transitions=metrics.invalidSteps=metrics.sentSnapshots=metrics.sentBatches=0;
        metrics.noDataWaits=metrics.preciseWaits=metrics.shipWaits=metrics.eventWaits=metrics.fluidEntries=0;
        metrics.waitTimeouts=metrics.eventTimeouts=metrics.spawnAdmissions=metrics.spawnAdmissionOverflow=0;
    }
}
