package com.verr1.controlcraft.foundation.type.descriptive;

import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import com.verr1.controlcraft.utils.ComponentUtils;
import com.verr1.controlcraft.utils.LangUtils;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;

public enum SlotDirection implements Descriptive<SlotDirection> {
   UP,
   DOWN,
   NORTH,
   SOUTH,
   EAST,
   WEST,
   NONE(ComponentUtils.literals("This Field Will Not Be Exposed To Redstone")),
   ALL(ComponentUtils.literals("This Field Will Be Exposed To All Directions"));

   public static SlotDirection convert(Direction direction) {
      return switch (direction) {
         case UP -> UP;
         case DOWN -> DOWN;
         case NORTH -> NORTH;
         case SOUTH -> SOUTH;
         case EAST -> EAST;
         case WEST -> WEST;
         default -> throw new IncompatibleClassChangeError();
      };
   }

   public static SlotDirection convert(int ordinal) {
      return ordinal >= 0 && ordinal < values().length ? Arrays.stream(values()).toList().get(ordinal) : NONE;
   }

   public boolean test(Direction direction) {
      if (this == ALL) {
         return true;
      } else {
         return this == NONE ? false : this == convert(direction);
      }
   }

   private SlotDirection() {
      LangUtils.registerDefaultName(SlotDirection.class, this, Component.m_237113_(this.name()));
   }

   private SlotDirection(List<Component> description) {
      LangUtils.registerDefaultName(SlotDirection.class, this, Component.m_237113_(this.name()));
      LangUtils.registerDefaultDescription(SlotDirection.class, this, description);
   }

   public SlotDirection self() {
      return this;
   }

   @Override
   public Class<SlotDirection> clazz() {
      return SlotDirection.class;
   }

   public static void register() {
   }
}
