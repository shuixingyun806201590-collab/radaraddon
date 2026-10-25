package com.verr1.taov.foundation.client.hud.objects;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.blocks.rocket_rack.hellfire.HellFireProjectile;
import com.verr1.taov.foundation.client.api.IProjectionConfig;
import com.verr1.taov.misc.track.ProjectileTracker;
import com.verr1.taov.util.TaovGUIUtil;
import java.awt.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import org.joml.Quaternionfc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class HellFireLockGuiObject extends AbstractWorldGuiObject {
   private final HellFireProjectile delegate;
   private float lockRate;
   private final Vector3d target;
   private final boolean inCluster;

   public HellFireLockGuiObject(HellFireProjectile delegate) {
      this.delegate = delegate;
      this.lockRate = delegate.getInaccurate();
      this.target = new Vector3d(delegate.getClientTarget());
      this.inCluster = delegate.getCluster().contains(ProjectileTracker.info(Minecraft.m_91087_().f_91074_));
   }

   @Override
   public void tick() {
      this.lockRate = this.delegate.getInaccurate();
      this.target.set(this.delegate.getClientTarget());
   }

   @Override
   public boolean isRemoved() {
      return this.delegate.m_213877_();
   }

   public boolean shouldRender() {
      return this.target.length() > 0.001 && this.inCluster;
   }

   @Override
   public IProjectionConfig config() {
      return () -> IProjectionConfig.Strategy.NEGLECT;
   }

   @Override
   protected Vector3dc worldPosition() {
      return this.target;
   }

   @Override
   protected void renderAt(
      int screenX,
      int screenY,
      ForgeGui gui,
      GuiGraphics graphics,
      int screenWidth,
      int screenHeight,
      float partialTick,
      double fov,
      Vector3dc cameraPosition,
      Quaternionfc cameraRotation
   ) {
      if (this.shouldRender()) {
         double r = (double)(this.lockRate / 40.0F);
         double renderRadius = MathUtils.lerp(Math.pow(r, 0.3), 0.0, 24.0);
         boolean goodLock = r < 0.2;
         Color color = goodLock ? Color.RED : Color.GREEN;
         TaovGUIUtil.drawBracketCrosshair(screenX, screenY, (int)renderRadius, 6, 2, TaovGUIUtil.withAlpha(color, 0.8F), graphics);
      }
   }
}
