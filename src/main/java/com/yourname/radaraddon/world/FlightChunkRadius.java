package com.yourname.radaraddon.world;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.dhground.DhGroundNetwork;
import com.yourname.radaraddon.dhground.DhGroundRadiusPacket;
import com.yourname.radaraddon.vs2.VsAheadConfig;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VsTerrainAhead;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

/** Terrain packets only. Never changes ChunkMap.viewDistance/getPlayers, entity tracking, or player tickets. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class FlightChunkRadius {
    private static final Map<ServerPlayer, FlightChunkPlayer> PLAYERS = new IdentityHashMap<>();
    private static boolean retracting;
    private FlightChunkRadius() {}

    private static boolean enabled() {
        return VsAheadConfig.adaptiveFlightRadius() && ChunkSendSpread.available()
                && (!ChunkSendSpread.otherMod() || FlightChunkSendingBridge.available());
    }

    private static FlightChunkPlayer state(ServerPlayer p) {
        FlightChunkPlayer s = PLAYERS.get(p);
        if (s != null && s.world != p.serverLevel()) { PLAYERS.remove(p); s = null; }
        if (s == null && enabled()) {
            if (ChunkSendSpread.otherMod() && !FlightChunkSendingBridge.install(p)) return null;
            int view = ChunkSendSpread.viewDistance(p.serverLevel().getChunkSource().chunkMap);
            if (view > 0) { s = new FlightChunkPlayer(p.serverLevel(), view, RiderChunkGate.ticks()); PLAYERS.put(p, s); }
        }
        return s;
    }

    public static boolean manages(ServerPlayer p) {
        FlightChunkPlayer s = PLAYERS.get(p);
        return s != null && s.world == p.serverLevel() && s.active();
    }

    public static void meshCoverage(ServerPlayer p, boolean covered) {
        FlightChunkPlayer s = state(p);
        if (s != null) s.meshCoverage = covered;
    }

    static boolean allows(ServerPlayer p, int x, int z) {
        FlightChunkPlayer s = PLAYERS.get(p);
        return s == null || !s.active() || inRange(s, x, z, s.radius.effective);
    }

    /** External remote/shipyard or future-ring debt is not debt of the ring being restored. */
    static boolean inCurrentTerrainRing(ServerPlayer p, int x, int z) {
        FlightChunkPlayer s = PLAYERS.get(p);
        return s != null && s.world == p.serverLevel()
                && inRange(s, x, z, Math.min(s.original, s.radius.effective));
    }

    private static boolean inRange(FlightChunkPlayer s, int x, int z, int radius) {
        return radius > 0 && ChunkMap.isChunkInRange(x, z, s.cx, s.cz, radius);
    }

    /** Called at ServerPlayer.trackChunk, not playerLoadedChunk: entities, passengers and watch hooks still run. */
    public static boolean deferTerrain(ServerPlayer p, ChunkPos pos) {
        if (!RiderChunkGate.onServerThread()) return false;
        FlightChunkPlayer s = state(p);
        if (s == null || VsPhysics.isShipyardBlock(p.serverLevel(), new BlockPos(pos.getMinBlockX(), 64, pos.getMinBlockZ()))) return false;
        // Never adopt VS shipyard or another mod's remote packet into our finite terrain ledger.
        int cx = p.getLastSectionPos().x(), cz = p.getLastSectionPos().z();
        if (!ChunkMap.isChunkInRange(pos.x, pos.z, cx, cz, s.original)) return false;
        long key = pos.toLong();
        s.known.add(key);
        if (s.active() && !allows(p, pos.x, pos.z)) { s.held++; return true; }
        if (s.active() && ChunkSendSpread.defer(p.serverLevel().getChunkSource().chunkMap, p, pos.x, pos.z)) {
            s.held++; return true;
        }
        s.sent.add(key);
        s.delivered++;
        if (s.active() && Math.max(Math.abs(pos.x - cx), Math.abs(pos.z - cz)) > ChunkSendSpread.NEAR) {
            long tick = RiderChunkGate.ticks();
            if (s.sendTick != tick) { s.sendTick = tick; s.pacedInTick = 0; }
            s.peakPaced = Math.max(s.peakPaced, ++s.pacedInTick);
        }
        return false;
    }

    public static void forgotten(ServerPlayer p, ChunkPos pos) {
        if (!RiderChunkGate.onServerThread()) return;
        FlightChunkPlayer s = PLAYERS.get(p);
        if (s == null) return;
        s.sent.remove(pos.toLong());
        if (!retracting) s.known.remove(pos.toLong());
        ChunkSendSpread.removeOwed(p, pos.toLong());
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void tick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            FlightChunkPlayer s = state(p);
            if (s != null) step(p, s);
        }
        PLAYERS.entrySet().removeIf(en -> en.getKey().hasDisconnected() || en.getKey().isRemoved() || en.getKey().serverLevel() != en.getValue().world);
    }

    private static void step(ServerPlayer p, FlightChunkPlayer s) {
        long tick = RiderChunkGate.ticks();
        ChunkMap map = p.serverLevel().getChunkSource().chunkMap;
        int view = ChunkSendSpread.viewDistance(map);
        if (view < 2) return;
        s.original = view;
        s.cx = p.getLastSectionPos().x(); s.cz = p.getLastSectionPos().z();
        Vec3 at = VsPhysics.viewerPosition(p);
        Object ship = VsPhysics.entityShip(p);
        Vec3 velocity = ship != null ? VsPhysics.pointVelocity(ship, at)
                : s.previous == null ? Vec3.ZERO : at.subtract(s.previous).scale(20.0 / Math.max(1, tick - s.lastTick));
        s.previous = at; s.lastTick = tick;
        // Flight mode follows 3D carrier speed; a fast dive/climb is not a landing.
        double speed = velocity.length();
        if (!Double.isFinite(speed) || speed > 10000) { velocity = Vec3.ZERO; speed = 0; }
        s.vx = velocity.x; s.vy = velocity.y; s.vz = velocity.z;
        double ground = ground(p, at.x, at.z);
        s.agl = Double.isFinite(ground) ? Math.max(0, at.y - ground) : Double.NaN;
        // Above the world's build ceiling + threshold is certainly high even when the chunk is unknown.
        if (!Double.isFinite(s.agl) && at.y > p.serverLevel().getMaxBuildHeight() + VsAheadConfig.flightHighAboveGround() + VsAheadConfig.flightHeightHysteresis())
            s.agl = at.y - p.serverLevel().getMaxBuildHeight();
        boolean was = s.active();
        var wheels = p.isPassenger() && !p.isSpectator() ? VsPhysics.wheelControllerIfPresent(VsPhysics.seatedShip(p)) : null;
        boolean gearUp = enabled() && wheels != null && wheels.allGearClosed();
        s.recoveryDebt = !gearUp && holdExpand(p, s);
        s.recoveryBusy = p.getServer() != null && p.getServer().getAverageTickTime() > BUSY_MSPT;
        long now = System.nanoTime();
        // Keep the existing height, approach and owner gates on the severe radius.
        int pressure = FlightFramePressure.forFlight(p.getUUID(), now, s.agl, s.vy,
                s.meshCoverage && s.radius.flying && TerrainPacing.streaming(p.getUUID(), now));
        // Pacing the outer rings must not shrink the landing radius or
        // slow the first two rings when the gear reopens the terrain.
        int restorePressure = s.radius.effective > ChunkSendSpread.NEAR
                ? TerrainPacing.localPlayer(p.getUUID(), System.nanoTime()) : 0;
        if (gearUp) s.radius.gearUp(tick);
        else s.radius.step(tick, enabled() && s.meshCoverage && !p.isSpectator(), ship != null && p.isPassenger(), speed, s.agl, view,
                FlightFramePressure.radius(VsAheadConfig.radiusHigh(), true, pressure),
                FlightFramePressure.radius(VsAheadConfig.radiusLow(), false, pressure), VsAheadConfig.flightHighAboveGround(),
                VsAheadConfig.flightHeightHysteresis(), VsAheadConfig.flightSlowSpeed(), VsAheadConfig.flightSpeedHysteresis(),
                VsAheadConfig.restoreAfterSlowTicks(), TerrainPacing.restoreInterval(VsAheadConfig.expandEveryTicks(), restorePressure),
                s.recoveryDebt, s.recoveryBusy);
        s.recovering = was && !s.radius.flying;
        s.landing = false;
        if (!gearUp && s.radius.flying && s.vy < -0.5 && Double.isFinite(s.agl) && s.agl < 256) {
            double seconds = Math.min(8, s.agl / -s.vy);
            double x = at.x + s.vx * seconds, z = at.z + s.vz * seconds;
            double aheadGround = ground(p, x, z);
            if (Double.isFinite(aheadGround)) {
                seconds = Math.min(8, Math.max(0, (at.y - aheadGround) / -s.vy));
                s.landingX = (int) Math.floor((at.x + s.vx * seconds) / 16);
                s.landingZ = (int) Math.floor((at.z + s.vz * seconds) / 16);
                s.landing = true;
            }
        }
        int told = s.active() ? s.radius.effective : view;
        // Respawning in the same dimension may retain the client level object. Always seed a new player's
        // coverage, including the original radius, so a dead pilot cannot leave that client stuck at radius 5.
        if (s.told != told || s.toldActive != s.active() || s.toldOriginal != view) {
            DhGroundNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new DhGroundRadiusPacket(p.serverLevel().dimension().location(), told, view, s.active()));
            s.told = told; s.toldActive = s.active(); s.toldOriginal = view;
        }
        boolean missing = false;
        var it = s.known.iterator();
        while (it.hasNext()) {
            long key = it.nextLong();
            int x = ChunkSendQueue.x(key), z = ChunkSendQueue.z(key);
            if (!inRange(s, x, z, view)) {
                it.remove(); s.sent.remove(key); ChunkSendSpread.removeOwed(p, key); continue;
            }
            if (inRange(s, x, z, s.radius.effective)) {
                if (!s.sent.contains(key) && p.serverLevel().getChunkSource().getChunkNow(x, z) != null) {
                    missing = true; ChunkSendSpread.enqueue(p, key);
                }
            } else {
                ChunkSendSpread.removeOwed(p, key);
                if (s.sent.contains(key)) {
                    // Chunk Sending cancels untrack when a duplicate is pending. Remove that duplicate first so
                    // a previously delivered terrain chunk really receives vanilla's forget packet.
                    if (ChunkSendSpread.otherMod()) FlightChunkSendingBridge.removePending(p, new ChunkPos(key));
                    retracting = true;
                    try {
                        if (ChunkSendSpread.unwatch(map, p, new ChunkPos(key))) s.unloaded++;
                    } finally { retracting = false; }
                }
            }
        }
        s.ringPending = missing;
        if (!missing && s.radius.effective >= view && ChunkSendSpread.owed(p) == 0
                && (!ChunkSendSpread.otherMod() || FlightChunkSendingBridge.readyQueued(p) == 0)) s.recovering = false;
    }

    /** Queue debt is a hard gate; server load is a separate bounded pacing signal. */
    static final float BUSY_MSPT = 40f;
    private static boolean holdExpand(ServerPlayer p, FlightChunkPlayer s) {
        if (s.ringPending || ChunkSendSpread.owed(p) > 0) return true;
        if (ChunkSendSpread.otherMod() && FlightChunkSendingBridge.readyQueued(p) > 0) return true;
        return false;
    }

    private static double ground(ServerPlayer p, double x, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        LevelChunk chunk = p.serverLevel().getChunkSource().getChunkNow(bx >> 4, bz >> 4);
        if (chunk != null) return chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, bx & 15, bz & 15) + 1;
        return VsTerrainAhead.groundKnown(p.serverLevel(), x, z);
    }

    static int take(ServerPlayer p, ChunkSendQueue q, int n, long[] out) {
        FlightChunkPlayer s = PLAYERS.get(p);
        if (s == null || !s.active()) {
            // The legacy spread queue also contains only non-near chunks.
            long now = System.nanoTime();
            if (TerrainPacing.streaming(p.getUUID(), now))
                n = TerrainPacing.outerBatch(p.getUUID(), now, n, q.size());
            return q.take(p.getLastSectionPos().x(), p.getLastSectionPos().z(), n, out);
        }
        if (s.radius.flying && !s.landing && s.meshCoverage)
            n = FlightFramePressure.batch(n, FlightFramePressure.forFlight(p.getUUID(), System.nanoTime(), s.agl, s.vy));
        // Both the native and Chunk Sending paths have already bypassed near chunks.
        if (!s.landing && s.recovering && s.meshCoverage)
            n = FlightFramePressure.batch(n, TerrainPacing.localPlayer(p.getUUID(), System.nanoTime()));
        if (s.radius.flying && !s.landing && s.meshCoverage)
            n=TerrainPacing.outerBatch(p.getUUID(),System.nanoTime(),n,q.size());
        return q.takeFlight(s.cx, s.cz, s.vx, s.vz, s.landing, s.landingX, s.landingZ, n, out);
    }

    public static String status(ServerPlayer p) {
        FlightChunkPlayer s = PLAYERS.get(p);
        return s == null ? "flight terrain radius: inactive" : "flight terrain radius " + s.radius.effective + "/" + s.original
                + " pressure=" + FlightFramePressure.forFlight(p.getUUID(), System.nanoTime(), s.agl, s.vy)
                + " gearUp=" + (s.radius.effective == 0) + " target=" + s.radius.target + " flying=" + s.radius.flying + " high=" + s.radius.high + " agl=" + s.agl
                + " recoveryDebt=" + s.recoveryDebt + " recoveryBusy=" + s.recoveryBusy
                + " eligibleExternalQueue=" + (ChunkSendSpread.otherMod() ? FlightChunkSendingBridge.readyQueued(p) : 0)
                + " meshCoverage=" + s.meshCoverage
                + " known=" + s.known.size() + " sent=" + s.sent.size() + " queue=" + ChunkSendSpread.owed(p)
                + " externalQueue=" + (ChunkSendSpread.otherMod() ? FlightChunkSendingBridge.queued(p) : 0)
                + " held=" + s.held + " unload=" + s.unloaded + " delivered=" + s.delivered + " peakPaced=" + s.peakPaced;
    }

    @SubscribeEvent public static void stopped(ServerStoppedEvent e) { PLAYERS.clear(); retracting = false; }
}
