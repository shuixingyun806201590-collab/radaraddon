package com.verr1.taov.foundation.ui.element;

import com.verr1.taov.foundation.client.api.TaovDescriptive;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

public enum DirectionEnum implements TaovDescriptive<DirectionEnum> {
   SOUTH(Direction.SOUTH),
   NORTH(Direction.NORTH),
   WEST(Direction.WEST),
   EAST(Direction.EAST),
   UP(Direction.UP),
   DOWN(Direction.DOWN);

   public final Direction wrapped;

   public static DirectionEnum of(Direction direction) {
      return switch (direction) {
         case NORTH -> NORTH;
         case SOUTH -> SOUTH;
         case WEST -> WEST;
         case EAST -> EAST;
         case UP -> UP;
         case DOWN -> DOWN;
         default -> throw new IncompatibleClassChangeError();
      };
   }

   private DirectionEnum(Direction wrapped) {
      this.wrapped = wrapped;
   }

   @NotNull
   @Override
   public Component asComponent() {
      return Component.m_237113_(this.wrapped.m_122433_());
   }

   public List<Component> specific() {
      return List.of();
   }

   public DirectionEnum self() {
      return this;
   }

   public Class<DirectionEnum> clazz() {
      return DirectionEnum.class;
   }
}
