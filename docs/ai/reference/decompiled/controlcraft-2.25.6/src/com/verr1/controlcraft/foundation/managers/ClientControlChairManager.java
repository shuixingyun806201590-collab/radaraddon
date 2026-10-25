package com.verr1.controlcraft.foundation.managers;

import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import com.verr1.controlcraft.content.blocks.controlchair.ControlChairBlock;
import com.verr1.controlcraft.content.blocks.controlchair.ControlChairBlockEntity;
import com.verr1.controlcraft.content.gui.screens.ControlChairBindingsScreen;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.input.ControlChairClientInput;
import com.verr1.controlcraft.mixin.accessor.MouseHandlerAccessor;
import com.verr1.controlcraft.registry.ControlCraftAllKeyBindings;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.controlcraft.utils.VSAccessUtils;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.valkyrienskies.core.api.ships.ClientShip;
import org.valkyrienskies.core.api.ships.properties.ShipTransform;
import org.valkyrienskies.mod.common.entity.ShipMountedToData;

@OnlyIn(Dist.CLIENT)
public final class ClientControlChairManager {
   private static volatile ClientControlChairManager.Snapshot SNAPSHOT = ClientControlChairManager.Snapshot.inactive();
   @Nullable
   private static WorldBlockPos activeChairPos = null;
   private static boolean inputCaptured = false;
   private static boolean viewLockActive = false;
   private static float lockedYaw = 0.0F;
   private static float lockedPitch = 0.0F;
   private static float latestViewYaw = 0.0F;
   private static float latestViewPitch = 0.0F;
   private static float latestWorldYaw = 0.0F;
   private static float latestWorldPitch = 0.0F;
   private static boolean hasActiveChair = false;
   private static boolean lastEffectiveAbsolute = false;

   private ClientControlChairManager() {
   }

   public static void tick() {
      sampleViewState();
      Minecraft minecraft = Minecraft.m_91087_();
      LocalPlayer player = minecraft.f_91074_;
      WorldBlockPos nextChairPos = currentChairPos(player);
      boolean chairChanged = !Objects.equals(activeChairPos, nextChairPos);
      if (chairChanged) {
         resetAllInputStates();
         activeChairPos = nextChairPos;
         inputCaptured = false;
         viewLockActive = false;
         captureCurrentViewAsLocked();
      }

      if (activeChairPos == null) {
         drainChairClicks();
      } else {
         while (((KeyMapping)ControlCraftAllKeyBindings.TOGGLE_CONTROL_CHAIR_INPUT.get()).m_90859_()) {
            setInputCaptured(!inputCaptured);
         }

         while (((KeyMapping)ControlCraftAllKeyBindings.TOGGLE_CONTROL_CHAIR_VIEW_LOCK.get()).m_90859_()) {
            toggleViewLockFromInput();
         }

         while (((KeyMapping)ControlCraftAllKeyBindings.RESET_CONTROL_CHAIR_VIEW.get()).m_90859_()) {
            resetViewToChairFacingFromInput();
         }

         while (((KeyMapping)ControlCraftAllKeyBindings.OPEN_CONTROL_CHAIR_BINDINGS.get()).m_90859_()) {
            openBindingsScreenFromInput();
         }
      }

      boolean nextHasActiveChair = activeChairPos != null;
      if (nextHasActiveChair && viewLockActive && !supportsViewLock()) {
         viewLockActive = false;
      }

      if (nextHasActiveChair && viewLockActive) {
         applyLockedView();
      }

      boolean effectiveAbsolute = nextHasActiveChair && useAbsoluteMountedView();
      if (nextHasActiveChair && (chairChanged || lastEffectiveAbsolute != effectiveAbsolute)) {
         reconcilePlayerRotation(effectiveAbsolute);
      }

      hasActiveChair = nextHasActiveChair;
      lastEffectiveAbsolute = effectiveAbsolute;
      publishSnapshot();
   }

   public static void captureViewFromMainCamera() {
      sampleViewState();
      publishSnapshot();
   }

   public static boolean hasActiveChair() {
      return activeChairPos != null;
   }

   public static boolean isInputCaptured() {
      return hasActiveChair() && inputCaptured;
   }

   public static boolean isViewLockActive() {
      return hasActiveChair() && viewLockActive;
   }

   public static boolean shouldCancelMouseTurn() {
      return isViewLockActive();
   }

   public static boolean shouldOverrideMountedCamera() {
      return hasActiveChair() && (useAbsoluteMountedView() || isThirdPersonCamera());
   }

   public static ClientControlChairManager.Snapshot snapshot() {
      return SNAPSHOT;
   }

