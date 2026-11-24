package com.verr1.taov.index.blocks;

import com.simibubi.create.content.kinetics.BlockStressDefaults;
import com.simibubi.create.foundation.data.BlockStateGen;
import com.simibubi.create.foundation.data.ModelGen;
import com.simibubi.create.foundation.data.SharedProperties;
import com.tterrag.registrate.builders.BlockBuilder;
import com.tterrag.registrate.util.entry.BlockEntry;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.cannon_control.CannonControllerBlockItem;
import com.verr1.taov.blocks.cannon_control.auto_player_cannon.AutoPlayerCannonControllerBlock;
import com.verr1.taov.blocks.cannon_control.player_cannon_control.PlayerCannonControllerBlock;
import com.verr1.taov.blocks.cannon_control.player_cannon_control.PlayerCannonControllerKineticPortalBlock;
import com.verr1.taov.blocks.guild.GuildBlock;
import com.verr1.taov.blocks.harbor_office.HarborOfficeBlock;
import com.verr1.taov.blocks.harbor_shop.HarborShopBlockV1;
import com.verr1.taov.blocks.info_displayer.InfoDisplayBlock;
import com.verr1.taov.blocks.info_displayer.InfoDisplayerBlockItem;
import com.verr1.taov.blocks.island_buildings.island_airport.IslandAirportBlock;
import com.verr1.taov.blocks.island_buildings.island_arsenal.IslandArsenalBlock;
import com.verr1.taov.blocks.island_buildings.island_barrack.IslandBarrackBlock;
import com.verr1.taov.blocks.island_buildings.island_factory.IslandFactoryBlock;
import com.verr1.taov.blocks.island_buildings.island_harbor.IslandHarborBlock;
import com.verr1.taov.blocks.island_buildings.island_shipdock.IslandShipdockBlock;
import com.verr1.taov.blocks.island_buildings.trade_center.TradeCenterBlock;
import com.verr1.taov.blocks.loot_salvager.LootSalvagerBlock;
import com.verr1.taov.blocks.player_helm.PlayerHelmBlock;
import com.verr1.taov.blocks.player_helm.PlayerHelmFloaterBlock;
import com.verr1.taov.blocks.player_helm.PlayerHelmKineticPortalBlock;
import com.verr1.taov.blocks.safe_harbor.SafeHarborBlock;
import com.verr1.taov.blocks.schematic_anchor.SchematicAnchorBlock;
import com.verr1.taov.blocks.schematic_cannon.SchematicCannonBlock;
import com.verr1.taov.blocks.seaplane_block.SeaplaneBlock;
import com.verr1.taov.blocks.ship_stock_container.ShipStockContainerBlock;
import com.verr1.taov.blocks.tarven.TavernBlock;
import com.verr1.taov.blocks.teams.application_desk_block.ApplicationDeskBlock;
import com.verr1.taov.blocks.teams.form_printer_block.FormPrinterBlock;
import com.verr1.taov.blocks.teams.team_foundation_block.TeamFoundationBlock;
import com.verr1.taov.blocks.teams.team_palette_block.TeamPaletteBlock;
import com.verr1.taov.blocks.teams.team_renamer_block.TeamRenamerBlock;
import com.verr1.taov.blocks.vault_claimer.VaultClaimerBlock;
import com.verr1.taov.index.TaovTabs;
import com.verr1.taov.index.TaovTags;
import com.verr1.taov.items.TaovGenericBlockItem;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.MapColor;

