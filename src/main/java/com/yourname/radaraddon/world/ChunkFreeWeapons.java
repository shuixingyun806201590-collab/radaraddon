package com.yourname.radaraddon.world;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.WeaponFlightChunkSupport;
import com.yourname.radaraddon.munition.terrain.AmmoBaseHeightService;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsAheadConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import java.lang.reflect.Method;
import java.lang.reflect.InvocationTargetException;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.TagsUpdatedEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Minecraft-only lifecycle for tagged first-party entities. No new tickets or network channel. */
@Mod.EventBusSubscriber(modid=RadarAddonMod.MOD_ID, bus=Mod.EventBusSubscriber.Bus.FORGE)
public final class ChunkFreeWeapons {
    public static final TagKey<EntityType<?>> TAG = TagKey.create(Registries.ENTITY_TYPE,
            new ResourceLocation(RadarAddonMod.MOD_ID, "chunk_free_weapons"));
    public static final TagKey<EntityType<?>> EXEMPT = TagKey.create(Registries.ENTITY_TYPE,
            new ResourceLocation(RadarAddonMod.MOD_ID, "far_visible_exempt"));
    private static final ConcurrentHashMap<Level, ChunkFreeFlightTable> ACTIVE = new ConcurrentHashMap<>();
    private static final Set<ResourceLocation> WARNED = ConcurrentHashMap.newKeySet();
    private static volatile boolean serverReady, ticketUnexplored = true;
    private static Method ON_HIT;
    private ChunkFreeWeapons() {}

    public static boolean supportsLogicalFlight(Entity representation) {
        return serverReady && representation != null && representation.getType().is(TAG);
    }

    public static boolean active(Entity entity) {
        return entity instanceof ChunkFreeAccess a && a.radaraddon$isChunkFree();
    }
    public static boolean skipTickets(Entity entity) {
        return entity instanceof ChunkFreeAccess a && a.radaraddon$isChunkFree()
                && (a.radaraddon$isChunkFreeTicketless() || independentSweep(entity));
    }
    private static boolean independentSweep(Entity e) {
        return e instanceof com.yourname.radaraddon.pbk.PbkBombEntity
                || e instanceof com.yourname.radaraddon.munitions.big_cannon.ClusterSubProjectile;
    }
    private static boolean own(EntityType<?> type) {
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(type);
        return id != null && RadarAddonMod.MOD_ID.equals(id.getNamespace());
    }
    private static void warnMissing(EntityType<?> type) {
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(type);
        if (id != null && WARNED.add(id))
            RadarAddonMod.LOGGER.warn("[HSE-FLY-1] first-party entity missing chunk_free_weapons or exemption: {}", id);
    }

    @SubscribeEvent
    public static void startup(ServerAboutToStartEvent event) {
        // Resolve targets after Mixin installation, before worlds/entities are loaded.
        Entity.class.getName();
        Projectile.class.getName();
        ServerLevel.class.getName();
        ServerChunkCache.class.getName();
        ON_HIT = null;
        try {
            ON_HIT = ObfuscationReflectionHelper.findMethod(Projectile.class, "m_6532_", HitResult.class);
            ChunkFreeHookAudit.mark(ChunkFreeHookAudit.HIT);
        } catch (RuntimeException ex) {
            RadarAddonMod.LOGGER.warn("[HSE-FLY-1] cannot resolve Projectile.onHit; disabling chunk-free lifecycle", ex);
        }
        serverReady = VsAheadConfig.weaponsFlyWithoutChunks() && ON_HIT != null && ChunkFreeHookAudit.serverReady();
        ticketUnexplored = VsAheadConfig.weaponsTicketUnexplored();
        if (VsAheadConfig.weaponsFlyWithoutChunks() && !serverReady)
            RadarAddonMod.LOGGER.warn("[HSE-FLY-1] disabled: missing lifecycle hooks mask={} expected={}",
                    ChunkFreeHookAudit.applied(), ChunkFreeHookAudit.SERVER_MASK);
        RadarAddonMod.LOGGER.info("[HSE-FLY-1] ready={} hooks={} expectedServerMask={}",
                serverReady, ChunkFreeHookAudit.applied(), ChunkFreeHookAudit.SERVER_MASK);
        AmmoBaseHeightService.setChunkFreeEnabled(serverReady);
    }