   @Nullable
   public static ShipMountedToData mountedData(float partialTicks) {
      LocalPlayer player = Minecraft.m_91087_().f_91074_;
      return player != null && hasActiveChair() ? VSAccessUtils.getShipMountedToData(player, partialTicks) : null;
   }

   public static boolean isReservedKey(int key, int scanCode) {
      return ((KeyMapping)ControlCraftAllKeyBindings.TOGGLE_CONTROL_CHAIR_INPUT.get()).m_90832_(key, scanCode)
         || ((KeyMapping)ControlCraftAllKeyBindings.TOGGLE_CONTROL_CHAIR_VIEW_LOCK.get()).m_90832_(key, scanCode)
         || ((KeyMapping)ControlCraftAllKeyBindings.RESET_CONTROL_CHAIR_VIEW.get()).m_90832_(key, scanCode)
         || ((KeyMapping)ControlCraftAllKeyBindings.OPEN_CONTROL_CHAIR_BINDINGS.get()).m_90832_(key, scanCode);
   }

   public static void applyLockedView() {
      if (isViewLockActive()) {
         LocalPlayer player = Minecraft.m_91087_().f_91074_;
         if (player != null) {
            setPlayerView(player, lockedPitch, lockedYaw);
         }
      }
   }

   @Nullable
   public static ControlChairBlockEntity getActiveChairBlockEntity() {
      Minecraft minecraft = Minecraft.m_91087_();
      if (activeChairPos != null && minecraft.f_91073_ != null) {
         BlockEntity var2 = minecraft.f_91073_.m_7702_(activeChairPos.pos());
         return var2 instanceof ControlChairBlockEntity ? (ControlChairBlockEntity)var2 : null;
      } else {
         return null;
      }
   }

   private static void setInputCaptured(boolean inputCaptured) {
      resetAllInputStates();
      ClientControlChairManager.inputCaptured = inputCaptured;
      showActionBar(
         Component.m_237113_("Control Chair Input: ")
            .m_7220_(
               Component.m_237113_(inputCaptured ? "Captured" : "Vanilla")
                  .m_130938_(style -> style.m_131140_(inputCaptured ? ChatFormatting.GREEN : ChatFormatting.YELLOW))
            )
      );
   }

   private static void setViewLockActive(boolean viewLockActive) {
      if (ClientControlChairManager.viewLockActive != viewLockActive) {
         ClientControlChairManager.viewLockActive = viewLockActive;
         if (viewLockActive) {
            captureCurrentViewAsLocked();
            applyLockedView();
         }

         showActionBar(
            Component.m_237113_("Control Chair View Lock: ")
               .m_7220_(
                  Component.m_237113_(viewLockActive ? "Locked" : "Free Look")
                     .m_130938_(style -> style.m_131140_(viewLockActive ? ChatFormatting.AQUA : ChatFormatting.YELLOW))
               )
         );
      }
   }

   private static void toggleViewLockFromInput() {
      if (!supportsViewLock()) {
         if (viewLockActive) {
            viewLockActive = false;
         }

         showActionBar(
            Component.m_237113_("Control Chair View Lock: ")
               .m_7220_(Component.m_237113_("Unavailable In Absolute View").m_130938_(style -> style.m_131140_(ChatFormatting.RED)))
         );
      } else {
         setViewLockActive(!viewLockActive);
      }
   }

   private static void resetViewToChairFacingFromInput() {
      if (!supportsViewLock()) {
         showActionBar(
            Component.m_237113_("Control Chair View Reset: ")
               .m_7220_(Component.m_237113_("Unavailable In Absolute View").m_130938_(style -> style.m_131140_(ChatFormatting.RED)))
         );
      } else {
         ClientControlChairManager.Angles chairFacing = chairFacingAngles();
         if (chairFacing != null) {
            LocalPlayer player = Minecraft.m_91087_().f_91074_;
            if (player != null) {
               setPlayerView(player, chairFacing.pitch(), chairFacing.yaw());
               latestViewYaw = chairFacing.yaw();
               latestViewPitch = chairFacing.pitch();
               if (viewLockActive) {
                  lockedYaw = chairFacing.yaw();
                  lockedPitch = chairFacing.pitch();
               }

               showActionBar(
                  Component.m_237113_("Control Chair View: ")
                     .m_7220_(Component.m_237113_("Reset To Chair Facing").m_130938_(style -> style.m_131140_(ChatFormatting.AQUA)))
               );
            }
         }
      }
   }

