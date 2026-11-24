package com.verr1.taov.entities.npcs.crew;

public enum CrewProfession {
   ROOKIE {
   },
   GUNNER {
      @Override
      public int getMaxProfessionLevel(CrewAttributes crewAttributes) {
         return (int)((0.4 * crewAttributes.swiftness() + 0.6 * crewAttributes.cleverness()) * 1.05);
      }
   },
   MECHANIC {
      @Override
      public int professionMaxHealth() {
         return 51;
      }

      @Override
      public int getMaxProfessionLevel(CrewAttributes crewAttributes) {
         return (int)((0.6 * crewAttributes.strength() + 0.4 * crewAttributes.cleverness()) * 1.05);
      }
   },
   CHIEF {
      @Override
      public int professionMaxHealth() {
         return 48;
      }

      @Override
      public int getMaxProfessionLevel(CrewAttributes crewAttributes) {
         return (int)((0.8 * crewAttributes.swiftness() + 0.2 * crewAttributes.strength()) * 1.05);
      }
   },
   DOCTOR {
      @Override
      public int professionMaxHealth() {
         return 48;
      }

      @Override
      public int getMaxProfessionLevel(CrewAttributes crewAttributes) {
         return (int)((0.2 * crewAttributes.swiftness() + 0.8 * crewAttributes.cleverness()) * 1.05);
      }

      @Override
      public double upgradeCostMultiplier() {
         return 2.0;
      }
   };

   public int professionMaxHealth() {
      return 72;
   }

   public int getMaxProfessionLevel(CrewAttributes crewAttributes) {
      return 1;
   }

   public double upgradeCostMultiplier() {
      return 1.0;
   }
}
