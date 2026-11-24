package com.verr1.taov.foundation.client.hud;

import com.verr1.taov.foundation.client.ClientShipTracker;
import com.verr1.taov.foundation.client.hud.objects.BallisticCompassGuiObject;
import com.verr1.taov.index.blocks.TaovWeaponBlocks;
import com.verr1.taov.misc.track.ProjectileTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import org.joml.Vector3dc;

public class ClientBallisticCompass {
   private static final double CURSOR_MIN_SPEED = 5.0;
   private final BallisticCompassGuiObject compass = new BallisticCompassGuiObject();
   private boolean active = false;
   private boolean showShipTape = false;
   private boolean drawCursor = false;
   private double prevPlayerHeadingDeg = 0.0;
   private double playerHeadingDeg = 0.0;
   private double prevShipHeadingDeg = 0.0;
   private double shipHeadingDeg = 0.0;

   public void tick() {
      Player player = Minecraft.m_91087_().f_91074_;
      if (player != null && helmetOn(player)) {
         this.active = true;
         this.prevPlayerHeadingDeg = this.playerHeadingDeg;
         this.playerHeadingDeg = wrapDegrees360((double)player.m_146908_() + 180.0);
         long shipId = ProjectileTracker.info(player);
         if (shipId == -1L) {
            this.showShipTape = false;
            this.drawCursor = false;
         } else {
            ClientShipTracker ship = ClientShipTracker.computeIfAbsent(shipId);
            if (!ship.isPresent()) {
               this.showShipTape = false;
               this.drawCursor = false;
            } else {
               this.showShipTape = true;
               this.prevShipHeadingDeg = this.shipHeadingDeg;
               Vector3dc velocity = ship.getVelocity();
               double horizontalSpeed = Math.hypot(velocity.x(), velocity.z());
               if (horizontalSpeed >= 5.0) {
                  this.shipHeadingDeg = toHeadingDeg(velocity.x(), velocity.z());
               }

               this.drawCursor = horizontalSpeed >= 5.0;
            }
         }
      } else {
         this.active = false;
         this.showShipTape = false;
         this.drawCursor = false;
      }
   }

   public void render(ForgeGui gui, GuiGraphics graphics, float partialTick, int screenWidth, int screenHeight) {
      if (this.active) {
         double pt = Math.max(0.0, Math.min(1.0, (double)partialTick));
         double playerSmooth = lerpAngleDegrees(this.prevPlayerHeadingDeg, this.playerHeadingDeg, pt);
         double shipSmooth = lerpAngleDegrees(this.prevShipHeadingDeg, this.shipHeadingDeg, pt);
         this.compass.render(graphics, screenWidth, screenHeight, playerSmooth, shipSmooth, this.showShipTape, this.drawCursor);
      }
   }

   private static boolean helmetOn(Player player) {
      return player.m_6844_(EquipmentSlot.HEAD).m_150930_(TaovWeaponBlocks.BALLISTIC_HELMET.m_5456_());
   }

   private static double toHeadingDeg(double x, double z) {
      double yaw = Math.toDegrees(Math.atan2(x, -z));
      return wrapDegrees360(yaw);
   }

   private static double wrapDegrees360(double degree) {
      double wrapped = degree % 360.0;
      if (wrapped < 0.0) {
         wrapped += 360.0;
      }

      return wrapped;
   }

   private static double wrapDegrees180(double degree) {
      double wrapped = (degree + 180.0) % 360.0;
      if (wrapped < 0.0) {
         wrapped += 360.0;
      }

      return wrapped - 180.0;
   }

   private static double lerpAngleDegrees(double from, double to, double t) {
      double delta = wrapDegrees180(to - from);
      return wrapDegrees360(from + delta * t);
   }
}
