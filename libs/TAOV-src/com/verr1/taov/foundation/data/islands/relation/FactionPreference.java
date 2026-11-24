package com.verr1.taov.foundation.data.islands.relation;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;

public enum FactionPreference {
   PACIFISM {
      @Override
      public boolean isPeaceful() {
         return true;
      }

      @Override
      public double salesPriceModifier() {
         return 0.85;
      }

      @Override
      public double militaryModifier() {
         return 0.8;
      }

      @Override
      public double shipRecruitModifier() {
         return 0.6;
      }
   },
   MARTIAL {
      @Override
      public double salesPriceModifier() {
         return 0.85;
      }

      @Override
      public double pirateLootModifier() {
         return 1.1;
      }

      @Override
      public double militaryModifier() {
         return 1.2;
      }

      @Override
      public double enemyStrengthModifier() {
         return 1.25;
      }

      @Override
      public double shipRecruitModifier() {
         return 1.05;
      }

      @Override
      public double shipPriceModifier() {
         return 0.8;
      }

      @Override
      public double agricultureModifier() {
         return 0.9;
      }

      @Override
      public int additionalAIsInBattle() {
         return 1;
      }
   },
   COMMERCIAL {
      @Override
      public double salesPriceModifier() {
         return 1.25;
      }

      @Override
      public double pirateLootModifier() {
         return 0.9;
      }

      @Override
      public double militaryModifier() {
         return 0.8;
      }

      @Override
      public double shipRecruitModifier() {
         return 0.9;
      }

      @Override
      public double productionModifier() {
         return 0.9;
      }
   },
   TECHNICAL {
      @Override
      public double techModifier() {
         return 1.2;
      }

      @Override
      public double productionModifier() {
         return 1.05;
      }

      @Override
      public double militaryModifier() {
         return 1.1;
      }

      @Override
      public double enemyStrengthModifier() {
         return 1.05;
      }

      @Override
      public double shipRecruitModifier() {
         return 1.25;
      }

      @Override
      public double shipPriceModifier() {
         return 1.4;
      }

      @Override
      public double developmentModifier() {
         return 0.9;
      }

      @Override
      public double pirateLootModifier() {
         return 0.9;
      }
   },
   ADVENTUROUS {
      @Override
      public double pirateLootModifier() {
         return 1.25;
      }

      @Override
      public double factionLootModifier() {
         return 0.75;
      }

      @Override
      public double techModifier() {
         return 0.9;
      }

      @Override
      public double shipRecruitModifier() {
         return 0.95;
      }

      @Override
      public double shipPriceModifier() {
         return 0.95;
      }

      @Override
      public double productionModifier() {
         return 0.9;
      }

      @Override
      public int additionalAIsInBattle() {
         return -1;
      }
   },
   INDUSTRIAL {
      @Override
      public double salesPriceModifier() {
         return 0.85;
      }

      @Override
      public double militaryModifier() {
         return 1.1;
      }

      @Override
      public double shipRecruitModifier() {
         return 1.05;
      }

      @Override
      public double productionModifier() {
         return 1.2;
      }

      @Override
      public double shipPriceModifier() {
         return 0.95;
      }

      @Override
      public double techModifier() {
         return 1.05;
      }

      @Override
      public double agricultureModifier() {
         return 0.8;
      }
   },
   IMPERIAL {
      @Override
      public double factionLootModifier() {
         return 1.15;
      }

      @Override
      public double developmentModifier() {
         return 1.2;
      }

      @Override
      public double techModifier() {
         return 0.9;
      }

      @Override
      public double agricultureModifier() {
         return 1.05;
      }

      @Override
      public double productionModifier() {
         return 0.9;
      }
   },
   RAIDER {
      @Override
      public double salesPriceModifier() {
         return 0.9;
      }

      @Override
      public double pirateLootModifier() {
         return 1.2;
      }

      @Override
      public double factionLootModifier() {
         return 1.4;
      }

      @Override
      public double enemyStrengthModifier() {
         return 1.2;
      }

      @Override
      public double shipRecruitModifier() {
         return 0.6;
      }

      @Override
      public double shipPriceModifier() {
         return 0.7;
      }

      @Override
      public double techModifier() {
         return 0.9;
      }

      @Override
      public double developmentModifier() {
         return 0.8;
      }

      @Override
      public int additionalAIsInBattle() {
         return 2;
      }
   },
   NOTHING {
   };

