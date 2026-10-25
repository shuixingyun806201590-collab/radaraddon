package com.verr1.taov.experimental_naval.weapon.block;

import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.experimental_naval.weapon.NavalBatteryController;
import com.verr1.taov.experimental_naval.weapon.NavalBatteryHandle;
import com.verr1.taov.experimental_naval.weapon.NavalBatteryId;
import com.verr1.taov.experimental_naval.weapon.NavalBatteryView;
import com.verr1.taov.experimental_naval.weapon.NavalWeaponRole;
import com.verr1.taov.experimental_naval.weapon.ballistics.NavalWeaponBallistics;
import com.verr1.taov.experimental_naval.weapon.ballistics.NavalWeaponBallisticsProfile;
import com.verr1.taov.experimental_naval.weapon.feedback.NavalBatteryFeedback;
import com.verr1.taov.experimental_naval.weapon.impl.DefaultNavalBatteryView;
import com.verr1.taov.experimental_naval.weapon.mount.NavalBatteryAutonomyLevel;
import com.verr1.taov.experimental_naval.weapon.mount.NavalBatteryAutonomySnapshot;
import com.verr1.taov.experimental_naval.weapon.mount.NavalBatteryMountSnapshot;
import com.verr1.taov.experimental_naval.weapon.mount.NavalBatteryReadinessSnapshot;
import com.verr1.taov.experimental_naval.weapon.order.NavalBatteryOrder;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;

public abstract class AbstractNavalBatteryBlockEntity extends TaovBlockEntityBase implements NavalBatteryHandle {
   private final NavalBatteryController controller = new AbstractNavalBatteryBlockEntity.Controller();
   private String batterySlotKey;
   private String batteryDisplayName;
   private NavalWeaponRole batteryRole = NavalWeaponRole.UTILITY;
   private NavalBatteryOrder currentOrder = NavalBatteryOrder.idle();
   private NavalBatteryFeedback currentFeedback = NavalBatteryFeedback.idle();

   protected AbstractNavalBatteryBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.batterySlotKey = "battery@" + pos.m_123344_();
      this.batteryDisplayName = this.batterySlotKey;
   }

   @Override
   public void lazyTickServer() {
      super.lazyTickServer();
      this.activeJoinAI();
   }

   @NotNull
   @Override
   public NavalBatteryView view() {
      return new DefaultNavalBatteryView(
         this.id(), this.batteryDisplayName, this.batteryRole, this.mountSnapshot(), this.readinessSnapshot(), this.ballistics(), this.autonomy()
      );
   }

   @NotNull
   @Override
   public NavalBatteryController controller() {
      return this.controller;
   }

   @NotNull
   @Override
   public NavalBatteryFeedback feedback() {
      return this.currentFeedback;
   }

   @NotNull
   @Override
   public NavalBatteryId id() {
      return NavalBatteryId.of(this.getShipOrGroundID(), this.batterySlotKey);
   }

   @NotNull
   public NavalBatteryOrder currentOrder() {
      return this.currentOrder;
   }

   protected void setBatterySlotKey(@NotNull String batterySlotKey) {
      if (!batterySlotKey.isBlank()) {
         this.batterySlotKey = batterySlotKey;
      }
   }

   protected void setBatteryDisplayName(@NotNull String batteryDisplayName) {
      if (!batteryDisplayName.isBlank()) {
         this.batteryDisplayName = batteryDisplayName;
      }
   }

   protected void setBatteryRole(@NotNull NavalWeaponRole batteryRole) {
      this.batteryRole = batteryRole == null ? NavalWeaponRole.UTILITY : batteryRole;
   }

   protected void updateFeedback(@NotNull NavalBatteryFeedback feedback) {
      this.currentFeedback = feedback == null ? NavalBatteryFeedback.idle() : feedback;
   }

   protected boolean canAcceptOrder(@NotNull NavalBatteryOrder order) {
      return !order.isIdle();
   }

   protected boolean onOrderAccepted(@NotNull NavalBatteryOrder order) {
      this.currentOrder = order;
      return true;
   }

   protected void onOrderCleared(@NotNull String reason) {
      this.currentOrder = NavalBatteryOrder.idle();
      this.currentFeedback = NavalBatteryFeedback.cleared(reason);
   }

   @NotNull
   protected NavalBatteryAutonomySnapshot autonomy() {
      return new NavalBatteryAutonomySnapshot(NavalBatteryAutonomyLevel.AUTO_FIRE, NavalBatteryAutonomyLevel.AUTO_AIM, true, true, false);
   }

   @NotNull
   protected NavalWeaponBallistics ballistics() {
      return NavalWeaponBallisticsProfile.unknown();
   }

   @NotNull
   protected abstract NavalBatteryMountSnapshot mountSnapshot();

   @NotNull
   protected abstract NavalBatteryReadinessSnapshot readinessSnapshot();

   private final class Controller implements NavalBatteryController {
      @NotNull
      @Override
      public NavalBatteryId id() {
         return AbstractNavalBatteryBlockEntity.this.id();
      }

      @NotNull
      @Override
      public NavalBatteryOrder currentOrder() {
         return AbstractNavalBatteryBlockEntity.this.currentOrder();
      }

      @NotNull
      @Override
      public NavalBatteryFeedback feedback() {
         return AbstractNavalBatteryBlockEntity.this.feedback();
      }

      @Override
      public boolean acceptOrder(@NotNull NavalBatteryOrder order) {
         return !AbstractNavalBatteryBlockEntity.this.canAcceptOrder(order) ? false : AbstractNavalBatteryBlockEntity.this.onOrderAccepted(order);
      }

      @Override
      public void clearOrder(@NotNull String reason) {
         AbstractNavalBatteryBlockEntity.this.onOrderCleared(reason);
      }
   }
}
