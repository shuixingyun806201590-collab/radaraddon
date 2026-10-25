package com.verr1.taov.foundation.client.hud.objects;

import com.verr1.taov.foundation.ai.numeric.Ballistics;
import com.verr1.taov.foundation.client.ClientShipTracker;
import com.verr1.taov.foundation.client.api.IProjectionConfig;
import com.verr1.taov.foundation.client.api.IProjector;
import com.verr1.taov.foundation.client.api.IWorldGuiObject;
import com.verr1.taov.foundation.client.api.ProjectionResult;
import com.verr1.taov.util.TaovMinecraftUtils;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.Direction;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import org.joml.Matrix4dc;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Quaternionfc;
import org.joml.Vector2dc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class GunViewGuiObject implements IWorldGuiObject {
   private long id = -1L;
   private double c = 0.0025;
   private double g = -0.01;
   private double muzzle = 180.0;
   private final Vector3d tossOffset = new Vector3d();
   private Direction muzzleDirection = Direction.SOUTH;
   double ts = 0.05;
   double time = 6.0;
   double span = 4.0;
   private boolean active = true;
   private final List<Vector3dc> computedPoints = new CopyOnWriteArrayList<>();

   public boolean active() {
      return this.active;
   }

   public void setActive(boolean active) {
      this.active = active;
   }

   private ClientShipTracker track() {
      return ClientShipTracker.computeIfAbsent(this.id);
   }

   public void track(long id) {
      this.id = id;
   }

   public Direction getLeft() {
      return TaovMinecraftUtils.left(this.muzzleDirection);
   }

   public void computePoints() {
      Vector3dc start = this.tossPosition();
      Vector3dc left = TaovMinecraftUtils.toJOML(this.getLeft());
      Vector3dc start0 = new Vector3d(start).fma(this.span, left);
      Vector3dc start1 = new Vector3d(start).fma(-this.span, left);
      Vector3dc g = this.track().getTransform().getWorldToShip().transformDirection(new Vector3d(0.0, this.g, 0.0));
      Vector3dc velocity = this.tossVelocity();
      List<Vector3dc> points = new ArrayList<>();

      for (double t = 0.0; t < this.time; t += this.ts) {
         Vector3dc off = Ballistics.standardBallistic(new Vector3d(), velocity, t, this.c, g);
         points.add(start0.add(off, new Vector3d()));
         points.add(start1.add(off, new Vector3d()));
      }

      this.computedPoints.clear();
      this.computedPoints.addAll(points);
   }

   public List<Vector3d> convertToAbsolute() {
      ClientShipTracker ship = this.track();
      Matrix4dc s2w = ship.getRenderTransform().getShipToWorld();
      Vector3dc ps = ship.getTransform().getPositionInWorld();
      return this.computedPoints.stream().map(v -> s2w.transformDirection(v, new Vector3d()).add(ps)).toList();
   }

   public void setBallistics(double c, double g, double muzzle, Direction muzzleDirection, Vector3dc tossOffset) {
      this.c = c;
      this.g = g;
      this.muzzle = muzzle;
      this.muzzleDirection = muzzleDirection;
      this.tossOffset.set(tossOffset);
   }

   public Vector3dc selfVelocity() {
      ClientShipTracker ship = this.track();
      if (!ship.isPresent()) {
         return new Vector3d();
      } else {
         Quaterniondc w2s = ship.getTransform().getShipToWorldRotation().conjugate(new Quaterniond());
         return w2s.transform(ship.getVelocity(), new Vector3d());
      }
   }

   public Vector3dc tossVelocity() {
      ClientShipTracker ship = this.track();
      Vector3dc v_muzzle = TaovMinecraftUtils.toJOML(this.muzzleDirection).mul(this.muzzle);
      if (!ship.isPresent()) {
         return v_muzzle;
      } else {
         Vector3dc r = new Vector3d(this.tossOffset);
         Quaterniondc w2s = ship.getTransform().getShipToWorldRotation().conjugate(new Quaterniond());
         Vector3dc vs = w2s.transform(ship.getVelocity(), new Vector3d());
         Vector3dc ws = w2s.transform(ship.getOmega(), new Vector3d());
         return new Vector3d(v_muzzle).add(vs).add(ws.cross(r, new Vector3d()));
      }
   }

   public Vector3dc tossPosition() {
      return this.tossOffset;
   }

   @Override
   public void tick() {
      this.computePoints();
   }

   @Override
   public boolean isRemoved() {
      return false;
   }

   @Override
   public IProjectionConfig config() {
      return () -> IProjectionConfig.Strategy.NEGLECT;
   }

   private boolean shouldRender() {
      return this.id != -1L && this.track().isPresent() && this.active;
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
      if (this.shouldRender()) {
         for (Vector3dc p : this.convertToAbsolute()) {
            ProjectionResult res = projector.project(p, this.config());
            if (!res.invalid()) {
               Vector2dc screen = res.value();
               int screenX = (int)screen.x();
               int screenY = (int)screen.y();
               graphics.m_280509_(screenX - 1, screenY - 1, screenX, screenY, Color.GREEN.getRGB());
            }
         }
      }
   }
}
