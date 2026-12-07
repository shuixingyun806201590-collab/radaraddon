package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.AiFarKeep;
import com.yourname.radaraddon.campaign.CampaignShell;
import com.yourname.radaraddon.campaign.CampaignIntel;
import com.yourname.radaraddon.arena.TaovAiBridge;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.valkyrienskies.core.api.ships.ServerShip;
import java.util.*;

/** Retain hull chunks, never world terrain or client tracking. Server thread only. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class AiBodyResidency {
    public static final double RANGE = 20000.0;
    private static final double RELEASE_RANGE = 20500.0;
    private static final TicketType<Long> TICKET = TicketType.create("radaraddon_ai_body", Long::compare, 60);
    private static final Map<ServerLevel, Map<Long, AiBodyLease>> LEVELS = new IdentityHashMap<>();
    /** At most eight hull chunk-set refreshes per level/tick, enough for the eight-aircraft target without bursts. */
    private static final int REFRESH_BUDGET = 8;
    private static final Map<ServerLevel, long[]> BUDGETS = new IdentityHashMap<>();
    private AiBodyResidency() {}

    /** Caller has just renewed AiFarKeep ownership; no wild ship is admitted here. */
    public static void touch(ServerLevel level, long id) {
        if (!VsPhysics.isLiveLevel(level) || !level.getServer().isSameThread() || id <= 0) return;
        if (!AiFarKeep.holdsChunksFor(level, id) || CampaignShell.isShell(level, id) || TaovAiBridge.pooled(id)) { release(level,id); return; }
        Object raw = VsPhysics.shipById(level,id);
        if (!(raw instanceof ServerShip ship) || VsPhysics.knownElsewhere(level,ship)) { release(level,id); return; }
        Vec3 pos = VsPhysics.worldPos(ship);
        Map<Long,AiBodyLease> leases = LEVELS.get(level);
        AiBodyLease lease = leases == null ? null : leases.get(id);
        double range = lease == null || lease.renewed == Long.MIN_VALUE ? RANGE : RELEASE_RANGE;
        boolean near = pos != null && Double.isFinite(pos.x) && Double.isFinite(pos.y) && Double.isFinite(pos.z)
            && nearPlayer(level,pos,range);
        if (!near) { release(level,id); return; }
        if (leases == null) { leases = new HashMap<>(); LEVELS.put(level,leases); }
        if (lease == null) { lease = new AiBodyLease(); leases.put(id,lease); }
        long now = level.getGameTime();
        lease.seen = now;
        if (lease.renewed != Long.MIN_VALUE && now >= lease.renewed && now-lease.renewed < 20) return;
        long[] budget = BUDGETS.get(level);
        if (budget == null || budget[0] != now) { budget = new long[]{now,0}; BUDGETS.put(level,budget); }
        if (budget[1] >= REFRESH_BUDGET) return; // pending lease is retried on the next ownership heartbeat
        budget[1]++;
        Set<Long> wanted = new HashSet<>();
        for (long key : VsPhysics.activeChunks(ship)) {
            ChunkPos chunk = new ChunkPos(key);
            // Active hull chunks must belong to the shipyard, never its world-space AABB.
            if (VsPhysics.isShipyardBlock(level,chunk.getWorldPosition())) wanted.add(chunk.toLong());
        }
        for (long chunk : wanted) level.getChunkSource().addRegionTicket(TICKET,new ChunkPos(chunk),2,id,true);
        for (long chunk : lease.chunks) if (!wanted.contains(chunk))
            level.getChunkSource().removeRegionTicket(TICKET,new ChunkPos(chunk),2,id,true);
        lease.chunks.clear(); lease.chunks.addAll(wanted); lease.renewed = now;
    }

    private static boolean nearPlayer(ServerLevel level, Vec3 pos, double range) {
        for (var player : level.players()) {
            if (player instanceof FakePlayer) continue;
            // A VS seat can leave the raw entity position in the shipyard millions of blocks away.
            Vec3 at = CampaignIntel.playerPos(player);
            if (at != null && Double.isFinite(at.x) && Double.isFinite(at.y) && Double.isFinite(at.z)
                    && Math.abs(at.x)<27000000 && Math.abs(at.z)<27000000 && at.distanceToSqr(pos)<=range*range) return true;
        }
        return false;
    }

    public static void release(ServerLevel level,long id) {
        if (!VsPhysics.isLiveLevel(level) || !level.getServer().isSameThread()) return;
        Map<Long,AiBodyLease> leases = LEVELS.get(level);
        AiBodyLease lease = leases == null ? null : leases.remove(id);
        if (lease == null) return;
        for (long chunk : lease.chunks) level.getChunkSource().removeRegionTicket(TICKET,new ChunkPos(chunk),2,id,true);
        if (leases.isEmpty()) LEVELS.remove(level);
    }

    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel level)) return;
        Map<Long,AiBodyLease> leases = LEVELS.get(level);
        if (leases == null) return;
        long now = level.getGameTime();
        for (long id : new ArrayList<>(leases.keySet())) {
            AiBodyLease lease = leases.get(id);
            if (now < lease.seen || now-lease.seen > 40 || !AiFarKeep.holdsChunksFor(level,id)
                || CampaignShell.isShell(level,id) || TaovAiBridge.pooled(id)) release(level,id);
        }
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload e) {
        if (!(e.getLevel() instanceof ServerLevel level)) return;
        BUDGETS.remove(level);
        Map<Long,AiBodyLease> leases = LEVELS.get(level);
        if (leases != null) for (long id : new ArrayList<>(leases.keySet())) release(level,id);
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent e) { LEVELS.clear(); BUDGETS.clear(); }
}
