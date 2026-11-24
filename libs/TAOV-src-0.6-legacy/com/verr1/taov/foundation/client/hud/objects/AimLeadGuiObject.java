package com.verr1.taov.foundation.client.hud.objects;

import com.verr1.taov.foundation.client.ClientShipTracker;
import com.verr1.taov.foundation.client.api.IProjectionConfig;
import com.verr1.taov.foundation.client.api.IProjector;
import com.verr1.taov.foundation.client.api.IWorldGuiObject;
import java.util.Optional;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import org.joml.Quaternionfc;
import org.joml.Vector2dc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.properties.ShipTransform;

public class AimLeadGuiObject implements IWorldGuiObject {
   private double currentPredictTime = 0.0;
   private long tracked = 0L;
   private boolean shouldRender = false;

   public void setLead(double time) {
      this.currentPredictTime = time;
   }

   public void track(long id) {
      this.tracked = id;
   }

   public long tracked() {
      return this.tracked;
   }

   public ShipTransform renderTransform(long id) {
      return this.of(id).getRenderTransform();
   }

   public Vector3dc velocity(long id) {
      return this.of(id).getVelocity();
   }

   public ClientShipTracker of(long id) {
      return ClientShipTracker.computeIfAbsent(id);
   }

   public Vector3dc predict(long id) {
      ClientShipTracker tracker = this.of(id);
      Vector3dc predicted = new Vector3d(tracker.getTransform().getPositionInWorld());
      Vector3dc velocity = new Vector3d(tracker.getVelocity());
      return predicted.fma(this.currentPredictTime, velocity, new Vector3d());
   }

   @Override
   public void tick() {
      this.shouldRender = this.of(this.tracked).isPresent();
   }

   @Override
   public boolean isRemoved() {
      return false;
   }

   @Override
   public IProjectionConfig config() {
      return () -> IProjectionConfig.Strategy.NEGLECT;
   }

   public void render(
      Vector2dc screenCoordinate,
      ForgeGui gui,
      GuiGraphics graphics,
      int screenWidth,
      int screenHeight,
      float partialTick,
      double fov,
      Vector3dc cameraPosition,
      Quaternionfc cameraRotation
   ) {
      int screenX = (int)screenCoordinate.x();
      int screenY = (int)screenCoordinate.y();
      graphics.m_280509_(screenX - 5, screenY - 5, screenX + 5, screenY + 5, -65536);
   }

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
      if (this.shouldRender) {
         Optional.of(this.tracked)
            .map(this::predict)
            .map(p -> projector.project(p, this.config()))
            .filter(res -> !res.invalid())
            .ifPresent(
               projectionResult -> this.render(
                     projectionResult.value(), gui, graphics, screenWidth, screenHeight, partialTick, fov, cameraPosition, cameraRotation
                  )
            );
      }
   }
}
