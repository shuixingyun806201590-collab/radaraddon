package com.verr1.taov.foundation.ui.element;

import com.verr1.controlcraft.content.gui.layouts.api.LabelProvider;
import com.verr1.controlcraft.content.gui.layouts.element.general.BasicUIView;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

public class KnotsUIView extends BasicUIView<Double> {
   public KnotsUIView(BlockPos boundPos, NetworkKey key, LabelProvider label, Function<Double, Component> parseIn) {
      super(boundPos, key, Double.class, 0.0, label, parseIn, s -> 0.0);
   }

   public KnotsUIView(BlockPos boundPos, NetworkKey key, LabelProvider label) {
      this(boundPos, key, label, d -> Component.m_237113_(String.format("%2f", d * 1.944)));
   }

   public static KnotsUIView of(BlockPos boundPos, NetworkKey key, LabelProvider label, Function<Double, Double> convertIn) {
      return new KnotsUIView(boundPos, key, label, d -> Component.m_237113_(String.format("%2f", convertIn.apply(d * 1.944))));
   }
}
