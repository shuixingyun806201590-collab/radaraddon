package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.AiFarKeep;
import com.yourname.radaraddon.campaign.CampaignShell;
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
    private AiBodyResidency() {}

    /** Caller has just renewed AiFarKeep ownership; no wild ship is admitted here. */
    public static void touch(ServerLevel level, long id) {
        if (!VsPhysics.isLiveLevel(level) || !level.getServer().isSameThread() || id <= 0) return;
        if (!AiFarKeep.holdsChunksFor(level, id) || CampaignShell.isShell(level, id)) { release(level,id); return; }
        Object raw = VsPhysics.shipById(level,id);
        if (!(raw instanceof ServerShip ship) || VsPhysics.knownElsewhere(level,ship)) { release(level,id); return; }
        Vec3 pos = VsPhysics.worldPos(ship);
        Map<Long,AiBodyLease> leases = LEVELS.get(level);
        AiBodyLease lease = leases == null ? null : leases.get(id);
        double range = lease == null ? RANGE : RELEASE_RANGE;
        boolean near = pos != null && Double.isFinite(pos.x) && Double.isFinite(pos.y) && Double.isFinite(pos.z)
            && level.players().stream().anyMatch(p -> !(p instanceof FakePlayer) && p.distanceToSqr(pos) <= range*range);
        if (!near) { release(level,id); return; }
        if (leases == null) { leases = new HashMap<>(); LEVELS.put(level,leases); }
        if (lease == null) { lease = new AiBodyLease(); leases.put(id,lease); }
        long now = level.getGameTime();
        lease.seen = now;
        if (lease.renewed != Long.MIN_VALUE && now >= lease.renewed && now-lease.renewed < 20) return;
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

    public static void release(ServerLevel level,long id) {
        if (level == null || !level.getServer().isSameThread()) return;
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
                || CampaignShell.isShell(level,id)) release(level,id);
        }
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload e) {
        if (!(e.getLevel() instanceof ServerLevel level)) return;
        Map<Long,AiBodyLease> leases = LEVELS.get(level);
        if (leases != null) for (long id : new ArrayList<>(leases.keySet())) release(level,id);
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent e) { LEVELS.clear(); }
}
