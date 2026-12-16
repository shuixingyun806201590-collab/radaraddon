package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.block.entity.BvrAirBrainBlockEntity;
import com.yourname.radaraddon.block.entity.DsConsoleBlockEntity;
import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import com.yourname.radaraddon.blueprint.BlueprintBlockNbt;
import com.yourname.radaraddon.deadlystrike.v2.*;
import com.yourname.radaraddon.shipyard.FullShipIO;
import com.yourname.radaraddon.shipyard.BlueprintImportScan;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import java.io.*;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** Exact returned ship and persisted host identity; unresolved spawns remain quarantined. */
public final class DsRtbExchange {
    private static final Set<String> READY = new HashSet<>();
    private static final Map<ServerLevel, DsDeploymentLedger> PREPARED = new IdentityHashMap<>();
    private DsRtbExchange() {}

    public static boolean start(ServerLevel level, long oldId, BlockPos hint, Object old) {
        if (!live(level) || oldId <= 0 || old == null) return false;
        try {
            DsDeploymentLedger ledger = ledger(level);
            DsDeployment existing = ledger.findOldShip(oldId);
            if (existing != null) return replay(level, ledger, existing);
            DsAiAsset asset = DsV2Bindings.asset(oldId);
            if (asset == null || !DsModuleCompiler.compile(asset.brain).ok()) return false;
            AircraftBlueprint snapshot = FullShipIO.snapshotKeepItems(level, old, "rtb-" + oldId);
            AircraftBlueprint copy = snapshot == null ? null : AircraftBlueprint.load(snapshot.save());
            Vec3 pos = VS2ReflectionHelper.getShipPos(old);
            if (pos == null || copy == null) return false;
            return create(level, ledger, "dsdep-" + UUID.randomUUID(), oldId, old, pos, copy, asset, false);
        } catch (Exception ex) { failure(oldId, ex); return false; }
    }

    public static boolean spawnStored(ServerPlayer player, long nearId, BlockPos hint, Object near,
                                      byte[] hull, DsAiAsset asset, String request) {
        if (player == null || !player.isCreative() || !DsWorkbenchAccess.allowed(player, nearId)
                || request == null || request.isBlank() || request.length() > 64) return false;
        return place(player, nearId, near, hull, asset, request);
    }

    /** Survival entry. The quote must already have taken the cheque; this does not charge. */
	public static String spawnStatus(ServerPlayer player, long nearId, DsAiAsset asset, String request) {
		if (player == null || asset == null || request == null || request.isBlank() || request.length() > 64) return "CONFLICT";
		try {
			String marker = "dsspawn-" + DsAssetCodec.hash(player.getUUID() + ":" + request);
			DsDeployment row = ledger(player.serverLevel()).findMarker(marker);
			if (row == null) return "ABSENT";
			if (row.oldShipId != nearId || !row.brain.equals(DsAssetCodec.encode(asset))) return "CONFLICT";
			return phaseOf(row);
		} catch (Exception ex) { return "UNKNOWN"; }
	}

	/** FAILED is reported separately: it is the only non-absent phase that proves no ship was left behind. */
	private static String phaseOf(DsDeployment row) {
		if ("READY".equals(row.phase)) return "READY";
		if ("FAILED".equals(row.phase)) return "FAILED";
		return "PENDING";
	}

	/** Ledger phase only. Recovery uses this when the asset bytes are not in memory. */
	public static String spawnPhase(ServerPlayer player, String request) {
		if (player == null || request == null || request.isBlank() || request.length() > 64) return "UNKNOWN";
		try {
			String marker = "dsspawn-" + DsAssetCodec.hash(player.getUUID() + ":" + request);
			DsDeployment row = ledger(player.serverLevel()).findMarker(marker);
			if (row == null) return "ABSENT";
			return phaseOf(row);
		} catch (Exception ex) { return "UNKNOWN"; }
	}

    public static boolean spawnCharged(ServerPlayer player, long nearId, BlockPos hint, Object near,
                                       byte[] hull, DsAiAsset asset, String request) {
        if (player == null || request == null || request.isBlank() || request.length() > 64) return false;
        if (!com.yourname.radaraddon.deadlystrike.v2.DsSpawnReceipt.consume(player.getUUID().toString(), request)) return false;
        if (player.isCreative() || !DsWorkbenchAccess.allowed(player, nearId)) return false;
        return place(player, nearId, near, hull, asset, request);
    }

