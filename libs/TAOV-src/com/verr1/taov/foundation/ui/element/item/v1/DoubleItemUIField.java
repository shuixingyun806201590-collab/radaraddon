package com.verr1.taov.foundation.ui.element.item.v1;

import com.verr1.controlcraft.content.gui.layouts.api.LabelProvider;
import com.verr1.controlcraft.utils.ParseUtils;
import com.verr1.taov.network.packets.item_sync.ItemNetworkKey;
import java.util.function.Function;

public class DoubleItemUIField extends BasicItemUIField<Double> {
   public DoubleItemUIField(ItemNetworkKey<Double> key, LabelProvider titleProv) {
      super(key, 0.0, titleProv, d -> d + "", ParseUtils::tryParseDouble);
   }

   public DoubleItemUIField(ItemNetworkKey<Double> key, LabelProvider titleProv, Function<Double, Double> convertIn, Function<Double, Double> convertOut) {
      super(key, 0.0, titleProv, d -> convertIn.apply(d) + "", s -> convertOut.apply(ParseUtils.tryParseDouble(s)));
   }
}
