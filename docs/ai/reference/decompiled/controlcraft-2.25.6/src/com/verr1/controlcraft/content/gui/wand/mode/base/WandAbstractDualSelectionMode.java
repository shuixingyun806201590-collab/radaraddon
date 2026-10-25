package com.verr1.controlcraft.content.gui.wand.mode.base;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.foundation.data.WandSelection;
import com.verr1.controlcraft.foundation.managers.ClientOutliner;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public abstract class WandAbstractDualSelectionMode extends WandAbstractMultipleSelectionMode {
   protected WandAbstractDualSelectionMode() {
   }

   @Override
   public abstract String getID();

   @Override
   public void onSelection(WandSelection selection) {
      switch (this.state) {
         case TO_SELECT_X:
            this.x = selection;
            this.next_state = WandAbstractMultipleSelectionMode.State.TO_SELECT_Y;
            break;
         case TO_SELECT_Y:
            this.y = selection;
            this.next_state = WandAbstractMultipleSelectionMode.State.TO_CONFIRM;
            break;
         case TO_CONFIRM:
            this.next_state = WandAbstractMultipleSelectionMode.State.TO_CONFIRM;
      }

      this.state = this.next_state;
   }

   @Override
   public void onConfirm() {
      switch (this.state) {
         case TO_CONFIRM:
            this.confirm();
            this.clear();
            this.next_state = WandAbstractMultipleSelectionMode.State.TO_SELECT_X;
         case TO_SELECT_X:
         case TO_SELECT_Y:
         default:
            this.state = this.next_state;
      }
   }

   @Override
   public void tick() {
      Player player = Minecraft.m_91087_().f_91074_;
      if (player != null) {
         if (this.x != WandSelection.NULL) {
            ClientOutliner.drawOutline(this.x.pos(), this.x.face(), 11192882, "source");
         }

         if (this.y != WandSelection.NULL) {
            ClientOutliner.drawOutline(this.y.pos(), this.y.face(), 16763764, "deploy");
         }
      }
   }

   private void confirm() {
      if (this.x != WandSelection.NULL && this.y != WandSelection.NULL) {
         this.confirm(this.x, this.y);
      } else {
         ControlCraft.LOGGER.info("Invalid state");
      }
   }

   protected abstract void confirm(WandSelection var1, WandSelection var2);
}
