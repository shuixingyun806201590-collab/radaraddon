package com.verr1.taov.foundation.client.info_display;

import com.verr1.taov.blocks.info_displayer.InfoDisplayBlockEntity;
import com.verr1.taov.foundation.client.info_display.info_getter.NetInfoGetter;
import com.verr1.taov.misc.track.ProjectileTracker;
import com.verr1.taov.util.LatchBoolean;
import com.verr1.taov.workers.TimeCache;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.client.gui.overlay.ForgeGui;

public class BlockInfoDisplay {
   public static int HARDCODED_WIDTH = 24;
   public static int HARDCODED_LINE_COUNT = 2;
   private long clientShipOn = -1L;
   private final List<GridGuiObject<?>> guiObjects = new ArrayList<>();
   private final Map<Object, BlockInfoDisplay.ObjectEntry> worldObjects = new ConcurrentHashMap<>();
   private final LatchBoolean dirty = new LatchBoolean(true, 10);
   private final LatchBoolean someOneTold = new LatchBoolean(false, 10);

   public void render(ForgeGui gui, GuiGraphics graphics, float partialTick, int screenWidth, int screenHeight) {
      List<GridGuiObject<?>> all = new ArrayList<>(this.worldObjects.values().stream().map(objx -> objx.renderObject).toList());
      all.sort(Comparator.comparingInt(GridGuiObject::layoutPriority));
      int size = all.size();
      int startY = screenHeight - 55;
      int startX = screenWidth / 2 - size * HARDCODED_WIDTH / 2 / HARDCODED_LINE_COUNT;

      for (int i = 0; i < size; i++) {
         int wIndex = i / HARDCODED_LINE_COUNT;
         int hIndex = i % HARDCODED_LINE_COUNT;
         GridGuiObject<?> obj = all.get(i);
         int screenX = startX + wIndex * HARDCODED_WIDTH;
         int screenY = startY - hIndex * HARDCODED_WIDTH;
         obj.renderAt(gui, graphics, partialTick, screenX, screenY);
      }
   }

   public void activateObject(Object key, GridGuiObject<?> object, int life) {
      this.worldObjects.put(key, new BlockInfoDisplay.ObjectEntry((long)life, object));
   }

   public void activateObjects() {
      this.guiObjects.forEach(obj -> {
         obj.tick();
         this.activateObject(obj.boundPosition(), (GridGuiObject<?>)obj, 4);
      });
   }

   public void told(InfoDisplayBlockEntity ide) {
      if (ide.isOnShip()) {
         if (ide.getShipOrGroundID() == this.clientShipOn) {
            this.someOneTold.latch();
            if (!this.dirty.peek()) {
               this.refreshFor(ide);
               this.dirty.latch();
            }
         }
      }
   }

   public void validate() {
      long currentClientShipOn = ProjectileTracker.info(Minecraft.m_91087_().f_91074_);
      if (currentClientShipOn != this.clientShipOn) {
         this.dirty.forceSet(false);
      }

      this.clientShipOn = currentClientShipOn;
      if (this.clientShipOn == -1L || !this.someOneTold.peek()) {
         this.guiObjects.clear();
         NetInfoGetter.CLIENT_CACHE.clear();
      }

      this.worldObjects.entrySet().removeIf(e -> e.getValue().expired() || !e.getValue().renderObject.isValid());
   }

   public void refreshFor(InfoDisplayBlockEntity ide) {
      this.guiObjects.clear();
      ide.boundOffsetPositions()
         .stream()
         .map(p -> p.m_121955_(ide.m_58899_()))
         .map(BlockInfoDisplay::createByType)
         .filter(Objects::nonNull)
         .forEach(this.guiObjects::add);
   }

   public void tick() {
      this.validate();
      this.activateObjects();
      this.someOneTold.tick();
      this.dirty.tick();
   }

   public static GridGuiObject<?> createByType(BlockPos pos) {
      Level level = Minecraft.m_91087_().f_91073_;
      if (level == null) {
         return null;
      } else {
         BlockEntity be = level.m_7702_(pos);
         return be == null ? null : InfoDisplayProvider.autoGet(be);
      }
   }

   public static class ObjectEntry {
      long spawn = TimeCache.time();
      final long life;
      final GridGuiObject<?> renderObject;

      public ObjectEntry(long life, GridGuiObject<?> renderObject) {
         this.life = life;
         this.renderObject = renderObject;
      }

      public boolean expired() {
         return TimeCache.time() - this.spawn > this.life * 50L;
      }

      public void tick() {
         this.renderObject.tick();
      }
   }
}
