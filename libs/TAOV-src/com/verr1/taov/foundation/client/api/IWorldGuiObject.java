package com.verr1.taov.foundation.client.api;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import org.joml.Quaternionfc;
import org.joml.Vector3dc;

public interface IWorldGuiObject {
   void tick();

   boolean isRemoved();

   IProjectionConfig config();

   void renderAt(IProjector var1, ForgeGui var2, GuiGraphics var3, int var4, int var5, float var6, double var7, Vector3dc var9, Quaternionfc var10);
}
