package com.verr1.taov.items.ballistic_displayer;

import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.BallisticHelmetC2S;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

public class BallisticHelmetScreen extends Screen {
   private final ItemStack helmet;
   private EditBox v0Box;
   private EditBox dragBox;
   private EditBox gravityBox;

   public BallisticHelmetScreen(ItemStack helmet) {
      super(Component.m_237115_("screen.taov_core.ballistic.title"));
      this.helmet = helmet;
   }

   protected void m_7856_() {
      int cx = this.f_96543_ / 2;
      int cy = this.f_96544_ / 2;
      int w = 120;
      int h = 20;
      int gap = 24;
      double v0 = 160.0;
      double drag = 0.989;
      double gravity = 0.04;
      CompoundTag tag = this.helmet.m_41783_();
      if (tag != null && tag.m_128441_("Ballistics")) {
         CompoundTag root = tag.m_128469_("Ballistics");
         if (root.m_128441_("v0")) {
            v0 = root.m_128459_("v0");
         }

         if (root.m_128441_("drag")) {
            drag = root.m_128459_("drag");
         }

         if (root.m_128441_("gravity")) {
            gravity = root.m_128459_("gravity");
         }
      }

      this.v0Box = new EditBox(this.f_96547_, cx - w / 2, cy - gap, w, h, Component.m_237113_("v0"));
      this.v0Box.m_94144_(Double.toString(v0));
      this.dragBox = new EditBox(this.f_96547_, cx - w / 2, cy, w, h, Component.m_237113_("drag"));
      this.dragBox.m_94144_(Double.toString(drag));
      this.gravityBox = new EditBox(this.f_96547_, cx - w / 2, cy + gap, w, h, Component.m_237113_("gravity"));
      this.gravityBox.m_94144_(Double.toString(gravity));
      this.m_142416_(this.v0Box);
      this.m_142416_(this.dragBox);
      this.m_142416_(this.gravityBox);
      this.m_142416_(Button.m_253074_(Component.m_237115_("gui.done"), b -> this.onDone()).m_252987_(cx - 40, cy + gap * 2, 80, 20).m_253136_());
   }

   private void onDone() {
      try {
         double v0 = Double.parseDouble(this.v0Box.m_94155_());
         double drag = Double.parseDouble(this.dragBox.m_94155_());
         double gravity = Double.parseDouble(this.gravityBox.m_94155_());
         CompoundTag tag = this.helmet.m_41784_();
         CompoundTag root = tag.m_128469_("Ballistics");
         root.m_128347_("v0", v0);
         root.m_128347_("drag", drag);
         root.m_128347_("gravity", gravity);
         tag.m_128365_("Ballistics", root);
         this.helmet.m_41751_(tag);
         TaovNetworks.CHANNEL.sendToServer(new BallisticHelmetC2S(v0, drag, gravity));
      } catch (Exception var9) {
      }

      this.m_7379_();
   }

   public boolean m_7043_() {
      return false;
   }
}
