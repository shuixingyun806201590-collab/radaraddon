package com.verr1.controlcraft.content.gui.wand.mode.base;

import com.verr1.controlcraft.foundation.api.IWandMode;
import com.verr1.controlcraft.foundation.data.WandSelection;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public abstract class WandAbstractMultipleSelectionMode implements IWandMode {
   private final int lazyTickRate = 50;
   private int lazyTick = 0;
   protected WandSelection x = WandSelection.NULL;
   protected WandSelection y = WandSelection.NULL;
   protected WandSelection z = WandSelection.NULL;
   protected WandSelection w = WandSelection.NULL;
   protected WandSelection a = WandSelection.NULL;
   protected WandSelection b = WandSelection.NULL;
   protected WandSelection c = WandSelection.NULL;
   protected WandAbstractMultipleSelectionMode.State state = WandAbstractMultipleSelectionMode.State.TO_SELECT_X;
   protected WandAbstractMultipleSelectionMode.State next_state = WandAbstractMultipleSelectionMode.State.TO_SELECT_X;

   @Override
   public abstract IWandMode getInstance();

   @Override
   public abstract String getID();

   @Override
   public void onTick() {
      if (this.lazyTick-- < 0) {
         this.lazyTick = 50;
         this.lazyTick();
      }

      this.tick();
   }

   @Override
   public boolean isRunning() {
      return this.state != WandAbstractMultipleSelectionMode.State.TO_SELECT_X;
   }

   @Override
   public void onClear() {
      this.clear();
      this.next_state = WandAbstractMultipleSelectionMode.State.TO_SELECT_X;
      this.state = this.next_state;
   }

   protected void clear() {
      this.x = WandSelection.NULL;
      this.y = WandSelection.NULL;
      this.z = WandSelection.NULL;
      this.w = WandSelection.NULL;
      this.a = WandSelection.NULL;
      this.b = WandSelection.NULL;
      this.c = WandSelection.NULL;
   }

   protected boolean isValid(WandSelection selection) {
      return selection != null && selection.face() != null && selection.pos() != null;
   }

   protected void tick() {
   }

   protected void lazyTick() {
   }

   public static enum State {
      TO_SELECT_X,
      TO_SELECT_Y,
      TO_SELECT_Z,
      TO_SELECT_W,
      TO_SELECT_A,
      TO_SELECT_B,
      TO_SELECT_C,
      TO_CONFIRM;
   }
}