   public List<Component> getDescription() {
      List<Component> description = new ArrayList<>();
      description.add(Component.m_237115_("screen.taov_core.faction.preference." + this.name().toLowerCase() + ".desc"));
      description.add(Component.m_237115_("screen.taov_core.faction.preference.ally"));
      if (this.isPeaceful()) {
         description.add(Component.m_237115_("screen.taov_core.faction.preference.desc.peaceful"));
      }

      if (Math.abs(this.salesPriceModifier() - 1.0) > 0.01) {
         description.add(
            Component.m_237110_(
               "screen.taov_core.faction.preference.desc.salesModifier", new Object[]{String.format("%+.0f", (this.salesPriceModifier() - 1.0) * 100.0)}
            )
         );
      }

      if (Math.abs(this.pirateLootModifier() - 1.0) > 0.01) {
         description.add(
            Component.m_237110_(
               "screen.taov_core.faction.preference.desc.pirateLootModifier", new Object[]{String.format("%+.0f", (this.pirateLootModifier() - 1.0) * 100.0)}
            )
         );
      }

      if (Math.abs(this.factionLootModifier() - 1.0) > 0.01) {
         description.add(
            Component.m_237110_(
               "screen.taov_core.faction.preference.desc.factionLootModifier", new Object[]{String.format("%+.0f", (this.factionLootModifier() - 1.0) * 100.0)}
            )
         );
      }

      if (Math.abs(this.militaryModifier() - 1.0) > 0.01) {
         description.add(
            Component.m_237110_(
               "screen.taov_core.faction.preference.desc.militaryModifier", new Object[]{String.format("%+.0f", (this.militaryModifier() - 1.0) * 100.0)}
            )
         );
      }

      if (Math.abs(this.enemyStrengthModifier() - 1.0) > 0.01) {
         description.add(
            Component.m_237110_(
               "screen.taov_core.faction.preference.desc.enemyStrengthModifier",
               new Object[]{String.format("%+.0f", (this.enemyStrengthModifier() - 1.0) * 100.0)}
            )
         );
      }

      if (Math.abs(this.shipRecruitModifier() - 1.0) > 0.01) {
         description.add(
            Component.m_237110_(
               "screen.taov_core.faction.preference.desc.shipRecruitModifier", new Object[]{String.format("%+.0f", (this.shipRecruitModifier() - 1.0) * 100.0)}
            )
         );
      }

      if (Math.abs(this.shipPriceModifier() - 1.0) > 0.01) {
         description.add(
            Component.m_237110_(
               "screen.taov_core.faction.preference.desc.shipPriceModifier", new Object[]{String.format("%+.0f", (this.shipPriceModifier() - 1.0) * 100.0)}
            )
         );
      }

      if (Math.abs(this.techModifier() - 1.0) > 0.01) {
         description.add(
            Component.m_237110_(
               "screen.taov_core.faction.preference.desc.techModifier", new Object[]{String.format("%+.0f", (this.techModifier() - 1.0) * 100.0)}
            )
         );
      }

      if (Math.abs(this.developmentModifier() - 1.0) > 0.01) {
         description.add(
            Component.m_237110_(
               "screen.taov_core.faction.preference.desc.developmentModifier", new Object[]{String.format("%+.0f", (this.developmentModifier() - 1.0) * 100.0)}
            )
         );
      }

      if (Math.abs(this.productionModifier() - 1.0) > 0.01) {
         description.add(
            Component.m_237110_(
               "screen.taov_core.faction.preference.desc.productionModifier", new Object[]{String.format("%+.0f", (this.productionModifier() - 1.0) * 100.0)}
            )
         );
      }

      if (Math.abs(this.agricultureModifier() - 1.0) > 0.01) {
         description.add(
            Component.m_237110_(
               "screen.taov_core.faction.preference.desc.agricultureModifier", new Object[]{String.format("%+.0f", (this.agricultureModifier() - 1.0) * 100.0)}
            )
         );
      }

      if ((double)Math.abs(this.additionalAIsInBattle()) > 0.01) {
         description.add(
            Component.m_237110_(
               "screen.taov_core.faction.preference.desc.additionalAIsInBattle", new Object[]{String.format("%+d", this.additionalAIsInBattle())}
            )
         );
      }

      return description;
   }

   public boolean isPeaceful() {
      return false;
   }

   public double salesPriceModifier() {
      return 1.0;
   }

   public double pirateLootModifier() {
      return 1.0;
   }

   public double factionLootModifier() {
      return 1.0;
   }

   public double militaryModifier() {
      return 1.0;
   }

   public double enemyStrengthModifier() {
      return 1.0;
   }

   public double shipRecruitModifier() {
      return 1.0;
   }

   public double shipPriceModifier() {
      return 1.0;
   }

   public double techModifier() {
      return 1.0;
   }

   public double developmentModifier() {
      return 1.0;
   }

   public double productionModifier() {
      return 1.0;
   }

   public double agricultureModifier() {
      return 1.0;
   }

   public int additionalAIsInBattle() {
      return 0;
   }
}
