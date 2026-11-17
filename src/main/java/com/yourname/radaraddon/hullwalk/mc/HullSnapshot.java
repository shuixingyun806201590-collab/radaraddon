package com.yourname.radaraddon.hullwalk.mc;

import com.yourname.radaraddon.crew.CrewSeatBlock;
import com.yourname.radaraddon.hullwalk.ShipCells;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * Shared hull walking (PA-1 card 3.1 / K5 / K6; CREW-P1b card 3.15, R4 / R9 / R14): one snapshot of a hull's blocks as
 * {@link ShipCells}, read from LOADED shipyard blocks only (an unloaded chunk or more than {@link #MAX_CELLS} cells: null).
 * Cells are relative to {@link #origin} (the min corner of the ship's shipyard box). Codes: vanilla ({@code minecraft:}) doors /
 * trapdoors that open by hand 'D' / 'T'; iron ones and every other mod's door (Create sliding doors extend DoorBlock) '#'; ladder
 * 'L'; crew / troop seat 'S'; full collision '#'; partial collision 'H'; no collision '.'. A crew snapshot ({@link #crew}, CREW-P1c
 * item 1) also codes vanilla iron doors / trapdoors 'D' / 'T' ({@link com.yourname.radaraddon.hullwalk.HullDoorKind}). Top-level.
 */
public final class HullSnapshot {
    public final ShipCells cells;
    public final BlockPos origin;
    public final long shipId;
    /** Read for vehicle crew: vanilla iron doors / hatches open too (CREW-P1c). */
    public final boolean crew;

    private HullSnapshot(ShipCells cells, BlockPos origin, long shipId, boolean crew) {
        this.cells = cells;
        this.origin = origin;
        this.shipId = shipId;
        this.crew = crew;
    }

    /** Blocks above this volume are not read (K6 budget; player ships have no size cap). */
    public static final int MAX_CELLS = 400_000;

    /** Snapshot for paratroopers / anybody (wooden doors only). */
    @Nullable
    public static HullSnapshot take(ServerLevel level, Object ship) {
        return take(level, ship, false);
    }

    /** {@code crew}: vehicle crew, whose iron doors / hatches open too. */
    @Nullable
    public static HullSnapshot take(ServerLevel level, Object ship, boolean crew) {
        AABB box = VsPhysics.localBounds(ship);
        if (box == null) return null;
        int x0 = (int) Math.floor(box.minX), y0 = (int) Math.floor(box.minY), z0 = (int) Math.floor(box.minZ);
        // max read inclusive: callers differ on whether the facade box max is inclusive; one extra layer of air is harmless
        int x1 = (int) Math.floor(box.maxX), y1 = (int) Math.floor(box.maxY), z1 = (int) Math.floor(box.maxZ);
        long volume = (long) (x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1);
        if (volume <= 0 || volume > MAX_CELLS) return null;
        BlockPos origin = new BlockPos(x0, y0, z0);
        ShipCells cells = new ShipCells();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = x0; x <= x1; x++)
            for (int z = z0; z <= z1; z++) {
                p.set(x, y0, z);
                if (!level.isLoaded(p)) return null;
                for (int y = y0; y <= y1; y++) {
                    p.set(x, y, z);
                    char c = code(level, p, level.getBlockState(p), crew);
                    if (c != ShipCells.AIR) cells.put(x - x0, y - y0, z - z0, c);
                }
            }
        return new HullSnapshot(cells, origin, VsPhysics.shipId(ship), crew);
    }

    static char code(ServerLevel level, BlockPos p, BlockState s, boolean crew) {
        if (s.isAir()) return ShipCells.AIR;
        Block b = s.getBlock();
        if (b instanceof DoorBlock || b instanceof TrapDoorBlock) return HullDoorOps.opens(s, crew) ? (b instanceof DoorBlock ? ShipCells.DOOR : ShipCells.TRAPDOOR) : ShipCells.SOLID;
        if (b instanceof LadderBlock) return ShipCells.LADDER;
        if (b instanceof CrewSeatBlock) return ShipCells.SEAT;
        VoxelShape shape = s.getCollisionShape(level, p);
        if (shape.isEmpty()) return ShipCells.OPEN;
        return Block.isShapeFullBlock(shape) ? ShipCells.SOLID : ShipCells.HALF;
    }

    /** Shipyard block position of a ship-local cell. */
    public BlockPos yard(int x, int y, int z) {
        return origin.offset(x, y, z);
    }

    /** Shipyard point (feet, cell centre) of a ship-local cell. */
    public net.minecraft.world.phys.Vec3 yardFeet(double x, double y, double z) {
        return new net.minecraft.world.phys.Vec3(origin.getX() + x + 0.5, origin.getY() + y, origin.getZ() + z + 0.5);
    }

    /** Re-read one cell (K6: before entering it). */
    public char reread(ServerLevel level, int x, int y, int z) {
        BlockPos p = yard(x, y, z);
        if (!level.isLoaded(p)) return ShipCells.SOLID;
        char c = code(level, p, level.getBlockState(p), crew);
        cells.put(x, y, z, c);
        return c;
    }
}
