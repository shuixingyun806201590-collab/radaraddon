package com.verr1.taov.foundation.ui.element;

import com.verr1.controlcraft.content.gui.layouts.api.LabelProvider;
import com.verr1.controlcraft.content.gui.layouts.element.general.BasicUIView;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

public class IntUIView extends BasicUIView<Integer> {
   public IntUIView(BlockPos boundPos, NetworkKey key, LabelProvider label, Function<Integer, Component> parseIn) {
      super(boundPos, key, Integer.class, 0, label, parseIn, s -> 0);
   }

   public IntUIView(BlockPos boundPos, NetworkKey key, LabelProvider label) {
      this(boundPos, key, label, d -> Component.m_237113_(String.valueOf(d)));
   }

   public static IntUIView of(BlockPos boundPos, NetworkKey key, LabelProvider label, Function<Integer, Integer> convertIn) {
      return new IntUIView(boundPos, key, label, d -> Component.m_237113_(String.valueOf(convertIn.apply(d))));
   }
}
