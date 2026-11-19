package com.yourname.radaraddon.crew.backend;

import com.yourname.radaraddon.turret.TurretRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * CREW-L1 v4 (user 11-18: "必须加在上面 … 得加到组成炮塔结构的方块的上面一层"): the autoloader's item. It centres the carousel on the
 * turret's column near the spot pointed at ({@link CrewAutoloaderRules#centreFor}): the turret trunnion standing in the
 * carousel's layer or up to three above it (the user's turret: the trunnion on the floor's middle; with a stand block under it
 * the gun clears the cassettes), else a turret ring below; the column goes into the hollow centre. The placement then happens
 * at the controller cell ({@link CrewAutoloaderBlock#getStateForPlacement} checks the ring cells). Hints (action bar, placing
 * still allowed): no turret near ("needs to sit on a turret structure"; it stays idle), the gun too low over the cassettes, a
 * block over the ring cells in the layer above (the cassettes reach 0.6 into it), or a block right round the footprint (the
 * carousel is drawn 0.28 larger than it). Top-level.
 */
public final class CrewAutoloaderItem extends BlockItem {
    private final CrewAutoloaderBlock block;

    public CrewAutoloaderItem(CrewAutoloaderBlock block, Properties props) {
        super(block, props);
        this.block = block;
    }

    @Nullable
    @Override
    public BlockPlaceContext updatePlacementContext(BlockPlaceContext ctx) {
        Level level = ctx.getLevel();
        BlockPos p = ctx.getClickedPos();
        int size = block.size();
        int reach = size == CrewAutoloaderRules.LARGE ? 2 : 1;
        BlockPos trunnion = find(level, p, reach, 0, 3, true);
        BlockPos ring = trunnion == null ? find(level, p, reach, -6, -1, false) : null;
        BlockPos col = trunnion != null ? trunnion : ring;
        int[] c = CrewAutoloaderRules.centreFor(size, p.getX(), p.getZ(), col == null ? 0 : col.getX(), col == null ? 0 : col.getZ(), col != null);
        BlockPos ctrl = new BlockPos(c[0] + CrewAutoloaderRules.CTRL_DX, p.getY(), c[1] + CrewAutoloaderRules.CTRL_DZ);
        Player pl = ctx.getPlayer();
        if (!level.getBlockState(ctrl).canBeReplaced(ctx)) {
            if (pl != null && !level.isClientSide()) pl.displayClientMessage(Component.translatable(
                    size == CrewAutoloaderRules.LARGE ? "crew.radaraddon.autoloader_no_room_large" : "crew.radaraddon.autoloader_no_room"), true);
            return null;
        }
        if (pl != null && !level.isClientSide()) {
            String hint = null;
            if (col == null) hint = "crew.radaraddon.autoloader_no_turret";
            else if (trunnion != null && !CrewAutoloaderRules.gunClear(p.getY(), trunnion.getY() + 1)) hint = "crew.radaraddon.autoloader_low_gun";
            else if (!clearAbove(level, new BlockPos(c[0], p.getY(), c[1]), size)) hint = "crew.radaraddon.autoloader_low_roof";
            else if (!clearRound(level, new BlockPos(c[0], p.getY(), c[1]), size)) hint = "crew.radaraddon.autoloader_tight";
            com.yourname.radaraddon.crew.CrewSeats.log("autoloader item: centred on %d, %d (spot %s, turret column %s)%s", c[0], c[1], p.toShortString(),
                    col == null ? "none" : col.toShortString(), hint == null ? "" : ", hint " + hint);
            if (hint != null) pl.displayClientMessage(Component.translatable(hint), true);
        }
        return BlockPlaceContext.at(ctx, ctrl, ctx.getClickedFace());
    }

    /** The nearest turret trunnion ({@code trunnion}) or ring within {@code reach} columns and the layers dy0..dy1 from {@code p}. */
    @Nullable
    static BlockPos find(Level level, BlockPos p, int reach, int dy0, int dy1, boolean trunnion) {
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (int dy = dy0; dy <= dy1; dy++) for (int dx = -reach; dx <= reach; dx++) for (int dz = -reach; dz <= reach; dz++) {
            BlockPos q = p.offset(dx, dy, dz);
            if (!level.isLoaded(q)) continue;
            boolean is = trunnion ? level.getBlockState(q).is(TurretRegistry.TRUNNION.get()) : level.getBlockState(q).is(TurretRegistry.RING.get());
            if (!is) continue;
            double d = dx * dx + dz * dz + 0.01 * Math.abs(dy);
            if (d < bestD) {
                bestD = d;
                best = q.immutable();
            }
        }
        return best;
    }

    /**
     * The cells right round the footprint in its layer are free: the carousel is drawn a little larger than its footprint
     * (user 11-18 "模型可以稍微做大一点 3.5x3.5": 0.28 past it on every side), a block there would cut the cassettes' ends.
     */
    static boolean clearRound(Level level, BlockPos c, int size) {
        int lo = -1, hi = size - 2;
        for (int dx = lo - 1; dx <= hi + 1; dx++) for (int dz = lo - 1; dz <= hi + 1; dz++) {
            if (dx >= lo && dx <= hi && dz >= lo && dz <= hi) continue;
            BlockPos q = c.offset(dx, 0, dz);
            if (!level.getBlockState(q).getCollisionShape(level, q).isEmpty()) return false;
        }
        return true;
    }

    /** The layer above the ring cells is free (the cassettes reach {@link CrewAutoloaderRules#TOP} - 1 into it). */
    static boolean clearAbove(Level level, BlockPos c, int size) {
        for (int p = 0; p < CrewAutoloaderRules.parts(size); p++) {
            if (CrewAutoloaderRules.hollowPart(size, p)) continue;
            int[] o = CrewAutoloaderRules.partOffset(size, p);
            BlockPos q = c.offset(o[0], 1, o[1]);
            if (!level.getBlockState(q).getCollisionShape(level, q).isEmpty()) return false;
        }
        return true;
    }
}
