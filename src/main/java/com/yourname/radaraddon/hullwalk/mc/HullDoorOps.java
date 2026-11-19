package com.yourname.radaraddon.hullwalk.mc;

import com.yourname.radaraddon.hullwalk.HullDoorKind;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.gameevent.GameEvent;

/**
 * Shared hull walking (PA-1 card 3.2-3; CREW-P1b card 3.15, R14; TK-019 fact 5; CREW-P1c item 1): open / close a hull's door or
 * hatch at its SHIPYARD position, as a hand would (vanilla's open-door goal does nothing for doors on a ship). The rule is
 * {@link HullDoorKind}: vanilla ({@code minecraft:}) wooden doors / trapdoors for everybody, vanilla iron ones for vehicle crew
 * only ({@code crew}), other mods' doors never. The no-flag methods are the old ones (wooden only). Server main thread. Top-level.
 */
public final class HullDoorOps {
    private HullDoorOps() {}

    /** A door / trapdoor a player opens by hand, from vanilla (1.20.1 TrapDoorBlock has no public block-set type: wooden tag). */
    public static boolean handOpenable(BlockState s) {
        return opens(s, false);
    }

    /** A door / trapdoor this walker opens ({@code crew}: vanilla iron ones too). */
    public static boolean opens(BlockState s, boolean crew) {
        Block b = s.getBlock();
        boolean door = b instanceof DoorBlock;
        if (!door && !(b instanceof TrapDoorBlock)) return false;
        boolean vanilla = "minecraft".equals(BuiltInRegistries.BLOCK.getKey(b).getNamespace());
        boolean wooden = door ? ((DoorBlock) b).type().canOpenByHand() : s.is(BlockTags.WOODEN_TRAPDOORS);
        return HullDoorKind.opens(vanilla, wooden, iron(b), crew);
    }

    static boolean iron(Block b) {
        return b == Blocks.IRON_DOOR || b == Blocks.IRON_TRAPDOOR;
    }

    /** Open / closed, or null when there is no hand door here. */
    public static Boolean isOpen(ServerLevel level, BlockPos p) {
        return isOpen(level, p, false);
    }

    /** Open / closed, or null when there is no door / hatch here this walker opens. */
    public static Boolean isOpen(ServerLevel level, BlockPos p, boolean crew) {
        if (!level.isLoaded(p)) return null;
        BlockState s = level.getBlockState(p);
        if (!opens(s, crew)) return null;
        return s.getValue(BlockStateProperties.OPEN);
    }

    /** Set a hand door / hatch open or closed; true if it is in that state afterwards (false: not a hand door, unloaded). */
    public static boolean set(ServerLevel level, BlockPos p, boolean open) {
        return set(level, p, open, false);
    }

    /** Same for any door / hatch this walker opens; iron ones sound like iron (a door plays its own block-set sound). */
    public static boolean set(ServerLevel level, BlockPos p, boolean open, boolean crew) {
        if (!level.isLoaded(p)) return false;
        BlockState s = level.getBlockState(p);
        if (!opens(s, crew)) return false;
        if (s.getValue(BlockStateProperties.OPEN) == open) return true;
        if (s.getBlock() instanceof DoorBlock d) {
            d.setOpen(null, level, s, p, open);
        } else {
            level.setBlock(p, s.setValue(BlockStateProperties.OPEN, open), 2);
            boolean iron = iron(s.getBlock());
            level.playSound(null, p, iron ? (open ? SoundEvents.IRON_TRAPDOOR_OPEN : SoundEvents.IRON_TRAPDOOR_CLOSE)
                    : (open ? SoundEvents.WOODEN_TRAPDOOR_OPEN : SoundEvents.WOODEN_TRAPDOOR_CLOSE), SoundSource.BLOCKS, 1f, 1f);
            level.gameEvent(null, open ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE, p);
        }
        return level.getBlockState(p).getValue(BlockStateProperties.OPEN) == open;
    }
}
