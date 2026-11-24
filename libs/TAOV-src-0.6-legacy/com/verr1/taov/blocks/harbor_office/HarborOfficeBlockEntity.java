package com.verr1.taov.blocks.harbor_office;

import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.TaovIslandBase;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
import com.verr1.taov.foundation.data.islands.buildings.BuildingData;
import com.verr1.taov.foundation.data.islands.buildings.BuildingType;
import com.verr1.taov.util.TaovBlockRotationUtils;
import com.verr1.taov.util.TaovIslandUtils;
import java.util.HashMap;
import java.util.Map;
import java.util.Map.Entry;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public class HarborOfficeBlockEntity extends TaovIslandBase {
   public static final Consumer<String> EMPTY = s -> {
   };
   public Map<BlockPos, BuildingType> buildingRegistrate = new HashMap<>();
   public String islandStructure = "common_island";
   public static final Serializer<Map<BlockPos, BuildingType>> BUILDING_SER = SerializeUtils.ofMap(
      SerializeUtils.BLOCK_POS, SerializeUtils.ofEnum(BuildingType.class)
   );

   public HarborOfficeBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerSynchronizable(this::buildingRegistrate, this::setBuildingRegistrate, BUILDING_SER, TaovNetKeys.BUILDING_REGISTRATE);
      this.registerString(this::getIslandStructure, this::setIslandStructure, TaovNetKeys.ISLAND_STRUCTURE);
   }

   public void onLoad() {
      super.onLoad();
      if (!this.isClientSide()) {
         if (!TaovIslandUtils.isInIsland(this.level(), this.m_58899_())) {
            ControlCraftServer.SERVER_EXECUTOR.executeLater(this::createIsland, 5);
         }
      }
   }

   public void createIsland() {
      TaovIslandStatsStorage storage = TaovIslandStatsStorage.get(this.level());
      storage.put(this.m_58899_().m_121878_(), TaovIslandUtils.createNewIsland(this.m_58899_(), this.registerBuildings(), this.islandStructure));
      TaovMod.LOGGER.info("created island");
   }

   public Map<Long, BuildingData> registerBuildings() {
      Map<Long, BuildingData> buildings = new HashMap<>();
      BlockPos selfPos = this.m_58899_();

      for (Entry<BlockPos, BuildingType> e : this.buildingRegistrate().entrySet()) {
         BlockPos relativePos = TaovBlockRotationUtils.fromSouth(e.getKey(), (Direction)this.m_58900_().m_61143_(BlockStateProperties.f_61374_));
         BlockPos pos = new BlockPos(
            selfPos.m_123341_() + relativePos.m_123341_(), selfPos.m_123342_() + relativePos.m_123342_(), selfPos.m_123343_() + relativePos.m_123343_()
         );
         TaovMod.LOGGER.info("registering building at " + pos);
         BuildingData initialBuilding = e.getValue().initialize(pos);
         buildings.put(pos.m_121878_(), initialBuilding);
      }

      TaovMod.LOGGER.info("registered buildings as " + buildings.entrySet());
      return buildings;
   }

   public void addBuildingsForRegistrate(Map<BlockPos, BuildingType> buildings) {
      BlockPos selfPos = this.m_58899_();

      for (Entry<BlockPos, BuildingType> e : buildings.entrySet()) {
         BlockPos entryPos = e.getKey();
         BlockPos relativePos = new BlockPos(
            entryPos.m_123341_() - selfPos.m_123341_(), entryPos.m_123342_() - selfPos.m_123342_(), entryPos.m_123343_() - selfPos.m_123343_()
         );
         BlockPos pos = TaovBlockRotationUtils.toSouth(relativePos, (Direction)this.m_58900_().m_61143_(BlockStateProperties.f_61374_));
         this.buildingRegistrate.put(pos, e.getValue());
      }
   }

   @Override
   public void lazyTickServer() {
   }

   public Map<BlockPos, BuildingType> buildingRegistrate() {
      return this.buildingRegistrate;
   }

   public void setBuildingRegistrate(Map<BlockPos, BuildingType> buildingRegistrate) {
      this.buildingRegistrate = buildingRegistrate;
   }

   public String getIslandStructure() {
      return this.islandStructure;
   }

   public void setIslandStructure(String islandStructure) {
      this.islandStructure = islandStructure;
   }
}
