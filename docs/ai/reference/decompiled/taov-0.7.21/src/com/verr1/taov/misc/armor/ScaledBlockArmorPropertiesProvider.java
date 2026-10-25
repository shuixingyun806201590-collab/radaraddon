package com.verr1.taov.misc.armor;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import rbasamoyai.createbigcannons.block_armor_properties.BlockArmorPropertiesProvider;

public class ScaledBlockArmorPropertiesProvider implements BlockArmorPropertiesProvider {
   private final BlockArmorPropertiesProvider delegate;
   private final double multiplier;

   public ScaledBlockArmorPropertiesProvider(BlockArmorPropertiesProvider delegate, double multiplier) {
      this.delegate = delegate;
      this.multiplier = multiplier;
   }

   public double hardness(Level level, BlockState state, BlockPos pos, boolean flag) {
      return this.delegate.hardness(level, state, pos, flag) * this.multiplier;
   }

   public double toughness(Level level, BlockState state, BlockPos pos, boolean flag) {
      return this.delegate.toughness(level, state, pos, flag) * this.multiplier;
   }

   public List<BlockState> containedBlockStates(Level level, BlockState state, BlockPos pos, boolean flag) {
      return this.delegate.containedBlockStates(level, state, pos, flag);
   }
}
