package com.yourname.radaraddon.world;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsAheadConfig;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

/** The player's world column and the mounted Create seat's shipyard column are distinct. */
public final class RiderWorldHeight {
    private static final ResourceLocation SEAT = new ResourceLocation("create", "seat");
    public static final boolean TRACE = Boolean.getBoolean("hse.transitionDiagnostics");
    private static final long[] hits = new long[2], reportedTick = new long[2];
    private static final int[] lines = new int[2];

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

    public static void trace(boolean eye, ServerPlayer player, ServerLevel level, int x, int y, int z, AABB box) {
        int i = eye ? 1 : 0;
        long total = ++hits[i], tick = level.getGameTime();
        if (lines[i] >= 64 || (total > 3 && tick - reportedTick[i] < 10)) return;
        lines[i]++;
        reportedTick[i] = tick;
        RadarAddonMod.LOGGER.info("[RiderWorldHeight] {} skipped={} tick={} nano={} dimension={} build=[{},{})"
                        + " player={} feet={} seat={} eyeY={} query=({},{},{}) box={} column=({},{})",
                eye ? "eye" : "collision", total, tick, System.nanoTime(), level.dimension().location(),
                level.getMinBuildHeight(), level.getMaxBuildHeight(), player.getId(), player.position(),
                player.getVehicle().blockPosition(), player.getEyeY(), x, y, z, box, x >> 4, z >> 4);
    }

    static void finish() {
        if (!TRACE) return;
        RadarAddonMod.LOGGER.info("[RiderWorldHeight] totals collision={} eye={}", hits[0], hits[1]);
        java.util.Arrays.fill(hits, 0);
        java.util.Arrays.fill(lines, 0);
        java.util.Arrays.fill(reportedTick, 0);
    }
}
