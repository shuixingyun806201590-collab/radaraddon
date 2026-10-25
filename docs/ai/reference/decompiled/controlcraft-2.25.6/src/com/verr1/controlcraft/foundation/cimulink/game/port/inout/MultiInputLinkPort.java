package com.verr1.controlcraft.foundation.cimulink.game.port.inout;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.sources.MultiIO;
import com.verr1.controlcraft.foundation.cimulink.game.port.BlockLinkPort;

public class MultiInputLinkPort extends BlockLinkPort {
   public MultiInputLinkPort() {
      super(new MultiIO(8));
   }

   public void setToCircuit(int index, double val) {
      if (index >= 0 && index < 8) {
         ((MultiIO)this.__raw()).setToCircuit(index, val);
      }
   }

   public double getFromCircuit(int index) {
      return index >= 0 && index < 8 ? ((MultiIO)this.__raw()).getFromCircuit(index) : 0.0;
   }

   @Override
   public NamedComponent create() {
      return new MultiIO(8);
   }
}