    private static boolean place(ServerPlayer player, long nearId, Object near,
                                 byte[] hull, DsAiAsset asset, String request) {
        ServerLevel level = player.serverLevel();
        if (!live(level) || near == null || asset == null || hull == null || hull.length == 0
                || hull.length > DsAssetLimits.MAX_BYTES || !DsBlueprintService.sha(hull).equals(asset.hullHash)
                || !DsModuleCompiler.compile(asset.brain).ok()) return false;
        try {
            String marker = "dsspawn-" + DsAssetCodec.hash(player.getUUID() + ":" + request);
            DsDeploymentLedger ledger = ledger(level);
            DsDeployment previous = ledger.findMarker(marker);
            if (previous != null) {
                if (previous.oldShipId != nearId || !previous.brain.equals(DsAssetCodec.encode(asset))) return false;
                return replay(level, ledger, previous);
            }
            AircraftBlueprint copy = decodeHull(hull);
            if (copy == null || !BlueprintImportScan.inspect(copy).passed) return false;
            copy = BlueprintImportScan.sanitize(copy);
            Vec3 pos = VS2ReflectionHelper.getShipPos(near);
            if (copy == null || pos == null) return false;
            return create(level, ledger, marker, nearId, near, pos, copy, asset, true);
        } catch (Exception ex) { failure(nearId, ex); return false; }
    }

    public static AircraftBlueprint decodeHull(byte[] hull) throws IOException {
        // Bound both compressed transport and expanded NBT before allocating its tree.
        if (hull == null || hull.length > DsAssetLimits.MAX_BYTES) throw new IOException("hull size");
        byte[] raw;
        try (var in = new GZIPInputStream(new ByteArrayInputStream(hull))) {
            raw = in.readNBytes(32 * 1024 * 1024 + 1);
        }
        if (raw.length > 32 * 1024 * 1024) throw new IOException("expanded hull size");
        CompoundTag tag = NbtIo.read(new DataInputStream(new ByteArrayInputStream(raw)),
                new net.minecraft.nbt.NbtAccounter(32L * 1024 * 1024));
        return tag == null ? null : AircraftBlueprint.load(tag);
    }

    private static boolean create(ServerLevel level, DsDeploymentLedger ledger, String marker,
                                  long oldId, Object old, Vec3 pos, AircraftBlueprint copy,
                                  DsAiAsset asset, boolean keepOld) throws Exception {
        if (copy.blocks.isEmpty()) return false;
        var extras = copy.companions == null ? List.of() : new ArrayList<>(copy.companions);
        if (!extras.isEmpty()) copy.companions.clear();
        String brainText = DsAssetCodec.encode(asset);
        BlockPos local = stamp(copy, marker, brainText);
        if (local == null) return false;
        var box = VS2ReflectionHelper.getShipAABB(old);
        double shift = box == null ? 256 : Math.max(256, box.getXsize() + box.getZsize() + 32);
        BlockPos origin = BlockPos.containing(pos.x + shift, pos.y, pos.z);
        if (!emptyFootprint(level, origin, copy)) return false;
        DsDeployment row = ledger.open(marker, marker, oldId, asset.ref.assetId, asset.ref.revision);
        if (row == null) return false;
        row.keepOld = keepOld;
        row.brain = brainText;
        row.x = keepOld ? origin.getX() : pos.x;
        row.y = keepOld ? origin.getY() : pos.y;
        row.z = keepOld ? origin.getZ() : pos.z;
        row.yaw = VS2ReflectionHelper.getShipYawRadians(old);
        row.phase = "CREATING";
        ledger.flush(); // Exact brain and destination survive restart before any world mutation.
        Object created = FullShipIO.deployKeepItems(level, copy, origin, Rotation.NONE);
        long id = VS2ReflectionHelper.getShipId(created);
        if (created == null || id <= 0 || id == oldId) {
            // In particular, never discard the source if the adapter returns it by mistake.
            // FAILED = provably no new ship exists, so a charged spawn may be refunded.
            ledger.phase(marker, "FAILED");
            return false;
        }
        DsStagingGate.hold(id);
        row.claimedShipId = id;
        ledger.flush();
        var mid = copy.blocks.get(copy.blocks.size() / 2);
        BlockPos center = origin.offset(mid.x(), mid.y(), mid.z());
        BlockPos host = BlueprintBlockNbt.toShipyardPos(created, center, origin.offset(local));
        ServerLevel yard = VS2ReflectionHelper.resolveShipyardLevel(created, level);
        if (yard != level || host == null || !markerMatches(yard, host, marker, id)) {
            ledger.phase(marker, "BLOCKED");
            return false; // Keep the returned ship quarantined for inspection; never guess a nearby ship.
        }
        if (!extras.isEmpty()) {
            row.phase = "COMPANIONS";
            ledger.flush();
            if (!DsCompanionGroup.attach(level, created, extras)) {
                // attach() deletes the parent and any partial companions on failure.
                ledger.phase(marker, VS2ReflectionHelper.getShipById(level, id) == null ? "FAILED" : "BLOCKED");
                return false;
            }
        }
        row.hostPos = host.asLong();
        row.claimedShipId = id;
        row.phase = "BINDING";
        ledger.flush();
        return finish(level, ledger, row);
    }

