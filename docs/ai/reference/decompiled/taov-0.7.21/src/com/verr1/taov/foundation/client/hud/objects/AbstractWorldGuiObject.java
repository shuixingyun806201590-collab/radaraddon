package com.verr1.taov.foundation.client.hud.objects;

import com.verr1.taov.foundation.client.api.IProjector;
import com.verr1.taov.foundation.client.api.IWorldGuiObject;
import com.verr1.taov.foundation.client.api.ProjectionResult;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import org.joml.Quaternionfc;
import org.joml.Vector2dc;
import org.joml.Vector3dc;

public abstract class AbstractWorldGuiObject implements IWorldGuiObject {
   protected abstract Vector3dc worldPosition();

   @Override
   public void renderAt(
      IProjector projector,
      ForgeGui gui,
      GuiGraphics graphics,
      int screenWidth,
      int screenHeight,
      float partialTick,
      double fov,
      Vector3dc cameraPosition,
      Quaternionfc cameraRotation
   ) {
      ProjectionResult res = projector.project(this.worldPosition(), this.config());
      if (!res.invalid()) {
         Vector2dc screen = res.value();
         this.renderAt((int)screen.x(), (int)screen.y(), gui, graphics, screenWidth, screenHeight, partialTick, fov, cameraPosition, cameraRotation);
      }
   }

   protected abstract void renderAt(
      int var1, int var2, ForgeGui var3, GuiGraphics var4, int var5, int var6, float var7, double var8, Vector3dc var10, Quaternionfc var11
   );
}
