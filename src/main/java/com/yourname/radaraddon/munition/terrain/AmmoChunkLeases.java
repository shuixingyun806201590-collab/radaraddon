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
import java.util.HashSet;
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
    private static int lastRetainWalks;

    private AmmoChunkLeases() {}

    /** Block-radius → addRegionTicket distance. Blast 96 → 6, covering the event area with one ticket. */
    public static int eventTicketRadius(int eventRadiusBlocks) {
        int blocks = Math.max(0, eventRadiusBlocks);
        return Math.max(2, (blocks + 15) / 16);
    }

    public static int lastRetainWalks() {
        return lastRetainWalks;
    }

    /** False means rejected by bounds/backpressure; it never means the location is clear. */
    public static boolean request(ServerLevel level, UUID owner, ChunkPos chunk, LeasePurpose purpose) {
        return request(level, owner, chunk, purpose, purpose == null ? 2 : purpose.radius);
    }

    public static boolean request(ServerLevel level, UUID owner, ChunkPos chunk, LeasePurpose purpose, int ticketRadius) {
        if (level == null || owner == null || chunk == null || purpose == null) return false;
        AmmoTerrainProvider.requireThread(level);
        AmmoLeaseDimension dim = LEVELS.computeIfAbsent(level, unused -> new AmmoLeaseDimension());
        // BLAST-3: renewing a lease that already passed the checks below for at least this radius. The shipyard test (VS reflection,
        // spark w3zWH1LOrx: 0.11 % of the server thread from waiting blasts alone) only grows with the radius, so its answer stands.
        AmmoLeaseKey known = new AmmoLeaseKey(chunk.toLong(), purpose);
        AmmoChunkLease renewing = dim.leases.get(known);
        if (renewing != null && Math.max(1, ticketRadius) <= renewing.ticketRadius) {
            renewing.owners.put(owner, level.getGameTime() + OWNER_TTL);
            dim.byOwner.computeIfAbsent(owner, unused -> new HashSet<>()).add(known);
            return true;
        }
        if (Math.abs((long) chunk.x) > 1_875_000 || Math.abs((long) chunk.z) > 1_875_000
                || !VS2ReflectionHelper.isLiveMinecraftLevel(level)
                || VS2ReflectionHelper.chunkRegionTouchesShipyard(level, chunk.x, chunk.z, Math.max(purpose.radius, ticketRadius))) {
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
                        drop(level,old.getKey(),old.getValue());
                        unindexLease(dim, old.getKey(), old.getValue());
                        queued.remove(); freed=true; break;
                    }
                }
                if(!freed) { dim.rejected++; return false; }
            }
            lease = new AmmoChunkLease();
            lease.ticketRadius = Math.max(1, ticketRadius);
            dim.leases.put(key, lease);
        } else {
            int want = Math.max(1, ticketRadius);
            if (want > lease.ticketRadius) {
                if (lease.added) drop(level, key, lease);
                lease.ticketRadius = want;
            }
        }
        lease.owners.put(owner, level.getGameTime() + OWNER_TTL);
        dim.byOwner.computeIfAbsent(owner, unused -> new HashSet<>()).add(key);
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
        HashSet<AmmoLeaseKey> owned = dim.byOwner.get(owner);
        if (owned == null || owned.isEmpty()) return false;
        long now = level.getGameTime();
        boolean found = false;
        for (AmmoLeaseKey key : owned) {
            AmmoChunkLease lease = dim.leases.get(key);
            Long expiry = lease == null ? null : lease.owners.get(owner);
            if (expiry == null || expiry <= now) continue;
            found = true;
            ChunkPos chunk = new ChunkPos(key.chunk());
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
        lastRetainWalks = 0;
        if (level == null || owner == null) return;
        AmmoTerrainProvider.requireThread(level);
        AmmoLeaseDimension dim = LEVELS.get(level);
        if (dim == null) return;
        HashSet<AmmoLeaseKey> owned = dim.byOwner.get(owner);
        if (owned == null || owned.isEmpty()) return;
        if (purpose == LeasePurpose.COLLISION) {
            boolean any = false;
            for (AmmoLeaseKey key : owned) {
                if (key.purpose() == LeasePurpose.COLLISION) { any = true; break; }
            }
            if (!any) return;
        }
        for (AmmoLeaseKey key : new ArrayList<>(owned)) {
            lastRetainWalks++;
            if (purpose != null && key.purpose() != purpose) continue;
            if (chunks.contains(key.chunk())) continue;
            AmmoChunkLease lease = dim.leases.get(key);
            owned.remove(key);
            if (owned.isEmpty()) dim.byOwner.remove(owner);
            if (lease == null) continue;
            lease.owners.remove(owner);
            if (lease.owners.isEmpty()) {
                drop(level, key, lease);
                dim.leases.remove(key);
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
        dim.drops = 0;
        dim.renews = 0;
        int active = 0;
        Iterator<Map.Entry<AmmoLeaseKey, AmmoChunkLease>> it = dim.leases.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            AmmoChunkLease lease = entry.getValue();
            Iterator<Map.Entry<UUID, Long>> owners = lease.owners.entrySet().iterator();
            while (owners.hasNext()) {
                var owner = owners.next();
                if (owner.getValue() > now) continue;
                owners.remove();
                unindexOwnerKey(dim, owner.getKey(), entry.getKey());
            }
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
        int radius = lease.ticketRadius > 0 ? lease.ticketRadius : purpose.radius;
        level.getChunkSource().addRegionTicket(TICKET, new ChunkPos(key.chunk()),
                radius, key, purpose.forceTicks);
        lease.added = true;
        lease.lastAdded = now;
    }

    private static void drop(ServerLevel level, AmmoLeaseKey key, AmmoChunkLease lease) {
        if (!lease.added) return;
        LeasePurpose purpose = key.purpose();
        int radius = lease.ticketRadius > 0 ? lease.ticketRadius : purpose.radius;
        level.getChunkSource().removeRegionTicket(TICKET, new ChunkPos(key.chunk()),
                radius, key, purpose.forceTicks);
        lease.added = false;
        AmmoLeaseDimension dim = LEVELS.get(level);
        if (dim != null) dim.drops++;
    }

    private static void unindexLease(AmmoLeaseDimension dim, AmmoLeaseKey key, AmmoChunkLease lease) {
        for (UUID owner : new ArrayList<>(lease.owners.keySet())) unindexOwnerKey(dim, owner, key);
    }

    private static void unindexOwnerKey(AmmoLeaseDimension dim, UUID owner, AmmoLeaseKey key) {
        HashSet<AmmoLeaseKey> owned = dim.byOwner.get(owner);
        if (owned == null) return;
        owned.remove(key);
        if (owned.isEmpty()) dim.byOwner.remove(owner);
    }

    public static int pending(ServerLevel level) {
        AmmoLeaseDimension dim = LEVELS.get(level);
        if (dim == null) return 0;
        int count = 0;
        for (AmmoChunkLease lease : dim.leases.values()) if (!lease.added) count++;
        return count;
    }

    public static int active(ServerLevel level) {
        return active(level, null);
    }

    public static int active(ServerLevel level, LeasePurpose purpose) {
        AmmoLeaseDimension dim = LEVELS.get(level);
        if (dim == null) return 0;
        int count = 0;
        for (var entry : dim.leases.entrySet()) {
            if (!entry.getValue().added) continue;
            if (purpose != null && entry.getKey().purpose() != purpose) continue;
            count++;
        }
        return count;
    }

    /** Bounded counters for `/radar_munition status`. Cost is one table walk. */
    public static String report(ServerLevel level) {
        AmmoLeaseDimension dim = LEVELS.get(level);
        if (dim == null) return "租约票=0";
        int collision = 0, event = 0, other = 0, tickets = 0;
        for (var entry : dim.leases.entrySet()) {
            if (!entry.getValue().added) continue;
            tickets++;
            LeasePurpose p = entry.getKey().purpose();
            if (p == LeasePurpose.COLLISION) collision++;
            else if (p == LeasePurpose.EVENT) event++;
            else other++;
        }
        return "租约票=" + tickets + "/碰撞" + collision + "/EVENT" + event + "/其他" + other
                + "/本tick加" + dim.adds + "/放" + dim.drops + "/续" + dim.renews;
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
        if (dim != null) {
            for (var entry : dim.leases.entrySet()) drop(level, entry.getKey(), entry.getValue());
            dim.byOwner.clear();
        }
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
    @SubscribeEvent public static void onStop(ServerStoppedEvent event) {
        clearAll();
        AmmoBaseHeightService.setEnabled(false);
    }
    @SubscribeEvent public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        // Player-owned observation leases end on logout. Projectile-owned leases use expiry/release.
        UUID owner = event.getEntity().getUUID();
        for (ServerLevel level : new ArrayList<>(LEVELS.keySet())) release(level, owner);
    }
}