public class TaovMainBlocks {
   public static final BlockEntry<SafeHarborBlock> SAFE_HARBOR = ((BlockBuilder)TaovMod.REGISTRATE
         .block("safe_harbor", SafeHarborBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .properties(p -> p.m_60913_(32.0F, 40.0F))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .tag(new TagKey[]{TaovTags.TaovBlockTags.UNMOVEABLE})
         .item(TaovGenericBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<HarborOfficeBlock> HARBOR_OFFICE = ((BlockBuilder)TaovMod.REGISTRATE
         .block("harbor_office", HarborOfficeBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(-1.0F, 12000.0F))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .item(TaovGenericBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<ShipStockContainerBlock> SHIP_STOCK_CONTAINER = ((BlockBuilder)TaovMod.REGISTRATE
         .block("ship_stock_container", ShipStockContainerBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(6.0F, 18.0F).m_60955_())
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .tag(new TagKey[]{TaovTags.TaovBlockTags.UNMOVEABLE})
         .item(TaovGenericBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<HarborShopBlockV1> HARBOR_SHOP = ((BlockBuilder)TaovMod.REGISTRATE
         .block("harbor_shop", HarborShopBlockV1::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(32.0F, 40.0F))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .tag(new TagKey[]{TaovTags.TaovBlockTags.UNMOVEABLE})
         .item(TaovGenericBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<Block> COUNTERWEIGHT = ((BlockBuilder)TaovMod.REGISTRATE
         .block("counterweight", Block::new)
         .initialProperties(SharedProperties::copperMetal)
         .properties(p -> p.m_60913_(600.0F, 5.0F))
         .item(BlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<PlayerCannonControllerBlock> PLAYER_CANNON_CONTROLLER = ((BlockBuilder)TaovMod.REGISTRATE
         .block("player_cannon_controller", PlayerCannonControllerBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(4.0F, 21.0F).m_60955_())
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .item(CannonControllerBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<AutoPlayerCannonControllerBlock> AUTO_PLAYER_CANNON_CONTROLLER = ((BlockBuilder)TaovMod.REGISTRATE
         .block("auto_player_cannon_controller", AutoPlayerCannonControllerBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(4.0F, 21.0F).m_60955_())
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .item(CannonControllerBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<PlayerHelmBlock> PLAYER_HELM = ((BlockBuilder)TaovMod.REGISTRATE
         .block("player_helm", PlayerHelmBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(9.0F, 21.0F).m_60955_())
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .item(TaovGenericBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<PlayerCannonControllerKineticPortalBlock> PLAYER_CANNON_CONTROLLER_KINETIC_PORTAL = ((BlockBuilder)((BlockBuilder)TaovMod.REGISTRATE
            .block("player_cannon_controller_kinetic_portal", PlayerCannonControllerKineticPortalBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60913_(4.0F, 21.0F).m_60955_())
            .transform(BlockStressDefaults.setImpact(96.0)))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .item(TaovGenericBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<PlayerCannonControllerKineticPortalBlock> PRIMARY_PLAYER_CANNON_CONTROLLER_KINETIC_PORTAL = ((BlockBuilder)((BlockBuilder)TaovMod.REGISTRATE
            .block("primary_player_cannon_controller_kinetic_portal", PlayerCannonControllerKineticPortalBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60913_(4.0F, 21.0F).m_60955_())
            .transform(BlockStressDefaults.setImpact(24.0)))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .item(TaovGenericBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<PlayerHelmKineticPortalBlock> PLAYER_HELM_KINETIC_PORTAL = ((BlockBuilder)((BlockBuilder)TaovMod.REGISTRATE
            .block("player_helm_kinetic_portal", PlayerHelmKineticPortalBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60913_(4.0F, 21.0F).m_60955_())
            .transform(BlockStressDefaults.setImpact(256.0)))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .item(TaovGenericBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<PlayerHelmKineticPortalBlock> HEAVY_PLAYER_HELM_KINETIC_PORTAL = ((BlockBuilder)((BlockBuilder)TaovMod.REGISTRATE
            .block("heavy_player_helm_kinetic_portal", PlayerHelmKineticPortalBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60913_(4.0F, 21.0F).m_60955_())
            .transform(BlockStressDefaults.setImpact(768.0)))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .item(TaovGenericBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<PlayerHelmKineticPortalBlock> PRIMARY_PLAYER_HELM_KINETIC_PORTAL = ((BlockBuilder)((BlockBuilder)TaovMod.REGISTRATE
            .block("primary_player_helm_kinetic_portal", PlayerHelmKineticPortalBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60913_(4.0F, 21.0F).m_60955_())
            .transform(BlockStressDefaults.setImpact(64.0)))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .item(TaovGenericBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<PlayerHelmKineticPortalBlock> ECONOMY_PLAYER_HELM_KINETIC_PORTAL = ((BlockBuilder)((BlockBuilder)TaovMod.REGISTRATE
            .block("economy_player_helm_kinetic_portal", PlayerHelmKineticPortalBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60913_(4.0F, 21.0F).m_60955_())
            .transform(BlockStressDefaults.setImpact(128.0)))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .item(TaovGenericBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<PlayerHelmKineticPortalBlock> ENHANCED_PLAYER_HELM_KINETIC_PORTAL = ((BlockBuilder)((BlockBuilder)TaovMod.REGISTRATE
            .block("enhanced_player_helm_kinetic_portal", PlayerHelmKineticPortalBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60913_(4.0F, 21.0F).m_60955_())
            .transform(BlockStressDefaults.setImpact(512.0)))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .item(TaovGenericBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<PlayerHelmFloaterBlock> FLOATER_BLOCK = ((BlockBuilder)TaovMod.REGISTRATE
         .block("adventure_floater", PlayerHelmFloaterBlock::new)
         .initialProperties(SharedProperties::wooden)
         .properties(p -> p.m_60913_(0.2F, 3.0F))
         .item(TaovGenericBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<TeamFoundationBlock> TEAM_FOUNDATION_BLOCK = ((BlockBuilder)TaovMod.REGISTRATE
         .block("team_foundation_block", TeamFoundationBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(4.0F, 18.0F))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .item(TaovGenericBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<ApplicationDeskBlock> APPLICATION_DESK_BLOCK = ((BlockBuilder)TaovMod.REGISTRATE
         .block("application_desk", ApplicationDeskBlock::new)
         .initialProperties(SharedProperties::wooden)
         .properties(p -> p.m_60913_(4.0F, 18.0F))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .item(TaovGenericBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<TeamPaletteBlock> TEAM_PALETTE = ((BlockBuilder)TaovMod.REGISTRATE
         .block("team_palette", TeamPaletteBlock::new)
         .initialProperties(SharedProperties::wooden)
         .properties(p -> p.m_60913_(4.0F, 18.0F))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .item(TaovGenericBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<TeamRenamerBlock> TEAM_RENAMER = ((BlockBuilder)TaovMod.REGISTRATE
         .block("team_renamer", TeamRenamerBlock::new)
         .initialProperties(SharedProperties::wooden)
         .properties(p -> p.m_60913_(4.0F, 18.0F))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .item(TaovGenericBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<FormPrinterBlock> FORM_PRINTER = ((BlockBuilder)TaovMod.REGISTRATE
         .block("form_printer", FormPrinterBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(4.0F, 18.0F).m_60955_())
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .item(TaovGenericBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<SeaplaneBlock> SEAPLANE_BLOCK = ((BlockBuilder)TaovMod.REGISTRATE
         .block("seaplane_block", SeaplaneBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(2.0F, 12.0F))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .item(TaovGenericBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<SchematicCannonBlock> SCHEMATIC_CANNON = ((BlockBuilder)TaovMod.REGISTRATE
         .block("schematic_cannon", SchematicCannonBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<SchematicAnchorBlock> SCHEMATIC_ANCHOR = ((BlockBuilder)TaovMod.REGISTRATE
         .block("schematic_anchor", SchematicAnchorBlock::new)
         .initialProperties(SharedProperties::stone)
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .item()
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<LootSalvagerBlock> LOOT_SALVAGER = ((BlockBuilder)TaovMod.REGISTRATE
         .block("loot_salvager", LootSalvagerBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(2.0F, 14.0F).m_60955_())
         .addLayer(() -> RenderType::m_110466_)
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<InfoDisplayBlock> INFO_DISPLAYER = ((BlockBuilder)TaovMod.REGISTRATE
         .block("info_display", InfoDisplayBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(2.0F, 14.0F).m_60955_())
         .addLayer(() -> RenderType::m_110466_)
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .item(InfoDisplayerBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<TradeCenterBlock> TRADE_CENTER = ((BlockBuilder)TaovMod.REGISTRATE
         .block("trade_center", TradeCenterBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(-1.0F, 12000.0F))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .tag(new TagKey[]{TaovTags.TaovBlockTags.UNMOVEABLE})
         .item(TaovGenericBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<IslandHarborBlock> ISLAND_HARBOR = ((BlockBuilder)TaovMod.REGISTRATE
         .block("island_harbor", IslandHarborBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(-1.0F, 12000.0F))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .tag(new TagKey[]{TaovTags.TaovBlockTags.UNMOVEABLE})
         .item(TaovGenericBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<IslandShipdockBlock> ISLAND_SHIPDOCK = ((BlockBuilder)TaovMod.REGISTRATE
         .block("island_shipdock", IslandShipdockBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(-1.0F, 12000.0F))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .tag(new TagKey[]{TaovTags.TaovBlockTags.UNMOVEABLE})
         .item(TaovGenericBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<IslandArsenalBlock> ISLAND_ARSENAL = ((BlockBuilder)TaovMod.REGISTRATE
         .block("island_arsenal", IslandArsenalBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(-1.0F, 12000.0F))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .tag(new TagKey[]{TaovTags.TaovBlockTags.UNMOVEABLE})
         .item(TaovGenericBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<IslandFactoryBlock> ISLAND_FACTORY = ((BlockBuilder)TaovMod.REGISTRATE
         .block("island_factory", IslandFactoryBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(-1.0F, 12000.0F))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .tag(new TagKey[]{TaovTags.TaovBlockTags.UNMOVEABLE})
         .item(TaovGenericBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<TavernBlock> TAVERN = ((BlockBuilder)TaovMod.REGISTRATE
         .block("tavern", TavernBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(64.0F, 32.0F).m_60955_())
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .tag(new TagKey[]{TaovTags.TaovBlockTags.UNMOVEABLE})
         .item(TaovGenericBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<VaultClaimerBlock> VAULT_CLAIMER = ((BlockBuilder)TaovMod.REGISTRATE
         .block("vault_claimer", VaultClaimerBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(8.0F, 32.0F).m_60955_())
         .addLayer(() -> RenderType::m_110466_)
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .tag(new TagKey[]{TaovTags.TaovBlockTags.UNMOVEABLE})
         .item(TaovGenericBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<IslandAirportBlock> ISLAND_AIRPORT = ((BlockBuilder)TaovMod.REGISTRATE
         .block("island_airport", IslandAirportBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(-1.0F, 12000.0F))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .tag(new TagKey[]{TaovTags.TaovBlockTags.UNMOVEABLE})
         .item(TaovGenericBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<IslandBarrackBlock> ISLAND_BARRACK = ((BlockBuilder)TaovMod.REGISTRATE
         .block("island_barrack", IslandBarrackBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(-1.0F, 12000.0F))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .tag(new TagKey[]{TaovTags.TaovBlockTags.UNMOVEABLE})
         .item(TaovGenericBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<GuildBlock> GUILD = ((BlockBuilder)TaovMod.REGISTRATE
         .block("guild", GuildBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(64.0F, 32.0F).m_60955_())
         .addLayer(() -> RenderType::m_110466_)
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .tag(new TagKey[]{TaovTags.TaovBlockTags.UNMOVEABLE})
         .item(TaovGenericBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<AutoPlayerCannonControllerBlock> ADVANCED_AUTO_PLAYER_CANNON_CONTROLLER = ((BlockBuilder)TaovMod.REGISTRATE
         .block("advanced_auto_player_cannon_controller", AutoPlayerCannonControllerBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(4.0F, 21.0F).m_60955_())
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .item(CannonControllerBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<AutoPlayerCannonControllerBlock> ELITE_AUTO_PLAYER_CANNON_CONTROLLER = ((BlockBuilder)TaovMod.REGISTRATE
         .block("elite_auto_player_cannon_controller", AutoPlayerCannonControllerBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(4.0F, 21.0F).m_60955_())
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .item(CannonControllerBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<PlayerHelmKineticPortalBlock> ULTIMATE_PLAYER_HELM_KINETIC_PORTAL = ((BlockBuilder)((BlockBuilder)TaovMod.REGISTRATE
            .block("ultimate_player_helm_kinetic_portal", PlayerHelmKineticPortalBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60913_(4.0F, 21.0F).m_60955_())
            .transform(BlockStressDefaults.setImpact(1536.0)))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .item(TaovGenericBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<AutoPlayerCannonControllerBlock> AUTO_AUTOCANNON_CONTROLLER = ((BlockBuilder)TaovMod.REGISTRATE
         .block("auto_autocannon_controller", AutoPlayerCannonControllerBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(4.0F, 21.0F).m_60955_())
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .item(CannonControllerBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<PlayerCannonControllerBlock> AIRSHIP_PLAYER_CANNON_CONTROLLER = ((BlockBuilder)TaovMod.REGISTRATE
         .block("airship_player_cannon_controller", PlayerCannonControllerBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(4.0F, 21.0F).m_60955_())
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .item(CannonControllerBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();

   public static void register() {
   }

   static {
      TaovMod.REGISTRATE.setCreativeTab(TaovTabs.MAIN);
   }
}
