package com.yourname.radaraddon.world;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.parachute.ParachuteEntity;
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

/** The player's world column and the mounted flight seat's shipyard column are distinct. */
public final class RiderWorldHeight {
    private static final ResourceLocation SEAT = new ResourceLocation("create", "seat");
    private static final ResourceLocation FLIGHT_SEAT = new ResourceLocation("radaraddon", "seat_2");
    public static final boolean TRACE = Boolean.getBoolean("hse.transitionDiagnostics");
    private static final long[] hits = new long[4], reportedTick = new long[4];
    private static final int[] lines = new int[4];
    private static int missedSamples;

    private RiderWorldHeight() {}

    public static boolean isFlightSeat(Entity seat) {
        if (seat == null) return false;
        if (seat instanceof com.yourname.radaraddon.testflight.craft.EscapeSeat chair) return chair.carrying();
        ResourceLocation type = BuiltInRegistries.ENTITY_TYPE.getKey(seat.getType());
        return SEAT.equals(type) || FLIGHT_SEAT.equals(type);
    }

    private static final boolean NO_GRACE = Boolean.getBoolean("radaraddon.disableFlightFluidGrace");

    // VS 2.3.0-beta.10 line 198 scans the original world box first. A previous
    // long tick may have invalidated the carrier velocity sample by then.
    public static boolean fluidPassenger(ServerPlayer player, Entity seat) {
        return isFlightSeat(seat) && (RiderChunkGate.movingSeat(player, seat)
                || (!NO_GRACE && RiderChunkGate.recentTravel(player)
                    && RiderChunkGate.open(player.serverLevel(), player.getBlockX() >> 4, player.getBlockZ() >> 4)));
    }

    /** Only world cells touching this scoped passenger; nearby ships retain their actual fluid readers. */
    public static boolean missingFluidCell(ServerPlayer player, ServerLevel level, BlockPos pos) {
        if (player instanceof net.minecraftforge.common.util.FakePlayer) return false;
        Entity seat = player.getVehicle();
        if (!fluidPassenger(player, seat)) return false;
        AABB body = player.getBoundingBox();
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        return x + 1.0 > body.minX && x < body.maxX && y + 1.0 > body.minY && y < body.maxY
                && z + 1.0 > body.minZ && z < body.maxZ
                && missingWorldColumn(player, level, x >> 4, z >> 4);
    }

    /** Transfer only the eye probe across ejection, never the seat's other read scopes. */
    public static boolean wallPassenger(ServerPlayer player) {
        Entity seat = player.getVehicle();
        return seat instanceof ParachuteEntity canopy ? canopy.openingAfterEjection(player) : fluidPassenger(player, seat);
    }

    /** Entity.isInWall uses a thin eye slab. A mounted eye can be outside the body
     * during seat motion. Keep all loaded cells and all shipyard reads intact. */
    public static boolean missingWallCell(ServerPlayer player, ServerLevel level, BlockPos pos) {
        if (missingFluidCell(player, level, pos)) return true;
        if (player instanceof net.minecraftforge.common.util.FakePlayer || player.level() != level
                || !wallPassenger(player)) return false;
        var eye = player.getEyePosition();
        AABB body = player.getBoundingBox();
        double half = Math.min(1.0, player.getBbWidth() * 0.8F * 0.5);
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        return eye.x >= body.minX - 1 && eye.x <= body.maxX + 1
                && eye.y >= body.minY - 1 && eye.y <= body.maxY + 1
                && eye.z >= body.minZ - 1 && eye.z <= body.maxZ + 1
                && x + 1.0 > eye.x - half && x <= eye.x + half
                && y + 1.0 > eye.y - 0.0000005 && y <= eye.y + 0.0000005
                && z + 1.0 > eye.z - half && z <= eye.z + half
                && missingWallColumn(player, level, x >> 4, z >> 4);
    }

    private static boolean missingWallColumn(ServerPlayer player, ServerLevel level, int cx, int cz) {
        if (!(player.getVehicle() instanceof ParachuteEntity canopy)) return missingWorldColumn(player, level, cx, cz);
        if (level.getClass() != ServerLevel.class || level.isDebug() || !level.getServer().isSameThread()
                || !VsAheadConfig.riders() || level.getChunkSource().getChunkNow(cx, cz) != null) return false;
        var feet = player.blockPosition();
        return Math.abs((long) (feet.getX() >> 4) - cx) <= 1 && Math.abs((long) (feet.getZ() >> 4) - cz) <= 1
                && !VsPhysics.isShipyardBlock(level, canopy.blockPosition()) && !VsPhysics.isShipyardBlock(level, feet)
                && !VS2ReflectionHelper.isOfficialShipyardChunk(level, cx, cz);
    }

