package com.verr1.controlcraft.content.gui.layouts.api;

import com.simibubi.create.foundation.gui.widget.Label;
import java.util.List;
import net.minecraft.network.chat.Component;

public interface TitleLabelProvider {
   Label title();

   default Label[] titles() {
      return new Label[]{this.title()};
   }

   default TitleLabelProvider withTooltip(Component... tooltip) {
      this.title().getToolTip().addAll(List.of(tooltip));
      return this;
   }

   default TitleLabelProvider withTooltip(List<Component> tooltip) {
      this.title().getToolTip().addAll(tooltip);
      return this;
   }
}