    private static boolean emptyFootprint(ServerLevel level, BlockPos origin, AircraftBlueprint copy) {
        Set<BlockPos> seen = new HashSet<>();
        for (var entry : copy.blocks) {
            BlockPos pos = new BlockPos(Math.addExact(origin.getX(), entry.x()),
                    Math.addExact(origin.getY(), entry.y()), Math.addExact(origin.getZ(), entry.z()));
            if (entry.state() == null || !seen.add(pos) || !level.isInWorldBounds(pos)
                    || !level.getWorldBorder().isWithinBounds(pos) || !level.hasChunkAt(pos)
                    || !level.getBlockState(pos).isAir() || DsConsoleOps.shipOf(level, pos) > 0) return false;
        }
        // FullShipIO touches all chunks in the bounding rectangle, even gaps in the hull.
        var statsX = seen.stream().mapToInt(BlockPos::getX).summaryStatistics();
        var statsZ = seen.stream().mapToInt(BlockPos::getZ).summaryStatistics();
        for (int x = statsX.getMin() >> 4; x <= statsX.getMax() >> 4; x++)
            for (int z = statsZ.getMin() >> 4; z <= statsZ.getMax() >> 4; z++)
                if (!level.hasChunk(x, z)) return false;
        return true;
    }

    private static boolean finish(ServerLevel level, DsDeploymentLedger ledger, DsDeployment row) throws Exception {
        if (row == null || row.claimedShipId <= 0 || row.claimedShipId == row.oldShipId
                || row.hostPos == Long.MIN_VALUE) return false;
        Object created = VS2ReflectionHelper.getLoadedShipById(level, row.claimedShipId);
        if (created == null) return false; // Unloaded is not failed and must not trigger deletion.
        ServerLevel yard = VS2ReflectionHelper.resolveShipyardLevel(created, level);
        if (yard != level || !markerMatches(yard, BlockPos.of(row.hostPos), row.marker, row.claimedShipId)) return false;
        DsAiAsset carried = DsAssetCodec.decode(row.brain);
        if (carried == null || !carried.ref.assetId.equals(row.assetId) || carried.ref.revision != row.revision) return false;
        DsCompileResult compiled = DsModuleCompiler.compile(carried.brain);
        if (!compiled.ok()) return false;
        DsStagingGate.hold(row.claimedShipId);
        // Bind first; until READY every tick path still observes the staging gate.
        if (DsV2Bindings.get(row.claimedShipId) != null
                && !DsV2Bindings.get(row.claimedShipId).compiled.contentHash.equals(compiled.brain.contentHash)) return false;
        if (DsV2Bindings.get(row.claimedShipId) == null) {
            DsV2Bindings.bind(row.claimedShipId, new DsBrainRuntime(compiled.brain));
            DsV2Bindings.remember(row.claimedShipId, carried);
        }
        if (!row.keepOld) {
            Object old = VS2ReflectionHelper.getShipById(level, row.oldShipId);
            if (old != null) {
                if (VS2ReflectionHelper.resolveShipyardLevel(old, level) != level
                        || VS2ReflectionHelper.getLoadedShipById(level, row.oldShipId) == null) return false;
                ledger.phase(row.operationId, "SWITCHING");
                DsStagingGate.hold(row.oldShipId);
                if (!VS2ShipOps.deleteShip(level, old)) {
                    DsStagingGate.release(row.oldShipId);
                    return false;
                }
                DsHooks.clear(row.oldShipId);
                DsStagingGate.release(row.oldShipId);
            }
        }
        if (!VS2ShipOps.teleportShipPose(level, created, new Vec3(row.x, row.y, row.z), row.yaw)) return false;
        ledger.phase(row.operationId, "READY");
        READY.add(key(level, row.marker, row.claimedShipId));
        DsStagingGate.release(row.claimedShipId);
        return true;
    }