    public static boolean missingWorldColumn(ServerPlayer player, ServerLevel level, int cx, int cz) {
        if (player.level() != level || level.getClass() != ServerLevel.class || level.isDebug()
                || !level.getServer().isSameThread() || !VsAheadConfig.riders()) return false;
        Entity seat = player.getVehicle();
        if (!isFlightSeat(seat)) return false;
        var feet = player.blockPosition();
        if (Math.abs((long) (feet.getX() >> 4) - cx) > 2 || Math.abs((long) (feet.getZ() >> 4) - cz) > 2)
            return false;
        // Preserve each ready column's installed block reader, including modded LevelChunks.
        if (level.getChunkSource().getChunkNow(cx, cz) != null) return false;
        boolean escape = seat instanceof com.yourname.radaraddon.testflight.craft.EscapeSeat
                && seat.getFirstPassenger() == player && seat.distanceToSqr(player) < 36;
        return (escape || VsPhysics.isShipyardBlock(level, seat.blockPosition())) && !VsPhysics.isShipyardBlock(level, feet)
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
        ServerPlayer reader = RiderChunkGate.currentPlayerRead();
        boolean checkedReaderColumn = false;
        if (reader != null && reader.level() == level) {
            AABB body = reader.getBoundingBox();
            int cx = x >> 4, cz = z >> 4;
            checkedReaderColumn = RiderSupportHeight.bodyColumn(body.minX, body.maxX, body.minZ, body.maxZ, cx, cz);
            // Weather and other player reads can sample above the body. The dimension and actual
            // section bounds have already proved the answer; restrict the wider vertical range
            // to the current player's own tick/packet and the real columns occupied by that body.
            if (checkedReaderColumn && missingWorldColumn(reader, level, cx, cz)) {
                if (TRACE) trace(pos.equals(reader.blockPosition()) ? 1 : touches(body, x, y, z) ? 2 : 3, reader, level, x, y, z, body);
                return true;
            }
        }
        for (ServerPlayer player : level.players()) {
            if (player == reader && checkedReaderColumn) continue;
            AABB body = player.getBoundingBox();
            // Outside a matching player scope, keep the original body/eye-only rule.
            if (!touches(body, x, y, z)) continue;
            if (missingWorldColumn(player, level, x >> 4, z >> 4)) {
                if (TRACE) trace(pos.equals(player.blockPosition()) ? 1 : 2, player, level, x, y, z, body);
                return true;
            }
        }
        if (TRACE && missedSamples < 4 && reader != null && reader.level() == level && reader.getVehicle() != null
                && ChunkDemand.tracingBrakeReads(level) && Math.abs((long) (reader.getBlockX() >> 4) - (x >> 4)) <= 1
                && Math.abs((long) (reader.getBlockZ() >> 4) - (z >> 4)) <= 1 && level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) {
            missedSamples++;
            RadarAddonMod.LOGGER.info("[RiderWorldHeight] passed outside cell={} body={} ownColumn={} player={} tick={} caller={}",
                    pos, reader.getBoundingBox(), checkedReaderColumn, reader.getId(), level.getGameTime(), caller());
        }
        return false;
    }

    private static boolean touches(AABB b, int x, int y, int z) {
        return x + 1.0 >= b.minX && x <= b.maxX && y + 1.0 >= b.minY && y <= b.maxY && z + 1.0 >= b.minZ && z <= b.maxZ;
    }

    private static String caller() {
        return StackWalker.getInstance().walk(frames -> frames.filter(f -> !f.getClassName().equals(RiderWorldHeight.class.getName()))
                .limit(5).map(f -> f.getClassName() + "." + f.getMethodName()).collect(java.util.stream.Collectors.joining(" <- ")));
    }

    public static void trace(int i, ServerPlayer player, ServerLevel level, int x, int y, int z, AABB box) {
        long total = ++hits[i], tick = level.getGameTime();
        int interval = ChunkDemand.tracingBrakeReads(level) ? 5 : 40;
        if (lines[i] >= 96 || (total > 3 && tick - reportedTick[i] < interval)) return;
        lines[i]++;
        reportedTick[i] = tick;
        String caller = i == 0 ? "BlockCollisions" : caller();
        RadarAddonMod.LOGGER.info("[RiderWorldHeight] {} skipped={} tick={} nano={} dimension={} build=[{},{})"
                        + " player={} feet={} seat={} eyeY={} query=({},{},{}) box={} column=({},{}) caller={}",
                i == 0 ? "collision" : i == 1 ? "stateAtFeet" : i == 2 ? "stateAtBody" : "stateInRiderColumn",
                total, tick, System.nanoTime(), level.dimension().location(),
                level.getMinBuildHeight(), level.getMaxBuildHeight(), player.getId(), player.position(),
                player.getVehicle().blockPosition(), player.getEyeY(), x, y, z, box, x >> 4, z >> 4, caller);
    }

    static void finish() {
        if (!TRACE) return;
        RadarAddonMod.LOGGER.info("[RiderWorldHeight] totals collision={} stateAtFeet={} stateAtBody={} stateInRiderColumn={}",
                hits[0], hits[1], hits[2], hits[3]);
        missedSamples = 0;
        java.util.Arrays.fill(hits, 0);
        java.util.Arrays.fill(lines, 0);
        java.util.Arrays.fill(reportedTick, 0);
    }
}
