package com.verr1.controlcraft.foundation.api.delegate;

import com.simibubi.create.foundation.utility.Components;
import com.simibubi.create.foundation.utility.Couple;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.data.field.ExposedFieldWrapper;
import com.verr1.controlcraft.foundation.type.descriptive.SlotDirection;
import com.verr1.controlcraft.foundation.type.descriptive.SlotType;
import com.verr1.controlcraft.utils.MinecraftUtils;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

public interface ITerminalDevice {
   NetworkKey FIELD__ = NetworkKey.create("field");

   List<ExposedFieldWrapper> fields();

   String name();

   default void setExposedField(SlotType type, double min, double max, SlotDirection openTo) {
      this.fields().stream().filter(f -> f.type == type).findFirst().ifPresent(f -> {
         f.min_max = Couple.create(min, max);
         f.directionOptional = openTo;
      });
   }

   default void accept(int signal, Direction direction) {
      this.fields().stream().filter(f -> f.directionOptional.test(direction)).forEach(f -> f.apply((double)signal / 15.0));
   }

   default void reset() {
      this.fields().forEach(ExposedFieldWrapper::reset);
   }

   default CompoundTag serialize() {
      CompoundTag tag = new CompoundTag();
      tag.m_128359_("name", this.name());
      tag.m_128405_("fields", this.fields().size());

      for (int i = 0; i < this.fields().size(); i++) {
         tag.m_128365_("field" + i, this.fields().get(i).serialize());
      }

      return tag;
   }

   default void deserialize(CompoundTag tag) {
      if (tag.m_128461_("name").equals(this.name())) {
         this.deserializeUnchecked(tag);
      }
   }

   default void deserializeUnchecked(CompoundTag tag) {
      int size = tag.m_128451_("fields");

      for (int i = 0; i < Math.min(size, this.fields().size()); i++) {
         this.fields().get(i).deserialize(tag.m_128469_("field" + i));
      }
   }

   @OnlyIn(Dist.CLIENT)
   default boolean TerminalDeviceToolTip(List<Component> tooltip, boolean isPlayerSneaking) {
      Direction dir = MinecraftUtils.lookingAtFaceDirection();
      if (dir == null) {
         return true;
      } else {
         tooltip.add(Components.literal("    Face " + dir + " Bounded:"));
         this.fields().forEach(f -> {
            if (f.directionOptional.test(dir)) {
               String info = f.type.asComponent().getString();
               tooltip.add(Component.m_237113_(info).m_130940_(ChatFormatting.AQUA));
            }
         });
         return true;
      }
   }
}
