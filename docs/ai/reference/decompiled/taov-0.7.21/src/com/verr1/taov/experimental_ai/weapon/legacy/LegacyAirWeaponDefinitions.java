package com.verr1.taov.experimental_ai.weapon.legacy;

import com.verr1.taov.blocks.ai_air_weapon.AIWeaponEnum;
import com.verr1.taov.experimental_ai.weapon.definition.AirWeaponDefinition;
import com.verr1.taov.experimental_ai.weapon.definition.AirWeaponDefinitionRegistry;
import java.util.Locale;
import java.util.Optional;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public final class LegacyAirWeaponDefinitions {
   private static final AirWeaponDefinitionRegistry REGISTRY = createRegistry();

   private LegacyAirWeaponDefinitions() {
   }

   @NotNull
   public static AirWeaponDefinitionRegistry registry() {
      return REGISTRY;
   }

   @Nullable
   public static AirWeaponDefinition get(@Nullable AIWeaponEnum legacyType) {
      return legacyType == null ? null : REGISTRY.get(legacyType.name());
   }

   @NotNull
   public static AirWeaponDefinition require(@NotNull AIWeaponEnum legacyType) {
      return get(legacyType);
   }

   @NotNull
   public static Optional<AirWeaponDefinition> find(@Nullable AIWeaponEnum legacyType) {
      return Optional.ofNullable(get(legacyType));
   }

   private static AirWeaponDefinitionRegistry createRegistry() {
      AirWeaponDefinitionRegistry registry = new AirWeaponDefinitionRegistry();

      for (AIWeaponEnum legacyType : AIWeaponEnum.values()) {
         AirWeaponDefinition definition = LegacyAirWeaponDefinitionFactory.from(legacyType);
         String normalized = legacyType.name().toLowerCase(Locale.ROOT);
         registry.register(definition, legacyType.name(), normalized, definition.id(), "legacy:" + legacyType.name(), "legacy:" + normalized);
      }

      return registry;
   }
}
