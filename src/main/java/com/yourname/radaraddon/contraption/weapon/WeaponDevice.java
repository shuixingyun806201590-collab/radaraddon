package com.yourname.radaraddon.contraption.weapon;

import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;

/** Explicit whitelist. Ordinary contraption block entities are never ticked. */
public interface WeaponDevice {
    boolean supports(BlockState state);
    void tick(WeaponMount mount);
    boolean interact(WeaponMount mount, Player player, InteractionHand hand, Direction side);
    default boolean permitsMissingNbt(BlockState state) { return false; }
    /** A non-BE part may route a click to its own root in this same structure. It never owns inventory or ticks. */
    default BlockPos interactionRoot(BlockState state,BlockPos clickedLocal) { return clickedLocal; }
}

