package com.yourname.radaraddon.compat.create;

import com.simibubi.create.content.contraptions.BlockMovementChecks;
import com.yourname.radaraddon.bread.block.AGMmissilemixedRACKBlock;
import com.yourname.radaraddon.bread.block.CountermeasurelauncherBlock;
import com.yourname.radaraddon.bread.block.FarRocketPylonBlock;
import com.yourname.radaraddon.bread.block.FlamelauncherbarrelBlock;
import com.yourname.radaraddon.bread.block.LittleBombRackBlock;
import com.yourname.radaraddon.bread.block.MixedbombrackBlock;
import com.yourname.radaraddon.bread.block.Mixedglidebomb1Block;
import com.yourname.radaraddon.bread.block.Mixedglidebomb2Block;
import com.yourname.radaraddon.bread.block.Mixedglidebomb3Block;
import com.yourname.radaraddon.bread.block.Mixedjdamrack1Block;
import com.yourname.radaraddon.bread.block.Mixedjdamrack2Block;
import com.yourname.radaraddon.bread.block.Mixedjdamrack3Block;
import com.yourname.radaraddon.bread.block.Mixedmediumbombrack1Block;
import com.yourname.radaraddon.bread.block.Mixedmediumbombrack2Block;
import com.yourname.radaraddon.bread.block.Mixedmediumbombrack3Block;
import com.yourname.radaraddon.bread.block.MixedrackBlock;
import com.yourname.radaraddon.bread.block.Mixedracklasermissile1Block;
import com.yourname.radaraddon.bread.block.Mixedracklasermissile2Block;
import com.yourname.radaraddon.bread.block.Mixedracklasermissile3Block;
import com.yourname.radaraddon.bread.block.Mixedracklasermissile4Block;
import com.yourname.radaraddon.bread.block.RackBlock;
import com.yourname.radaraddon.bread.block.SeatblockBlock;
import com.yourname.radaraddon.bread.deco.BreadDecoBlock;
import com.yourname.radaraddon.bread.deco.BreadDecoFaceBlock;
import com.yourname.radaraddon.fleet.FleetLauncherBlock;
import com.yourname.radaraddon.fleet.FleetPartBlock;
import com.yourname.radaraddon.fleet.FleetPartBlockEntity;
import com.yourname.radaraddon.crane.TelescopicBoomBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * How this mod's blocks ride Create contraptions (user 10-23: "部分结构用强力胶粘成结构有时候会失效或者失败").
 * Create 0.5.1 never moves a block whose collision shape is empty (BlockMovementChecks.isMovementNecessaryFallback),
 * even when it is glued, and its glue selection rejects such faces; every rack, pylon, seat, countermeasure launcher and
 * ghost decoration here is noCollission(), and launcher collision cells can be empty too. They are declared necessary,
 * the official way (the create:movable_empty_collider tag does the same for data-only mods). Launcher collision cells
 * and their root are declared attached to each other, as Create does for its tanks and vaults, so a launcher moves
 * whole whether or not the glue box covers every cell; so are a telescopic boom's sections in a row (BOOM-LEN).
 * Top-level class, no inner types.
 */
public final class RadarCreateMovement {
    private static boolean checks;

    private RadarCreateMovement() {}

    public static void boot() {
        if (checks) return;
        checks = true;
        BlockMovementChecks.registerMovementNecessaryCheck((state, world, pos) ->
                emptyColliderPart(state.getBlock()) ? BlockMovementChecks.CheckResult.SUCCESS : BlockMovementChecks.CheckResult.PASS);
        // BOOM-LEN (user 11-12 "接不到 4 节以上"): a telescopic boom's sections in a row move together, glued or not
        BlockMovementChecks.registerAttachedCheck((state, world, pos, direction) ->
                boomChain(state, world, pos, direction) ? BlockMovementChecks.CheckResult.SUCCESS : BlockMovementChecks.CheckResult.PASS);
        BlockMovementChecks.registerAttachedCheck((state, world, pos, direction) -> {
            if (!fleet(state)) return BlockMovementChecks.CheckResult.PASS;
            BlockPos other = pos.relative(direction);
            BlockState next = world.getBlockState(other);
            if (!fleet(next)) return BlockMovementChecks.CheckResult.PASS;
            BlockPos a = root(world, pos, state), b = root(world, other, next);
            return a != null && a.equals(b) ? BlockMovementChecks.CheckResult.SUCCESS : BlockMovementChecks.CheckResult.PASS;
        });
    }

    /** Real parts of a build that have no collision (racks hang under wings; seats and ghost decorations are walk-through). */
    public static boolean emptyColliderPart(Block b) {
        return b instanceof FleetPartBlock
                || b instanceof RackBlock || b instanceof MixedrackBlock || b instanceof MixedbombrackBlock
                || b instanceof Mixedmediumbombrack1Block || b instanceof Mixedmediumbombrack2Block || b instanceof Mixedmediumbombrack3Block
                || b instanceof Mixedjdamrack1Block || b instanceof Mixedjdamrack2Block || b instanceof Mixedjdamrack3Block
                || b instanceof Mixedracklasermissile1Block || b instanceof Mixedracklasermissile2Block
                || b instanceof Mixedracklasermissile3Block || b instanceof Mixedracklasermissile4Block
                || b instanceof Mixedglidebomb1Block || b instanceof Mixedglidebomb2Block || b instanceof Mixedglidebomb3Block
                || b instanceof AGMmissilemixedRACKBlock || b instanceof LittleBombRackBlock || b instanceof FarRocketPylonBlock
                || b instanceof CountermeasurelauncherBlock || b instanceof FlamelauncherbarrelBlock || b instanceof SeatblockBlock
                || b instanceof BreadDecoBlock || b instanceof BreadDecoFaceBlock;
    }

    /**
     * BOOM-LEN: a telescopic boom section is attached to the next same-facing section along its own axis (either way), as
     * Create attaches its tanks and vaults: the whole boom goes with the crane whether or not the glue box covers every
     * section - sections added after the crane was glued (the old tip then a plain section, the new ones left behind)
     * stopped the boom where the glue ended. Nothing past the boom's ends (the tip's front is the next level / part).
     */
    public static boolean boomChain(BlockState state, Level world, BlockPos pos, Direction direction) {
        if (!TelescopicBoomBlock.isBoom(state)) return false;
        Direction f = TelescopicBoomBlock.facingOf(state);
        if (f == null || direction.getAxis() != f.getAxis()) return false;
        BlockState next = world.getBlockState(pos.relative(direction));
        return TelescopicBoomBlock.isBoom(next) && TelescopicBoomBlock.facingOf(next) == f;
    }

    private static boolean fleet(BlockState s) {
        return s.getBlock() instanceof FleetLauncherBlock || s.getBlock() instanceof FleetPartBlock;
    }

    /** Launcher root of a launcher block or one of its collision cells; null if unknown. */
    private static BlockPos root(Level world, BlockPos pos, BlockState s) {
        if (s.getBlock() instanceof FleetLauncherBlock) return pos;
        return world.getBlockEntity(pos) instanceof FleetPartBlockEntity part ? part.root() : null;
    }
}
