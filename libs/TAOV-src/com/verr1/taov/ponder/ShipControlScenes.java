package com.verr1.taov.ponder;

import com.simibubi.create.AllItems;
import com.simibubi.create.foundation.ponder.ElementLink;
import com.simibubi.create.foundation.ponder.SceneBuilder;
import com.simibubi.create.foundation.ponder.SceneBuildingUtil;
import com.simibubi.create.foundation.ponder.Selection;
import com.simibubi.create.foundation.ponder.element.EntityElement;
import com.simibubi.create.foundation.ponder.element.InputWindowElement;
import com.simibubi.create.foundation.utility.Pointing;
import com.verr1.taov.entities.loot_eneity.LootEntity;
import com.verr1.taov.index.TaovEntities;
import com.verr1.taov.index.TaovItems;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public class ShipControlScenes {
   public static void shipHelmIntro(SceneBuilder scene, SceneBuildingUtil util) {
      scene.title("ship_helm/ship_helm_intro", "Ship Helm");
      scene.configureBasePlate(0, 0, 5);
      scene.showBasePlate();
      Selection helm = util.select.fromTo(2, 1, 2, 2, 3, 2);
      Selection portals = util.select.fromTo(4, 1, 0, 4, 1, 4);
      scene.world.showSection(helm, Direction.DOWN);
      scene.idle(10);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(2, 3, 2), Direction.WEST));
      scene.idle(90);
      scene.world.setKineticSpeed(util.select.position(2, 1, 2), 256.0F);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(2, 2, 2), Direction.WEST));
      scene.idle(90);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(2, 3, 2), Direction.WEST));
      scene.overlay
         .showControls(
            new InputWindowElement(util.vector.blockSurface(util.grid.at(2, 3, 2), Direction.NORTH), Pointing.DOWN).withItem(new ItemStack(Items.f_42451_)), 20
         );
      scene.idle(90);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(2, 3, 2), Direction.WEST));
      scene.overlay.showControls(new InputWindowElement(util.vector.blockSurface(util.grid.at(2, 3, 2), Direction.NORTH), Pointing.DOWN).rightClick(), 20);
      scene.idle(90);
      scene.rotateCameraY(90.0F);
      scene.world.showSection(portals, Direction.DOWN);
      scene.idle(15);
      scene.overlay
         .showText(80)
         .attachKeyFrame()
         .text("Big cannons need to be placed on cannon mounts to be assembled.")
         .pointAt(util.vector.blockSurface(util.grid.at(4, 1, 0), Direction.NORTH));
      scene.idle(90);
   }

   public static void shipIntro(SceneBuilder scene, SceneBuildingUtil util) {
      scene.title("ship_helm/ship_intro", "Ship intro");
      scene.configureBasePlate(0, 0, 31);
      scene.showBasePlate();
      scene.scaleSceneView(0.5F);
      Selection ship = util.select.fromTo(0, 1, 12, 30, 13, 18);
      Selection half = util.select.fromTo(0, 1, 12, 30, 13, 14);
      scene.world.showSection(ship, Direction.DOWN);
      scene.idle(20);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(1, 7, 16), Direction.WEST));
      scene.idle(90);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(12, 4, 14), Direction.WEST));
      scene.idle(90);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(6, 7, 14), Direction.WEST));
      scene.idle(90);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(22, 9, 12), Direction.WEST));
      scene.idle(90);
      scene.world.hideSection(half, Direction.DOWN);
      scene.idle(20);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(18, 2, 14), Direction.WEST));
      scene.idle(90);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(20, 4, 14), Direction.WEST));
      scene.idle(90);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(16, 4, 14), Direction.WEST));
      scene.idle(90);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(12, 4, 14), Direction.WEST));
      scene.idle(90);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(14, 3, 15), Direction.WEST));
      scene.idle(90);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(15, 3, 14), Direction.WEST));
      scene.idle(90);
      scene.overlay
         .showControls(
            new InputWindowElement(util.vector.blockSurface(util.grid.at(23, 5, 14), Direction.NORTH), Pointing.DOWN).withItem(new ItemStack(Items.f_42451_)),
            20
         );
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(23, 5, 14), Direction.WEST));
      scene.idle(90);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(23, 3, 14), Direction.WEST));
      scene.idle(90);
   }

   public static void lootSalvagerIntro(SceneBuilder scene, SceneBuildingUtil util) {
      scene.title("ship_helm/loot_salvager_intro", "Loot Salvager Intro");
      scene.configureBasePlate(0, 0, 5);
      scene.showBasePlate();
      Selection salvager = util.select.position(2, 3, 2);
      Selection button = util.select.position(1, 3, 2);
      Selection extractor = util.select.fromTo(3, 2, 2, 3, 3, 2);
      Selection container = util.select.fromTo(1, 1, 2, 3, 1, 2);
      scene.world.showSection(salvager, Direction.DOWN);
      scene.idle(10);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(2, 2, 2), Direction.WEST));
      scene.idle(90);
      scene.rotateCameraY(90.0F);
      scene.idle(40);
      scene.rotateCameraY(-90.0F);
      scene.idle(10);
      scene.world.showSection(extractor, Direction.DOWN);
      scene.idle(10);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(3, 3, 2), Direction.WEST));
      scene.idle(90);
      scene.world.showSection(button, Direction.DOWN);
      ElementLink<EntityElement> box = scene.world.createEntity(level -> {
         Entity e = TaovEntities.LOOT_ENTITY.create(level);
         if (e == null) {
            return null;
         } else {
            e.m_6034_(0.0, 1.0, 4.0);
            e.m_20242_(true);
            return e;
         }
      });
      scene.idle(10);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(2, 3, 2), Direction.WEST));
      scene.idle(90);
      scene.overlay.showControls(new InputWindowElement(util.vector.blockSurface(util.grid.at(2, 3, 2), Direction.NORTH), Pointing.DOWN).rightClick(), 20);
      scene.world.modifyEntities(LootEntity.class, Entity::m_146870_);
      scene.idle(30);
      scene.world.showSection(container, Direction.DOWN);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(1, 1, 2), Direction.WEST));
      scene.idle(90);
   }

   public static void stockContainerIntro(SceneBuilder scene, SceneBuildingUtil util) {
      scene.title("ship_helm/stock_container_intro", "Stock Container Intro");
      scene.configureBasePlate(0, 0, 11);
      scene.showBasePlate();
      Selection ship1 = util.select.fromTo(0, 1, 2, 4, 1, 2);
      Selection ship2 = util.select.fromTo(8, 1, 6, 8, 1, 10);
      scene.world.showSection(util.select.position(1, 1, 1), Direction.DOWN);
      scene.world.showSection(util.select.position(9, 1, 9), Direction.DOWN);
      scene.world.showSection(ship1, Direction.DOWN);
      scene.idle(20);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(2, 1, 2), Direction.WEST));
      scene.idle(90);
      scene.overlay
         .showControls(
            new InputWindowElement(util.vector.blockSurface(util.grid.at(2, 1, 2), Direction.NORTH), Pointing.DOWN)
               .rightClick()
               .withItem(TaovItems.LUXURY_TRADE_STOCK.asStack()),
            20
         );
      scene.idle(30);
      scene.world.hideSection(ship1, Direction.DOWN);
      scene.world.showSection(ship2, Direction.DOWN);
      scene.idle(20);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(8, 1, 8), Direction.WEST));
      scene.idle(90);
      scene.overlay.showText(80).text("aaa");
      scene.idle(90);
   }

   public static void premade_ship_setup(SceneBuilder scene, SceneBuildingUtil util) {
      scene.title("ship_helm/premade_ship_setup", "Premade Ship Setup");
      scene.configureBasePlate(0, 0, 7);
      scene.showBasePlate();
      Selection cannon = util.select.fromTo(2, 1, 0, 2, 1, 0);
      Selection board = util.select.fromTo(2, 2, 3, 5, 2, 6);
      Selection helm = util.select.fromTo(2, 3, 4, 2, 3, 4);
      scene.world.showSection(cannon, Direction.DOWN);
      scene.idle(20);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(2, 1, 0), Direction.WEST));
      scene.idle(90);
      scene.world.showSection(board, Direction.DOWN);
      scene.world.showSection(helm, Direction.DOWN);
      scene.idle(10);
      scene.overlay.showControls(new InputWindowElement(util.vector.blockSurface(util.grid.at(2, 3, 4), Direction.NORTH), Pointing.DOWN).rightClick(), 20);
      scene.idle(30);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(3, 3, 4), Direction.WEST));
      scene.idle(90);
      scene.overlay
         .showControls(
            new InputWindowElement(util.vector.blockSurface(util.grid.at(3, 3, 4), Direction.NORTH), Pointing.DOWN)
               .rightClick()
               .withItem(AllItems.SCHEMATIC.asStack()),
            20
         );
      scene.idle(30);
      scene.overlay.showText(60).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(2, 3, 4), Direction.WEST));
      scene.idle(70);
      scene.overlay
         .showControls(
            new InputWindowElement(util.vector.blockSurface(util.grid.at(2, 3, 4), Direction.NORTH), Pointing.DOWN)
               .rightClick()
               .withItem(new ItemStack(Items.f_42386_)),
            20
         );
      scene.idle(20);
      scene.world.hideSection(helm, Direction.UP);
      scene.idle(15);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(2, 1, 0), Direction.WEST));
      scene.idle(90);
      scene.overlay
         .showControls(
            new InputWindowElement(util.vector.blockSurface(util.grid.at(2, 1, 0), Direction.NORTH), Pointing.DOWN).withItem(AllItems.SCHEMATIC.asStack()), 20
         );
      scene.idle(30);
      scene.overlay.showText(80).text("aaa");
      scene.idle(90);
   }

   public static void repair_cannon(SceneBuilder scene, SceneBuildingUtil util) {
      scene.title("ship_helm/repair_cannon", "Repair Cannon");
      scene.configureBasePlate(0, 0, 5);
      scene.showBasePlate();
      Selection all = util.select.fromTo(0, 1, 0, 4, 1, 4);
      scene.world.showSection(all, Direction.DOWN);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(3, 1, 2), Direction.WEST));
      scene.idle(90);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(1, 1, 1), Direction.WEST));
      scene.idle(90);
      ElementLink<EntityElement> crew = scene.world.createEntity(level -> {
         Entity e = TaovEntities.FAKE_NPC.create(level);
         if (e == null) {
            return null;
         } else {
            e.m_6034_(1.5, 1.0, 1.5);
            e.m_20242_(true);
            return e;
         }
      });
      scene.idle(15);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(3, 1, 3), Direction.WEST));
      scene.idle(90);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(3, 1, 2), Direction.WEST));
      scene.idle(90);
      scene.overlay
         .showControls(
            new InputWindowElement(util.vector.blockSurface(util.grid.at(3, 1, 2), Direction.NORTH), Pointing.DOWN)
               .rightClick()
               .withItem(new ItemStack(Items.f_42451_)),
            10
         );
      scene.idle(20);
   }
}
