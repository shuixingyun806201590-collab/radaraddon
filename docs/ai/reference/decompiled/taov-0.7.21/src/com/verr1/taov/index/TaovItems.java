package com.verr1.taov.index;

import com.simibubi.create.foundation.data.AssetLookup;
import com.tterrag.registrate.providers.DataGenContext;
import com.tterrag.registrate.providers.RegistrateItemModelProvider;
import com.tterrag.registrate.util.entry.ItemEntry;
import com.tterrag.registrate.util.nullness.NonNullBiConsumer;
import com.verr1.taov.TaovMod;
import com.verr1.taov.experimental_ai.navigation.debug.AirSamplingDebugItem;
import com.verr1.taov.items.AirHybridPlannerDebugItem;
import com.verr1.taov.items.TestGun;
import com.verr1.taov.items.TradeStockItem;
import com.verr1.taov.items.ballistic_helmet.BallisticHelmet;
import com.verr1.taov.items.battery.BatteryItem;
import com.verr1.taov.items.binder_tool.BinderToolItem;
import com.verr1.taov.items.defence_protocol.DefenceProtocolItem;
import com.verr1.taov.items.economy_daily.EconomyDailyItem;
import com.verr1.taov.items.economy_daily.OldEconomyDailyItem;
import com.verr1.taov.items.experience_manual.ExperienceManualItem;
import com.verr1.taov.items.forbes_aa.ForbesMagazineItem;
import com.verr1.taov.items.fuze.VSProximityFuzeItem;
import com.verr1.taov.items.instrument_of_challenge.InstrumentOfChallengeItem;
import com.verr1.taov.items.instrument_of_surrender.InstrumentOfSurrenderItem;
import com.verr1.taov.items.island_debug_tools.BuildingBinderItem;
import com.verr1.taov.items.loader.ReloadBlacklistItem;
import com.verr1.taov.items.loader.ReloadLinkerItem;
import com.verr1.taov.items.loot_packet.LootPacketItem;
import com.verr1.taov.items.npc_tool.NPCToolItem;
import com.verr1.taov.items.player_helm.EmergentBoostCommandItem;
import com.verr1.taov.items.player_helm.EmergentPivotCommandItem;
import com.verr1.taov.items.player_helm.EmergentSpeedCommandItem;
import com.verr1.taov.items.player_helm.ExplosionResistCommandItem;
import com.verr1.taov.items.player_helm.NormalPivotCommandItem;
import com.verr1.taov.items.player_helm.NormalSpeedCommandItem;
import com.verr1.taov.items.player_helm.OverloadBoostCommandItem;
import com.verr1.taov.items.player_helm.OverloadSpeedCommandItem;
import com.verr1.taov.items.player_helm.PlayerHelmAccelerationUpdateItem;
import com.verr1.taov.items.player_helm.PlayerHelmPivotUpdateItem;
import com.verr1.taov.items.player_helm.PlayerHelmSpeedUpdateItem;
import com.verr1.taov.items.player_helm.UrgentExplosionResistCommandItem;
import com.verr1.taov.items.research_book.ResearchBookItem;
import com.verr1.taov.items.room_tool.RoomToolItem;
import com.verr1.taov.items.safe_spot_upgrades.SafespotRangeUpgradeItem;
import com.verr1.taov.items.schematic.SchematicItem;
import com.verr1.taov.items.ship_anchor.ShipAnchorTipItem;
import com.verr1.taov.items.ship_recycle_tip.ShipRecycleTipItem;
import com.verr1.taov.items.ship_return_tip.ShipReturnTipItem;
import com.verr1.taov.items.shipdock_blueprint.ShipdockBlueprintItem;
import com.verr1.taov.items.shipdock_box.ShipdockBoxItem;
import com.verr1.taov.items.stock_item.BuildingMaterialTradeStockItem;
import com.verr1.taov.items.stock_item.DeliveryStockItem;
import com.verr1.taov.items.stock_item.FoodTradeStockItem;
import com.verr1.taov.items.stock_item.LuxuryTradeStockItem;
import com.verr1.taov.items.stock_item.MechanicalPartsTradeStockItem;
import com.verr1.taov.items.stock_item.ShipSteelTradeStockItem;
import com.verr1.taov.items.stock_item.TimedTradeStockItem;
import com.verr1.taov.items.structure_locator.StructureLocatorItem;
import com.verr1.taov.items.teams.DebugPlayerInfoQuerierItem;
import com.verr1.taov.items.teams.ShipRegistryTagItem;
import com.verr1.taov.items.teams.TeamRequestFormItem;
import com.verr1.taov.items.welder.WelderItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;