   private static void openBindingsScreenFromInput() {
      Minecraft minecraft = Minecraft.m_91087_();
      if (minecraft.f_91080_ == null) {
         resetAllInputStates();
         minecraft.m_91152_(new ControlChairBindingsScreen());
      }
   }

   private static void drainChairClicks() {
      while (((KeyMapping)ControlCraftAllKeyBindings.TOGGLE_CONTROL_CHAIR_INPUT.get()).m_90859_()) {
      }

      while (((KeyMapping)ControlCraftAllKeyBindings.TOGGLE_CONTROL_CHAIR_VIEW_LOCK.get()).m_90859_()) {
      }

      while (((KeyMapping)ControlCraftAllKeyBindings.RESET_CONTROL_CHAIR_VIEW.get()).m_90859_()) {
      }

      while (((KeyMapping)ControlCraftAllKeyBindings.OPEN_CONTROL_CHAIR_BINDINGS.get()).m_90859_()) {
      }
   }

   private static void publishSnapshot() {
      Minecraft minecraft = Minecraft.m_91087_();
      boolean activeForSender = hasActiveChair
         && minecraft.f_91074_ != null
         && minecraft.f_91073_ != null
         && minecraft.m_91403_() != null
         && minecraft.f_91080_ == null
         && minecraft.m_91302_()
         && !minecraft.m_91104_();
      if (!hasActiveChair) {
         SNAPSHOT = ClientControlChairManager.Snapshot.inactive();
      } else {
         SNAPSHOT = new ClientControlChairManager.Snapshot(
            activeForSender,
            activeChairPos,
            inputCaptured,
            viewLockActive,
            latestViewYaw,
            latestViewPitch,
            isServerThirdPersonView(),
            computeMouseRateScale(minecraft),
            (Boolean)minecraft.f_91066_.m_231820_().m_231551_()
         );
      }
   }

   private static void sampleViewState() {
      Minecraft minecraft = Minecraft.m_91087_();
      LocalPlayer player = minecraft.f_91074_;
      if (player != null && minecraft.f_91073_ != null) {
         latestViewYaw = player.m_146908_();
         latestViewPitch = Mth.m_14036_(player.m_146909_(), -90.0F, 90.0F);
         Vector3f lookVector = minecraft.f_91063_.m_109153_().m_253058_();
         latestWorldYaw = (float)MathUtils.angleReset(Math.toDegrees(Math.atan2((double)(-lookVector.x), (double)lookVector.z)));
         latestWorldPitch = (float)Mth.m_14008_(Math.toDegrees(Math.asin((double)(-lookVector.y))), -90.0, 90.0);
      }
   }

   private static void captureCurrentViewAsLocked() {
      lockedYaw = latestViewYaw;
      lockedPitch = latestViewPitch;
   }

   @Nullable
   private static ClientControlChairManager.Angles chairFacingAngles() {
      ControlChairBlockEntity chair = getActiveChairBlockEntity();
      if (chair == null) {
         return null;
      } else {
         Vector3d forward = chair.transformRotation(isThirdPersonCamera()) ? chair.frontLocal() : chair.front();
         return forward.lengthSquared() < 1.0E-6 ? null : anglesFromForward(forward.normalize());
      }
   }

   private static boolean useAbsoluteMountedView() {
      ControlChairBlockEntity activeChair = getActiveChairBlockEntity();
      return activeChair == null ? false : !activeChair.transformRotation(isThirdPersonCamera());
   }

   private static boolean supportsViewLock() {
      ControlChairBlockEntity activeChair = getActiveChairBlockEntity();
      return activeChair == null ? false : activeChair.transformRotation(isThirdPersonCamera());
   }

   private static boolean isThirdPersonCamera() {
      CameraType cameraType = Minecraft.m_91087_().f_91066_.m_92176_();
      return !cameraType.m_90612_();
   }

   private static boolean isServerThirdPersonView() {
      return Minecraft.m_91087_().f_91066_.m_92176_() == CameraType.THIRD_PERSON_BACK;
   }

