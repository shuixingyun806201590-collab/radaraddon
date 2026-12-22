package com.yourname.radaraddon.server.vsr;

import com.yourname.radaraddon.RadarAddonLog;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vsr.ShipRenderHealPlan;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.ServerLifecycleHooks;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * VSR-1 server side: re-sends a new ship's non-empty shipyard chunks with the vanilla
 * {@link ClientboundLevelChunkWithLightPacket} 1 s / 3 s / 10 s after the ship appears, to the players VS core
 * counts as watching each chunk. Covers a client that never received (or dropped) a ship chunk: VS 2.3 marks a
 * watch task executed before its deferred send runs, so a lost send is never retried until the player rejoins.
 * A resent chunk replaces the client copy in place (VS's ClientChunkCache mixin) and re-runs light/dirty handling.
 * Ships present when the server starts are recorded as done. Vanilla packet only: no channel or protocol change.
 * Top-level class (server tick); VS access through {@link VsPhysics}.
 */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class ShipChunkResendServer {
    static final int POLL_TICKS = 10;
    /** Resend log lines per minute. */
    static final int LOG_PER_MINUTE = 40;
    /** Runtime switch ({@code /radar_vsr auto on|off}); not persisted. */
    static volatile boolean autoEnabled = true;

    private static final Map<ResourceKey<Level>, ShipRenderHealPlan> PLANS = new HashMap<>();
    private static final Set<ResourceKey<Level>> BASELINED = new HashSet<>();
    private static final long[] IDS = new long[ShipRenderHealPlan.MAX_TRACKED];
    private static final long[] DUE_IDS = new long[ShipRenderHealPlan.MAX_SHIPS_PER_TICK];
    private static final int[] DUE_STEPS = new int[ShipRenderHealPlan.MAX_SHIPS_PER_TICK];
    private static long tick;
    private static long logWindowStart;
    private static int logInWindow;
    private static boolean warned;

    private ShipChunkResendServer() {}

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        try {
            tickInner(ServerLifecycleHooks.getCurrentServer());
        } catch (Throwable t) {
            if (!warned) {
                warned = true;
                RadarAddonLog.warn("[VSR] ship chunk resend tick failed (logged once)", t);
            }
        }
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        PLANS.clear();
        BASELINED.clear();
        ShipChunkResendCommands.clear();
        tick = 0;
        warned = false;
    }

    private static void tickInner(@Nullable MinecraftServer server) {
        if (server == null) return;
        tick++;
        if (!autoEnabled) return;
        for (ServerLevel level : server.getAllLevels()) {
            if (!VsPhysics.isLiveLevel(level)) continue;
            ResourceKey<Level> key = level.dimension();
            ShipRenderHealPlan plan = PLANS.computeIfAbsent(key, k -> new ShipRenderHealPlan());
            if (tick % POLL_TICKS == 0) {
                List<Object> ships = VsPhysics.allShips(level);
                int n = 0;
                for (Object ship : ships) {
                    if (n >= IDS.length) break;
                    if (!VsPhysics.isShipInDimension(level, ship)) continue;
                    long id = VsPhysics.shipId(ship);
                    if (id != 0L) IDS[n++] = id;
                }
                if (BASELINED.add(key)) plan.markKnown(IDS, n);
                else plan.observe(tick, IDS, n);
            }
            int due = plan.due(tick, DUE_IDS, DUE_STEPS);
            if (due == 0) continue;
            List<Object> ships = VsPhysics.allShips(level);
            for (int i = 0; i < due; i++) {
                if (ShipRenderHealPlan.isVerify(DUE_STEPS[i])) continue;
                Object ship = find(ships, DUE_IDS[i]);
                if (ship == null) continue;
                // The manual repair command stays synchronous. Automatic repairs share the growth
                // scheduler's packet budget. At dispatch the hull and watchers are looked up again.
                int queued = 0;
                for (long chunkKey : VsPhysics.activeChunks(ship)) {
                    int cx = ChunkPos.getX(chunkKey), cz = ChunkPos.getZ(chunkKey);
                    LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                    if (chunk == null || isEmpty(chunk) || VsPhysics.playersWatchingShipChunk(level, cx, cz).isEmpty()) continue;
                    ShipChunkGrowthResend.initial(key, DUE_IDS[i], chunkKey, DUE_STEPS[i] + 1);
                    if (++queued >= ShipRenderHealPlan.MAX_CHUNKS_PER_SHIP) break;
                }
            }
        }
    }

    private static Object find(List<Object> ships, long id) {
        for (Object ship : ships) {
            if (VsPhysics.shipId(ship) == id) return ship;
        }
        return null;
    }

    /** True when every section of the chunk is air. */
    static boolean isEmpty(LevelChunk chunk) {
        for (LevelChunkSection section : chunk.getSections()) {
            if (section != null && !section.hasOnlyAir()) return false;
        }
        return true;
    }

    /**
     * Sends each loaded, non-empty active chunk of the ship (at most {@code chunkCap}) to {@code only}, or else to
     * the players VS counts as watching that chunk; players in another level are skipped. Returns
     * {chunks sent, packets sent}.
     */
    static int[] resend(ServerLevel level, Object ship, @Nullable ServerPlayer only, int chunkCap) {
        int chunks = 0, packets = 0;
        for (long key : VsPhysics.activeChunks(ship)) {
            if (chunks >= chunkCap) break;
            int cx = ChunkPos.getX(key), cz = ChunkPos.getZ(key);
            LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
            if (chunk == null || isEmpty(chunk)) continue;
            List<ServerPlayer> to = only != null ? List.of(only) : VsPhysics.playersWatchingShipChunk(level, cx, cz);
            ClientboundLevelChunkWithLightPacket packet = null;
            for (ServerPlayer player : to) {
                if (player.serverLevel() != level || player.connection == null) continue;
                if (packet == null) packet = new ClientboundLevelChunkWithLightPacket(chunk, level.getLightEngine(), null, null);
                player.connection.send(packet);
                packets++;
            }
            if (packet != null) chunks++;
        }
        return new int[]{chunks, packets};
    }

    static void log(long id, int[] sent, int pass) {
        if (tick - logWindowStart >= 1200 || tick < logWindowStart) { logWindowStart = tick; logInWindow = 0; }
        if (logInWindow >= LOG_PER_MINUTE) return;
        logInWindow++;
        RadarAddonLog.info("[VSR] resend ship " + id + " chunks=" + sent[0] + " packets=" + sent[1] + " pass=" + pass);
    }
}
