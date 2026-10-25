package com.verr1.taov.ponder;

import com.simibubi.create.foundation.ponder.ElementLink;
import com.simibubi.create.foundation.ponder.SceneBuilder;
import com.simibubi.create.foundation.ponder.SceneBuildingUtil;
import com.simibubi.create.foundation.ponder.Selection;
import com.simibubi.create.foundation.ponder.element.EntityElement;
import com.simibubi.create.foundation.ponder.element.InputWindowElement;
import com.simibubi.create.foundation.utility.Pointing;
import com.verr1.taov.index.TaovEntities;
import com.verr1.taov.index.TaovItems;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;

public class NPCScenes {
   public static void npcTool(SceneBuilder scene, SceneBuildingUtil util) {
      scene.title("npc/npc_tool_intro", "NPC Tool Intro");
      scene.configureBasePlate(0, 0, 7);
      scene.showBasePlate();
      Selection all = util.select.fromTo(0, 1, 0, 6, 1, 6);
      scene.world.showSection(all, Direction.UP);
      scene.idle(15);
      ElementLink<EntityElement> crew = scene.world.createEntity(level -> {
         Entity e = TaovEntities.FAKE_NPC.create(level);
         if (e == null) {
            return null;
         } else {
            e.m_6034_(1.5, 1.0, 4.5);
            e.m_20242_(true);
            return e;
         }
      });
      scene.idle(15);
      scene.overlay.showText(80).attachKeyFrame().text("aaa");
      scene.idle(90);
      scene.overlay
         .showControls(
            new InputWindowElement(util.vector.blockSurface(util.grid.at(1, 1, 4), Direction.NORTH), Pointing.DOWN)
               .rightClick()
               .withItem(TaovItems.NPC_TOOL.asStack()),
            20
         );
      scene.idle(30);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(1, 1, 0), Direction.WEST));
      scene.idle(90);
      scene.overlay
         .showControls(
            new InputWindowElement(util.vector.blockSurface(util.grid.at(1, 1, 0), Direction.NORTH), Pointing.DOWN)
               .rightClick()
               .withItem(TaovItems.NPC_TOOL.asStack()),
            20
         );
      scene.world.modifyEntity(crew, e -> e.m_6034_(1.5, 1.0, 0.5));
      scene.idle(30);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(4, 1, 1), Direction.WEST));
      scene.idle(90);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(1, 1, 0), Direction.WEST));
      scene.idle(90);
      scene.overlay
         .showControls(
            new InputWindowElement(util.vector.blockSurface(util.grid.at(1, 1, 0), Direction.NORTH), Pointing.DOWN)
               .rightClick()
               .withItem(TaovItems.NPC_TOOL.asStack()),
            20
         );
      scene.idle(30);
      scene.overlay
         .showControls(
            new InputWindowElement(util.vector.blockSurface(util.grid.at(1, 1, 4), Direction.NORTH), Pointing.DOWN)
               .rightClick()
               .withItem(TaovItems.NPC_TOOL.asStack()),
            20
         );
      scene.world.modifyEntity(crew, e -> e.m_6034_(1.5, 1.0, 4.5));
      scene.idle(30);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(4, 1, 5), Direction.WEST));
      scene.idle(90);
      scene.overlay
         .showControls(
            new InputWindowElement(util.vector.blockSurface(util.grid.at(4, 1, 5), Direction.NORTH), Pointing.DOWN)
               .rightClick()
               .withItem(TaovItems.NPC_TOOL.asStack()),
            20
         );
      scene.world.modifyEntity(crew, Entity::m_146870_);
      scene.idle(30);
   }

   public static void binderTool(SceneBuilder scene, SceneBuildingUtil util) {
      scene.title("npc/binder_tool_intro", "Binder Tool Intro");
      scene.configureBasePlate(0, 0, 7);
      scene.showBasePlate();
      Selection all = util.select.fromTo(0, 1, 0, 6, 1, 6);
      scene.world.showSection(all, Direction.UP);
      scene.idle(15);
      scene.overlay.showText(80).attachKeyFrame().text("aaa");
      scene.idle(90);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(2, 1, 0), Direction.WEST));
      scene.idle(90);
      scene.overlay
         .showControls(
            new InputWindowElement(util.vector.blockSurface(util.grid.at(2, 1, 0), Direction.NORTH), Pointing.DOWN)
               .rightClick()
               .withItem(TaovItems.BINDER_TOOL.asStack()),
            10
         );
      scene.idle(20);
      scene.overlay
         .showControls(
            new InputWindowElement(util.vector.blockSurface(util.grid.at(2, 1, 2), Direction.NORTH), Pointing.DOWN)
               .rightClick()
               .withItem(TaovItems.BINDER_TOOL.asStack()),
            10
         );
      scene.idle(20);
      scene.overlay
         .showControls(
            new InputWindowElement(util.vector.blockSurface(util.grid.at(5, 1, 2), Direction.NORTH), Pointing.DOWN)
               .rightClick()
               .withItem(TaovItems.BINDER_TOOL.asStack()),
            10
         );
      scene.idle(20);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(5, 1, 2), Direction.WEST));
      scene.idle(90);
      scene.overlay.showText(80).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(5, 1, 4), Direction.WEST));
      scene.idle(90);
      scene.overlay
         .showControls(
            new InputWindowElement(util.vector.blockSurface(util.grid.at(5, 1, 4), Direction.NORTH), Pointing.DOWN)
               .rightClick()
               .withItem(TaovItems.BINDER_TOOL.asStack()),
            10
         );
      scene.idle(20);
      scene.overlay
         .showControls(
            new InputWindowElement(util.vector.blockSurface(util.grid.at(5, 1, 2), Direction.NORTH), Pointing.DOWN)
               .rightClick()
               .withItem(TaovItems.BINDER_TOOL.asStack()),
            10
         );
      scene.idle(20);
   }
}
