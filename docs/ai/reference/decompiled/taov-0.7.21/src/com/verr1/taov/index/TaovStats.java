package com.verr1.taov.index;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.stats.StatFormatter;
import net.minecraft.stats.Stats;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

public class TaovStats {
   public static final DeferredRegister<ResourceLocation> TAOV_STATS = DeferredRegister.create(Registries.f_256887_, "taov_core");
   public static final RegistryObject<ResourceLocation> MAX_PERIODICAL_DAMAGE = TAOV_STATS.register(
      "max_periodical_damage", () -> ResourceLocation.m_214293_("taov_core", "max_periodical_damage")
   );
   public static final RegistryObject<ResourceLocation> TRADE_STOCK = TAOV_STATS.register(
      "trade_stock", () -> ResourceLocation.m_214293_("taov_core", "trade_stock")
   );
   public static final RegistryObject<ResourceLocation> DESTROY_SHIP = TAOV_STATS.register(
      "destroy_ship", () -> ResourceLocation.m_214293_("taov_core", "destroy_ship")
   );
   public static final RegistryObject<ResourceLocation> DESTROY_AIRCRAFT = TAOV_STATS.register(
      "destroy_aircraft", () -> ResourceLocation.m_214293_("taov_core", "destroy_aircraft")
   );

   public static void register(IEventBus bus) {
      TAOV_STATS.register(bus);
   }

   public static void init() {
      Stats.f_12988_.m_12899_((ResourceLocation)MAX_PERIODICAL_DAMAGE.get(), StatFormatter.f_12873_);
      Stats.f_12988_.m_12899_((ResourceLocation)TRADE_STOCK.get(), StatFormatter.f_12873_);
      Stats.f_12988_.m_12899_((ResourceLocation)DESTROY_SHIP.get(), StatFormatter.f_12873_);
      Stats.f_12988_.m_12899_((ResourceLocation)DESTROY_AIRCRAFT.get(), StatFormatter.f_12873_);
   }
}
