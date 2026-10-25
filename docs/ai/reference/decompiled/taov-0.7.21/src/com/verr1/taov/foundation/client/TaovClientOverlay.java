package com.verr1.taov.foundation.client;

import com.verr1.taov.TaovClient;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

public class TaovClientOverlay implements IGuiOverlay {
   public static final ResourceLocation ID = new ResourceLocation("taov_core", "projectile_tracker");

   public void render(ForgeGui gui, GuiGraphics graphics, float partialTick, int screenWidth, int screenHeight) {
      TaovClient.PROJECTILE_TRACKER.render(gui, graphics, partialTick, screenWidth, screenHeight);
      TaovClient.WORLD_OBJECT_HUD.render(gui, graphics, partialTick, screenWidth, screenHeight);
      TaovClient.BLOCK_INFO_DISPLAY.render(gui, graphics, partialTick, screenWidth, screenHeight);
      TaovClient.BALLISTIC_COMPASS.render(gui, graphics, partialTick, screenWidth, screenHeight);
   }
}
