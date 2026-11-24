package com.verr1.taov.foundation.client.hud.objects;

import com.verr1.taov.foundation.ai.numeric.Ballistics;
import com.verr1.taov.foundation.ai.numeric.results.ImpactResult;
import com.verr1.taov.foundation.client.ClientShipTracker;
import com.verr1.taov.foundation.client.api.IProjectionConfig;
import com.verr1.taov.util.TaovGUIUtil;
import com.verr1.taov.util.TaovMinecraftUtils;
import java.awt.Color;
import java.util.Objects;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.Direction;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import org.joml.Quaterniondc;
import org.joml.Quaternionfc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class BombCCIPGuiObject extends AbstractWorldGuiObject {
   private final Vector3d ccipOffset = new Vector3d();
   private double dropTime = 0.0;
   private double targetY = 0.0;
   private long id = 0L;
   private double c = 0.02;
   private double g = -0.04;
   private double muzzle = 3.0;
   private final Vector3d tossOffset = new Vector3d();
   private Direction muzzleDirection = Direction.SOUTH;
   private boolean shipPresent = false;
   private boolean active = true;
   private double renderRadius = 6.0;

   @Override
   protected Vector3dc worldPosition() {
      Quaterniondc q = this.track().getRenderTransform().getShipToWorldRotation();
      Vector3dc p = this.track().getRenderTransform().getPositionInWorld();
      Vector3dc tossOff = q.transform(this.tossOffset, new Vector3d());
      return new Vector3d(p).add(tossOff).add(this.ccipOffset);
   }

   public double renderRadius() {
      return this.renderRadius;
   }

   public void setRenderRadius(double renderRadius) {
      this.renderRadius = renderRadius;
   }

   public void track(long id) {
      this.id = id;
   }

   public void setBallistics(double c, double g, double muzzle, Direction muzzleDirection, Vector3dc tossOffset) {
      this.c = c;
      this.g = g;
      this.muzzle = muzzle;
      this.muzzleDirection = muzzleDirection;
      this.tossOffset.set(tossOffset);
   }

   public void computeTossOffset() {
      if (this.track().isPresent()) {
         Vector3dc v_toss = this.tossVelocity();
         Vector3dc p_toss = this.tossPosition();
         ImpactResult res = this.computeImpact(v_toss, p_toss);
         if (Objects.equals(res.status(), "valid")) {
            this.dropTime = res.t();
            this.ccipOffset.set(res.impact().sub(p_toss, new Vector3d()));
         }
      }
   }

   protected ImpactResult computeImpact(Vector3dc v_toss, Vector3dc p_toss) {
      return Ballistics.bombImpact(v_toss, p_toss, this.targetY, this.c, this.g);
   }

   public double dropTime() {
      return this.dropTime;
   }

   public void setTargetY(double targetY) {
      this.targetY = targetY;
   }

   public boolean active() {
      return this.active;
   }

   public void setActive(boolean active) {
      this.active = active;
   }

   public double deltaY() {
      ClientShipTracker ship = this.track();
      if (!ship.isPresent()) {
         return 0.0;
      } else {
         Vector3dc ps = ship.getTransform().getPositionInWorld();
         return -ps.y() + this.targetY;
      }
   }

   public Vector3dc tossVelocity() {
      ClientShipTracker ship = this.track();
      if (!ship.isPresent()) {
         return new Vector3d();
      } else {
         Vector3dc v_muzzle = TaovMinecraftUtils.toJOML(this.muzzleDirection).mul(this.muzzle);
         Vector3dc vs = ship.getVelocity();
         Quaterniondc s2w = ship.getTransform().getShipToWorldRotation();
         Vector3dc ws = ship.getOmega();
         return ws.cross(s2w.transform(new Vector3d(this.tossOffset)), new Vector3d()).add(vs).add(s2w.transform(new Vector3d(v_muzzle)));
      }
   }

   public Vector3dc tossPosition() {
      ClientShipTracker ship = this.track();
      if (!ship.isPresent()) {
         return ship.getTransform().getPositionInShip();
      } else {
         Quaterniondc s2w = ship.getTransform().getShipToWorldRotation();
         Vector3dc ps = ship.getTransform().getPositionInWorld();
         return s2w.transform(new Vector3d(this.tossOffset)).add(ps);
      }
   }

   private ClientShipTracker track() {
      return ClientShipTracker.computeIfAbsent(this.id);
   }

   public boolean shouldRender() {
      return this.shipPresent && this.active;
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
         TaovGUIUtil.drawCircle(screenX, screenY, (int)this.renderRadius, 1, 8, TaovGUIUtil.withAlpha(Color.GREEN, 0.5F), graphics);
      }
   }

   @Override
   public void tick() {
      this.shipPresent = this.track().isPresent();
      this.computeTossOffset();
   }

   @Override
   public boolean isRemoved() {
      return false;
   }

   @Override
   public IProjectionConfig config() {
      return () -> IProjectionConfig.Strategy.NEGLECT;
   }
}
