package com.verr1.taov.foundation.client;

import com.simibubi.create.AllItems;
import com.simibubi.create.CreateClient;
import com.verr1.taov.blocks.loader.ReloadLoaderBlockEntity;
import com.verr1.taov.blocks.loader.ReloaderMode;
import com.verr1.taov.foundation.client.api.Tickable;
import java.awt.Color;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public class ReloadLoaderOutliner implements Tickable {
   private static final int OUTLINE_TTL = 2;
   private static final float CONFIG_BOX_WIDTH = 0.0625F;
   private static final float CONFIG_LINE_WIDTH = 0.05F;
   private static final float CURRENT_BOX_WIDTH = 0.09375F;
   private static final float CURRENT_LINE_WIDTH = 0.09375F;
   private static final int SOURCE_COLOR = new Color(232, 78, 78).getRGB();
   private static final int DESTINATION_COLOR = new Color(70, 201, 173).getRGB();
   private static final int SHARED_COLOR = new Color(255, 198, 79).getRGB();
   private final Set<Object> activeSlots = new HashSet<>();

   @Override
   public void tick() {
      Set<Object> nextSlots = new HashSet<>();
      ReloadLoaderBlockEntity loader = this.getLookedAtLoader();
      if (loader != null) {
         if (Minecraft.m_91087_().f_91074_ != null && Minecraft.m_91087_().f_91074_.m_6144_()) {
            this.drawCurrentTargets(loader, nextSlots);
         } else {
            this.drawConfiguredTargets(loader, nextSlots);
         }
      }

      this.syncSlots(nextSlots);
   }

   private ReloadLoaderBlockEntity getLookedAtLoader() {
      Minecraft mc = Minecraft.m_91087_();
      if (mc.f_91074_ != null && mc.f_91073_ != null && isHoldingWrench(mc.f_91074_) && mc.f_91077_ instanceof BlockHitResult hit) {
         BlockEntity be = mc.f_91073_.m_7702_(hit.m_82425_());
         return be instanceof ReloadLoaderBlockEntity ? (ReloadLoaderBlockEntity)be : null;
      } else {
         return null;
      }
   }

   private void drawConfiguredTargets(ReloadLoaderBlockEntity loader, Set<Object> nextSlots) {
      BlockPos loaderPos = loader.m_58899_();
      Set<BlockPos> sourcePositions = this.visibleSourcePositions(loader);
      Set<BlockPos> destinationPositions = this.visibleDestinationPositions(loader);
      LinkedHashSet<BlockPos> targets = new LinkedHashSet<>();
      targets.addAll(sourcePositions);
      targets.addAll(destinationPositions);

      for (BlockPos targetPos : targets) {
         ReloadLoaderOutliner.RenderRole role = classify(sourcePositions.contains(targetPos), destinationPositions.contains(targetPos));
         this.drawTarget(loaderPos, targetPos, role, false, nextSlots);
      }
   }

   private Set<BlockPos> visibleSourcePositions(ReloadLoaderBlockEntity loader) {
      return loader.sourceMode() == ReloaderMode.NEAREST
         ? normalizedPositions(loader.nearestSourceCandidates())
         : absolutePositions(loader.m_58899_(), loader.sourceOffsets());
   }

   private Set<BlockPos> visibleDestinationPositions(ReloadLoaderBlockEntity loader) {
      return loader.destinationMode() == ReloaderMode.NEAREST
         ? normalizedPositions(loader.nearestDestinationCandidates())
         : absolutePositions(loader.m_58899_(), loader.destinationOffsets());
   }

   private void drawCurrentTargets(ReloadLoaderBlockEntity loader, Set<Object> nextSlots) {
      BlockPos loaderPos = loader.m_58899_();
      BlockPos currentSource = normalizePos(loader.currentSourcePos());
      BlockPos currentDestination = normalizePos(loader.currentDestinationPos());
      if (currentSource != null && currentSource.equals(currentDestination)) {
         this.drawTarget(loaderPos, currentSource, ReloadLoaderOutliner.RenderRole.SHARED, true, nextSlots);
      } else {
         if (currentSource != null) {
            this.drawTarget(loaderPos, currentSource, ReloadLoaderOutliner.RenderRole.SOURCE, true, nextSlots);
         }

         if (currentDestination != null) {
            this.drawTarget(loaderPos, currentDestination, ReloadLoaderOutliner.RenderRole.DESTINATION, true, nextSlots);
         }
      }
   }

   private void drawTarget(BlockPos loaderPos, BlockPos targetPos, ReloadLoaderOutliner.RenderRole role, boolean current, Set<Object> nextSlots) {
      int color = role.color;
      float boxWidth = current ? 0.09375F : 0.0625F;
      float lineWidth = current ? 0.09375F : 0.05F;
      Object boxSlot = slot("box", loaderPos, targetPos, role, current);
      CreateClient.OUTLINER.showAABB(boxSlot, new AABB(targetPos), 2).colored(color).lineWidth(boxWidth).disableLineNormals();
      nextSlots.add(boxSlot);
      Object lineSlot = slot("line", loaderPos, targetPos, role, current);
      CreateClient.OUTLINER.showLine(lineSlot, Vec3.m_82512_(loaderPos), Vec3.m_82512_(targetPos)).colored(color).lineWidth(lineWidth).disableLineNormals();
      nextSlots.add(lineSlot);
   }

   private void syncSlots(Set<Object> nextSlots) {
      for (Object slot : this.activeSlots) {
         if (!nextSlots.contains(slot)) {
            CreateClient.OUTLINER.remove(slot);
         }
      }

      this.activeSlots.clear();
      this.activeSlots.addAll(nextSlots);
   }

   private static Set<BlockPos> absolutePositions(BlockPos origin, List<BlockPos> offsets) {
      LinkedHashSet<BlockPos> absolutePositions = new LinkedHashSet<>();
      if (offsets == null) {
         return absolutePositions;
      } else {
         offsets.stream().map(origin::m_121955_).map(BlockPos::m_7949_).forEach(absolutePositions::add);
         return absolutePositions;
      }
   }

   private static Set<BlockPos> normalizedPositions(List<BlockPos> positions) {
      LinkedHashSet<BlockPos> normalized = new LinkedHashSet<>();
      if (positions == null) {
         return normalized;
      } else {
         positions.stream().map(ReloadLoaderOutliner::normalizePos).filter(pos -> pos != null).forEach(normalized::add);
         return normalized;
      }
   }

   private static BlockPos normalizePos(BlockPos pos) {
      return pos != null && !pos.equals(BlockPos.f_121853_) ? pos.m_7949_() : null;
   }

   private static boolean isHoldingWrench(Player player) {
      return AllItems.WRENCH.isIn(player.m_21205_()) || AllItems.WRENCH.isIn(player.m_21206_());
   }

   private static ReloadLoaderOutliner.RenderRole classify(boolean source, boolean destination) {
      if (source && destination) {
         return ReloadLoaderOutliner.RenderRole.SHARED;
      } else {
         return source ? ReloadLoaderOutliner.RenderRole.SOURCE : ReloadLoaderOutliner.RenderRole.DESTINATION;
      }
   }

   private static Object slot(String type, BlockPos loaderPos, BlockPos targetPos, ReloadLoaderOutliner.RenderRole role, boolean current) {
      return "reload_loader_" + type + "_" + current + "_" + role.name() + "_" + loaderPos.m_121878_() + "_" + targetPos.m_121878_();
   }

   private static enum RenderRole {
      SOURCE(ReloadLoaderOutliner.SOURCE_COLOR),
      DESTINATION(ReloadLoaderOutliner.DESTINATION_COLOR),
      SHARED(ReloadLoaderOutliner.SHARED_COLOR);

      private final int color;

      private RenderRole(int color) {
         this.color = color;
      }
   }
}
