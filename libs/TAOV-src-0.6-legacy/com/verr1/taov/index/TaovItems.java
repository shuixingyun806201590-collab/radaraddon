package com.verr1.taov.index;

import com.simibubi.create.foundation.data.AssetLookup;
import com.tterrag.registrate.providers.DataGenContext;
import com.tterrag.registrate.providers.RegistrateItemModelProvider;
import com.tterrag.registrate.util.entry.ItemEntry;
import com.tterrag.registrate.util.nullness.NonNullBiConsumer;
import com.verr1.taov.TaovMod;
import com.verr1.taov.items.TradeStockItem;
import com.verr1.taov.items.ballistic_helmet.BallisticHelmet;
import com.verr1.taov.items.defence_protocol.DefenceProtocolItem;
import com.verr1.taov.items.economy_daily.EconomyDailyItem;
import com.verr1.taov.items.experience_manual.ExperienceManualItem;
import com.verr1.taov.items.instrument_of_challenge.InstrumentOfChallengeItem;
import com.verr1.taov.items.instrument_of_surrender.InstrumentOfSurrenderItem;
import com.verr1.taov.items.island_debug_tools.BuildingBinderItem;
import com.verr1.taov.items.loot_packet.LootPacketItem;
import com.verr1.taov.items.player_helm.PlayerHelmAccelerationUpdateItem;
import com.verr1.taov.items.player_helm.PlayerHelmPivotUpdateItem;
import com.verr1.taov.items.player_helm.PlayerHelmSpeedUpdateItem;
import com.verr1.taov.items.safe_spot_upgrades.SafespotRangeUpgradeItem;
import com.verr1.taov.items.schematic.SchematicItem;
import com.verr1.taov.items.ship_anchor.ShipAnchorTipItem;
import com.verr1.taov.items.ship_recycle_tip.ShipRecycleTipItem;
import com.verr1.taov.items.stock_item.BuildingMaterialTradeStockItem;
import com.verr1.taov.items.stock_item.FoodTradeStockItem;
import com.verr1.taov.items.stock_item.LuxuryTradeStockItem;
import com.verr1.taov.items.stock_item.MechanicalPartsTradeStockItem;
import com.verr1.taov.items.stock_item.ShipSteelTradeStockItem;
import com.verr1.taov.items.stock_item.TimedTradeStockItem;
import com.verr1.taov.items.structure_locator.StructureLocatorItem;
import com.verr1.taov.items.teams.DebugPlayerInfoQuerierItem;
import com.verr1.taov.items.teams.TeamRequestFormItem;
import com.verr1.taov.items.welder.WelderItem;
import net.minecraft.world.item.Item;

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
   public static final ItemEntry<TradeStockItem> DELIVERY_STOCK = TaovMod.REGISTRATE
      .item("delivery_stock", TradeStockItem::new)
      .model(stockItem())
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<EconomyDailyItem> ADVENTURE_ECONOMY_DAILY = TaovMod.REGISTRATE
      .item("adventure_economy_daily", EconomyDailyItem::new)
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<TeamRequestFormItem> TEAM_REQUEST_FORM = TaovMod.REGISTRATE
      .item("team_request_form", TeamRequestFormItem::new)
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<PlayerHelmAccelerationUpdateItem> ACCELERATION_UPDATE = TaovMod.REGISTRATE
      .item("acceleration_update", PlayerHelmAccelerationUpdateItem::new)
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<PlayerHelmSpeedUpdateItem> SPEED_UPDATE = TaovMod.REGISTRATE
      .item("speed_update", PlayerHelmSpeedUpdateItem::new)
      .properties(p -> p.m_41487_(1))
      .register();
   public static final ItemEntry<PlayerHelmPivotUpdateItem> PIVOT_UPDATE = TaovMod.REGISTRATE
      .item("pivot_update", PlayerHelmPivotUpdateItem::new)
      .properties(p -> p.m_41487_(1))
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
   public static final ItemEntry<DebugPlayerInfoQuerierItem> DEBUG_PLAYER_INFO_QUERIER = TaovMod.REGISTRATE
      .item("debug_player_info_querier", DebugPlayerInfoQuerierItem::new)
      .properties(p -> p.m_41487_(1))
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
      .properties(p -> p.m_41487_(8))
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

   private static <T extends Item> NonNullBiConsumer<DataGenContext<Item, T>, RegistrateItemModelProvider> stockItem() {
      return AssetLookup.existingItemModel();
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
