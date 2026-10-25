package com.verr1.taov.foundation.ui.element;

import com.verr1.controlcraft.content.gui.layouts.api.LabelProvider;
import com.verr1.controlcraft.content.gui.layouts.element.general.BasicUIView;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

public class StringUIView extends BasicUIView<String> {
   public StringUIView(BlockPos boundPos, NetworkKey key, LabelProvider label, Function<String, Component> parseIn) {
      super(boundPos, key, String.class, "", label, parseIn, s -> "");
   }

   public StringUIView(BlockPos boundPos, NetworkKey key, LabelProvider label) {
      this(boundPos, key, label, Component::m_237113_);
   }

   public static StringUIView of(BlockPos boundPos, NetworkKey key, LabelProvider label, Function<String, String> convertIn) {
      return new StringUIView(boundPos, key, label, Component::m_237113_);
   }
}