public class TaovItems {
   public static final ItemEntry<TradeStockItem> WINE_TRADE_STOCK = TaovMod.REGISTRATE
      .item("wine_trade_stock", TradeStockItem::new)
      .model(stockItem())
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<TradeStockItem> JADE_TRADE_STOCK = TaovMod.REGISTRATE
      .item("jade_trade_stock", TradeStockItem::new)
      .model(stockItem())
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<TradeStockItem> JEWELRY_TRADE_STOCK = TaovMod.REGISTRATE
      .item("jewelry_trade_stock", TradeStockItem::new)
      .model(stockItem())
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<TradeStockItem> TEA_TRADE_STOCK = TaovMod.REGISTRATE
      .item("tea_trade_stock", TradeStockItem::new)
      .model(stockItem())
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<TradeStockItem> COFFEE_TRADE_STOCK = TaovMod.REGISTRATE
      .item("coffee_trade_stock", TradeStockItem::new)
      .model(stockItem())
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<TradeStockItem> PICKLED_SNIFFER_EGG_TRADE_STOCK = TaovMod.REGISTRATE
      .item("pickled_sniffer_egg_trade_stock", TradeStockItem::new)
      .model(stockItem())
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<FoodTradeStockItem> FOOD_TRADE_STOCK = TaovMod.REGISTRATE
      .item("food_trade_stock", FoodTradeStockItem::new)
      .model(stockItem())
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<LuxuryTradeStockItem> LUXURY_TRADE_STOCK = TaovMod.REGISTRATE
      .item("luxury_trade_stock", LuxuryTradeStockItem::new)
      .model(stockItem())
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<BuildingMaterialTradeStockItem> BUILDING_MATERIAL_TRADE_STOCK = TaovMod.REGISTRATE
      .item("building_material_trade_stock", BuildingMaterialTradeStockItem::new)
      .model(stockItem())
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<ShipSteelTradeStockItem> SHIP_STEEL_TRADE_STOCK = TaovMod.REGISTRATE
      .item("ship_steel_trade_stock", ShipSteelTradeStockItem::new)
      .model(stockItem())
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<MechanicalPartsTradeStockItem> MECHANICAL_PARTS_TRADE_STOCK = TaovMod.REGISTRATE
      .item("mechanical_parts_trade_stock", MechanicalPartsTradeStockItem::new)
      .model(stockItem())
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<DeliveryStockItem> DELIVERY_STOCK = TaovMod.REGISTRATE
      .item("delivery_stock", DeliveryStockItem::new)
      .model(stockItem())
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<EconomyDailyItem> ADVENTURE_ECONOMY_DAILY = TaovMod.REGISTRATE
      .item("adventure_economy_daily", EconomyDailyItem::new)
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<OldEconomyDailyItem> OLD_ECONOMY_DAILY = TaovMod.REGISTRATE
      .item("old_economy_daily", OldEconomyDailyItem::new)
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<TeamRequestFormItem> TEAM_REQUEST_FORM = TaovMod.REGISTRATE
      .item("team_request_form", TeamRequestFormItem::new)
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<ShipRegistryTagItem> SHIP_REGISTRY_TAG = TaovMod.REGISTRATE
      .item("ship_registry_tag", ShipRegistryTagItem::new)
      .model(stockItem())
      .properties(p -> p.m_41487_(4))
      .register();
   public static final ItemEntry<PlayerHelmAccelerationUpdateItem> ACCELERATION_UPDATE = TaovMod.REGISTRATE
      .item("acceleration_update", PlayerHelmAccelerationUpdateItem::new)
      .model(modeledItem("acceleration_update"))
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<PlayerHelmSpeedUpdateItem> SPEED_UPDATE = TaovMod.REGISTRATE
      .item("speed_update", PlayerHelmSpeedUpdateItem::new)
      .model(modeledItem("speed_update"))
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<PlayerHelmPivotUpdateItem> PIVOT_UPDATE = TaovMod.REGISTRATE
      .item("pivot_update", PlayerHelmPivotUpdateItem::new)
      .model(modeledItem("pivot_update"))
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<TestGun> TEST_GUN = TaovMod.REGISTRATE.item("test_gun", TestGun::new).properties(p -> p.m_41487_(1)).register();
   public static final ItemEntry<ForbesMagazineItem> FORBES_MAGAZINE = TaovMod.REGISTRATE
      .item("forbes_magazine", ForbesMagazineItem::new)
      .properties(p -> p.m_41487_(16))
      .register();
   public static final ItemEntry<SchematicItem> SCHEMATIC_ITEM = TaovMod.REGISTRATE
      .item("schematic_item", SchematicItem::new)
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<Item> EMERALD_CHEQUE = TaovMod.REGISTRATE.item("emerald_cheque", Item::new).properties(p -> p.m_41487_(64)).register();
   public static final ItemEntry<Item> EMERALD_CHEQUE_STACK = TaovMod.REGISTRATE
      .item("emerald_cheque_stack", Item::new)
      .properties(p -> p.m_41487_(64))
      .register();
   public static final ItemEntry<ExperienceManualItem> EXPERIENCE_MANUAL = TaovMod.REGISTRATE
      .item("experience_manual", ExperienceManualItem::new)
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<BatteryItem> BATTERY = TaovMod.REGISTRATE
      .item("battery", BatteryItem::new)
      .model(AssetLookup.existingItemModel())
      .properties(p -> p.m_41487_(1).m_41503_(1000))
      .register();
   public static final ItemEntry<ReloadBlacklistItem> RELOAD_SOURCE_BLACKLIST = TaovMod.REGISTRATE
      .item("reload_source_blacklist", p -> new ReloadBlacklistItem(p, ReloadBlacklistItem.BlacklistKind.SOURCE))
      .model(AssetLookup.existingItemModel())
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<ReloadBlacklistItem> RELOAD_DESTINATION_BLACKLIST = TaovMod.REGISTRATE
      .item("reload_destination_blacklist", p -> new ReloadBlacklistItem(p, ReloadBlacklistItem.BlacklistKind.DESTINATION))
      .model(AssetLookup.existingItemModel())
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<ReloadLinkerItem> RELOAD_LOADER_LINKER = TaovMod.REGISTRATE
      .item("reload_loader_linker", ReloadLinkerItem::new)
      .model(AssetLookup.existingItemModel())
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<DebugPlayerInfoQuerierItem> DEBUG_PLAYER_INFO_QUERIER = TaovMod.REGISTRATE
      .item("debug_player_info_querier", DebugPlayerInfoQuerierItem::new)
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<AirHybridPlannerDebugItem> AIR_HYBRID_PLANNER_DEBUGGER = TaovMod.REGISTRATE
      .item("air_hybrid_planner_debugger", AirHybridPlannerDebugItem::new)
      .model(AssetLookup.existingItemModel())
      .properties(p -> p.m_41487_(1).m_41497_(Rarity.EPIC))
      .register();
   public static final ItemEntry<AirSamplingDebugItem> AIR_SAMPLING_DEBUGGER = TaovMod.REGISTRATE
      .item("air_sampling_debugger", AirSamplingDebugItem::new)
      .model(AssetLookup.existingItemModel())
      .properties(p -> p.m_41487_(1).m_41497_(Rarity.EPIC))
      .register();
   public static final ItemEntry<BallisticHelmet> BALLISTIC_HELMET_V2 = TaovMod.REGISTRATE
      .item("new_ballistic_helmet", BallisticHelmet::new)
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<WelderItem> WELDER = TaovMod.REGISTRATE
      .item("welder", WelderItem::new)
      .model(AssetLookup.existingItemModel())
      .properties(p -> p.m_41487_(1).m_41503_(380))
      .register();
   public static final ItemEntry<InstrumentOfSurrenderItem> INSTRUMENT_OF_SURRENDER = TaovMod.REGISTRATE
      .item("instrument_of_surrender", InstrumentOfSurrenderItem::new)
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<LootPacketItem> LOOT_PACKET = TaovMod.REGISTRATE
      .item("loot_packet", LootPacketItem::new)
      .model(AssetLookup.existingItemModel())
      .properties(p -> p.m_41487_(16))
      .register();
   public static final ItemEntry<LootPacketItem> ADMIRAL_BOX = TaovMod.REGISTRATE
      .item("admiral_box", LootPacketItem::new)
      .model(AssetLookup.existingItemModel())
      .properties(p -> p.m_41487_(8))
      .register();
   public static final ItemEntry<LootPacketItem> SLATEBURG_BOX = TaovMod.REGISTRATE
      .item("slateburg_box", LootPacketItem::new)
      .model(AssetLookup.existingItemModel())
      .properties(p -> p.m_41487_(8))
      .register();
   public static final ItemEntry<LootPacketItem> FORTUNE_BOX = TaovMod.REGISTRATE
      .item("fortune_box", LootPacketItem::new)
      .model(AssetLookup.existingItemModel())
      .properties(p -> p.m_41487_(16))
      .register();
   public static final ItemEntry<DefenceProtocolItem> DEFENCE_PROTOCOL = TaovMod.REGISTRATE
      .item("defence_protocol", DefenceProtocolItem::new)
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<TimedTradeStockItem> MEDICINE_TRADE_STOCK = TaovMod.REGISTRATE
      .item("medicine_trade_stock", p -> new TimedTradeStockItem(p, 12000))
      .model(stockItem())
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<Item> REPAIR_SCRAP = TaovMod.REGISTRATE.item("repair_scrap", Item::new).properties(p -> p.m_41487_(64)).register();
   public static final ItemEntry<Item> REPAIR_MECHANISM = TaovMod.REGISTRATE.item("repair_mechanism", Item::new).properties(p -> p.m_41487_(64)).register();
   public static final ItemEntry<ShipRecycleTipItem> SHIP_RECYCLE_TIP = TaovMod.REGISTRATE
      .item("ship_recycle_tip", ShipRecycleTipItem::new)
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<BuildingBinderItem> BUILDING_BINDER = TaovMod.REGISTRATE
      .item("building_binder", BuildingBinderItem::new)
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<SafespotRangeUpgradeItem> SAFESPOT_RANGE_UPGRADE = TaovMod.REGISTRATE
      .item("safespot_range_upgrade", SafespotRangeUpgradeItem::new)
      .properties(p -> p.m_41487_(8))
      .register();
   public static final ItemEntry<InstrumentOfChallengeItem> INSTRUMENT_OF_CHALLENGE = TaovMod.REGISTRATE
      .item("instrument_of_challenge", InstrumentOfChallengeItem::new)
      .properties(p -> p.m_41487_(8))
      .register();
   public static final ItemEntry<Item> DECLARATION_OF_WAR = TaovMod.REGISTRATE.item("declaration_of_war", Item::new).properties(p -> p.m_41487_(8)).register();
   public static final ItemEntry<ShipAnchorTipItem> SHIP_ANCHOR_TIP = TaovMod.REGISTRATE
      .item("ship_anchor_tip", ShipAnchorTipItem::new)
      .properties(p -> p.m_41487_(1).m_41503_(64))
      .register();
   public static final ItemEntry<StructureLocatorItem> STRUCTURE_LOCATOR = TaovMod.REGISTRATE
      .item("structure_locator", StructureLocatorItem::new)
      .properties(p -> p.m_41487_(8))
      .register();
   public static final ItemEntry<VSProximityFuzeItem> VS_PROXIMITY_FUZE = TaovMod.REGISTRATE
      .item("vs_proximity_fuze", VSProximityFuzeItem::new)
      .model(AssetLookup.existingItemModel())
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<ResearchBookItem> RESEARCH_BOOK = TaovMod.REGISTRATE
      .item("research_book", ResearchBookItem::new)
      .properties(p -> p.m_41487_(64))
      .register();
   public static final ItemEntry<NPCToolItem> NPC_TOOL = TaovMod.REGISTRATE
      .item("npc_tool", NPCToolItem::new)
      .model(stockItem())
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<BinderToolItem> BINDER_TOOL = TaovMod.REGISTRATE
      .item("binder_tool", BinderToolItem::new)
      .model(stockItem())
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<RoomToolItem> ROOM_TOOL = TaovMod.REGISTRATE
      .item("room_tool", RoomToolItem::new)
      .model(stockItem())
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<ShipdockBoxItem> SHIPDOCK_BOX = TaovMod.REGISTRATE
      .item("shipdock_box", ShipdockBoxItem::new)
      .model(stockItem())
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<ShipdockBlueprintItem> SHIPDOCK_BLUEPRINT = TaovMod.REGISTRATE
      .item("shipdock_blueprint", ShipdockBlueprintItem::new)
      .model(stockItem())
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<Item> MEDAL_OF_ADMIRAL_CAINIAO = TaovMod.REGISTRATE
      .item("medal_of_admiral_cainiao", Item::new)
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<NormalSpeedCommandItem> NORMAL_SPEED_COMMAND = TaovMod.REGISTRATE
      .item("normal_speed_command", NormalSpeedCommandItem::new)
      .model(modeledItem("normal_speed_command"))
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<NormalPivotCommandItem> NORMAL_PIVOT_COMMAND = TaovMod.REGISTRATE
      .item("normal_pivot_command", NormalPivotCommandItem::new)
      .model(modeledItem("normal_pivot_command"))
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<EmergentSpeedCommandItem> EMERGENT_SPEED_COMMAND = TaovMod.REGISTRATE
      .item("emergent_speed_command", EmergentSpeedCommandItem::new)
      .model(modeledItem("emergent_speed_command"))
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<OverloadSpeedCommandItem> OVERLOAD_SPEED_COMMAND = TaovMod.REGISTRATE
      .item("overload_speed_command", OverloadSpeedCommandItem::new)
      .model(modeledItem("overload_speed_command"))
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<EmergentBoostCommandItem> EMERGENT_BOOST_COMMAND = TaovMod.REGISTRATE
      .item("emergent_boost_command", EmergentBoostCommandItem::new)
      .model(modeledItem("emergent_boost_command"))
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<OverloadBoostCommandItem> OVERLOAD_BOOST_COMMAND = TaovMod.REGISTRATE
      .item("overload_boost_command", OverloadBoostCommandItem::new)
      .model(modeledItem("overload_boost_command"))
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<EmergentPivotCommandItem> EMERGENT_PIVOT_COMMAND = TaovMod.REGISTRATE
      .item("emergent_pivot_command", EmergentPivotCommandItem::new)
      .model(modeledItem("emergent_pivot_command"))
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<ExplosionResistCommandItem> EXPLOSION_RESIST_COMMAND = TaovMod.REGISTRATE
      .item("explosion_resist_command", ExplosionResistCommandItem::new)
      .model(modeledItem("explosion_resist_command"))
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<UrgentExplosionResistCommandItem> URGENT_EXPLOSION_RESIST_COMMAND = TaovMod.REGISTRATE
      .item("urgent_explosion_resist_command", UrgentExplosionResistCommandItem::new)
      .model(modeledItem("urgent_explosion_resist_command"))
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<ShipReturnTipItem> SHIP_RETURN_TIP = TaovMod.REGISTRATE
      .item("ship_return_tip", ShipReturnTipItem::new)
      .properties(p -> p.m_41487_(1))
      .register();

   private static <T extends Item> NonNullBiConsumer<DataGenContext<Item, T>, RegistrateItemModelProvider> stockItem() {
      return AssetLookup.existingItemModel();
   }

   private static <T extends Item> NonNullBiConsumer<DataGenContext<Item, T>, RegistrateItemModelProvider> modeledItem(String name) {
      return AssetLookup.itemModel(name);
   }

   private static <T extends Item> NonNullBiConsumer<DataGenContext<Item, T>, RegistrateItemModelProvider> updates() {
      return (c, prov) -> prov.withExistingParent("item/" + c.getName(), prov.modLoc("item/updates/" + c.getName()));
   }

   public static void register() {
   }

   static {
      TaovMod.REGISTRATE.setCreativeTab(TaovTabs.MAIN);
   }
}
