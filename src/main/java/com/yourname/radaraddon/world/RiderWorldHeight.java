package com.yourname.radaraddon.world;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsAheadConfig;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/** The player's world column and the mounted Create seat's shipyard column are distinct. */
public final class RiderWorldHeight {
    private static final ResourceLocation SEAT = new ResourceLocation("create", "seat");
    public static final boolean TRACE = Boolean.getBoolean("hse.transitionDiagnostics");
    private static final long[] hits = new long[3], reportedTick = new long[3];
    private static final int[] lines = new int[3];

    private RiderWorldHeight() {}

    public static boolean missingWorldColumn(ServerPlayer player, ServerLevel level, int cx, int cz) {
        if (player.level() != level || level.getClass() != ServerLevel.class || level.isDebug()
                || !level.getServer().isSameThread() || !VsAheadConfig.riders()) return false;
        Entity seat = player.getVehicle();
        if (seat == null || !SEAT.equals(BuiltInRegistries.ENTITY_TYPE.getKey(seat.getType()))) return false;
        var feet = player.blockPosition();
        if (Math.abs((long) (feet.getX() >> 4) - cx) > 2 || Math.abs((long) (feet.getZ() >> 4) - cz) > 2)
            return false;
        // Preserve each ready column's installed block reader, including modded LevelChunks.
        if (level.getChunkSource().getChunkNow(cx, cz) != null) return false;
        return VsPhysics.isShipyardBlock(level, seat.blockPosition()) && !VsPhysics.isShipyardBlock(level, feet)
                && !VS2ReflectionHelper.isOfficialShipyardChunk(level, cx, cz);
    }

    /** Fast negative on ordinary in-bounds reads. Only the reviewed Canary body calls this. */
    public static boolean missingCanaryCell(Level level, BlockPos pos) {
        return level.getClass() == ServerLevel.class && level.isOutsideBuildHeight(pos)
                && missingRiderBodyCell((ServerLevel) level, pos);
    }

    private static boolean missingRiderBodyCell(ServerLevel level, BlockPos pos) {
        int section = level.getSectionIndex(pos.getY());
        if ((section >= 0 && section < level.getSectionsCount()) || level.isDebug()
                || !level.getServer().isSameThread() || !VsAheadConfig.riders()) return false;
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        for (ServerPlayer player : level.players()) {
            AABB body = player.getBoundingBox();
            // Limit this to blocks actually touched by the real world-space body or its eye.
            if (x + 1.0 < body.minX || x > body.maxX || y + 1.0 < body.minY || y > body.maxY
                    || z + 1.0 < body.minZ || z > body.maxZ) continue;
            if (missingWorldColumn(player, level, x >> 4, z >> 4)) {
                if (TRACE) trace(pos.equals(player.blockPosition()) ? 1 : 2, player, level, x, y, z, body);
                return true;
            }
        }
        return false;
    }

    public static void trace(int i, ServerPlayer player, ServerLevel level, int x, int y, int z, AABB box) {
        long total = ++hits[i], tick = level.getGameTime();
        int interval = ChunkDemand.tracingBrakeReads(level) ? 5 : 40;
        if (lines[i] >= 96 || (total > 3 && tick - reportedTick[i] < interval)) return;
        lines[i]++;
        reportedTick[i] = tick;
        String caller = i == 0 ? "BlockCollisions" : StackWalker.getInstance().walk(frames -> frames.skip(2).limit(5)
                .map(f -> f.getClassName() + "." + f.getMethodName()).collect(java.util.stream.Collectors.joining(" <- ")));
        RadarAddonMod.LOGGER.info("[RiderWorldHeight] {} skipped={} tick={} nano={} dimension={} build=[{},{})"
                        + " player={} feet={} seat={} eyeY={} query=({},{},{}) box={} column=({},{}) caller={}",
                i == 0 ? "collision" : i == 1 ? "stateAtFeet" : "stateAtBody", total, tick, System.nanoTime(), level.dimension().location(),
                level.getMinBuildHeight(), level.getMaxBuildHeight(), player.getId(), player.position(),
                player.getVehicle().blockPosition(), player.getEyeY(), x, y, z, box, x >> 4, z >> 4, caller);
    }

    static void finish() {
        if (!TRACE) return;
        RadarAddonMod.LOGGER.info("[RiderWorldHeight] totals collision={} stateAtFeet={} stateAtBody={}", hits[0], hits[1], hits[2]);
        java.util.Arrays.fill(hits, 0);
        java.util.Arrays.fill(lines, 0);
        java.util.Arrays.fill(reportedTick, 0);
    }
}
