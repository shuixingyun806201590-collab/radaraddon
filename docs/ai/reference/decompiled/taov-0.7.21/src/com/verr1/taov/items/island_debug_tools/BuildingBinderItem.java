package com.verr1.taov.items.island_debug_tools;

import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.TaovIslandBase;
import com.verr1.taov.blocks.TaovIslandBuildingBase;
import com.verr1.taov.blocks.harbor_office.HarborOfficeBlockEntity;
import com.verr1.taov.foundation.data.islands.buildings.BuildingType;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;

public class BuildingBinderItem extends Item {
   public Map<BlockPos, BuildingType> buildingRegistrate = new HashMap<>();

   public BuildingBinderItem(Properties props) {
      super(props);
   }

   public InteractionResult m_6225_(UseOnContext context) {
      super.m_6225_(context);
      Level level = context.m_43725_();
      if (level.m_5776_()) {
         return InteractionResult.SUCCESS;
      } else if (context.m_43723_().m_6144_()) {
         this.buildingRegistrate.clear();
         TaovMod.LOGGER.info("wand cleared");
         return InteractionResult.SUCCESS;
      } else {
         BlockPos clickedPos = context.m_8083_();
         BlockEntity be = level.m_7702_(clickedPos);
         if (be instanceof TaovIslandBase islandBlock) {
            if (be instanceof HarborOfficeBlockEntity hobe) {
               hobe.addBuildingsForRegistrate(this.buildingRegistrate);
               TaovMod.LOGGER.info("hobe added");
               this.buildingRegistrate.clear();
               return InteractionResult.SUCCESS;
            }

            if (be instanceof TaovIslandBuildingBase ibbbe) {
               this.buildingRegistrate.put(clickedPos, ibbbe.getBuildingType());
            }
         } else {
            if (level.m_8055_(clickedPos).m_60734_().equals(Blocks.f_50440_)) {
               this.buildingRegistrate.put(clickedPos, BuildingType.SHIPYARD);
            } else if (level.m_8055_(clickedPos).m_60734_().equals(Blocks.f_50069_)) {
               this.buildingRegistrate.put(clickedPos, BuildingType.HARBOR);
            } else if (level.m_8055_(clickedPos).m_60734_().equals(Blocks.f_50074_)) {
               this.buildingRegistrate.put(clickedPos, BuildingType.ARSENAL);
            } else {
               this.buildingRegistrate.put(clickedPos, BuildingType.FACTORY);
            }

            TaovMod.LOGGER.info("added point at " + clickedPos);
         }

         return InteractionResult.SUCCESS;
      }
   }
}
