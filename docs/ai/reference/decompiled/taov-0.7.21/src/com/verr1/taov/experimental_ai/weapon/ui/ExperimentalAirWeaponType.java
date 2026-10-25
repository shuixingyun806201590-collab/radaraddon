package com.verr1.taov.experimental_ai.weapon.ui;

import com.verr1.taov.foundation.client.api.TaovDescriptive;
import java.util.List;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

public enum ExperimentalAirWeaponType implements TaovDescriptive<ExperimentalAirWeaponType> {
   APHE_ROCKET("aphe_rocket", "APHE Rocket"),
   HE_ROCKET("he_rocket", "HE Rocket"),
   FLAK_AUTOCANNON("flak_autocannon", "Flak Autocannon"),
   AP_AUTOCANNON("ap_autocannon", "AP Autocannon"),
   APHE_BOMB("aphe_bomb", "APHE Bomb"),
   HE_BOMB("he_bomb", "HE Bomb"),
   TORPEDO("torpedo", "Torpedo"),
   APHE_BOUNCER("aphe_bouncer", "APHE Bouncer"),
   HE_BOUNCER("he_bouncer", "HE Bouncer"),
   AP_SHELL("ap_shell", "AP Shell"),
   HE_SHELL("he_shell", "HE Shell"),
   SOLID_SHOT("solid_shot", "Solid Shot"),
   AP_SHOT("ap_shot", "AP Shot"),
   EXTENDED_AP_SHOT("extended_ap_shot", "Extended AP Shot"),
   NORMAL_AP_SHELL("normal_ap_shell", "Normal AP Shell"),
   NORMAL_AP_SHOT("normal_ap_shot", "Normal AP Shot"),
   NORMAL_HE_SHELL("normal_he_shell", "Normal HE Shell"),
   NORMAL_SAP_SHELL("normal_sap_shell", "Normal SAP Shell");

   private final String definitionId;
   private final String displayName;

   private ExperimentalAirWeaponType(String definitionId, String displayName) {
      this.definitionId = definitionId;
      this.displayName = displayName;
   }

   @NotNull
   public String definitionId() {
      return this.definitionId;
   }

   @NotNull
   public static ExperimentalAirWeaponType fromDefinitionId(String definitionId) {
      if (definitionId != null) {
         String normalized = definitionId.trim().toLowerCase(Locale.ROOT);

         for (ExperimentalAirWeaponType value : values()) {
            if (value.definitionId.equals(normalized)) {
               return value;
            }
         }
      }

      return HE_ROCKET;
   }

   @NotNull
   @Override
   public Component asComponent() {
      return Component.m_237113_(this.displayName);
   }

   public List<Component> specific() {
      return List.of();
   }

   public ExperimentalAirWeaponType self() {
      return this;
   }

   public Class<ExperimentalAirWeaponType> clazz() {
      return ExperimentalAirWeaponType.class;
   }
}
