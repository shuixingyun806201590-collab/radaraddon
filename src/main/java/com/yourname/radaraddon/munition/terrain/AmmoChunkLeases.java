package com.yourname.radaraddon.munition.terrain;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Shared short leases for isolated collision/events, never a whole-route force loader.
 * Callers renew while waiting and release after the local operation. Only tick adds tickets;
 * request/ready never synchronously load or generate a chunk. All methods are server-thread only.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class AmmoChunkLeases {
    public static final int MAX_ACTIVE = 512;
    public static final int MAX_PENDING = 2048;
    public static final int MAX_ADDS_PER_TICK = 8;
    public static final int MAX_RENEWS_PER_TICK = 32;
    public static final int OWNER_TTL = 40;
    private static final int RENEW_EVERY = 20;
    private static final TicketType<AmmoLeaseKey> TICKET = TicketType.create(
            "radaraddon_logical_ammo", Comparator.<AmmoLeaseKey>naturalOrder(), 40);
    private static final Map<ServerLevel, AmmoLeaseDimension> LEVELS = new IdentityHashMap<>();

    private AmmoChunkLeases() {}

    /** False means rejected by bounds/backpressure; it never means the location is clear. */
    public static boolean request(ServerLevel level, UUID owner, ChunkPos chunk, LeasePurpose purpose) {
        if (level == null || owner == null || chunk == null || purpose == null) return false;
        AmmoTerrainProvider.requireThread(level);
        AmmoLeaseDimension dim = LEVELS.computeIfAbsent(level, unused -> new AmmoLeaseDimension());
        if (Math.abs((long) chunk.x) > 1_875_000 || Math.abs((long) chunk.z) > 1_875_000
                || !VS2ReflectionHelper.isLiveMinecraftLevel(level)
                || VS2ReflectionHelper.chunkRegionTouchesShipyard(level, chunk.x, chunk.z, purpose.radius)) {
            dim.rejected++;
            return false;
        }
        AmmoLeaseKey key = new AmmoLeaseKey(chunk.toLong(), purpose);
        AmmoChunkLease lease = dim.leases.get(key);
        if (lease == null) {
            if (dim.leases.size() >= MAX_PENDING) {
                // Optional preparation cannot block admission of an imminent collision/event.
                boolean freed=false;
                var queued=dim.leases.entrySet().iterator();
                while(queued.hasNext()) {
                    var old=queued.next();
                    if(old.getKey().purpose().priority()>purpose.priority()) {
                        drop(level,old.getKey(),old.getValue()); queued.remove(); freed=true; break;
                    }
                }
                if(!freed) { dim.rejected++; return false; }
            }
            lease = new AmmoChunkLease();
            dim.leases.put(key, lease);
        }
        lease.owners.put(owner, level.getGameTime() + OWNER_TTL);
        return true;
    }

    /** FULL chunk readiness only; this is not a claim that neighboring chunks are ready. */
    public static boolean ready(ServerLevel level, UUID owner, ChunkPos chunk, LeasePurpose purpose) {
        if (level == null || owner == null || chunk == null || purpose == null) return false;
        AmmoTerrainProvider.requireThread(level);
        AmmoLeaseDimension dim = LEVELS.get(level);
        AmmoChunkLease lease = dim == null ? null : dim.leases.get(new AmmoLeaseKey(chunk.toLong(), purpose));
        Long expiry = lease == null ? null : lease.owners.get(owner);
        return expiry != null && expiry > level.getGameTime()
                && level.getChunkSource().getChunkNow(chunk.x, chunk.z) != null;
    }

    public static boolean ready(ServerLevel level, UUID owner) {
        if (level == null || owner == null) return false;
        AmmoTerrainProvider.requireThread(level);
        AmmoLeaseDimension dim = LEVELS.get(level);
        if (dim == null) return false;
        boolean found = false;
        for (var entry : dim.leases.entrySet()) {
            Long expiry = entry.getValue().owners.get(owner);
            if (expiry == null || expiry <= level.getGameTime()) continue;
            found = true;
            ChunkPos chunk = new ChunkPos(entry.getKey().chunk());
            if (level.getChunkSource().getChunkNow(chunk.x, chunk.z) == null) return false;
        }
        return found;
    }

    public static void release(ServerLevel level, UUID owner) {
        retain(level, owner, null, java.util.Set.of());
    }

    public static void release(ServerLevel level, UUID owner, LeasePurpose purpose) {
        retain(level, owner, purpose, java.util.Set.of());
    }

    /** Reconcile one purpose without remove/add churn on retained shared tickets. */
    public static void retain(ServerLevel level, UUID owner, LeasePurpose purpose, java.util.Set<Long> chunks) {
        if (level == null || owner == null) return;
        AmmoTerrainProvider.requireThread(level);
        AmmoLeaseDimension dim = LEVELS.get(level);
        if (dim == null) return;
        Iterator<Map.Entry<AmmoLeaseKey, AmmoChunkLease>> it = dim.leases.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            if (purpose != null && entry.getKey().purpose() != purpose) continue;
            if (chunks.contains(entry.getKey().chunk())) continue;
            entry.getValue().owners.remove(owner);
            if (entry.getValue().owners.isEmpty()) {
                drop(level, entry.getKey(), entry.getValue());
                it.remove();
            }
        }
    }

    /** Idempotent within one game tick; renew existing tickets before admitting queued work. */
    public static void tick(ServerLevel level) {
        if (level == null) return;
        AmmoTerrainProvider.requireThread(level);
        AmmoBaseHeightService.drain(level);
        if (AmmoBaseHeightService.enabled()) AmmoBaseHeightService.prepare(level);
        AmmoLeaseDimension dim = LEVELS.get(level);
        if (dim == null) return;
        long now = level.getGameTime();
        if (dim.tick == now) return;
        dim.tick = now;
        dim.adds = 0;
        dim.renews = 0;
        int active = 0;
        Iterator<Map.Entry<AmmoLeaseKey, AmmoChunkLease>> it = dim.leases.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            AmmoChunkLease lease = entry.getValue();
            lease.owners.values().removeIf(expiry -> expiry <= now);
            if (lease.owners.isEmpty()) {
                drop(level, entry.getKey(), lease);
                it.remove();
            } else if (lease.added) {
                active++;
                if (now - lease.lastAdded >= RENEW_EVERY && dim.renews < MAX_RENEWS_PER_TICK) {
                    add(level, entry.getKey(), lease, now);
                    dim.renews++;
                }
            }
        }
        for(int priority=0;priority<=2;priority++)for (var entry : dim.leases.entrySet()) {
            if (dim.adds >= MAX_ADDS_PER_TICK) break;
            if(entry.getKey().purpose().priority()!=priority)continue;
            if (entry.getValue().added) continue;
            if(active>=MAX_ACTIVE) {
                for(var old:dim.leases.entrySet()) {
                    if(old.getValue().added && old.getKey().purpose().priority()>priority) {
                        drop(level,old.getKey(),old.getValue());active--;break;
                    }
                }
                if(active>=MAX_ACTIVE)break;
            }
            add(level, entry.getKey(), entry.getValue(), now);
            active++;
            dim.adds++;
        }
    }

    private static void add(ServerLevel level, AmmoLeaseKey key, AmmoChunkLease lease, long now) {
        LeasePurpose purpose = key.purpose();
        level.getChunkSource().addRegionTicket(TICKET, new ChunkPos(key.chunk()),
                purpose.radius, key, purpose.forceTicks);
        lease.added = true;
        lease.lastAdded = now;
    }

    private static void drop(ServerLevel level, AmmoLeaseKey key, AmmoChunkLease lease) {
        if (!lease.added) return;
        LeasePurpose purpose = key.purpose();
        level.getChunkSource().removeRegionTicket(TICKET, new ChunkPos(key.chunk()),
                purpose.radius, key, purpose.forceTicks);
        lease.added = false;
    }

    public static int pending(ServerLevel level) {
        AmmoLeaseDimension dim = LEVELS.get(level);
        if (dim == null) return 0;
        int count = 0;
        for (AmmoChunkLease lease : dim.leases.values()) if (!lease.added) count++;
        return count;
    }

    public static int active(ServerLevel level) {
        AmmoLeaseDimension dim = LEVELS.get(level);
        if (dim == null) return 0;
        int count = 0;
        for (AmmoChunkLease lease : dim.leases.values()) if (lease.added) count++;
        return count;
    }

    /** Cumulative rejected requests, including retries, for explicit local backpressure diagnostics. */
    public static long rejected(ServerLevel level) {
        AmmoLeaseDimension dim = LEVELS.get(level);
        return dim == null ? 0 : dim.rejected;
    }

    public static void clear(ServerLevel level) {
        if (level == null) return;
        AmmoTerrainProvider.requireThread(level);
        AmmoLeaseDimension dim = LEVELS.remove(level);
        if (dim != null) for (var entry : dim.leases.entrySet()) drop(level, entry.getKey(), entry.getValue());
        AmmoTerrainProvider.clear(level);
    }

    public static void clearAll() {
        for (ServerLevel level : new ArrayList<>(LEVELS.keySet())) clear(level);
        AmmoTerrainProvider.clearAll();
    }

    @SubscribeEvent public static void onTick(TickEvent.LevelTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.level instanceof ServerLevel level) tick(level);
    }
    @SubscribeEvent public static void onUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) clear(level);
    }
    @SubscribeEvent public static void onStop(ServerStoppedEvent event) { clearAll(); }
    @SubscribeEvent public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        // Player-owned observation leases end on logout. Projectile-owned leases use expiry/release.
        UUID owner = event.getEntity().getUUID();
        for (ServerLevel level : new ArrayList<>(LEVELS.keySet())) release(level, owner);
    }
}
