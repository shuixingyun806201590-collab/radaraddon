package com.verr1.taov.foundation.ui.element;

import com.verr1.controlcraft.content.gui.layouts.api.LabelProvider;
import com.verr1.controlcraft.content.gui.layouts.element.general.BasicUIField;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.taov.util.TaovParseUtils;
import java.util.function.Function;
import net.minecraft.core.BlockPos;

public class IntUIField extends BasicUIField<Integer> {
   public IntUIField(BlockPos boundPos, NetworkKey key, LabelProvider titleProv) {
      super(boundPos, key, Integer.class, 0, titleProv, d -> d + "", TaovParseUtils::tryParseInt);
   }

   public IntUIField(BlockPos boundPos, NetworkKey key, LabelProvider titleProv, Function<Integer, Integer> convertIn, Function<Integer, Integer> convertOut) {
      super(boundPos, key, Integer.class, 0, titleProv, d -> {
         Object var10000 = convertIn.apply(d);
         return var10000 + "";
      }, s -> convertOut.apply(TaovParseUtils.tryParseInt(s)));
   }
}
