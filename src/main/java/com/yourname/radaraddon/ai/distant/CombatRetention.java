package com.yourname.radaraddon.ai.distant;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.CampaignIntel;
import com.yourname.radaraddon.vs2.CombatHullTickets;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CombatRetention {
    public static final double ENTER_RANGE = 20_000.0, EXIT_RANGE = 20_500.0;
    private static final int EVERY = 4, CAPACITY = 32;
    // VS ids are unique across a server's dimensions. Release in the issuing level.
    private static final ConcurrentHashMap<Long, CombatLease> leases = new ConcurrentHashMap<>();

    // Authoritative rosters retry every 20 ticks. This cache also covers rejected/outside hulls,
    // so the older no-player-count override cannot re-admit them between owner heartbeats.
    private static final Map<ServerLevel, Map<Long, Long>> observed = new IdentityHashMap<>();
    // The level tick is single-threaded. Convert mounted player coordinates once for the whole formation.
    private static final List<Vec3> playerPositions = new ArrayList<>();
    private static ServerLevel positionLevel;
    private static long positionTick;
    private static final int OWNER_TTL = 24;

    static {
        VsPhysics.onShipDeleting(ship -> invalidate(VsPhysics.shipId(ship)));
        VsPhysics.onShipPooled(CombatRetention::invalidate);
    }

    private CombatRetention() {}

    public static boolean active(ServerLevel level, long id) {
        CombatLease lease = leases.get(id);
        return lease != null && lease.level == level && !lease.revoked;
    }

    public static int cadenceBand(ServerLevel level, long id) {
        CombatLease lease = leases.get(id);
        return lease == null || lease.level != level || lease.revoked ? 0 : lease.band;
    }

    /** Server AI thread. Store the scheduling cursor on the lease so pool reuse starts a fresh phase. */
    public static boolean assessWing(ServerLevel level, long id, boolean urgent, long tick) {
        CombatLease lease = leases.get(id);
        if (lease == null || lease.level != level || lease.revoked) return true;
        if (!CombatCadence.assessWing(lease.band, urgent, tick, id, lease.lastWingAssessment)) return false;
        lease.lastWingAssessment = tick;
        return true;
    }

    public static boolean hasCapacity(ServerLevel level) {
        if (level == null) return false;
        if (leases.size() < CAPACITY) return true;
        int used = 0;
        for (CombatLease lease : leases.values()) {
            if (!lease.revoked && ++used >= CAPACITY) return false;
        }
        return true;
    }

    /** TAOV manager-only query. Does not admit, acquire tickets or create contacts. */
    public static boolean participant(ServerLevel level, long id) {
        if (active(level, id)) return true;
        if (id <= 0 || level == null || !level.getServer().isSameThread()) return false;
        var ids = observed.get(level);
        if (ids == null) return false;
        Long at = ids.get(id);
        return at != null && level.getGameTime() >= at && level.getGameTime() - at <= OWNER_TTL;
    }

    /** Exact server-side participants only. May acquire from persistent ship data after VS unloads its voxels. */
    public static boolean refresh(ServerLevel level, long id) {
        if (id <= 0 || level == null || !level.getServer().isSameThread() || !VsPhysics.isLiveLevel(level)) return false;
        long now = level.getGameTime();
        CombatLease old = leases.get(id);
        if (old != null && old.level == level && !old.revoked && old.checked == now) return true;
        CombatRoster roster = CombatRoster.find(level, id);
        if (roster == null) {
            var ids = observed.get(level);
            if (ids != null) ids.remove(id);
            release(level, id);
            return false;
        }
        observed.computeIfAbsent(level, unused -> new HashMap<>()).put(id, now);
        if (old != null && old.level == level && old.revoked && old.owner == roster.owner()) return false;
        Object ship = VsPhysics.shipById(level, id);
        if (!VsPhysics.isShipInDimension(level, ship)) {
            release(level, id);
            return false;
        }
        if (old != null && (old.level != level || old.owner != roster.owner())) {
            release(old.level, id);
            old = null;
        }
        if ((old != null && old.revoked) || (old == null && !hasCapacity(level))) return false;
        Vec3 position = VsPhysics.worldPos(ship);
        double distance = distanceSquared(level, position, roster.center());
        double limit = old == null ? ENTER_RANGE : EXIT_RANGE;
        if (!(distance <= limit * limit) || !CombatHullTickets.retain(level, ship)) {
            release(level, id);
            return false;
        }
        int band = distance >= 8_000.0 * 8_000.0 ? 2 : distance >= 2_000.0 * 2_000.0 ? 1 : 0;
        if (old == null) leases.put(id, new CombatLease(level, roster.owner(), now, band));
        else {
            old.band = band;
            old.checked = now;
        }
        return active(level, id);
    }

    public static double distanceSquared(ServerLevel level, Vec3 pos, Vec3 center) {
        if (pos == null) return Double.POSITIVE_INFINITY;
        double best = center == null ? Double.POSITIVE_INFINITY : pos.distanceToSqr(center);
        if (positionLevel != level || positionTick != level.getGameTime()) {
            playerPositions.clear();
            for (ServerPlayer player : level.players()) {
                if (!player.isAlive() || player.isSpectator() || player instanceof FakePlayer
                        || player.getClass().getName().equals("com.verr1.taov.unstable.blocks.AiBoundFakePlayer")
                        || level.getServer().getPlayerList().getPlayer(player.getUUID()) != player) continue;
                playerPositions.add(CampaignIntel.playerPos(player));
            }
            positionLevel = level;
            positionTick = level.getGameTime();
        }
        for (Vec3 player : playerPositions) best = Math.min(best, pos.distanceToSqr(player));
        return best;
    }

    public static void release(ServerLevel level, long id) {
        if (level == null) return;
        CombatLease lease = leases.get(id);
        if (lease == null || lease.level != level) return;
        if (!level.getServer().isSameThread()) {
            invalidate(id);
            return;
        }
        if (leases.remove(id, lease)) drop(level, id);
    }

    private static void drop(ServerLevel level, long id) {
        CombatHullTickets.release(level, id);
        com.yourname.radaraddon.ai.AiFarKeep.forgetCombatState(level, id);
    }

    /** The pool can reuse an id before the previous round has removed it from its roster. */
    private static void invalidate(long id) {
        CombatLease lease = leases.get(id);
        if (lease == null) return;
        lease.revoked = true;
        var server = lease.level.getServer();
        if (server.isSameThread()) drop(lease.level, id);
        else server.execute(() -> {
            if (leases.get(id) == lease) drop(lease.level, id);
        });
    }

    @SubscribeEvent
    public static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.START || !(event.level instanceof ServerLevel level)
                || level.getGameTime() % EVERY != 0 || !VsPhysics.isLiveLevel(level)) return;
        for (var entry : leases.entrySet()) {
            if (entry.getValue().level == level) refresh(level, entry.getKey());
        }
        CombatRoster.refreshArena(level);
        var ids = observed.get(level);
        if (ids != null) {
            long now = level.getGameTime();
            ids.values().removeIf(at -> now < at || now - at > OWNER_TTL);
            if (ids.isEmpty()) observed.remove(level);
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) clear(level);
    }

    @SubscribeEvent
    public static void stop(ServerStoppingEvent event) {
        for (ServerLevel level : event.getServer().getAllLevels()) clear(level);
    }

    private static void clear(ServerLevel level) {
        for (var entry : leases.entrySet()) {
            if (entry.getValue().level == level) release(level, entry.getKey());
        }
        CombatHullTickets.clear(level);
        observed.remove(level);
        if (positionLevel == level) {
            positionLevel = null;
            playerPositions.clear();
        }
    }
}
