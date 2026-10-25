package com.verr1.taov.foundation.ui.element;

import com.verr1.controlcraft.content.gui.layouts.api.LabelProvider;
import com.verr1.controlcraft.content.gui.layouts.element.general.UnitUIPanel;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import net.minecraft.core.BlockPos;

public class ResponsiveUnitUIPanel extends UnitUIPanel {
   public ResponsiveUnitUIPanel(BlockPos boundPos, NetworkKey key, LabelProvider titleProv) {
      super(boundPos, key, titleProv);
   }

   protected void trigger() {
      super.trigger();
      if (this.parent != null) {
         this.parent.syncUI();
      }
   }
}
