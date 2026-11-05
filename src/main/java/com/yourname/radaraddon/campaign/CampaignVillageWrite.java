package com.yourname.radaraddon.campaign;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
/** One journalled placement. expected is the observed precondition; player edits always win. */
public record CampaignVillageWrite(BlockPos pos, BlockState expected, BlockState placed, boolean path) {}