    @SubscribeEvent
    public static void tags(TagsUpdatedEvent event) {
        for (EntityType<?> type : ForgeRegistries.ENTITY_TYPES.getValues()) {
            if (own(type) && type.is(WeaponFlightChunkSupport.CHUNKLOAD_WEAPONS) && !type.is(TAG) && !type.is(EXEMPT))
                warnMissing(type);
        }
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void join(EntityJoinLevelEvent event) {
        Entity e = event.getEntity();
        Level level = event.getLevel();
        if (!(e instanceof ChunkFreeAccess access)) return;
        ChunkFreeFlightTable previousTable = ACTIVE.get(level);
        if (previousTable != null) {
            ChunkFreeFlightEntry previous = previousTable.entries.get(e.getUUID());
            if (previous != null) {
                Entity existing = previous.entity.get();
                if (existing == e && active(e)) return; // Duplicate join notification.
                if (existing != null && !existing.isRemoved() && existing != e) return;
                previousTable.remove(e.getUUID(), previous);
            }
        }
        access.radaraddon$setChunkFree(false);
        access.radaraddon$setChunkFreeTicketless(false);
        boolean live = level.isClientSide || level instanceof ServerLevel sl && VS2ReflectionHelper.isLiveMinecraftLevel(sl);
        if (!live || !own(e.getType())) return;
        boolean tagged = e.getType().is(TAG);
        if (e instanceof Projectile && !tagged && !e.getType().is(EXEMPT)) warnMissing(e.getType());
        if (!tagged || e.getPersistentData().getBoolean("radaraddonLogicalMunition")) return;
        boolean ready = level.isClientSide ? ChunkFreeHookAudit.clientReady() && VsAheadConfig.weaponsFlyWithoutChunks() : serverReady;
        if (!ready) return;
        ChunkFreeFlightTable table = ACTIVE.computeIfAbsent(level, k -> new ChunkFreeFlightTable());
        if (!table.add(e.getUUID(), new ChunkFreeFlightEntry(e))) return;
        access.radaraddon$setChunkFree(true);
        if (!ticketUnexplored && level instanceof ServerLevel sl) {
            Vec3 world = VS2ReflectionHelper.worldPosForFlightTicket(sl, e.getX(), e.getY(), e.getZ());
            access.radaraddon$setChunkFreeTicketless(world == null ||
                !ChunkDemand.saved(sl, net.minecraft.util.Mth.floor(world.x) >> 4,
                                      net.minecraft.util.Mth.floor(world.z) >> 4, 0));
        }
    }

    @SubscribeEvent(priority=EventPriority.LOWEST, receiveCanceled=true)
    public static void canceledJoin(EntityJoinLevelEvent event) {
        if (!event.isCanceled()) return;
        Entity e = event.getEntity();
        ChunkFreeFlightTable table = ACTIVE.get(event.getLevel());
        if (table == null) return;
        ChunkFreeFlightEntry entry = table.entries.get(e.getUUID());
        if (entry != null && entry.entity.get() == e && table.remove(e.getUUID(), entry)
                && e instanceof ChunkFreeAccess access) {
            access.radaraddon$setChunkFree(false);
            access.radaraddon$setChunkFreeTicketless(false);
        }
    }

    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        ChunkFreeFlightTable table = ACTIVE.get(event.getLevel());
        if (table == null) return;
        Entity e = event.getEntity();
        ChunkFreeFlightEntry entry = table.entries.get(e.getUUID());
        if (entry != null && entry.entity.get() == e) table.remove(e.getUUID(), entry);
        // Do not clear the entity flag during vanilla's remove callback; its section status may still be read.
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || !serverReady
                || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
        // Completed worker jobs must be drained even after the last entity has left.
        AmmoBaseHeightService.drain(level);
        ChunkFreeFlightTable table = ACTIVE.get(level);
        if (table == null || table.entries.isEmpty()) return;
        boolean heightPrepared = false;
        table.shipRayBudget = 32;
        for (ChunkFreeFlightEntry entry : table.snapshot()) {
            Entity e = entry.entity.get();
            if (e == null || e.isRemoved() || e.level() != level || !active(e)
                    || level.getEntity(entry.id) != e) {
                table.remove(entry.id, entry);
                continue;
            }
            if (e.getPersistentData().getBoolean("radaraddonLogicalMunition")) continue;
            // Always tick these entities but never replay a generic onHit/discard after their own swept collision.
            if (independentSweep(e)) continue;
            long now = level.getGameTime();
            if (entry.impactAt != Long.MIN_VALUE) {
                if (ChunkFreePolicy.expire(now, entry.impactAt)) {
                    table.forcedRemoval++;
                    e.discard();
                }
                continue;
            }
            Vec3 current=e.position();
            Vec3 previous=entry.previous==null?new Vec3(e.xo,e.yo,e.zo):entry.previous;
            entry.previous=current;
            // A teleport/rebase is not a missile flight segment.
            double sane=Math.max(64,e.getDeltaMovement().length()*4+4);
            if(previous.distanceToSqr(current)>sane*sane || entry.candidate!=null && now<entry.candidate.tick()) {
                previous=current;
                if(entry.hull!=null)entry.hull.cancel();
                entry.ground=null;
                entry.candidate=null;
            }
            // Hull results are consumed only while this exact live entity remains registered.
            if (com.yourname.radaraddon.vs2.VS2ShipOps.looksLikeShipyardCoord(current)) continue;
            if (entry.hull == null) entry.hull = new ChunkFreeShipContact();
            long unresolvedHull = entry.hull.unresolved;
            long expiredHull = entry.hull.expiredResults, noDriverHull = entry.hull.noDriver, incompleteHull = entry.hull.incomplete;
            ChunkFreeImpact hullImpact = entry.hull.poll(level,e,table,now);
            entry.hull.submit(level, e, previous, current, now, table);
            table.hullUnresolved += entry.hull.unresolved - unresolvedHull;
            table.hullExpired += entry.hull.expiredResults - expiredHull;
            table.hullNoDriver += entry.hull.noDriver - noDriverHull;
            table.hullIncomplete += entry.hull.incomplete - incompleteHull;
            // Keep the existing arming, own-airframe, dud and decoy rules.
            if (hullImpact != null && com.yourname.radaraddon.BreadMissileVsSafety.shouldIgnoreImpact(e, hullImpact.hit()))
                hullImpact = null;
            if (e.isRemoved()) continue;
            entry.candidate=ChunkFreeImpact.first(entry.candidate,hullImpact);
            int cx = e.getBlockX() >> 4, cz = e.getBlockZ() >> 4;
            int px=net.minecraft.util.Mth.floor(previous.x)>>4,pz=net.minecraft.util.Mth.floor(previous.z)>>4;
            boolean pendingGround=entry.ground!=null && entry.ground.pending();
            boolean sampleNewGround=ChunkFreePolicy.needsGroundSamples(previous.y,current.y,
                    e.getDeltaMovement().y,level.getMaxBuildHeight(),false);
            boolean vanillaColumn=!pendingGround && cx==px && cz==pz && level.getChunkSource().getChunkNow(cx,cz)!=null;
            if (!vanillaColumn && (sampleNewGround || pendingGround)) {
                if (!heightPrepared) {
                    AmmoBaseHeightService.prepareChunkFreePass(level);
                    heightPrepared = true;
                }
                if(sampleNewGround)AmmoBaseHeightService.surfaceForMotion(level,current,e.getDeltaMovement());
                if(entry.ground==null)entry.ground=new ChunkFreeGroundContact(level);
                long expired=entry.ground.expired;
                entry.candidate=ChunkFreeImpact.first(entry.candidate,entry.ground.check(previous,current,now));
                table.unresolvedExpired+=entry.ground.expired-expired;
                if(entry.ground.pending())table.missingSamples++;
            } else if(vanillaColumn)entry.ground=null;
            ChunkFreeImpact impact=entry.candidate;
            if(impact==null)continue;
            // A quicker ground reply must not beat a nearer hull, nor may a newer hull
            // beat an older unresolved ground segment. Keep flying while bounded work completes.
            if(entry.hull.pendingAtOrBefore(impact.tick())
                    || entry.ground!=null && entry.ground.pendingAtOrBefore(impact.tick()))continue;
            BlockHitResult hullHit=impact.shipId()!=0?impact.hit():null;
            if(hullHit!=null && com.yourname.radaraddon.BreadMissileVsSafety.shouldIgnoreImpact(e,hullHit)) {
                entry.candidate=null;
                continue;
            }
            if(e.isRemoved())continue;
            Vec3 pos=impact.hit().getLocation();
            BlockHitResult committedHit=impact.hit();
            if(hullHit!=null) {
                Object target=com.yourname.radaraddon.vs2.VsPhysics.shipById(level,impact.shipId());
                Vec3 attached=com.yourname.radaraddon.vs2.VsPhysics.pointToWorld(target,impact.localPoint(),false);
                if(attached==null || !Double.isFinite(attached.x+attached.y+attached.z)) {
                    entry.candidate=null;
                    table.hullUnresolved++;
                    continue;
                }
                pos=attached;
                committedHit=new BlockHitResult(pos,hullHit.getDirection(),hullHit.getBlockPos(),hullHit.isInside());
                table.hullContacts++;
                if(com.yourname.radaraddon.vs2.VsPhysics.requestImpactWatch(level,e,impact.shipId()))table.hullWatchAccepted++;
                else table.hullWatchRefused++;
            }
            entry.candidate=null;
            entry.hull.cancel();
            entry.impactAt = now;
            table.contacts++;
            RiderChunkGate.enter(e, 1);
            try {
                e.setPos(pos.x, pos.y, pos.z);
                if (e instanceof Projectile) {
                    try {
                        ON_HIT.invoke(e, committedHit);
                    } catch (ReflectiveOperationException | RuntimeException ex) {
                        Throwable cause = ex instanceof InvocationTargetException ite && ite.getCause() != null
                                ? ite.getCause() : ex;
                        if (++table.hitFailures == 1)
                            RadarAddonMod.LOGGER.warn("[HSE-FLY-1] projectile hit callback failed; discarding entity", cause);
                        e.discard();
                    }
                } else {
                    var packet = new com.yourname.radaraddon.munition.runtime.net.MunitionEventPacket(
                            level.dimension().location(), now, e.getUUID(), -1, (byte)1, pos.x, pos.y, pos.z, 4);
                    com.yourname.radaraddon.munition.runtime.net.MunitionNetwork.sendEvent(level, null, packet);
                    table.visualSent++;
                    e.discard();
                }
            } finally { RiderChunkGate.leave(); }
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof Level level) {
            ChunkFreeFlightTable removed = ACTIVE.remove(level);
            if (removed != null) for (ChunkFreeFlightEntry entry : removed.snapshot())
                if (entry.hull != null) entry.hull.cancel();
            if (serverReady && level instanceof ServerLevel sl && VS2ReflectionHelper.isLiveMinecraftLevel(sl))
                AmmoBaseHeightService.discard(sl);
        }
    }
    @SubscribeEvent
    public static void stop(ServerStoppedEvent event) {
        for (var pair : ACTIVE.entrySet()) if (!pair.getKey().isClientSide) {
            for (ChunkFreeFlightEntry entry : pair.getValue().snapshot())
                if (entry.hull != null) entry.hull.cancel();
            ACTIVE.remove(pair.getKey(), pair.getValue());
        }
        com.yourname.radaraddon.vs2.VsPhysics.clearImpactWatches();
        serverReady = false;
        ON_HIT = null;
        WARNED.clear();
        AmmoBaseHeightService.setChunkFreeEnabled(false);
    }

    public static String report(ServerLevel level) {
        ChunkFreeFlightTable t = ACTIVE.get(level);
        return "ready=" + serverReady + " hooks=" + ChunkFreeHookAudit.applied()
                + (t == null ? " active=0" : " active=" + t.entries.size() + " overflow=" + t.overflow
                + " hullContacts=" + t.hullContacts + " hullUnresolved=" + t.hullUnresolved
                + " hullExpired=" + t.hullExpired + " hullNoDriver=" + t.hullNoDriver + " hullIncomplete=" + t.hullIncomplete
                + " hullWatch=" + t.hullWatchAccepted + "/" + t.hullWatchRefused + " contacts=" + t.contacts + " hitFailures=" + t.hitFailures + " forced=" + t.forcedRemoval
                + " missingHeight=" + t.missingSamples + " unresolvedExpired=" + t.unresolvedExpired + " visualSent=" + t.visualSent);
    }
}
