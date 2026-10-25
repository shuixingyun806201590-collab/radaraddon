package com.verr1.taov.foundation.client.forbes_aa;

import com.verr1.taov.blocks.forbes_aa.ForbesAAGunBlockEntity;
import com.verr1.taov.entities.forbes_aa.ForbesAASeatEntity;
import com.verr1.taov.foundation.client.ClientShipTracker;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.ForbesAAGunAimPacket;
import com.verr1.taov.network.packets.ForbesAAGunTriggerPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.valkyrienskies.core.api.ships.ClientShip;

public class ForbesAAGunClientHandler {
   public static float PLAYER_VIEW_TO_CANNON_YAW_OFFSET = 0.0F;
   public static float PLAYER_MODEL_TO_CANNON_YAW_OFFSET = 0.0F;
   private static boolean aiming;
   private static boolean triggerHeld;
   private static int activeSeatId = -1;
   private static float lastSentYaw = Float.NaN;
   private static float lastSentPitch = Float.NaN;
   private static BlockPos lastControllerPos = BlockPos.f_121853_;
   private static final ThreadLocal<Boolean> SUPPRESS_VS_CAMERA_MOUNT_DATA = ThreadLocal.withInitial(() -> false);

   public static void tick() {
      Minecraft mc = Minecraft.m_91087_();
      LocalPlayer player = mc.f_91074_;
      if (player == null) {
         reset();
      } else {
         ForbesAAGunBlockEntity gun = controlledGun(player);
         if (gun == null) {
            releaseTriggerIfNeeded();
            reset();
         } else {
            lastControllerPos = gun.m_58899_();
            syncLocalAimFromGunIfNeeded(player, gun);
            updateAimFromPlayer(player);
            boolean nextTrigger = mc.f_91066_.f_92096_.m_90857_();
            if (nextTrigger != triggerHeld) {
               triggerHeld = nextTrigger;
               TaovNetworks.CHANNEL.sendToServer(new ForbesAAGunTriggerPacket(gun.m_58899_(), triggerHeld));
            }
         }
      }
   }

   public static void updateAimFromPlayer(Entity entity) {
      Minecraft mc = Minecraft.m_91087_();
      if (mc.f_91074_ != null && entity == mc.f_91074_) {
         ForbesAAGunBlockEntity gun = controlledGun(entity);
         if (gun != null) {
            syncLocalAimFromGunIfNeeded(entity, gun);
            float cannonYaw = wrap(entity.m_146908_() + PLAYER_VIEW_TO_CANNON_YAW_OFFSET);
            float cannonPitch = clamp(-entity.m_146909_());
            gun.setClientPredictedAim(cannonYaw, cannonPitch);
            if (shouldSendAim(cannonYaw, cannonPitch)) {
               lastSentYaw = cannonYaw;
               lastSentPitch = cannonPitch;
               TaovNetworks.CHANNEL.sendToServer(new ForbesAAGunAimPacket(gun.m_58899_(), cannonYaw, cannonPitch));
            }
         }
      }
   }

   public static void updateRenderAimFromPlayer(Entity entity, float partialTicks) {
      Minecraft mc = Minecraft.m_91087_();
      if (mc.f_91074_ != null && entity == mc.f_91074_) {
         ForbesAAGunBlockEntity gun = controlledGun(entity);
         if (gun != null) {
            float cannonYaw = wrap(entity.m_5675_(partialTicks) + PLAYER_VIEW_TO_CANNON_YAW_OFFSET);
            float cannonPitch = clamp(-entity.m_5686_(partialTicks));
            gun.setClientRenderAim(cannonYaw, cannonPitch);
         }
      }
   }

   @Nullable
   public static ForbesAAGunBlockEntity controlledGunOrNull(Entity entity) {
      return controlledGun(entity);
   }

   public static boolean pushSuppressVSCameraMountData() {
      boolean previous = SUPPRESS_VS_CAMERA_MOUNT_DATA.get();
      SUPPRESS_VS_CAMERA_MOUNT_DATA.set(true);
      return previous;
   }

