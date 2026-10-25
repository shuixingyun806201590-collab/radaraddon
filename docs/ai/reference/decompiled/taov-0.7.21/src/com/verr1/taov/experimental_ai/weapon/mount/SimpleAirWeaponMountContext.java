package com.verr1.taov.experimental_ai.weapon.mount;

import com.verr1.taov.experimental_ai.weapon.AirWeaponMountSnapshot;
import com.verr1.taov.experimental_ai.weapon.definition.AirWeaponDefinition;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

public record SimpleAirWeaponMountContext(
   AirWeaponDefinition definition,
   AirWeaponMountConfig config,
   AirWeaponMountState state,
   AirWeaponMountSnapshot mount,
   ServerLevel level,
   AirWeaponFirePolicy firePolicy,
   Object delegate,
   long shipId
) implements AirWeaponMountContext {
   public SimpleAirWeaponMountContext(
      AirWeaponDefinition definition,
      AirWeaponMountConfig config,
      AirWeaponMountState state,
      AirWeaponMountSnapshot mount,
      ServerLevel level,
      AirWeaponFirePolicy firePolicy,
      Object delegate,
      long shipId
   ) {
      if (definition == null) {
         throw new IllegalArgumentException("definition cannot be null");
      } else if (config == null) {
         throw new IllegalArgumentException("config cannot be null");
      } else if (state == null) {
         throw new IllegalArgumentException("state cannot be null");
      } else if (mount == null) {
         throw new IllegalArgumentException("mount cannot be null");
      } else if (level == null) {
         throw new IllegalArgumentException("level cannot be null");
      } else if (firePolicy == null) {
         throw new IllegalArgumentException("firePolicy cannot be null");
      } else {
         this.definition = definition;
         this.config = config;
         this.state = state;
         this.mount = mount;
         this.level = level;
         this.firePolicy = firePolicy;
         this.delegate = delegate;
         this.shipId = shipId;
      }
   }

   @Nullable
   @Override
   public <T> T delegate(Class<T> type) {
      return type != null && type.isInstance(this.delegate) ? type.cast(this.delegate) : null;
   }
}
