package com.verr1.taov.events.game_events;

import com.verr1.taov.blocks.loader.ReloadLoaderBlockEntity;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import net.minecraft.core.BlockPos;

public class ReloadRequestEvent extends GameEvent {
   private final ReloadLoaderBlockEntity reloader;
   private final LinkedHashSet<BlockPos> requestedSources = new LinkedHashSet<>();
   private final LinkedHashSet<BlockPos> requestedDestinations = new LinkedHashSet<>();

   public ReloadRequestEvent(ReloadLoaderBlockEntity reloader) {
      this.reloader = reloader;
   }

   public ReloadLoaderBlockEntity reloader() {
      return this.reloader;
   }

   public void requestSource(BlockPos sourcePos) {
      if (sourcePos != null) {
         this.requestedSources.add(sourcePos.m_7949_());
      }
   }

   public void requestDestination(BlockPos destinationPos) {
      if (destinationPos != null) {
         this.requestedDestinations.add(destinationPos.m_7949_());
      }
   }

   public List<BlockPos> requestedSources() {
      return new ArrayList<>(this.requestedSources);
   }

   public List<BlockPos> requestedDestinations() {
      return new ArrayList<>(this.requestedDestinations);
   }
}
