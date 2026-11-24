package com.verr1.taov.experimental_ai.weapon.legacy;

import com.verr1.taov.blocks.ai_air_weapon.AIWeaponBlockEntity;
import com.verr1.taov.experimental_ai.weapon.AirWeaponController;
import com.verr1.taov.experimental_ai.weapon.AirWeaponHandle;
import com.verr1.taov.experimental_ai.weapon.AirWeaponId;
import com.verr1.taov.experimental_ai.weapon.AirWeaponIds;
import com.verr1.taov.experimental_ai.weapon.AirWeaponMountSnapshot;
import com.verr1.taov.experimental_ai.weapon.AirWeaponPhysics;
import com.verr1.taov.experimental_ai.weapon.AirWeaponReadinessSnapshot;
import com.verr1.taov.experimental_ai.weapon.AirWeaponRole;
import com.verr1.taov.experimental_ai.weapon.AirWeaponView;
import com.verr1.taov.experimental_ai.weapon.definition.AirWeaponDefinition;
import com.verr1.taov.foundation.ai.context.weapon.IMultiTossableWeapon;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3dc;

public final class LegacyAIWeaponAdapter implements AirWeaponHandle, AirWeaponView, AirWeaponController {
   private final AIWeaponBlockEntity delegate;

   public LegacyAIWeaponAdapter(@NotNull AIWeaponBlockEntity delegate) {
      this.delegate = delegate;
   }

   @NotNull
   public static AirWeaponId idOf(@NotNull AIWeaponBlockEntity delegate) {
      return AirWeaponIds.fromBlockEntity(delegate);
   }

   @NotNull
   @Override
   public AirWeaponId id() {
      return idOf(this.delegate);
   }

   @NotNull
   @Override
   public String displayName() {
      String deviceName = this.delegate.deviceName();
      return deviceName != null && !deviceName.isBlank() ? deviceName : this.definition().displayName();
   }

   @NotNull
   @Override
   public AirWeaponRole role() {
      return this.definition().role();
   }

   @NotNull
   @Override
   public AirWeaponMountSnapshot mount() {
      return LegacyAirWeaponMountContexts.mountOf(this.delegate);
   }

   @NotNull
   @Override
   public AirWeaponReadinessSnapshot readiness() {
      return LegacyAirWeaponMountContexts.from(this.delegate, this.definition()).readiness();
   }

   @NotNull
   @Override
   public AirWeaponPhysics physics() {
      return LegacyAirWeaponModel.physics(this.delegate, this.delegate.currentWeapon());
   }

   @NotNull
   @Override
   public AirWeaponView view() {
      return this;
   }

   @NotNull
   @Override
   public AirWeaponController controller() {
      return this;
   }

   @Override
   public boolean tryFire() {
      IMultiTossableWeapon weapon = this.resolveWeapon();
      if (weapon != null && weapon.available()) {
         weapon.fire();
         return true;
      } else {
         return false;
      }
   }

   @Override
   public boolean tryFireAt(@NotNull Vector3dc directionInShip) {
      IMultiTossableWeapon weapon = this.resolveWeapon();
      if (weapon != null && weapon.available()) {
         if (directionInShip.lengthSquared() < 1.0E-8) {
            weapon.fire();
            return true;
         } else {
            weapon.fireAt(directionInShip);
            return true;
         }
      } else {
         return false;
      }
   }

   @Nullable
   private IMultiTossableWeapon resolveWeapon() {
      return this.delegate.get(IMultiTossableWeapon.class);
   }

   @NotNull
   private AirWeaponDefinition definition() {
      return LegacyAirWeaponModel.definition(this.delegate.currentWeapon());
   }
}
