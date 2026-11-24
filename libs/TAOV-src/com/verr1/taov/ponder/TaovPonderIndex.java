package com.verr1.taov.ponder;

import com.simibubi.create.foundation.ponder.PonderLocalization;
import com.simibubi.create.foundation.ponder.PonderRegistrationHelper;
import com.tterrag.registrate.util.entry.ItemProviderEntry;
import com.verr1.taov.TaovMod;
import com.verr1.taov.index.TaovItems;
import com.verr1.taov.index.blocks.TaovMainBlocks;
import com.verr1.taov.index.blocks.TaovWeaponBlocks;

public class TaovPonderIndex {
   private static final PonderRegistrationHelper HELPER = new PonderRegistrationHelper("taov_core");

   public static void register() {
      HELPER.forComponents(
            new ItemProviderEntry[]{
               TaovMainBlocks.PLAYER_HELM,
               TaovMainBlocks.PRIMARY_PLAYER_HELM_KINETIC_PORTAL,
               TaovMainBlocks.ECONOMY_PLAYER_HELM_KINETIC_PORTAL,
               TaovMainBlocks.PLAYER_HELM_KINETIC_PORTAL,
               TaovMainBlocks.ENHANCED_PLAYER_HELM_KINETIC_PORTAL,
               TaovMainBlocks.HEAVY_PLAYER_HELM_KINETIC_PORTAL,
               TaovMainBlocks.ULTRA_PLAYER_HELM_KINETIC_PORTAL
            }
         )
         .addStoryBoard("ship_helm/premade_ship_setup", ShipControlScenes::premade_ship_setup)
         .addStoryBoard("ship_helm/ship_helm_intro", ShipControlScenes::shipHelmIntro)
         .addStoryBoard("ship_helm/ship_intro", ShipControlScenes::shipIntro);
      HELPER.forComponents(
            new ItemProviderEntry[]{
               TaovMainBlocks.PLAYER_CANNON_CONTROLLER,
               TaovMainBlocks.PLAYER_CANNON_CONTROLLER_KINETIC_PORTAL,
               TaovMainBlocks.PRIMARY_PLAYER_CANNON_CONTROLLER_KINETIC_PORTAL,
               TaovMainBlocks.ECONOMY_PLAYER_CANNON_CONTROLLER_KINETIC_PORTAL
            }
         )
         .addStoryBoard("fire_control/fire_control_intro", FireControlScenes::fireControlIntro)
         .addStoryBoard("fire_control/enemy_ship_intro", FireControlScenes::enemyShipIntro);
      HELPER.forComponents(new ItemProviderEntry[]{TaovMainBlocks.AUTO_PLAYER_CANNON_CONTROLLER})
         .addStoryBoard("fire_control/auto_fire_control_intro", FireControlScenes::autoFireControlIntro)
         .addStoryBoard("fire_control/auto_fire_control_range", FireControlScenes::autoFireControlRange);
      HELPER.forComponents(
            new ItemProviderEntry[]{
               TaovMainBlocks.TEAM_FOUNDATION_BLOCK,
               TaovMainBlocks.TEAM_PALETTE,
               TaovMainBlocks.TEAM_RENAMER,
               TaovMainBlocks.FORM_PRINTER,
               TaovMainBlocks.APPLICATION_DESK_BLOCK,
               TaovItems.TEAM_REQUEST_FORM
            }
         )
         .addStoryBoard("teams/team_setup", TeamScenes::teamSetup);
      HELPER.forComponents(new ItemProviderEntry[]{TaovMainBlocks.LOOT_SALVAGER})
         .addStoryBoard("ship_helm/loot_salvager_intro", ShipControlScenes::lootSalvagerIntro);
      HELPER.forComponents(new ItemProviderEntry[]{TaovMainBlocks.SHIP_STOCK_CONTAINER})
         .addStoryBoard("ship_helm/stock_container_intro", ShipControlScenes::stockContainerIntro);
      HELPER.forComponents(new ItemProviderEntry[]{TaovItems.NPC_TOOL}).addStoryBoard("npc/npc_tool_intro", NPCScenes::npcTool);
      HELPER.forComponents(new ItemProviderEntry[]{TaovItems.BINDER_TOOL}).addStoryBoard("npc/binder_tool_intro", NPCScenes::binderTool);
      HELPER.forComponents(new ItemProviderEntry[]{TaovMainBlocks.SCHEMATIC_CANNON}).addStoryBoard("ship_helm/repair_cannon", ShipControlScenes::repair_cannon);
      HELPER.forComponents(new ItemProviderEntry[]{TaovWeaponBlocks.CANNON_COMPANION})
         .addStoryBoard("fire_control/cannon_companion", FireControlScenes::cannonCompanion);
   }

   public static void registerLang() {
      PonderLocalization.provideRegistrateLang(TaovMod.REGISTRATE);
   }
}
