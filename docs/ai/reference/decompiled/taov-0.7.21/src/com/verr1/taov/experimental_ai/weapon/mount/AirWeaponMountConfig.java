package com.verr1.taov.experimental_ai.weapon.mount;

import com.verr1.taov.experimental_ai.weapon.AirLaunchEnvelope;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public record AirWeaponMountConfig(
   Vector3d tossOffsetInShip,
   double muzzleVelocity,
   boolean addShipVelocity,
   boolean addShipAngularVelocity,
   double spread,
   boolean noGravity,
   int lifeTime,
   int maxRemain,
   int fireCooldownTicks,
   int reloadCooldownTicks,
   ItemStack fuzeItem,
   ItemStack tracerItem
) {
   public AirWeaponMountConfig(
      Vector3d tossOffsetInShip,
      double muzzleVelocity,
      boolean addShipVelocity,
      boolean addShipAngularVelocity,
      double spread,
      boolean noGravity,
      int lifeTime,
      int maxRemain,
      int fireCooldownTicks,
      int reloadCooldownTicks,
      ItemStack fuzeItem,
      ItemStack tracerItem
   ) {
      tossOffsetInShip = tossOffsetInShip == null ? new Vector3d() : new Vector3d(tossOffsetInShip);
      muzzleVelocity = Math.max(0.0, muzzleVelocity);
      spread = Math.max(0.0, spread);
      lifeTime = Math.max(0, lifeTime);
      maxRemain = Math.max(0, maxRemain);
      fireCooldownTicks = Math.max(0, fireCooldownTicks);
      reloadCooldownTicks = Math.max(0, reloadCooldownTicks);
      fuzeItem = copyItem(fuzeItem);
      tracerItem = copyItem(tracerItem);
      this.tossOffsetInShip = tossOffsetInShip;
      this.muzzleVelocity = muzzleVelocity;
      this.addShipVelocity = addShipVelocity;
      this.addShipAngularVelocity = addShipAngularVelocity;
      this.spread = spread;
      this.noGravity = noGravity;
      this.lifeTime = lifeTime;
      this.maxRemain = maxRemain;
      this.fireCooldownTicks = fireCooldownTicks;
      this.reloadCooldownTicks = reloadCooldownTicks;
      this.fuzeItem = fuzeItem;
      this.tracerItem = tracerItem;
   }

   public static AirWeaponMountConfig fromDefaults(@Nullable AirWeaponMountDefaults defaults) {
      AirWeaponMountDefaults resolved = defaults == null ? AirWeaponMountDefaults.standard() : defaults;
      return new AirWeaponMountConfig(
         new Vector3d(),
         resolved.muzzleVelocity(),
         resolved.addShipVelocity(),
         resolved.addShipAngularVelocity(),
         resolved.spread(),
         resolved.noGravity(),
         resolved.lifeTime(),
         resolved.maxRemain(),
         resolved.fireCooldownTicks(),
         resolved.reloadCooldownTicks(),
         ItemStack.f_41583_,
         ItemStack.f_41583_
      );
   }

   public AirLaunchEnvelope launchEnvelope() {
      return new AirLaunchEnvelope(this.muzzleVelocity, this.spread, this.addShipVelocity, this.addShipAngularVelocity);
   }

   public AirWeaponMountConfig withTossOffset(@Nullable Vector3dc value) {
      return new AirWeaponMountConfig(
         value == null ? new Vector3d() : new Vector3d(value),
         this.muzzleVelocity,
         this.addShipVelocity,
         this.addShipAngularVelocity,
         this.spread,
         this.noGravity,
         this.lifeTime,
         this.maxRemain,
         this.fireCooldownTicks,
         this.reloadCooldownTicks,
         this.fuzeItem,
         this.tracerItem
      );
   }

   private static ItemStack copyItem(@Nullable ItemStack stack) {
      return stack == null ? ItemStack.f_41583_ : stack.m_41777_();
   }
}
