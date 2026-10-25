package com.verr1.controlcraft.foundation.managers.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.verr1.controlcraft.foundation.data.render.RenderableOutline;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;

public class BezierOutliner {
   private final Map<Object, BezierOutliner.OutlineEntry> outlines = Collections.synchronizedMap(new HashMap<>());

   public void tickOutlines() {
      Iterator<BezierOutliner.OutlineEntry> iterator = this.outlines.values().iterator();

      while (iterator.hasNext()) {
         BezierOutliner.OutlineEntry entry = iterator.next();
         entry.tick();
         if (!entry.isAlive()) {
            iterator.remove();
         }
      }
   }

   public BezierOutliner.OutlineEntry showLine(Object slot, Supplier<RenderableOutline> factory) {
      BezierOutliner.OutlineEntry entry = this.outlines.computeIfAbsent(slot, k -> new BezierOutliner.OutlineEntry(factory.get()));
      entry.ticksTillRemoval = 10;
      return entry;
   }

   public RenderableOutline retrieveLine(Object slot) {
      return !this.outlines.containsKey(slot) ? null : this.outlines.get(slot).outline;
   }

   public void changeLine(Object slot, Supplier<RenderableOutline> factory) {
      BezierOutliner.OutlineEntry entry = new BezierOutliner.OutlineEntry(factory.get());
      this.outlines.put(slot, entry);
      entry.ticksTillRemoval = 10;
   }

   public void remove(Object slot) {
      this.outlines.remove(slot);
   }

   public void clear() {
      this.outlines.clear();
   }

   public void renderOutlines(PoseStack ms, MultiBufferSource buffer, Vec3 camera, float pt) {
      this.outlines.forEach((key, entry) -> {
         RenderableOutline outline = entry.getOutline();
         outline.render(ms, buffer, camera, pt);
      });
   }

   public static class OutlineEntry {
      public static final int FADE_TICKS = 8;
      private final RenderableOutline outline;
      private int ticksTillRemoval = 1;
      private boolean eternal = false;

      public OutlineEntry(RenderableOutline outline) {
         this.outline = outline;
      }

      public RenderableOutline getOutline() {
         return this.outline;
      }

      public int getTicksTillRemoval() {
         return this.ticksTillRemoval;
      }

      public BezierOutliner.OutlineEntry setLive(int ticksTillRemoval) {
         this.ticksTillRemoval = ticksTillRemoval;
         return this;
      }

      public BezierOutliner.OutlineEntry eternal(boolean eternal) {
         this.eternal = eternal;
         return this;
      }

      public boolean isAlive() {
         return this.ticksTillRemoval >= -8;
      }

      public boolean isFading() {
         return this.ticksTillRemoval < 0;
      }

      public void tick() {
         if (!this.eternal) {
            this.ticksTillRemoval--;
         }

         this.outline.tick();
      }
   }
}
