package com.verr1.controlcraft.content.gui.wand;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.AllKeys;
import com.simibubi.create.foundation.gui.AllGuiTextures;
import com.simibubi.create.foundation.utility.Components;
import com.verr1.controlcraft.foundation.type.descriptive.WandGUIModesType;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public class ModeSelectionScreen extends Screen {
   public final String scrollToCycle = Component.m_237115_("wand.gui.cycle").getString();
   public final String holdToFocus = "gui.toolmenu.focusKey";
   protected List<WandGUIModesType> modes;
   protected Consumer<WandGUIModesType> callback;
   public boolean focused;
   private float yOffset;
   protected int selection;
   private boolean initialized;
   protected int w;
   protected int h;

   public ModeSelectionScreen(List<WandGUIModesType> modes, Consumer<WandGUIModesType> callback) {
      super(Components.literal("Tool Selection"));
      this.f_96541_ = Minecraft.m_91087_();
      this.modes = modes;
      this.callback = callback;
      this.focused = false;
      this.yOffset = 0.0F;
      this.selection = 0;
      this.initialized = false;
      callback.accept(modes.get(this.selection));
      this.w = Math.max(330, 220);
      this.h = 30;
   }

   public void setSelectedElement(WandGUIModesType mode) {
      if (this.modes.contains(mode)) {
         this.selection = this.modes.indexOf(mode);
      }
   }

   public void cycle(int direction) {
      this.selection += direction < 0 ? 1 : -1;
      this.selection = (this.selection + this.modes.size()) % this.modes.size();
   }

   private void draw(GuiGraphics graphics, float partialTicks) {
      PoseStack matrixStack = graphics.m_280168_();
      if (this.f_96541_ != null) {
         Window mainWindow = this.f_96541_.m_91268_();
         if (!this.initialized) {
            this.m_6575_(this.f_96541_, mainWindow.m_85445_(), mainWindow.m_85446_());
         }

         int x = (mainWindow.m_85445_() - this.w) / 2 + 15;
         int y = mainWindow.m_85446_() - this.h - 75;
         matrixStack.m_85836_();
         matrixStack.m_252880_(0.0F, -this.yOffset, this.focused ? 100.0F : 0.0F);
         AllGuiTextures gray = AllGuiTextures.HUD_BACKGROUND;
         RenderSystem.enableBlend();
         RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, this.focused ? 0.875F : 0.5F);
         graphics.m_280163_(gray.location, x - 15, y, (float)gray.startX, (float)gray.startY, this.w, this.h, gray.width, gray.height);
         float toolTipAlpha = this.yOffset / 10.0F;
         List<Component> toolTip = this.modes.get(this.selection).specific();
         int stringAlphaComponent = (int)(toolTipAlpha * 255.0F) << 24;
         if (toolTipAlpha > 0.25F) {
            RenderSystem.setShaderColor(0.7F, 0.7F, 0.8F, toolTipAlpha);
            graphics.m_280163_(gray.location, x - 15, y + 33, (float)gray.startX, (float)gray.startY, this.w, this.h + 22, gray.width, gray.height);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            if (toolTip.size() > 0) {
               graphics.m_280614_(this.f_96547_, toolTip.get(0), x - 10, y + 38, 15658734 + stringAlphaComponent, false);
            }

            if (toolTip.size() > 1) {
               graphics.m_280614_(this.f_96547_, toolTip.get(1), x - 10, y + 50, 13426175 + stringAlphaComponent, false);
            }

            if (toolTip.size() > 2) {
               graphics.m_280614_(this.f_96547_, toolTip.get(2), x - 10, y + 60, 13426175 + stringAlphaComponent, false);
            }

            if (toolTip.size() > 3) {
               graphics.m_280614_(this.f_96547_, toolTip.get(3), x - 10, y + 72, 13421789 + stringAlphaComponent, false);
            }
         }

         RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
         if (this.modes.size() > 1) {
            String keyName = AllKeys.TOOL_MENU.getBoundKey();
            int width = this.f_96541_.m_91268_().m_85445_();
            if (!this.focused) {
               graphics.m_280137_(this.f_96541_.f_91062_, Component.m_237115_("wand.gui.cycle").getString(), width / 2, y - 10, 13426175);
            } else {
               graphics.m_280137_(this.f_96541_.f_91062_, Component.m_237115_("wand.gui.cycle").getString(), width / 2, y - 10, 13426175);
            }
         } else {
            x += 65;
         }

         for (int i = 0; i < this.modes.size(); i++) {
            RenderSystem.enableBlend();
            matrixStack.m_85836_();
            float alpha = this.focused ? 1.0F : 0.2F;
            if (i == this.selection) {
               matrixStack.m_252880_(0.0F, -10.0F, 0.0F);
               RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
               graphics.m_280653_(this.f_96541_.f_91062_, this.modes.get(i).asComponent(), x + i * 50 + 24, y + 28, 13426175);
               alpha = 1.0F;
            }

            RenderSystem.setShaderColor(0.0F, 0.0F, 0.0F, alpha);
            this.modes.get(i).getIcon().render(graphics, x + i * 50 + 16, y + 12);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, alpha);
            this.modes.get(i).getIcon().render(graphics, x + i * 50 + 16, y + 11);
            matrixStack.m_85849_();
         }

         RenderSystem.disableBlend();
         matrixStack.m_85849_();
      }
   }

   public void update() {
      if (this.focused) {
         this.yOffset = this.yOffset + (10.0F - this.yOffset) * 0.1F;
      } else {
         this.yOffset *= 0.9F;
      }
   }

   public void renderPassive(GuiGraphics graphics, float partialTicks) {
      this.draw(graphics, partialTicks);
   }

   public void m_7379_() {
      this.callback.accept(this.modes.get(this.selection));
   }

   protected void m_7856_() {
      super.m_7856_();
      this.initialized = true;
   }
}
