package com.verr1.taov.foundation.ui.menu.machine_gun;

import com.simibubi.create.foundation.gui.menu.AbstractSimiContainerScreen;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.taov.blocks.gun.machine.MachineGunBlockEntity;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.MachineGunRenamePacket;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.NotNull;

public class MachineGunScreen extends AbstractSimiContainerScreen<MachineGunMenu> {
   private static final int NAME_MAX_LENGTH = 64;
   private EditBox deviceNameBox;
   private String lastSubmittedName = "";

   public MachineGunScreen(MachineGunMenu menu, Inventory inventory, Component title) {
      super(menu, inventory, title);
      this.f_97726_ = 176;
      this.f_97727_ = 186;
   }

   protected void m_7856_() {
      super.m_7856_();
      String initialName = ((MachineGunMenu)this.f_97732_).initialDeviceName == null ? "" : ((MachineGunMenu)this.f_97732_).initialDeviceName;
      this.lastSubmittedName = initialName;
      this.deviceNameBox = new EditBox(this.f_96547_, this.f_97735_ + 50, this.f_97736_ + 20, 118, 14, Component.m_237113_("Device Name"));
      this.deviceNameBox.m_94199_(64);
      this.deviceNameBox.m_94144_(initialName);
      this.m_142416_(this.deviceNameBox);
      this.m_264313_(this.deviceNameBox);
   }

   protected void m_7286_(@NotNull GuiGraphics graphics, float partialTicks, int mouseX, int mouseY) {
      graphics.m_280509_(this.f_97735_, this.f_97736_, this.f_97735_ + this.f_97726_, this.f_97736_ + this.f_97727_, -804252904);
      graphics.m_280509_(this.f_97735_ + 4, this.f_97736_ + 4, this.f_97735_ + this.f_97726_ - 4, this.f_97736_ + 70, -15065048);
      graphics.m_280509_(this.f_97735_ + 4, this.f_97736_ + 74, this.f_97735_ + this.f_97726_ - 4, this.f_97736_ + this.f_97727_ - 4, -15460323);

      for (int i = 0; i < 4; i++) {
         int slotX = this.f_97735_ + 44 + i * 18 - 1;
         int slotY = this.f_97736_ + 44 - 1;
         graphics.m_280509_(slotX, slotY, slotX + 18, slotY + 18, -13880517);
         graphics.m_280509_(slotX + 1, slotY + 1, slotX + 17, slotY + 17, -15723495);
      }

      this.renderPlayerInventory(graphics, this.f_97735_, this.f_97736_ + 88);
      Component parallel = Component.m_237113_("Parallel x" + this.parallelCount());
      Component hint = Component.m_237113_("Wrench front face to cycle barrels");
      graphics.m_280614_(this.f_96547_, this.f_96539_, this.f_97735_ + 8, this.f_97736_ + 8, 15199991, false);
      graphics.m_280614_(this.f_96547_, parallel, this.f_97735_ + this.f_97726_ - 8 - this.f_96547_.m_92852_(parallel), this.f_97736_ + 8, 12568786, false);
      graphics.m_280614_(this.f_96547_, Component.m_237113_("Device"), this.f_97735_ + 8, this.f_97736_ + 24, 12568786, false);
      graphics.m_280614_(this.f_96547_, Component.m_237113_("Ammo"), this.f_97735_ + 8, this.f_97736_ + 52, 12568786, false);
      graphics.m_280614_(this.f_96547_, hint, this.f_97735_ + 8, this.f_97736_ + 76, 9280168, false);
   }

   public void m_181908_() {
      super.m_181908_();
      if (this.deviceNameBox != null) {
         this.deviceNameBox.m_94120_();
      }
   }

   public boolean m_7933_(int keyCode, int scanCode, int modifiers) {
      return this.deviceNameBox != null && this.deviceNameBox.m_7933_(keyCode, scanCode, modifiers) ? true : super.m_7933_(keyCode, scanCode, modifiers);
   }

   public boolean m_5534_(char codePoint, int modifiers) {
      return this.deviceNameBox != null && this.deviceNameBox.m_5534_(codePoint, modifiers) ? true : super.m_5534_(codePoint, modifiers);
   }

   public void m_7861_() {
      this.submitDeviceName();
      super.m_7861_();
   }

   private int parallelCount() {
      return this.blockEntity().map(MachineGunBlockEntity::parallelCount).orElse(1);
   }

   private void submitDeviceName() {
      if (this.deviceNameBox != null && ((MachineGunMenu)this.f_97732_).position != null) {
         String currentName = this.deviceNameBox.m_94155_();
         if (!currentName.equals(this.lastSubmittedName)) {
            TaovNetworks.CHANNEL.sendToServer(new MachineGunRenamePacket(((MachineGunMenu)this.f_97732_).position, currentName));
            this.lastSubmittedName = currentName;
         }
      }
   }

   private Optional<MachineGunBlockEntity> blockEntity() {
      return ((MachineGunMenu)this.f_97732_).position != null && Minecraft.m_91087_().f_91073_ != null
         ? BlockEntityGetter.getLevelBlockEntityAt(Minecraft.m_91087_().f_91073_, ((MachineGunMenu)this.f_97732_).position, MachineGunBlockEntity.class)
         : Optional.empty();
   }
}
