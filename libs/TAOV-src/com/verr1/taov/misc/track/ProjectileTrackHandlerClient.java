package com.verr1.taov.misc.track;

import com.mojang.blaze3d.vertex.PoseStack;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.TaovMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.client.gui.overlay.ForgeGui;

public class ProjectileTrackHandlerClient {
   private double currentRendered = 0.0;
   private int fadeTicks = 40;
   private int renderTicks = 0;

   public void receive(double newValue) {
      this.currentRendered = newValue;
      this.renderTicks = this.fadeTicks;
      TaovMod.LOGGER.debug("client receive {}", newValue);
   }

   public double fetch() {
      return this.currentRendered;
   }

   public int renderTick() {
      return this.renderTicks;
   }

   public int fullRenderTick() {
      return this.fadeTicks;
   }

   public void tick() {
      if (this.renderTicks > 0) {
         this.renderTicks--;
      }
   }

   public void render(ForgeGui gui, GuiGraphics graphics, float partialTick, int screenWidth, int screenHeight) {
      double val = this.fetch();
      int tick = this.renderTick();
      int fullTick = this.fullRenderTick();
      if (tick > 0) {
         double ratio = MathUtils.lerp((double)partialTick, (double)tick, (double)(tick - 1)) / (double)fullTick;
         Minecraft mc = Minecraft.m_91087_();
         if (mc.f_91073_ != null && mc.f_91074_ != null) {
            Font font = gui.m_93082_();
            String text = String.format("%.2f", val);
            int textWidth = font.m_92895_(text);
            double ani_ratio = MathUtils.clamp(1.0 - ratio, 0.5) / 0.5;
            double t_scale = Math.sin(ani_ratio * Math.PI / 2.0 * 1.2);
            float scale = 0.35F + 0.65F * (float)t_scale;
            float alpha = 0.3F + 0.7F * ((float)t_scale + 1.0F) / 2.0F;
            int color = (int)(alpha * 255.0F) << 24 | 16777215;
            float centerX = (float)screenWidth / 2.0F;
            float centerY = (float)screenHeight / 2.0F + 12.0F;
            PoseStack pose = graphics.m_280168_();
            pose.m_85836_();
            pose.m_252880_(centerX, centerY, 0.0F);
            pose.m_85841_(scale, scale, 1.0F);
            graphics.drawString(font, text, (float)(-textWidth) / 2.0F, 0.0F, color, true);
            pose.m_85849_();
         }
      }
   }
}