   public static void popSuppressVSCameraMountData(boolean previous) {
      SUPPRESS_VS_CAMERA_MOUNT_DATA.set(previous);
   }

   public static boolean shouldSuppressVSCameraMountData() {
      return SUPPRESS_VS_CAMERA_MOUNT_DATA.get();
   }

   public static boolean shouldOverrideCamera() {
      Entity e = Minecraft.m_91087_().f_91074_;
      return e == null ? false : controlledGun(e) != null;
   }

   public static boolean isForbesSeat(Entity entity) {
      return entity instanceof ForbesAASeatEntity;
   }

   public static boolean isControlling(Entity entity) {
      return controlledGun(entity) != null;
   }

   @Nullable
   public static Float riderModelYaw(Entity entity, float partialTicks) {
      if (entity.m_20202_() instanceof ForbesAASeatEntity seat) {
         ForbesAAGunBlockEntity gun = seat.controller();
         return gun == null ? null : wrap(gun.renderYaw(partialTicks) + PLAYER_MODEL_TO_CANNON_YAW_OFFSET);
      } else {
         return null;
      }
   }

   @Nullable
   public static ClientShip clientShip(ForbesAAGunBlockEntity gun) {
      long shipId = gun.shipId();
      if (shipId < 0L) {
         return null;
      } else {
         ClientShipTracker tracker = ClientShipTracker.computeIfAbsent(shipId);
         tracker.tick();
         return tracker.isPresent() ? tracker : null;
      }
   }

   public static Vector3d cameraPositionInShip(ForbesAAGunBlockEntity gun, float partialTicks) {
      return gun.cameraPositionShip(partialTicks);
   }

   private static ForbesAAGunBlockEntity controlledGun(Entity entity) {
      return entity.m_20202_() instanceof ForbesAASeatEntity seat ? seat.controller() : null;
   }

   private static void syncLocalAimFromGunIfNeeded(Entity player, ForbesAAGunBlockEntity gun) {
      int seatId = player.m_20202_() == null ? -1 : player.m_20202_().m_19879_();
      if (!aiming || activeSeatId != seatId) {
         aiming = true;
         activeSeatId = seatId;
         lastSentYaw = Float.NaN;
         lastSentPitch = Float.NaN;
      }
   }

   private static void releaseTriggerIfNeeded() {
      if (triggerHeld) {
         Minecraft mc = Minecraft.m_91087_();
         LocalPlayer player = mc.f_91074_;
         ForbesAAGunBlockEntity gun = player == null ? null : controlledGun(player);
         if (gun != null) {
            TaovNetworks.CHANNEL.sendToServer(new ForbesAAGunTriggerPacket(gun.m_58899_(), false));
         } else if (!lastControllerPos.equals(BlockPos.f_121853_)) {
            TaovNetworks.CHANNEL.sendToServer(new ForbesAAGunTriggerPacket(lastControllerPos, false));
         }

         triggerHeld = false;
      }
   }

   private static void reset() {
      aiming = false;
      activeSeatId = -1;
      lastSentYaw = Float.NaN;
      lastSentPitch = Float.NaN;
      lastControllerPos = BlockPos.f_121853_;
   }

   private static float clamp(float value) {
      return Math.max(-10.0F, Math.min(85.0F, value));
   }

   private static boolean shouldSendAim(float yaw, float pitch) {
      return !Float.isNaN(lastSentYaw) && !Float.isNaN(lastSentPitch)
         ? Math.abs(wrapDelta(yaw - lastSentYaw)) > 0.01F || Math.abs(pitch - lastSentPitch) > 0.01F
         : true;
   }

   private static float wrap(float value) {
      float wrapped = value % 360.0F;
      if (wrapped < 0.0F) {
         wrapped += 360.0F;
      }

      return wrapped;
   }

   private static float wrapDelta(float value) {
      float wrapped = value % 360.0F;
      if (wrapped >= 180.0F) {
         wrapped -= 360.0F;
      }

      if (wrapped < -180.0F) {
         wrapped += 360.0F;
      }

      return wrapped;
   }
}
