package com.verr1.taov.experimental_ai.weapon.definition;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class AirWeaponDefinitionRegistry {
   private final Map<String, AirWeaponDefinition> byId = new LinkedHashMap<>();
   private final Map<String, AirWeaponDefinition> byAlias = new LinkedHashMap<>();

   @NotNull
   public AirWeaponDefinition register(@NotNull AirWeaponDefinition definition, String... aliases) {
      this.byId.put(normalize(definition.id()), definition);
      this.byAlias.put(normalize(definition.id()), definition);
      if (aliases != null) {
         for (String alias : aliases) {
            if (alias != null && !alias.isBlank()) {
               this.byAlias.put(normalize(alias), definition);
            }
         }
      }

      return definition;
   }

   @Nullable
   public AirWeaponDefinition get(String idOrAlias) {
      return idOrAlias != null && !idOrAlias.isBlank() ? this.byAlias.get(normalize(idOrAlias)) : null;
   }

   @NotNull
   public Optional<AirWeaponDefinition> find(String idOrAlias) {
      return Optional.ofNullable(this.get(idOrAlias));
   }

   @NotNull
   public AirWeaponDefinition require(String idOrAlias) {
      return this.get(idOrAlias);
   }

   @NotNull
   public List<AirWeaponDefinition> all() {
      return List.copyOf(new ArrayList<>(this.byId.values()));
   }

   public boolean contains(String idOrAlias) {
      return this.get(idOrAlias) != null;
   }

   @NotNull
   private static String normalize(String value) {
      return value.trim().toLowerCase(Locale.ROOT);
   }
}
