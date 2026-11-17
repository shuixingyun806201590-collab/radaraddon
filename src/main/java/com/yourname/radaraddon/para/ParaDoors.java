package com.yourname.radaraddon.para;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.gameevent.GameEvent;

/**
 * PA-1 (card 3.2-3; TK-019 fact 5): open a wooden door / trapdoor of a hull at its SHIPYARD position, as a player's hand would
 * (vanilla's open-door goal does nothing for doors on a ship). Iron ones are walls. Server main thread. Top-level.
 */
public final class ParaDoors {
    private ParaDoors() {}

    /** Opens by hand: the wooden-trapdoor tag (1.20.1 TrapDoorBlock has no public block-set type; mods tag theirs too). */
    public static boolean handTrapdoor(BlockState s) {
        return s.getBlock() instanceof TrapDoorBlock && s.is(net.minecraft.tags.BlockTags.WOODEN_TRAPDOORS);
    }

    /** Open the door / trapdoor at {@code p} if it opens by hand and is closed; true if it is open afterwards. */
    public static boolean open(ServerLevel level, BlockPos p) {
        if (!level.isLoaded(p)) return false;
        BlockState s = level.getBlockState(p);
        if (s.getBlock() instanceof DoorBlock d) {
            if (!d.type().canOpenByHand()) return false;
            if (!s.getValue(DoorBlock.OPEN)) d.setOpen(null, level, s, p, true);
            return level.getBlockState(p).getValue(DoorBlock.OPEN);
        }
        if (s.getBlock() instanceof TrapDoorBlock) {
            if (!handTrapdoor(s)) return false;
            if (!s.getValue(BlockStateProperties.OPEN)) {
                level.setBlock(p, s.setValue(BlockStateProperties.OPEN, true), 2);
                level.playSound(null, p, net.minecraft.sounds.SoundEvents.WOODEN_TRAPDOOR_OPEN, net.minecraft.sounds.SoundSource.BLOCKS, 1f, 1f);
                level.gameEvent(null, GameEvent.BLOCK_OPEN, p);
            }
            return true;
        }
        return true;   // not a door: nothing to open
    }
}
