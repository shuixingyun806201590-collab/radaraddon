package com.yourname.radaraddon.destruction;

import com.yourname.radaraddon.campaign.TerrainRestoreSites;
import com.yourname.radaraddon.radionet.MiluStrikeOps;
import com.yourname.radaraddon.strike.StrikeZoneOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.FlightWorkPressure;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.FillBucketEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Natural overworld terrain broken by our weapons only. World reads and writes stay on the server thread. */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class TerrainRestoration {
    private static final int LIMIT = 48;
    private TerrainRestoration() {}

    private static boolean live(ServerLevel l) {
        return VsPhysics.isLiveLevel(l) && l.dimension() == Level.OVERWORLD && l.getServer().isSameThread();
    }

    private static boolean reservedColumn(ServerLevel l, TerrainRestoreData data, int x, int z) {
        if (TerrainRestoreSites.reservedColumn(l, x, z)
                || com.yourname.radaraddon.logistics.TerrainRestoreSites.reserved(l, x, z)
                || StrikeZoneOps.protectsBlocks(l, x + .5, z + .5)) return true;
        // CampaignTerrain checks online players. Retain the same exclusion when their beds go offline.
        for (var p : data.beds.values()) {
            double dx = p.getX() - x, dz = p.getZ() - z;
            if (dx * dx + dz * dz < 2000.0 * 2000.0) return true;
        }
        return false;
    }

    private static boolean excluded(ServerLevel l, TerrainRestoreData data, BlockPos p, BlockState before, boolean capture) {
        int x = p.getX(), z = p.getZ();
        if (capture) {
            // Multiple vertical cells in a crater share expensive shaft/zone tests for one tick only.
            long tick = l.getGameTime();
            if (data.columnTick != tick || data.columns.size() >= 4096) {
                data.columns.clear();
                data.columnTick = tick;
            }
            long key = ChunkPos.asLong(x, z);
            byte decision = data.columns.get(key);
            if (decision == 0) {
                decision = (byte)(reservedColumn(l, data, x, z) ? 1 : -1);
                data.columns.put(key, decision);
            }
            if (decision > 0) return true;
        } else if (reservedColumn(l, data, x, z)) return true;
        return !MiluStrikeOps.mayBreakAt(l, x + .5, p.getY() + .5, z + .5)
                || TerrainRestoreSites.reservedCell(l, p, before);
    }

    private static boolean remember(ServerLevel l, TerrainRestoreData data, BlockPos p, BlockState before, int phase) {
        if (data.locked() || excluded(l, data, p, before, true)) return false;
        long now = System.currentTimeMillis();
        long chunk = TerrainRestoreData.chunk(p);
        if (!data.queue.record(chunk, p.asLong(), p.getY(), Block.getId(before), phase, now)) {
            if (!data.queue.contains(chunk, p.asLong()) && now >= data.warnAfter) {
                data.warnAfter = now + 60_000;
                com.yourname.radaraddon.RadarAddonMod.LOGGER.warn(
                        "Wild terrain repair queue capacity reached at {}, {} outstanding cells. Skipping new snapshots.",
                        p, data.queue.size());
            }
            return false;
        }
        data.setDirty();
        return true;
    }

    /** A successful reservation owns this specific break's loot. Failed writes roll the reservation back. */
    static void breakGround(ServerLevel l, BlockPos p, BlockState state, boolean drop) {
        int phase = TerrainRestoreRules.phase(state);
        if (phase == TerrainRestoreRules.IGNORE || !live(l)) {
            DestructionBreaker.breakBlock(l, p, drop);
            return;
        }
        var data = TerrainRestoreData.get(l);
        boolean journaled = remember(l, data, p, state, phase);
        boolean broken = false;
        try {
            broken = DestructionBreaker.breakBlock(l, p, drop && !journaled);
        } finally {
            if (journaled && !broken) data.cancel(p);
        }
    }

    /** A non-colliding meadow plant can be lost only to the final support update. Handle that one
     * dependent cell without suppressing drops for any other neighbours. */
    static void lostSupport(ServerLevel l, BlockPos p) {
        if (!live(l) || l.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null) return;
        var data = TerrainRestoreData.get(l);
        if (!data.queue.contains(TerrainRestoreData.chunk(p), p.asLong())) return;
        var above = p.above();
        var plant = l.getBlockState(above);
        if (TerrainRestoreRules.phase(plant) != TerrainRestoreRules.PLANT
                || plant.canSurvive(l, above) || !remember(l, data, above, plant, TerrainRestoreRules.PLANT)) return;
        boolean removed = false;
        try {
            removed = l.setBlock(above, plant.getFluidState().createLegacyBlock(),
                    DestructionBreaker.BREAK_FLAGS | Block.UPDATE_SUPPRESS_DROPS);
        } finally {
            if (!removed) data.cancel(above);
        }
    }

    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel l) || !live(l)) return;
        var data = TerrainRestoreData.get(l);
        int count = data.queue.size();
        if (!data.queue.pending()) return;
        int tier = FlightWorkPressure.level();
        int budget = tier >= 2 ? 4 : tier == 1 ? 16 : LIMIT;
        long deadline = System.nanoTime() + (tier >= 2 ? 150_000L : tier == 1 ? 300_000L : 750_000L);
        data.queue.tick(System.currentTimeMillis(), budget, deadline, chunk -> ready(l, chunk),
                cell -> restore(l, data, cell));
        if (data.queue.size() != count) data.setDirty();
    }

    private static boolean ready(ServerLevel l, long chunk) {
        int x = ChunkPos.getX(chunk), z = ChunkPos.getZ(chunk);
        var source = l.getChunkSource();
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
            if (source.getChunkNow(x + dx, z + dz) == null) return false;
        return true;
    }

    private static boolean restore(ServerLevel l, TerrainRestoreData data, TerrainRestoreCell cell) {
        var p = BlockPos.of(cell.position());
        var want = Block.stateById(cell.state());
        if (l.isOutsideBuildHeight(p) || !l.getWorldBorder().isWithinBounds(p)
                || !TerrainRestoreRules.replaceable(l.getBlockState(p), want)
                || excluded(l, data, p, want, false)) return true;
        if (TerrainRestoreRules.loose(want) && FallingBlock.isFree(l.getBlockState(p.below()))
                || !want.canSurvive(l, p)) {
            // A support lost in a later blast has its own deadline. Never force a floating block.
            return !data.queue.contains(TerrainRestoreData.chunk(p), p.below().asLong());
        }
        if (!l.isUnobstructed(want, p, CollisionContext.empty())) return false;
        // Level.setBlock creates an empty, correctly typed BE. Never replay inventory or loot NBT.
        // Even a shape cascade from a chunk edge must stay within the checked 3x3 area.
        if (l.setBlock(p, want, Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS, 8)) {
            var fluid = want.getFluidState();
            if (!fluid.isEmpty()) l.scheduleTick(p, fluid.getType(), fluid.getType().getTickDelay(l));
        }
        return true;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void placed(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel l) || !live(l)) return;
        var data = TerrainRestoreData.get(l);
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multiple) {
            for (var old : multiple.getReplacedBlockSnapshots()) data.cancel(old.getPos());
        } else data.cancel(event.getPos());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void dug(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel l && live(l)) TerrainRestoreData.get(l).cancel(event.getPos());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void bucket(FillBucketEvent event) {
        if (event.getLevel() instanceof ServerLevel l && live(l) && event.getTarget() instanceof BlockHitResult hit) {
            var data = TerrainRestoreData.get(l);
            data.cancel(hit.getBlockPos());
            data.cancel(hit.getBlockPos().relative(hit.getDirection()));
        }
    }

    private static void rememberBase(ServerPlayer player) {
        var l = player.server.overworld();
        if (!live(l)) return;
        var data = TerrainRestoreData.get(l);
        if (data.locked()) return;
        var bed = player.getRespawnDimension() == Level.OVERWORLD ? player.getRespawnPosition() : null;
        var old = bed == null ? data.beds.remove(player.getUUID()) : data.beds.put(player.getUUID(), bed.immutable());
        if (!java.util.Objects.equals(old, bed)) data.setDirty();
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) rememberBase(player);
    }

    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var l = player.server.overworld();
        if (!live(l)) return;
        var data = TerrainRestoreData.get(l);
        if (data.beds.remove(player.getUUID()) != null) data.setDirty();
    }

    @SubscribeEvent public static void stopping(ServerStoppingEvent event) {
        for (var player : event.getServer().getPlayerList().getPlayers()) rememberBase(player);
    }
}
