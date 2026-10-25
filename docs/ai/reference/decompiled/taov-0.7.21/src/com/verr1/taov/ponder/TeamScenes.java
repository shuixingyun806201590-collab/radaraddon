package com.verr1.taov.ponder;

import com.simibubi.create.foundation.ponder.SceneBuilder;
import com.simibubi.create.foundation.ponder.SceneBuildingUtil;
import com.simibubi.create.foundation.ponder.Selection;
import com.simibubi.create.foundation.ponder.element.InputWindowElement;
import com.simibubi.create.foundation.utility.Pointing;
import com.verr1.taov.blocks.teams.application_desk_block.ApplicationDeskBlockEntity;
import com.verr1.taov.blocks.teams.form_printer_block.FormPrinterBlockEntity;
import com.verr1.taov.index.TaovItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.items.ItemStackHandler;

public class TeamScenes {
   public static void teamSetup(SceneBuilder scene, SceneBuildingUtil util) {
      scene.title("teams/team_setup", "Team Setup");
      scene.configureBasePlate(0, 0, 7);
      scene.showBasePlate();
      Selection all = util.select.fromTo(0, 0, 0, 6, 3, 6);
      BlockPos creator = util.grid.at(5, 1, 2);
      BlockPos printer = util.grid.at(5, 2, 1);
      BlockPos palette = util.grid.at(5, 2, 3);
      BlockPos renamer = util.grid.at(5, 1, 4);
      BlockPos desk = util.grid.at(3, 2, 5);
      scene.world.showSection(all, Direction.DOWN);
      scene.overlay.showText(50).text("aaa");
      scene.idle(60);
      scene.overlay.showText(70).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(creator, Direction.WEST));
      scene.idle(80);
      scene.overlay
         .showControls(
            new InputWindowElement(util.vector.blockSurface(creator, Direction.WEST), Pointing.DOWN).rightClick().withItem(TaovItems.EMERALD_CHEQUE.asStack()),
            20
         );
      scene.idle(30);
      scene.overlay.showText(70).text("aaa").pointAt(util.vector.blockSurface(palette, Direction.WEST));
      scene.idle(80);
      scene.overlay
         .showControls(
            new InputWindowElement(util.vector.blockSurface(palette, Direction.WEST), Pointing.DOWN).rightClick().withItem(TaovItems.EMERALD_CHEQUE.asStack()),
            20
         );
      scene.idle(30);
      scene.overlay.showText(70).text("aaa").pointAt(util.vector.blockSurface(renamer, Direction.WEST));
      scene.idle(80);
      scene.overlay
         .showControls(
            new InputWindowElement(util.vector.blockSurface(renamer, Direction.WEST), Pointing.DOWN).rightClick().withItem(new ItemStack(Items.f_42656_)), 20
         );
      scene.idle(30);
      scene.world.createEntity(level -> {
         Entity e = EntityType.f_20529_.m_20615_(level);
         if (e == null) {
            return null;
         } else {
            e.m_6034_(3.0, 1.0, 2.0);
            e.m_20242_(true);
            return e;
         }
      });
      scene.idle(20);
      scene.overlay.showText(70).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(printer, Direction.WEST));
      scene.idle(80);
      scene.overlay
         .showControls(
            new InputWindowElement(util.vector.blockSurface(printer, Direction.WEST), Pointing.DOWN).rightClick().withItem(TaovItems.EMERALD_CHEQUE.asStack()),
            20
         );
      ItemStackHandler inventory = new ItemStackHandler(1);
      inventory.setStackInSlot(0, new ItemStack(TaovItems.TEAM_REQUEST_FORM));
      scene.world
         .modifyBlockEntityNBT(util.select.position(printer), FormPrinterBlockEntity.class, nbt -> nbt.m_128365_("Inventory", inventory.serializeNBT()));
      scene.idle(30);
      scene.overlay.showText(50).text("aaa").pointAt(util.vector.blockSurface(printer, Direction.WEST));
      scene.idle(60);
      scene.overlay.showControls(new InputWindowElement(util.vector.blockSurface(printer, Direction.WEST), Pointing.DOWN).rightClick(), 20);
      scene.world
         .modifyBlockEntityNBT(
            util.select.position(printer), FormPrinterBlockEntity.class, nbt -> nbt.m_128365_("Inventory", new ItemStackHandler(1).serializeNBT())
         );
      scene.idle(30);
      scene.overlay.showText(70).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(util.grid.at(3, 1, 2), Direction.WEST));
      scene.idle(80);
      scene.overlay
         .showControls(
            new InputWindowElement(util.vector.blockSurface(util.grid.at(3, 1, 2), Direction.WEST), Pointing.DOWN)
               .rightClick()
               .withItem(TaovItems.TEAM_REQUEST_FORM.asStack())
               .whileSneaking(),
            20
         );
      scene.idle(30);
      scene.overlay.showText(70).attachKeyFrame().text("aaa").pointAt(util.vector.blockSurface(desk, Direction.WEST));
      scene.idle(80);
      scene.world
         .modifyBlockEntityNBT(util.select.position(desk), ApplicationDeskBlockEntity.class, nbt -> nbt.m_128365_("Inventory", inventory.serializeNBT()));
      scene.overlay
         .showControls(
            new InputWindowElement(util.vector.blockSurface(desk, Direction.WEST), Pointing.DOWN).rightClick().withItem(TaovItems.TEAM_REQUEST_FORM.asStack()),
            20
         );
      scene.idle(30);
      scene.overlay.showText(70).text("aaa").pointAt(util.vector.blockSurface(util.grid.at(3, 1, 2), Direction.WEST));
      scene.idle(80);
      scene.overlay.showControls(new InputWindowElement(util.vector.blockSurface(desk, Direction.WEST), Pointing.DOWN).rightClick(), 20);
      scene.idle(30);
   }
}
