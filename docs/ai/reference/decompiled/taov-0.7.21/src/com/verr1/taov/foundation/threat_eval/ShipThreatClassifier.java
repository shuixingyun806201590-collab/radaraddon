package com.verr1.taov.foundation.threat_eval;

import com.verr1.taov.index.TaovTags;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

public final class ShipThreatClassifier {
   public static final int SECTION_SIZE = 8;

   private ShipThreatClassifier() {
   }

   @Nullable
   public static ThreatEntry classify(BlockState state, BlockPos pos) {
      if (state != null && !state.m_60795_()) {
         ThreatCategory category = categoryOf(state);
         if (category == null) {
            return null;
         } else {
            ResourceLocation key = ForgeRegistries.BLOCKS.getKey(state.m_60734_());
            if (key == null) {
               return null;
            } else {
               String blockId = key.toString();
               double weight = ShipThreatWeightLoader.INSTANCE.weightFor(blockId).orElse(category.defaultWeight());
               return new ThreatEntry(
                  pos, blockId, category, weight, Math.floorDiv(pos.m_123341_(), 8), Math.floorDiv(pos.m_123342_(), 8), Math.floorDiv(pos.m_123343_(), 8)
               );
            }
         }
      } else {
         return null;
      }
   }

   @Nullable
   public static ThreatCategory categoryOf(BlockState state) {
      if (state == null || state.m_60795_()) {
         return null;
      } else if (state.m_204336_(TaovTags.TaovBlockTags.SHIP_THREAT_RACK)) {
         return ThreatCategory.RACK;
      } else if (state.m_204336_(TaovTags.TaovBlockTags.SHIP_THREAT_CANNON)) {
         return ThreatCategory.CANNON;
      } else if (state.m_204336_(TaovTags.TaovBlockTags.SHIP_THREAT_AUTOCANNON)) {
         return ThreatCategory.AUTOCANNON;
      } else if (state.m_204336_(TaovTags.TaovBlockTags.SHIP_THREAT_RESOURCE)) {
         return ThreatCategory.RESOURCE;
      } else {
         return state.m_204336_(TaovTags.TaovBlockTags.SHIP_THREAT_WEAKNESS) ? ThreatCategory.WEAKNESS : null;
      }
   }
}