    private static boolean replay(ServerLevel level, DsDeploymentLedger ledger, DsDeployment row) throws Exception {
        if ("READY".equals(row.phase)) return true;
        if ("BINDING".equals(row.phase) || "SWITCHING".equals(row.phase)) return finish(level, ledger, row);
        return false; // Ambiguous CREATING is never retried as a new spawn.
    }

    private static BlockPos stamp(AircraftBlueprint copy, String marker, String brainText) {
        BlockPos found = null;
        for (int i = 0; i < copy.blocks.size(); i++) {
            var entry = copy.blocks.get(i);
            if (entry.state() == null) continue;
            var id = BuiltInRegistries.BLOCK.getKey(entry.state().getBlock());
            if (id == null || !"radaraddon".equals(id.getNamespace())
                    || (!"ds_console".equals(id.getPath()) && !"bvr_air_brain".equals(id.getPath()))) continue;
            CompoundTag tag = entry.beTag() == null ? new CompoundTag() : entry.beTag().copy();
            for (String name : DsHullSanitizer.TRANSIENT_KEYS) tag.remove(name);
            tag.putString("dsDeploy", marker);
            tag.putString("dsBrainV2", brainText);
            copy.blocks.set(i, new AircraftBlueprint.BlockEntry(entry.x(), entry.y(), entry.z(), entry.state(), tag));
            if (found == null) found = new BlockPos(entry.x(), entry.y(), entry.z());
        }
        return found;
    }

    private static boolean markerMatches(ServerLevel level, BlockPos pos, String marker, long ship) {
        if (level == null || DsConsoleOps.shipOf(level, pos) != ship) return false;
        BlockEntity be = ExistingBlockEntities.get(level, pos);
        return be instanceof DsConsoleBlockEntity c ? marker.equals(c.deployMarker())
                : be instanceof BvrAirBrainBlockEntity b && marker.equals(b.deployMarker());
    }

    /** Called before a saved host can bind or tick; unknown markers fail closed across restart. */
    public static boolean hostReady(ServerLevel level, BlockPos pos, String marker) {
        long ship = DsConsoleOps.shipOf(level, pos);
        if (marker == null || marker.isBlank()) return !DsStagingGate.blocks(ship);
        if (ship <= 0) return false;
        String key = key(level, marker, ship);
        if (READY.contains(key)) return true;
        DsStagingGate.hold(ship);
        try {
            DsDeployment row = ledger(level).findMarker(marker);
            if (row != null && row.claimedShipId == ship && "READY".equals(row.phase)) {
                READY.add(key);
                DsStagingGate.release(ship);
                return true;
            }
        } catch (Exception ex) { failure(ship, ex); }
        return false;
    }

    public static void resume(ServerLevel level) {
        if (!live(level) || level.getGameTime() % 20 != 0) return;
        try {
            if (!PREPARED.containsKey(level)) prepare(level);
            DsDeploymentLedger recovery = PREPARED.get(level);
            if (recovery == null) return;
            List<DsDeployment> pending = recovery.recoveryRows();
            if (pending.isEmpty()) return;
            DsDeploymentLedger editor = ledger(level);
            for (DsDeployment row : pending) {
                DsStagingGate.hold(row.claimedShipId);
                finish(level, editor, row);
            }
        } catch (Exception ex) { failure(0, ex); }
    }
    public static void prepare(ServerLevel level) {
        if (!live(level) || PREPARED.containsKey(level)) return;
        try {
            DsDeploymentLedger recovery = ledger(level);
            for (DsDeployment row : recovery.prepareRecovery()) {
                if (!"READY".equals(row.phase)) DsStagingGate.hold(row.claimedShipId);
            }
            PREPARED.put(level, recovery);
        } catch (Exception ex) { failure(0, ex); }
    }
    public static void clear() { READY.clear(); PREPARED.clear(); }
    private static String key(ServerLevel level, String marker, long ship) {
        return level.dimension().location() + ":" + marker + ":" + ship;
    }
    private static boolean live(ServerLevel level) {
        return level != null && level.getServer() != null && VS2ReflectionHelper.isLiveMinecraftLevel(level);
    }
    private static DsDeploymentLedger ledger(ServerLevel level) {
        return new DsDeploymentLedger(level.getServer().getWorldPath(LevelResource.ROOT).resolve("ds-deploy-v2")
                .resolve(DsAssetCodec.hash(level.dimension().location().toString()) + ".txt"));
    }
    private static void failure(long ship, Exception ex) {
        var runtime = DsV2Bindings.get(ship);
        if (runtime != null) runtime.trace.add("部署待处理: " + ex.getClass().getSimpleName());
        System.err.println("[DS workbench] deployment " + ship + ": " + ex);
    }
}
