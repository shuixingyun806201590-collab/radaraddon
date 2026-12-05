package com.yourname.radaraddon.world;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.WeaponFlightChunkSupport;
import com.yourname.radaraddon.munition.terrain.AmmoBaseHeightService;
import com.yourname.radaraddon.munition.terrain.AmmoHeightSample;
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

    /** Capture the existing server-side launcher id at birth, including rack tags written just after the join event. */
    public static boolean combatRound(ServerLevel level, Entity entity) {
        if (!supportsLogicalFlight(entity) || entity.level() != level) return false;
        var tag = entity.getPersistentData();
        if (tag.contains("radaraddonCombatFlight")) {
            String origin = tag.getString("radaraddonCombatFlight");
            if (origin.equals(level.dimension().location().toString())) return true;
            if (!origin.isEmpty()) tag.putString("radaraddonCombatFlight", "");
            return false;
        }
        if (entity.tickCount > 1 || !com.yourname.radaraddon.ai.distant.CombatRetention.active(level,
                com.yourname.radaraddon.BreadMissileVsSafety.launchShipId(entity))) return false;
        tag.putString("radaraddonCombatFlight", level.dimension().location().toString());
        return true;
    }

    /** The native tick still performs its own hit callbacks. Never assume a cold saved column is empty. */
    public static boolean combatFlightWithoutTicket(ServerLevel level, Entity entity) {
        if (!active(entity) || !combatRound(level, entity)) return false;
        Vec3 pos = entity.position(), delta = entity.getDeltaMovement();
        if (!Double.isFinite(pos.lengthSqr()) || !Double.isFinite(delta.lengthSqr())
                || com.yourname.radaraddon.vs2.VS2ShipOps.looksLikeShipyardCoord(pos)) return false;
        // Cover two native steps and allow a turn in any direction before the next pulse.
        double margin = 2 * delta.length() + Math.max(entity.getBbHeight(), entity.getBbWidth()) + 2;
        if (margin > 128) return false;
        int minX = net.minecraft.util.Mth.floor(pos.x - margin) >> 4;
        int maxX = net.minecraft.util.Mth.floor(pos.x + margin) >> 4;
        int minZ = net.minecraft.util.Mth.floor(pos.z - margin) >> 4;
        int maxZ = net.minecraft.util.Mth.floor(pos.z + margin) >> 4;
        if ((maxX - minX + 1) * (maxZ - minZ + 1) > 64) return false;
        boolean aboveTerrain = pos.y - margin >= level.getMaxBuildHeight();
        for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++) {
            if (level.getChunkSource().getChunkNow(x, z) != null
                    && level.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(x, z))) continue;
            if (!aboveTerrain || !ChunkDemand.ungeneratedForFlight(level, x, z)) return false;
        }
        return true;
    }

    public static boolean active(Entity entity) {
        return entity instanceof ChunkFreeAccess a && a.radaraddon$isChunkFree();
    }
    public static boolean skipTickets(Entity entity) {
        return entity instanceof ChunkFreeAccess a && a.radaraddon$isChunkFree() && a.radaraddon$isChunkFreeTicketless();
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
        // Validate the source dimension even for an entity whose original HSE policy is already ticketless.
        if (level instanceof ServerLevel sl && e.getPersistentData().contains("radaraddonCombatFlight")) combatRound(sl, e);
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
        for (ChunkFreeFlightEntry entry : table.snapshot()) {
            Entity e = entry.entity.get();
            if (e == null || e.isRemoved() || e.level() != level || !active(e)
                    || level.getEntity(entry.id) != e) {
                table.remove(entry.id, entry);
                continue;
            }
            if (e.getPersistentData().getBoolean("radaraddonLogicalMunition")) continue;
            long now = level.getGameTime();
            if (entry.impactAt != Long.MIN_VALUE) {
                if (ChunkFreePolicy.expire(now, entry.impactAt)) {
                    table.forcedRemoval++;
                    e.discard();
                }
                continue;
            }
            int cx = e.getBlockX() >> 4, cz = e.getBlockZ() >> 4;
            if (level.getChunkSource().getChunkNow(cx, cz) != null) continue;
            // Do not interpret VS shipyard storage coordinates as terrain.
            if (com.yourname.radaraddon.vs2.VS2ShipOps.looksLikeShipyardCoord(e.position())) continue;
            if (!heightPrepared) {
                AmmoBaseHeightService.prepareChunkFreePass(level);
                heightPrepared = true;
            }
            AmmoHeightSample sample = AmmoBaseHeightService.surfaceForMotion(level, e.position(), e.getDeltaMovement());
            if (sample == null) { table.missingSamples++; continue; }
            int ceiling = sample.maxHeight();
            if (!ChunkFreePolicy.contact(false, true, e.getY(), ceiling)) continue;
            entry.impactAt = now;
            table.contacts++;
            RiderChunkGate.enter(e, 1);
            try {
                Vec3 pos = new Vec3(e.getX(), ceiling, e.getZ());
                e.setPos(pos.x, pos.y, pos.z);
                if (e instanceof Projectile) {
                    try {
                        ON_HIT.invoke(e, new BlockHitResult(pos, Direction.UP, BlockPos.containing(pos), false));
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
            ACTIVE.remove(level);
            if (serverReady && level instanceof ServerLevel sl && VS2ReflectionHelper.isLiveMinecraftLevel(sl))
                AmmoBaseHeightService.discard(sl);
        }
    }
    @SubscribeEvent
    public static void stop(ServerStoppedEvent event) {
        ACTIVE.keySet().removeIf(l -> !l.isClientSide);
        serverReady = false;
        ON_HIT = null;
        WARNED.clear();
        AmmoBaseHeightService.setChunkFreeEnabled(false);
    }

    public static String report(ServerLevel level) {
        ChunkFreeFlightTable t = ACTIVE.get(level);
        return "ready=" + serverReady + " hooks=" + ChunkFreeHookAudit.applied()
                + (t == null ? " active=0" : " active=" + t.entries.size() + " overflow=" + t.overflow
                + " contacts=" + t.contacts + " hitFailures=" + t.hitFailures + " forced=" + t.forcedRemoval
                + " missingHeight=" + t.missingSamples + " visualSent=" + t.visualSent);
    }
}
