package com.yourname.radaraddon.hullwalk.mc;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.gameevent.GameEvent;

/**
 * Shared hull walking (PA-1 card 3.2-3; CREW-P1b card 3.15, R14; TK-019 fact 5): open / close a hull's door or hatch at its
 * SHIPYARD position, as a player's hand would (vanilla's open-door goal does nothing for doors on a ship). Only vanilla
 * ({@code minecraft:}) wooden doors / trapdoors count; iron ones and other mods' doors (Create sliding doors extend DoorBlock)
 * are walls. Server main thread. Top-level.
 */
public final class HullDoorOps {
    private HullDoorOps() {}

    /** A door / trapdoor a player opens by hand, from vanilla (1.20.1 TrapDoorBlock has no public block-set type: wooden tag). */
    public static boolean handOpenable(BlockState s) {
        Block b = s.getBlock();
        if (!(b instanceof DoorBlock) && !(b instanceof TrapDoorBlock)) return false;
        if (!"minecraft".equals(BuiltInRegistries.BLOCK.getKey(b).getNamespace())) return false;
        if (b instanceof DoorBlock d) return d.type().canOpenByHand();
        return s.is(BlockTags.WOODEN_TRAPDOORS);
    }

    /** Open / closed, or null when there is no hand door here. */
    public static Boolean isOpen(ServerLevel level, BlockPos p) {
        if (!level.isLoaded(p)) return null;
        BlockState s = level.getBlockState(p);
        if (!handOpenable(s)) return null;
        return s.getValue(BlockStateProperties.OPEN);
    }

    /** Set a hand door / hatch open or closed; true if it is in that state afterwards (false: not a hand door, unloaded). */
    public static boolean set(ServerLevel level, BlockPos p, boolean open) {
        if (!level.isLoaded(p)) return false;
        BlockState s = level.getBlockState(p);
        if (!handOpenable(s)) return false;
        if (s.getValue(BlockStateProperties.OPEN) == open) return true;
        if (s.getBlock() instanceof DoorBlock d) {
            d.setOpen(null, level, s, p, open);
        } else {
            level.setBlock(p, s.setValue(BlockStateProperties.OPEN, open), 2);
            level.playSound(null, p, open ? SoundEvents.WOODEN_TRAPDOOR_OPEN : SoundEvents.WOODEN_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 1f, 1f);
            level.gameEvent(null, open ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE, p);
        }
        return level.getBlockState(p).getValue(BlockStateProperties.OPEN) == open;
    }
}
