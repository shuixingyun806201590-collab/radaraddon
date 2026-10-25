package com.verr1.controlcraft.content.gui.layouts.api;

import com.verr1.controlcraft.content.gui.widgets.FormattedLabel;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

public interface ComponentLike extends LabelProvider {
   @NotNull
   Component asComponent();

   @Override
   default FormattedLabel toUILabel() {
      FormattedLabel l = new FormattedLabel(0, 0, this.asComponent());
      l.setText(this.asComponent());
      return l;
   }

   @Override
   default FormattedLabel toDescriptiveLabel() {
      return this.toUILabel();
   }

   @NotNull
   static Component tryAsComponent(@NotNull Enum<?> enumValue) {
      return Optional.of(enumValue)
         .filter(ComponentLike.class::isInstance)
         .map(ComponentLike.class::cast)
         .map(ComponentLike::asComponent)
         .orElse(Component.m_237113_(enumValue.name()));
   }
}
