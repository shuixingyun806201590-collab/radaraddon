package com.verr1.taov.foundation.type.world;

import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import com.verr1.controlcraft.utils.ComponentUtils;
import com.verr1.taov.util.TaovLangUtils;

public enum IslandStatus implements Descriptive<IslandStatus> {
   NORMAL {
      @Override
      public boolean canStartWar() {
         return true;
      }
   },
   CONFLICT {
      @Override
      public IslandStatus fallback() {
         return IslandStatus.RECONCILING;
      }

      @Override
      public double statusProductionRate() {
         return 1.25;
      }
   },
   RECONCILING {
      @Override
      public IslandStatus fallback() {
         return IslandStatus.NORMAL;
      }
   },
   CONDEMN {
      @Override
      public boolean canStartWar() {
         return true;
      }

      @Override
      public double statusProductionRate() {
         return 1.1;
      }
   };

   public boolean canStartWar() {
      return false;
   }

   public IslandStatus fallback() {
      return NORMAL;
   }

   public double statusProductionRate() {
      return 1.0;
   }

   public IslandStatus self() {
      return this;
   }

   public Class<IslandStatus> clazz() {
      return IslandStatus.class;
   }

   public static void register() {
      TaovLangUtils.registerDefaultDescription(IslandStatus.class, ComponentUtils.literals(new String[]{"Some Convenience"}));
   }
}
