package com.verr1.taov.compact.copycat;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

public interface CopycatCompacter {
   boolean isCopycat(BlockState var1);

   boolean isMultiState(BlockState var1);

   List<ItemStack> readContents(BlockState var1, @Nullable CompoundTag var2);
}
