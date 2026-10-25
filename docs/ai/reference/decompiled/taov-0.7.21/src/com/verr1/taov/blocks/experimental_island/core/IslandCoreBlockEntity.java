package com.verr1.taov.blocks.experimental_island.core;

import com.verr1.taov.blocks.TaovIslandBase;
import com.verr1.taov.experimental_island.domain.IslandState;
import com.verr1.taov.experimental_island.runtime.IslandLevelRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class IslandCoreBlockEntity extends TaovIslandBase {
   public IslandCoreBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
   }

   public void onLoad() {
      super.onLoad();
      this.ensureTestIsland();
   }

   @Override
   public void lazyTickServer() {
      super.lazyTickServer();
      this.ensureTestIsland();
   }

   public void forceSimulationStep(Player player) {
      IslandLevelRuntime runtime = IslandLevelRuntime.get(this.level());
      runtime.ensureTestIsland(this.m_58899_());
      runtime.forceSimulationStep();
      player.m_5661_(Component.m_237113_("experimental island forced one simulation step"), false);
      this.sendIslandSummary(player);
   }

   public void sendIslandSummary(Player player) {
      IslandState island = IslandLevelRuntime.get(this.level()).ensureTestIsland(this.m_58899_());
      String summary = String.format(
         "island tier=%d/%d dev=%.2f treasury=%.0f food=%.1f buildings=%d construction=%d repair=%d projection=%s",
         island.islandTier(),
         island.maxIslandTier(),
         island.development(),
         island.treasury(),
         island.food(),
         island.buildingCount(),
         island.constructionJobCount(),
         island.repairJobCount(),
         island.runtimeFlags().instantProjectionJobs() ? "instant" : "staged"
      );
      player.m_5661_(Component.m_237113_(summary), false);
   }

   private void ensureTestIsland() {
      if (!this.isClientSide()) {
         IslandLevelRuntime.get(this.level()).ensureTestIsland(this.m_58899_());
      }
   }
}
