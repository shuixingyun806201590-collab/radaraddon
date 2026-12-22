package com.yourname.radaraddon.world;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.util.FakePlayer;

/** Passenger-only world reads. The existing carried gate may linger through a brief terrain wait. */
public final class FlightPassengerRead {
    private FlightPassengerRead() {}

    /** A small world-body sweep; never an arbitrary collision search or shipyard query. */
    public static boolean bodyQuery(ServerPlayer player, AABB query) {
        if (player instanceof FakePlayer || !RiderWorldHeight.isFlightSeat(player.getVehicle())) return false;
        AABB body = player.getBoundingBox();
        return finite(query) && finite(body)
                && query.minX >= body.minX - 1 && query.maxX <= body.maxX + 1
                && query.minY >= body.minY - 1 && query.maxY <= body.maxY + 1
                && query.minZ >= body.minZ - 1 && query.maxZ <= body.maxZ + 1;
    }

    /** A seated player's move can sweep well beyond the one-block support probe.
     * Require a sweep anchored on the current body, never a detached search. */
    public static boolean seatedSweep(ServerPlayer player, AABB query) {
        return !(player instanceof FakePlayer) && RiderWorldHeight.isFlightSeat(player.getVehicle())
                && FlightSweepBounds.includes(player.getBoundingBox(), query);
    }

    private static boolean finite(AABB box) {
        return Double.isFinite(box.minX) && Double.isFinite(box.minY) && Double.isFinite(box.minZ)
                && Double.isFinite(box.maxX) && Double.isFinite(box.maxY) && Double.isFinite(box.maxZ);
    }

    public static boolean missingBodyColumn(ServerPlayer player, ServerLevel level, AABB query, int cx, int cz) {
        return bodyQuery(player, query) && missing(player, level, cx, cz);
    }

    /** The two positions used by Entity.isInRain: feet, then the top of its body. */
    public static boolean missingRainCell(ServerPlayer player, ServerLevel level, BlockPos pos) {
        return !(player instanceof FakePlayer)
                && pos.getX() == player.getBlockX() && pos.getZ() == player.getBlockZ()
                && (pos.getY() == player.getBlockY() || pos.getY() == Mth.floor(player.getBoundingBox().maxY))
                && missing(player, level, pos.getX() >> 4, pos.getZ() >> 4);
    }

    /** Entity.isInBubbleColumn reads only the passenger's current block position. */
    public static boolean missingFeetCell(ServerPlayer player, ServerLevel level, BlockPos pos) {
        return !(player instanceof FakePlayer)
                && pos.getX() == player.getBlockX() && pos.getY() == player.getBlockY()
                && pos.getZ() == player.getBlockZ()
                && missing(player, level, pos.getX() >> 4, pos.getZ() >> 4);
    }

    /** The no-support getOnPos(0.500001F) cell used for LivingEntity.travel friction. */
    public static boolean missingTravelFloor(ServerPlayer player, ServerLevel level, BlockPos pos) {
        return !(player instanceof FakePlayer)
                && pos.getX() == player.getBlockX() && pos.getZ() == player.getBlockZ()
                && pos.getY() == Mth.floor(player.getY() - (double) 0.500001F)
                && missing(player, level, pos.getX() >> 4, pos.getZ() >> 4);
    }

    public static boolean missingMoveFloor(ServerPlayer player, ServerLevel level, BlockPos pos) {
        return !(player instanceof FakePlayer)
                && pos.getX() == player.getBlockX() && pos.getZ() == player.getBlockZ()
                && pos.getY() == Mth.floor(player.getY() - (double) 0.2F)
                && missing(player, level, pos.getX() >> 4, pos.getZ() >> 4);
    }

    /** Only getOnPos's already selected support, within a passenger's immediate feet neighbourhood. */
    public static boolean missingSupportCell(ServerPlayer player, ServerLevel level, BlockPos pos) {
        long dx = (long) pos.getX() - player.getBlockX(), dz = (long) pos.getZ() - player.getBlockZ();
        long dy = (long) pos.getY() - player.getBlockY();
        return !(player instanceof FakePlayer) && dx >= -1 && dx <= 1 && dz >= -1 && dz <= 1
                && dy >= -2 && dy <= 0 && missing(player, level, pos.getX() >> 4, pos.getZ() >> 4);
    }

    private static boolean missing(ServerPlayer player, ServerLevel level, int cx, int cz) {
        // Validate the real world, server thread, current seat and ready-column boundary
        // before consulting the main-thread movement history. No global chunk gate changes.
        return RiderWorldHeight.missingWorldColumn(player, level, cx, cz)
                && (RiderChunkGate.movingSeat(player, player.getVehicle()) || RiderChunkGate.fast(player));
    }

    /** Match checkInsideBlocks' original body corners; at most four world columns, never an arbitrary area query. */
    public static boolean missingInsideArea(ServerPlayer player, ServerLevel level, BlockPos from, BlockPos to) {
        AABB body = player.getBoundingBox();
        if (!bodyQuery(player, body)
                || from.getX() != Mth.floor(body.minX + 1.0E-7D)
                || from.getY() != Mth.floor(body.minY + 1.0E-7D)
                || from.getZ() != Mth.floor(body.minZ + 1.0E-7D)
                || to.getX() != Mth.floor(body.maxX - 1.0E-7D)
                || to.getY() != Mth.floor(body.maxY - 1.0E-7D)
                || to.getZ() != Mth.floor(body.maxZ - 1.0E-7D)) return false;
        int minX = from.getX() >> 4, maxX = to.getX() >> 4, minZ = from.getZ() >> 4, maxZ = to.getZ() >> 4;
        if (from.getY() > to.getY() || minX > maxX || minZ > maxZ || maxX - minX > 1 || maxZ - minZ > 1) return false;
        for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++)
            if (missing(player, level, x, z)) return true;
        return false;
    }
}
