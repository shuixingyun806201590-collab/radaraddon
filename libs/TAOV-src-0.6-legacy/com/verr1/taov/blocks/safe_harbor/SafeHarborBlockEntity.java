package com.verr1.taov.blocks.safe_harbor;

import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.data.TaovSafeSpotData;
import com.verr1.taov.foundation.data.TaovSafeSpotStorage;
import com.verr1.taov.util.TaovIslandUtils;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class SafeHarborBlockEntity extends TaovBlockEntityBase {
   private int safeRange = 210;
   private String name = "default name";
   private int harborLevel = 1;

   public SafeHarborBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerInt(this::safeRange, this::setSafeRange, TaovNetKeys.SAFE_RANGE);
      this.registerString(this::name, this::setName, TaovNetKeys.NAME);
      this.panel().registerUnit(TaovNetKeys.SET_HARBOR, this::setSafeHarbor);
      this.registerInt(this::harborLevel, this::setHarborLevel, TaovNetKeys.HARBOR_LEVEL);
   }

   public void setSafeHarbor() {
      if (!this.isOnShip()) {
         TaovSafeSpotStorage storage = TaovSafeSpotStorage.get(this.level());
         BlockPos pos = this.m_58899_();
         TaovSafeSpotData existData = storage.get(pos);
         if (existData != null) {
            this.harborLevel = existData.harborLevel;
         } else {
            TaovSafeSpotData data = TaovSafeSpotData.getDefault();
            data.name = this.name;
            data.range = this.safeRange;
            storage.put(pos, data);
         }
      }
   }

   public void updateRange(int range, TaovSafeSpotData data) {
      this.safeRange = range;
      data.range = range;
      TaovSafeSpotStorage.get(this.level()).m_77762_();
   }

   public void initializeServer() {
      super.initializeServer();
      Optional<TaovSafeSpotData> safespotOption = TaovIslandUtils.getSafespotAt(this.m_58899_(), this.level());
      if (safespotOption.isEmpty()) {
         this.setSafeHarbor();
      } else {
         this.setSafeRange(safespotOption.get().range);
         this.setHarborLevel(safespotOption.get().harborLevel);
      }
   }

   public int safeRange() {
      return this.safeRange;
   }

   public void setSafeRange(int safeRange) {
      this.safeRange = safeRange;
   }

   public String name() {
      return this.name;
   }

   public void setName(String name) {
      this.name = name;
   }

   public void lazyTickServer() {
   }

   public int harborLevel() {
      return this.harborLevel;
   }

   public void setHarborLevel(int harborLevel) {
      this.harborLevel = harborLevel;
   }
}
