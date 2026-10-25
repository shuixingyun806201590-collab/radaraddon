package com.verr1.taov.compact.copycat.impl;

import com.copycatsplus.copycats.foundation.copycat.ICopycatBlock;
import com.copycatsplus.copycats.foundation.copycat.IStateType;
import com.copycatsplus.copycats.foundation.copycat.StateType;
import com.copycatsplus.copycats.foundation.copycat.multistate.IMultiStateCopycatBlock;
import com.copycatsplus.copycats.foundation.copycat.multistate.MaterialItemStorage;
import com.verr1.taov.TaovMod;
import com.verr1.taov.compact.copycat.CopycatCompacter;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

public class CopycatCompactImpl implements CopycatCompacter {
   public static final String MULTI_STATE_KEY = "material_data";
   public static final String SINGLE_STATE_KEY = "Item";

   @Override
   public boolean isCopycat(BlockState state) {
      return state.m_60734_() instanceof ICopycatBlock;
   }

   @Override
   public boolean isMultiState(BlockState state) {
      if (state.m_60734_() instanceof IStateType type && type.stateType() == StateType.MULTI) {
         return true;
      }

      return false;
   }

   @Override
   public List<ItemStack> readContents(BlockState state, @Nullable CompoundTag tag) {
      if (tag == null) {
         return List.of();
      } else {
         try {
            if (state.m_60734_() instanceof IMultiStateCopycatBlock multi) {
               if (!tag.m_128441_("material_data")) {
                  return List.of();
               } else {
                  MaterialItemStorage storage = MaterialItemStorage.create(multi.storageProperties());
                  storage.deserialize(tag.m_128469_("material_data"));
                  return storage.getAllConsumedItems();
               }
            } else if (!tag.m_128441_("Item")) {
               return List.of();
            } else {
               ItemStack content = ItemStack.m_41712_(tag.m_128469_("Item"));
               return content.m_41619_() ? List.of() : List.of(content);
            }
         } catch (Exception var6) {
            TaovMod.LOGGER.error("Failed to read copycat contents of {}", state, var6);
            return List.of();
         }
      }
   }
}