   private static void reconcilePlayerRotation(boolean absoluteView) {
      LocalPlayer player = Minecraft.m_91087_().f_91074_;
      if (player != null) {
         if (viewLockActive) {
            setPlayerView(player, lockedPitch, lockedYaw);
         } else if (absoluteView) {
            setPlayerView(player, latestWorldPitch, latestWorldYaw);
            latestViewYaw = latestWorldYaw;
            latestViewPitch = latestWorldPitch;
         } else {
            ShipMountedToData mountedData = mountedData(1.0F);
            if (mountedData == null) {
               setPlayerView(player, latestWorldPitch, latestWorldYaw);
               latestViewYaw = latestWorldYaw;
               latestViewPitch = latestWorldPitch;
            } else {
               Quaterniond shipRotation = Optional.ofNullable(mountedData.getShipMountedTo())
                  .filter(ClientShip.class::isInstance)
                  .map(ClientShip.class::cast)
                  .<ShipTransform>map(ClientShip::getRenderTransform)
                  .map(transform -> new Quaterniond(transform.getShipToWorldRotation()))
                  .orElseGet(Quaterniond::new);
               Vector3d localForward = shipRotation.conjugate(new Quaterniond())
                  .transform(forwardFromAngles(latestWorldYaw, latestWorldPitch), new Vector3d())
                  .normalize();
               ClientControlChairManager.Angles localAngles = anglesFromForward(localForward);
               setPlayerView(player, localAngles.pitch(), localAngles.yaw());
               latestViewYaw = localAngles.yaw();
               latestViewPitch = localAngles.pitch();
            }
         }
      }
   }

   private static void setPlayerView(LocalPlayer player, float pitch, float yaw) {
      player.m_146926_(pitch);
      player.m_146922_(yaw);
      player.f_19860_ = pitch;
      player.f_19859_ = yaw;
      player.f_20885_ = yaw;
      player.f_20886_ = yaw;
      player.f_20883_ = yaw;
      player.f_20884_ = yaw;
      player.f_108586_ = pitch;
      player.f_108585_ = yaw;
      player.f_108588_ = pitch;
      player.f_108587_ = yaw;
   }

   private static Vector3d forwardFromAngles(float yaw, float pitch) {
      return new Quaterniond()
         .rotateY(Math.toRadians((double)(-yaw)))
         .rotateX(Math.toRadians((double)pitch))
         .transform(new Vector3d(0.0, 0.0, 1.0))
         .normalize();
   }

   private static ClientControlChairManager.Angles anglesFromForward(Vector3d forward) {
      float yaw = (float)MathUtils.angleReset(Math.toDegrees(Math.atan2(-forward.x(), forward.z())));
      float pitch = (float)Mth.m_14008_(Math.toDegrees(Math.asin(-forward.y())), -90.0, 90.0);
      return new ClientControlChairManager.Angles(yaw, pitch);
   }

   private static double computeMouseRateScale(Minecraft minecraft) {
      double d4 = (Double)minecraft.f_91066_.m_231964_().m_231551_() * 0.6 + 0.2;
      double d5 = d4 * d4 * d4;
      double sensitivityScale = d5 * 8.0;
      if (minecraft.f_91074_ != null && minecraft.f_91066_.m_92176_().m_90612_() && minecraft.f_91074_.m_150108_()) {
         sensitivityScale = d5;
      }

      return sensitivityScale;
   }

   private static void resetAllInputStates() {
      ControlChairClientInput.clearCapturedInputState();
      Minecraft minecraft = Minecraft.m_91087_();
      KeyMapping.m_90847_();
      KeyMapping.m_289723_();
      if (minecraft.f_91067_ instanceof MouseHandlerAccessor accessor) {
         accessor.controlCraft$setLeftPressed(false);
         accessor.controlCraft$setMiddlePressed(false);
         accessor.controlCraft$setRightPressed(false);
      }
   }

   private static void showActionBar(Component message) {
      LocalPlayer player = Minecraft.m_91087_().f_91074_;
      if (player != null) {
         player.m_5661_(message, true);
      }
   }

   @Nullable
   private static WorldBlockPos currentChairPos(@Nullable LocalPlayer player) {
      if (player == null) {
         return null;
      } else {
         Entity vehicle = player.m_20202_();
         if (!(vehicle instanceof SeatEntity)) {
            return null;
         } else {
            return !(player.m_9236_().m_8055_(vehicle.m_20183_()).m_60734_() instanceof ControlChairBlock)
               ? null
               : WorldBlockPos.of(player.m_9236_(), vehicle.m_20183_());
         }
      }
   }

   private static record Angles(float yaw, float pitch) {
   }

   public static record Snapshot(
      boolean active,
      @Nullable WorldBlockPos chairPos,
      boolean acceptingInput,
      boolean viewLockActive,
      float viewYaw,
      float viewPitch,
      boolean thirdPersonView,
      double mouseSensitivityScale,
      boolean invertY
   ) {
      private static ClientControlChairManager.Snapshot inactive() {
         return new ClientControlChairManager.Snapshot(false, null, false, false, 0.0F, 0.0F, false, 0.0, false);
      }
   }
}
