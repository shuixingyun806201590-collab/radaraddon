package com.verr1.taov.foundation.data.islands.buildings;

import com.verr1.taov.util.TaovMathUtils;
import net.minecraft.core.BlockPos;

public enum BuildingType {
   TRADE_CENTER {
      public CommonBuildingData initialize(BlockPos pos) {
         return null;
      }

      @Override
      public BuildingData getData(BuildingType type, BlockPos pos, int level, double progress) {
         return null;
      }
   },
   COMMON {
      public CommonBuildingData initialize(BlockPos pos) {
         return new CommonBuildingData(COMMON, pos, 1, 0.0);
      }

      public CommonBuildingData getData(BuildingType type, BlockPos pos, int level, double progress) {
         return new CommonBuildingData(type, pos, level, progress);
      }
   },
   ARSENAL {
      public ArsenalBuildingData initialize(BlockPos pos) {
         ArsenalBuildingData data = new ArsenalBuildingData(ARSENAL, pos, TaovMathUtils.randIntInclusive(1, 2), 0.0);
         data.product = ArsenalProductType.randomType();
         return data;
      }

      public ArsenalBuildingData getData(BuildingType type, BlockPos pos, int level, double progress) {
         return new ArsenalBuildingData(type, pos, level, progress);
      }
   },
   AIRPORT {
      public AirportBuildingData initialize(BlockPos pos) {
         return new AirportBuildingData(AIRPORT, pos, 1, 0.0);
      }

      public AirportBuildingData getData(BuildingType type, BlockPos pos, int level, double progress) {
         return new AirportBuildingData(type, pos, level, progress);
      }
   },
   HARBOR {
      public HarborBuildingData initialize(BlockPos pos) {
         int level = TaovMathUtils.randIntInclusive(2, 4);
         return new HarborBuildingData(HARBOR, pos, level, 0.0);
      }

      public HarborBuildingData getData(BuildingType type, BlockPos pos, int level, double progress) {
         return new HarborBuildingData(type, pos, level, progress);
      }
   },
   SHIPYARD {
      public ShipdockBuildingData initialize(BlockPos pos) {
         return new ShipdockBuildingData(SHIPYARD, pos, TaovMathUtils.randIntInclusive(1, 4), 0.0);
      }

      public ShipdockBuildingData getData(BuildingType type, BlockPos pos, int level, double progress) {
         return new ShipdockBuildingData(type, pos, level, progress);
      }
   },
   BARRACK {
      public BarrackBuildingData initialize(BlockPos pos) {
         int initLevel = 0;
         if (Math.random() < 0.0) {
            initLevel = 1;
         }

         return new BarrackBuildingData(BARRACK, pos, initLevel, 0.0);
      }

      public BarrackBuildingData getData(BuildingType type, BlockPos pos, int level, double progress) {
         return new BarrackBuildingData(type, pos, level, progress);
      }
   },
   FACTORY {
      public IndustrialBuildingData initialize(BlockPos pos) {
         return new IndustrialBuildingData(FACTORY, pos, TaovMathUtils.randIntInclusive(1, 3), 0.0);
      }

      public IndustrialBuildingData getData(BuildingType type, BlockPos pos, int level, double progress) {
         return new IndustrialBuildingData(type, pos, level, progress);
      }
   },
   MINER {
      public MinerBuildingData initialize(BlockPos pos) {
         MinerBuildingData data = new MinerBuildingData(MINER, pos, TaovMathUtils.randIntInclusive(1, 3), 0.0);
         data.resourceType = MinerResourceType.randomType();
         data.richness = 0.25 + Math.random() * 0.75;
         return data;
      }

      public MinerBuildingData getData(BuildingType type, BlockPos pos, int level, double progress) {
         return new MinerBuildingData(type, pos, level, progress);
      }
   };

   public abstract BuildingData initialize(BlockPos var1);

   public abstract BuildingData getData(BuildingType var1, BlockPos var2, int var3, double var4);
}
