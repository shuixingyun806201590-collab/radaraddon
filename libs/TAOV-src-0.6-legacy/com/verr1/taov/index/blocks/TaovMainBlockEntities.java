package com.verr1.taov.index.blocks;

import com.tterrag.registrate.util.entry.BlockEntityEntry;
import com.tterrag.registrate.util.nullness.NonNullSupplier;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.cannon_control.auto_player_cannon.AutoPlayerCannonControllerBlockEntity;
import com.verr1.taov.blocks.cannon_control.player_cannon_control.PlayerCannonControllerBlockEntity;
import com.verr1.taov.blocks.cannon_control.player_cannon_control.PlayerCannonControllerKineticPortalBlockEntity;
import com.verr1.taov.blocks.guild.GuildBlockEntity;
import com.verr1.taov.blocks.harbor_office.HarborOfficeBlockEntity;
import com.verr1.taov.blocks.harbor_shop.HarborShopBlockEntityV1;
import com.verr1.taov.blocks.info_displayer.InfoDisplayBlockEntity;
import com.verr1.taov.blocks.island_buildings.island_airport.IslandAirportBlockEntity;
import com.verr1.taov.blocks.island_buildings.island_arsenal.IslandArsenalBlockEntity;
import com.verr1.taov.blocks.island_buildings.island_barrack.IslandBarrackBlockEntity;
import com.verr1.taov.blocks.island_buildings.island_factory.IslandFactoryBlockEntity;
import com.verr1.taov.blocks.island_buildings.island_harbor.IslandHarborBlockEntity;
import com.verr1.taov.blocks.island_buildings.island_shipdock.IslandShipdockBlockEntity;
import com.verr1.taov.blocks.island_buildings.trade_center.TradeCenterBlockEntity;
import com.verr1.taov.blocks.loot_salvager.LootSalvagerBlockEntity;
import com.verr1.taov.blocks.player_helm.PlayerHelmBlockEntity;
import com.verr1.taov.blocks.player_helm.PlayerHelmKineticPortalBlockEntity;
import com.verr1.taov.blocks.player_helm.PlayerHelmRenderer;
import com.verr1.taov.blocks.safe_harbor.SafeHarborBlockEntity;
import com.verr1.taov.blocks.schematic_anchor.SchematicAnchorBlockEntity;
import com.verr1.taov.blocks.schematic_cannon.SchematicCannonBlockEntity;
import com.verr1.taov.blocks.seaplane_block.SeaplaneBlockEntity;
import com.verr1.taov.blocks.ship_stock_container.ShipStockContainerBlockEntity;
import com.verr1.taov.blocks.ship_stock_container.ShipStockContainerBlockRenderer;
import com.verr1.taov.blocks.tarven.TavernBlockEntity;
import com.verr1.taov.blocks.teams.application_desk_block.ApplicationDeskBlockEntity;
import com.verr1.taov.blocks.teams.application_desk_block.ApplicationDeskRenderer;
import com.verr1.taov.blocks.teams.form_printer_block.FormPrinterBlockEntity;
import com.verr1.taov.blocks.teams.form_printer_block.FormPrinterRenderer;
import com.verr1.taov.blocks.vault_claimer.VaultClaimerBlockEntity;
import com.verr1.taov.foundation.client.renderer.SchematicAnchorRenderer;

