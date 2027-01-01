package com.yourname.radaraddon.cannon.giant;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * ROT-2b: a block placed by a player on or next to a gun part (our blocks, a CBCMS barrel, a shaft behind a power input)
 * queues a scan; the queue runs at the end of the server tick, so forming never runs inside someone else's placement
 * handling. Top-level class (Forge event bus).
 */
public final class GiantEvents {
    private static final List<GiantPlaceJob> QUEUE = new ArrayList<>();

    private GiantEvents() {}

    @SubscribeEvent
    public static void placed(BlockEvent.EntityPlaceEvent e) {
        if (!(e.getLevel() instanceof ServerLevel level)) return;
        BlockPos p = e.getPos();
        if (!near(level, p, e.getPlacedBlock())) return;
        UUID who = e.getEntity() instanceof Player pl ? pl.getUUID() : null;
        if (QUEUE.size() < 256) QUEUE.add(new GiantPlaceJob(level.dimension(), p.immutable(), who));
    }

    /** Older ships may still have every part but have lost their assembled state during relocation. */
    static void recoverOnPower(ServerLevel level, BlockPos pos) {
        if (GiantForming.busy || QUEUE.size() >= 256 || !com.yourname.radaraddon.vs2.VsPhysics.isShipyardBlock(level, pos)) return;
        for (Direction d : Direction.values()) {
            if (com.yourname.radaraddon.world.LoadedBlocks.signal(level, pos.relative(d), d) > 0) {
                QUEUE.add(new GiantPlaceJob(level.dimension(), pos.immutable(), null));
                return;
            }
        }
    }

    static boolean near(Level level, BlockPos p, BlockState placed) {
        if (GiantScan.kindOf(placed) != null) return true;                  // our parts, CBCMS barrels, ammo boxes
        for (Direction d : Direction.values()) {                            // e.g. a shaft placed behind a power input
            BlockState n = level.getBlockState(p.relative(d));
            if (GiantScan.kindOf(n) != null || n.getBlock() instanceof GiantBarrelSlotBlock) return true;
        }
        return false;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || QUEUE.isEmpty()) return;
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        List<GiantPlaceJob> jobs = new ArrayList<>(QUEUE);
        QUEUE.clear();
        if (server == null) return;
        for (GiantPlaceJob j : jobs) {
            ResourceKey<Level> dim = j.dimension();
            ServerLevel level = server.getLevel(dim);
            if (level == null || !level.isLoaded(j.pos())) continue;
            Player player = j.player() == null ? null : level.getPlayerByUUID(j.player());
            GiantForming.tryForm(level, j.pos(), player);
        }
    }
}
