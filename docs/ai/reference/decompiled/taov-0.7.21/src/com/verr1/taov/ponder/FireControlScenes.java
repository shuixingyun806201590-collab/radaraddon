package com.verr1.taov.ponder;

import com.simibubi.create.AllItems;
import com.simibubi.create.foundation.ponder.ElementLink;
import com.simibubi.create.foundation.ponder.SceneBuilder;
import com.simibubi.create.foundation.ponder.SceneBuildingUtil;
import com.simibubi.create.foundation.ponder.Selection;
import com.simibubi.create.foundation.ponder.element.EntityElement;
import com.simibubi.create.foundation.ponder.element.InputWindowElement;
import com.simibubi.create.foundation.utility.Pointing;
import com.verr1.taov.index.TaovEntities;
import com.verr1.taov.index.TaovItems;
import com.verr1.taov.index.blocks.TaovMainBlocks;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;

public class FireControlScenes {
   public static void fireControlIntro(SceneBuilder scene, SceneBuildingUtil util) {
      scene.title("fire_control/fire_control_intro", "Fire Control");
      scene.configureBasePlate(0, 0, 7);
      scene.showBasePlate();
      Selection portal = util.select.fromTo(4, 1, 2, 4, 2, 2);
      Selection fc = util.select.fromTo(4, 3, 2, 4, 3, 2);
      Selection cannons = util.select.fromTo(0, 1, 4, 3, 3, 6);
      scene.world.showSection(portal, Direction.DOWN);
      scene.world.showSection(fc, Direction.DOWN);
      scene.idle(10);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(4, 3, 2), Direction.WEST));
      scene.idle(90);
      scene.world.setKineticSpeed(util.select.position(4, 1, 2), 256.0F);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(4, 2, 2), Direction.WEST));
      scene.idle(90);
      scene.world.hideSection(fc, Direction.DOWN);
      scene.world.showSection(cannons, Direction.DOWN);
      scene.idle(15);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(4, 3, 2), Direction.WEST));
      scene.idle(90);
      scene.overlay
         .showControls(
            new InputWindowElement(util.vector.blockSurface(util.grid.at(2, 1, 4), Direction.NORTH), Pointing.DOWN)
               .rightClick()
               .withItem(TaovMainBlocks.PLAYER_CANNON_CONTROLLER.asStack()),
            20
         );
      scene.idle(30);
      scene.overlay
         .showControls(
            new InputWindowElement(util.vector.blockSurface(util.grid.at(2, 1, 6), Direction.NORTH), Pointing.DOWN)
               .rightClick()
               .withItem(TaovMainBlocks.PLAYER_CANNON_CONTROLLER.asStack()),
            20
         );
      scene.idle(30);
      scene.world.showSection(fc, Direction.DOWN);
      scene.idle(15);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(4, 3, 2), Direction.WEST));
      scene.overlay.showControls(new InputWindowElement(util.vector.blockSurface(util.grid.at(4, 3, 2), Direction.NORTH), Pointing.DOWN).rightClick(), 20);
      scene.idle(90);
   }

   public static void enemyShipIntro(SceneBuilder scene, SceneBuildingUtil util) {
      scene.title("fire_control/enemy_ship_intro", "Enemy Ship intro");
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
      scene.world.hideSection(half, Direction.DOWN);
      scene.idle(20);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(16, 3, 14), Direction.WEST));
      scene.idle(90);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(19, 8, 14), Direction.WEST));
      scene.idle(90);
   }

   public static void autoFireControlIntro(SceneBuilder scene, SceneBuildingUtil util) {
      scene.title("fire_control/auto_fire_control_intro", "Auto Fire Control");
      scene.configureBasePlate(0, 0, 7);
      scene.showBasePlate();
      Selection portal = util.select.fromTo(4, 1, 2, 4, 2, 2);
      Selection fc = util.select.fromTo(4, 3, 2, 4, 3, 2);
      Selection cannons = util.select.fromTo(0, 1, 4, 3, 3, 6);
      Selection seat = util.select.fromTo(1, 1, 2, 1, 1, 2);
      scene.world.showSection(portal, Direction.DOWN);
      scene.world.showSection(fc, Direction.DOWN);
      scene.idle(10);
      scene.overlay.showText(120).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(4, 3, 2), Direction.WEST));
      scene.idle(130);
      scene.world.setKineticSpeed(util.select.position(4, 1, 2), 256.0F);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(4, 2, 2), Direction.WEST));
      scene.idle(90);
      scene.world.hideSection(fc, Direction.DOWN);
      scene.world.showSection(cannons, Direction.DOWN);
      scene.idle(15);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(4, 3, 2), Direction.WEST));
      scene.idle(90);
      scene.overlay
         .showControls(
            new InputWindowElement(util.vector.blockSurface(util.grid.at(2, 1, 4), Direction.NORTH), Pointing.DOWN)
               .rightClick()
               .withItem(TaovMainBlocks.AUTO_PLAYER_CANNON_CONTROLLER.asStack()),
            20
         );
      scene.idle(30);
      scene.overlay
         .showControls(
            new InputWindowElement(util.vector.blockSurface(util.grid.at(2, 1, 6), Direction.NORTH), Pointing.DOWN)
               .rightClick()
               .withItem(TaovMainBlocks.AUTO_PLAYER_CANNON_CONTROLLER.asStack()),
            20
         );
      scene.idle(30);
      scene.world.showSection(fc, Direction.DOWN);
      scene.idle(15);
      scene.world.showSection(seat, Direction.DOWN);
      scene.idle(15);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(1, 1, 2), Direction.WEST));
      scene.idle(90);
      scene.overlay
         .showControls(
            new InputWindowElement(util.vector.blockSurface(util.grid.at(1, 1, 2), Direction.NORTH), Pointing.DOWN)
               .rightClick()
               .withItem(TaovItems.NPC_TOOL.asStack()),
            20
         );
      scene.idle(30);
      scene.overlay
         .showControls(
            new InputWindowElement(util.vector.blockSurface(util.grid.at(4, 3, 2), Direction.NORTH), Pointing.DOWN)
               .rightClick()
               .withItem(TaovItems.NPC_TOOL.asStack()),
            20
         );
      scene.idle(30);
      ElementLink<EntityElement> crew = scene.world.createEntity(level -> {
         Entity e = TaovEntities.FAKE_NPC.create(level);
         if (e == null) {
            return null;
         } else {
            e.m_6034_(1.5, 1.0, 2.5);
            e.m_20242_(true);
            return e;
         }
      });
      scene.idle(20);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(1, 1, 2), Direction.WEST));
      scene.idle(90);
   }

   public static void autoFireControlRange(SceneBuilder scene, SceneBuildingUtil util) {
      scene.title("fire_control/auto_fire_control_range", "Auto Fire Control Range");
      scene.configureBasePlate(0, 0, 7);
      scene.showBasePlate();
      Selection base = util.select.fromTo(0, 1, 0, 6, 1, 6);
      Selection fc = util.select.fromTo(3, 2, 3, 3, 3, 3);
      scene.world.showSection(fc, Direction.DOWN);
      scene.idle(10);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(3, 3, 3), Direction.WEST));
      scene.idle(90);
      scene.overlay.showControls(new InputWindowElement(util.vector.blockSurface(util.grid.at(3, 3, 3), Direction.NORTH), Pointing.DOWN).rightClick(), 20);
      scene.idle(30);
      scene.world.showSection(base, Direction.DOWN);
      scene.idle(15);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(0, 1, 3), Direction.WEST));
      scene.idle(90);
      scene.rotateCameraY(90.0F);
      scene.idle(50);
      scene.rotateCameraY(-90.0F);
      scene.idle(15);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(0, 1, 0), Direction.WEST));
      scene.idle(90);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(6, 1, 0), Direction.WEST));
      scene.idle(90);
   }

   public static void cannonCompanion(SceneBuilder scene, SceneBuildingUtil util) {
      scene.title("fire_control/cannon_companion", "Cannon Companion");
      scene.configureBasePlate(0, 0, 7);
      scene.showBasePlate();
      Selection guns1 = util.select.fromTo(1, 1, 3, 4, 3, 3);
      Selection ccp = util.select.fromTo(3, 1, 2, 3, 1, 2);
      Selection tur2 = util.select.fromTo(1, 2, 2, 4, 2, 2);
      Selection tur1 = util.select.fromTo(1, 2, 3, 4, 2, 3);
      Selection guns2 = util.select.fromTo(1, 1, 1, 4, 3, 1);
      Selection guns3 = util.select.fromTo(1, 1, 4, 4, 3, 5);
      scene.world.showSection(guns1, Direction.DOWN);
      scene.idle(10);
      scene.overlay.showText(50).attachKeyFrame().text("aaa");
      scene.idle(90);
      scene.world.showSection(ccp, Direction.DOWN);
      scene.idle(20);
      scene.overlay
         .showControls(
            new InputWindowElement(util.vector.blockSurface(util.grid.at(3, 2, 3), Direction.NORTH), Pointing.DOWN)
               .rightClick()
               .withItem(AllItems.SUPER_GLUE.asStack()),
            20
         );
      scene.idle(30);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(3, 1, 2), Direction.WEST));
      scene.idle(90);
      scene.world.hideSection(tur1, Direction.DOWN);
      scene.world.hideSection(ccp, Direction.DOWN);
      scene.idle(20);
      scene.world.showSection(guns2, Direction.DOWN);
      scene.idle(10);
      scene.world.showSection(ccp, Direction.DOWN);
      scene.idle(20);
      scene.world.showSection(tur2, Direction.DOWN);
      scene.idle(20);
      scene.overlay
         .showControls(
            new InputWindowElement(util.vector.blockSurface(util.grid.at(3, 2, 2), Direction.NORTH), Pointing.DOWN)
               .rightClick()
               .withItem(AllItems.SUPER_GLUE.asStack()),
            20
         );
      scene.idle(30);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(3, 1, 2), Direction.WEST));
      scene.idle(90);
      scene.world.hideSection(tur2, Direction.DOWN);
      scene.world.hideSection(ccp, Direction.DOWN);
      scene.idle(10);
      scene.world.showSection(guns3, Direction.DOWN);
      scene.idle(10);
      scene.world.showSection(ccp, Direction.DOWN);
      scene.idle(10);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(3, 1, 4), Direction.WEST));
      scene.idle(90);
   }
}