public class TaovMainBlockEntities {
   public static final BlockEntityEntry<SafeHarborBlockEntity> SAFE_HARBOR = TaovMod.REGISTRATE
      .blockEntity("safe_harbor", SafeHarborBlockEntity::new)
      .validBlock(TaovMainBlocks.SAFE_HARBOR)
      .register();
   public static final BlockEntityEntry<HarborOfficeBlockEntity> HARBOR_OFFICE = TaovMod.REGISTRATE
      .blockEntity("harbor_office", HarborOfficeBlockEntity::new)
      .validBlock(TaovMainBlocks.HARBOR_OFFICE)
      .register();
   public static final BlockEntityEntry<ShipStockContainerBlockEntity> SHIP_STOCK_CONTAINER = TaovMod.REGISTRATE
      .blockEntity("ship_stock_container", ShipStockContainerBlockEntity::new)
      .renderer(() -> ShipStockContainerBlockRenderer::new)
      .validBlock(TaovMainBlocks.SHIP_STOCK_CONTAINER)
      .register();
   public static final BlockEntityEntry<HarborShopBlockEntityV1> HARBOR_SHOP = TaovMod.REGISTRATE
      .blockEntity("harbor_shop", HarborShopBlockEntityV1::new)
      .validBlock(TaovMainBlocks.HARBOR_SHOP)
      .register();
   public static final BlockEntityEntry<PlayerHelmBlockEntity> PLAYER_HELM = TaovMod.REGISTRATE
      .blockEntity("player_helm", PlayerHelmBlockEntity::new)
      .renderer(() -> PlayerHelmRenderer::new)
      .validBlock(TaovMainBlocks.PLAYER_HELM)
      .register();
   public static final BlockEntityEntry<PlayerCannonControllerBlockEntity> PLAYER_CANNON_CONTROLLER = TaovMod.REGISTRATE
      .blockEntity("player_cannon_controller", PlayerCannonControllerBlockEntity::new)
      .validBlocks(new NonNullSupplier[]{TaovMainBlocks.PLAYER_CANNON_CONTROLLER, TaovMainBlocks.AIRSHIP_PLAYER_CANNON_CONTROLLER})
      .register();
   public static final BlockEntityEntry<AutoPlayerCannonControllerBlockEntity> AUTO_PLAYER_CANNON_CONTROLLER = TaovMod.REGISTRATE
      .blockEntity("auto_player_cannon_controller", AutoPlayerCannonControllerBlockEntity::new)
      .validBlocks(
         new NonNullSupplier[]{
            TaovMainBlocks.AUTO_PLAYER_CANNON_CONTROLLER,
            TaovMainBlocks.ADVANCED_AUTO_PLAYER_CANNON_CONTROLLER,
            TaovMainBlocks.ELITE_AUTO_PLAYER_CANNON_CONTROLLER,
            TaovMainBlocks.AUTO_AUTOCANNON_CONTROLLER
         }
      )
      .register();
   public static final BlockEntityEntry<PlayerCannonControllerKineticPortalBlockEntity> PLAYER_CANNON_CONTROLLER_KINETIC_PORTAL = TaovMod.REGISTRATE
      .blockEntity("player_cannon_controller_kinetic_portal", PlayerCannonControllerKineticPortalBlockEntity::new)
      .validBlocks(
         new NonNullSupplier[]{TaovMainBlocks.PLAYER_CANNON_CONTROLLER_KINETIC_PORTAL, TaovMainBlocks.PRIMARY_PLAYER_CANNON_CONTROLLER_KINETIC_PORTAL}
      )
      .register();
   public static final BlockEntityEntry<PlayerHelmKineticPortalBlockEntity> PLAYER_HELM_KINETIC_PORTAL = TaovMod.REGISTRATE
      .blockEntity("player_helm_kinetic_portal", PlayerHelmKineticPortalBlockEntity::new)
      .validBlocks(
         new NonNullSupplier[]{
            TaovMainBlocks.PLAYER_HELM_KINETIC_PORTAL,
            TaovMainBlocks.HEAVY_PLAYER_HELM_KINETIC_PORTAL,
            TaovMainBlocks.PRIMARY_PLAYER_HELM_KINETIC_PORTAL,
            TaovMainBlocks.ECONOMY_PLAYER_HELM_KINETIC_PORTAL,
            TaovMainBlocks.ENHANCED_PLAYER_HELM_KINETIC_PORTAL,
            TaovMainBlocks.ULTIMATE_PLAYER_HELM_KINETIC_PORTAL
         }
      )
      .register();
   public static final BlockEntityEntry<ApplicationDeskBlockEntity> APPLICATION_DESK = TaovMod.REGISTRATE
      .blockEntity("application_desk", ApplicationDeskBlockEntity::new)
      .renderer(() -> ApplicationDeskRenderer::new)
      .validBlock(TaovMainBlocks.APPLICATION_DESK_BLOCK)
      .register();
   public static final BlockEntityEntry<FormPrinterBlockEntity> FORM_PRINTER = TaovMod.REGISTRATE
      .blockEntity("form_printer", FormPrinterBlockEntity::new)
      .renderer(() -> FormPrinterRenderer::new)
      .validBlock(TaovMainBlocks.FORM_PRINTER)
      .register();
   public static final BlockEntityEntry<SeaplaneBlockEntity> SEAPLANE_BLOCK = TaovMod.REGISTRATE
      .blockEntity("seaplane_block", SeaplaneBlockEntity::new)
      .validBlock(TaovMainBlocks.SEAPLANE_BLOCK)
      .register();
   public static final BlockEntityEntry<SchematicAnchorBlockEntity> SCHEMATIC_ANCHOR = TaovMod.REGISTRATE
      .blockEntity("schematic_anchor", SchematicAnchorBlockEntity::new)
      .renderer(() -> SchematicAnchorRenderer::new)
      .validBlock(TaovMainBlocks.SCHEMATIC_ANCHOR)
      .register();
   public static final BlockEntityEntry<InfoDisplayBlockEntity> INFO_DISPLAYER = TaovMod.REGISTRATE
      .blockEntity("info_display", InfoDisplayBlockEntity::new)
      .validBlock(TaovMainBlocks.INFO_DISPLAYER)
      .register();
   public static final BlockEntityEntry<SchematicCannonBlockEntity> SCHEMATIC_CANNON = TaovMod.REGISTRATE
      .blockEntity("schematic_cannon", SchematicCannonBlockEntity::new)
      .validBlock(TaovMainBlocks.SCHEMATIC_CANNON)
      .register();
   public static final BlockEntityEntry<LootSalvagerBlockEntity> LOOT_SALVAGER = TaovMod.REGISTRATE
      .blockEntity("loot_salvager", LootSalvagerBlockEntity::new)
      .validBlock(TaovMainBlocks.LOOT_SALVAGER)
      .register();
   public static final BlockEntityEntry<TradeCenterBlockEntity> TRADE_CENTER = TaovMod.REGISTRATE
      .blockEntity("trade_center", TradeCenterBlockEntity::new)
      .validBlock(TaovMainBlocks.TRADE_CENTER)
      .register();
   public static final BlockEntityEntry<IslandHarborBlockEntity> ISLAND_HARBOR = TaovMod.REGISTRATE
      .blockEntity("island_harbor", IslandHarborBlockEntity::new)
      .validBlock(TaovMainBlocks.ISLAND_HARBOR)
      .register();
   public static final BlockEntityEntry<IslandShipdockBlockEntity> ISLAND_SHIPDOCK = TaovMod.REGISTRATE
      .blockEntity("island_shipdock", IslandShipdockBlockEntity::new)
      .validBlock(TaovMainBlocks.ISLAND_SHIPDOCK)
      .register();
   public static final BlockEntityEntry<IslandArsenalBlockEntity> ISLAND_ARSENAL = TaovMod.REGISTRATE
      .blockEntity("island_arsenal", IslandArsenalBlockEntity::new)
      .validBlock(TaovMainBlocks.ISLAND_ARSENAL)
      .register();
   public static final BlockEntityEntry<IslandAirportBlockEntity> ISLAND_AIRPORT = TaovMod.REGISTRATE
      .blockEntity("island_airport", IslandAirportBlockEntity::new)
      .validBlock(TaovMainBlocks.ISLAND_AIRPORT)
      .register();
   public static final BlockEntityEntry<IslandFactoryBlockEntity> ISLAND_FACTORY = TaovMod.REGISTRATE
      .blockEntity("island_factory", IslandFactoryBlockEntity::new)
      .validBlock(TaovMainBlocks.ISLAND_FACTORY)
      .register();
   public static final BlockEntityEntry<TavernBlockEntity> TAVERN = TaovMod.REGISTRATE
      .blockEntity("tavern", TavernBlockEntity::new)
      .validBlock(TaovMainBlocks.TAVERN)
      .register();
   public static final BlockEntityEntry<VaultClaimerBlockEntity> VAULT_CLAIMER = TaovMod.REGISTRATE
      .blockEntity("vault_claimer", VaultClaimerBlockEntity::new)
      .validBlock(TaovMainBlocks.VAULT_CLAIMER)
      .register();
   public static final BlockEntityEntry<IslandBarrackBlockEntity> ISLAND_BARRACK = TaovMod.REGISTRATE
      .blockEntity("island_barrack", IslandBarrackBlockEntity::new)
      .validBlock(TaovMainBlocks.ISLAND_BARRACK)
      .register();
   public static final BlockEntityEntry<GuildBlockEntity> GUILD = TaovMod.REGISTRATE
      .blockEntity("guild", GuildBlockEntity::new)
      .validBlock(TaovMainBlocks.GUILD)
      .register();

   public static void register() {
   }
}
