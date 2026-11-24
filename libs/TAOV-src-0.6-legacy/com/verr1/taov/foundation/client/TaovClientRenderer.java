package com.verr1.taov.foundation.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.verr1.taov.foundation.client.api.IWorldRenderObject;
import com.verr1.taov.workers.TimeCache;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;

public class TaovClientRenderer {
   private final Map<Object, TaovClientRenderer.ObjectEntry> renderObjects = new ConcurrentHashMap<>();

   public void render(PoseStack ms, MultiBufferSource buffer, Vec3 camera, float pt) {
      this.renderObjects.values().forEach(o -> o.renderObject.render(ms, buffer, camera, pt));
   }

   public void tick() {
      this.renderObjects.values().forEach(TaovClientRenderer.ObjectEntry::tick);
      this.renderObjects.values().removeIf(TaovClientRenderer.ObjectEntry::expired);
   }

   public void activateObject(Object key, IWorldRenderObject object, int life) {
      this.renderObjects.put(key, new TaovClientRenderer.ObjectEntry((long)life, object));
   }

   public static class ObjectEntry {
      long spawn = TimeCache.time();
      final long life;
      final IWorldRenderObject renderObject;

      public ObjectEntry(long life, IWorldRenderObject renderObject) {
         this.life = life;
         this.renderObject = renderObject;
      }

      public boolean expired() {
         return TimeCache.time() - this.spawn > this.life * 50L || this.renderObject.isRemoved();
      }

      public void tick() {
         this.renderObject.tick();
      }
   }
}
