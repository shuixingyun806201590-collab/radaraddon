package com.verr1.taov.foundation.client;

import com.simibubi.create.foundation.mixin.accessor.GameRendererAccessor;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.foundation.client.api.IProjectionConfig;
import com.verr1.taov.foundation.client.api.IProjector;
import com.verr1.taov.foundation.client.api.IWorldGuiObject;
import com.verr1.taov.foundation.client.api.ProjectionResult;
import com.verr1.taov.foundation.client.hud.objects.ShipDistanceGuiObject;
import com.verr1.taov.workers.TimeCache;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.joml.Vector2d;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.Vector3f;
import org.valkyrienskies.mod.common.util.VectorConversionsMCKt;

public class TaovClientHud {
   private final Map<Object, TaovClientHud.ObjectEntry> worldObjects = new ConcurrentHashMap<>();

   public void activateObject(Object key, IWorldGuiObject object, int life) {
      this.worldObjects.put(key, new TaovClientHud.ObjectEntry((long)life, object));
   }

   public void render(ForgeGui gui, GuiGraphics graphics, float partialTick, int screenWidth, int screenHeight) {
      Minecraft mc = Minecraft.m_91087_();
      if (mc.f_91074_ != null && mc.f_91073_ != null) {
         Camera camera = mc.f_91063_.m_109153_();
         Vector3dc cameraPos = VectorConversionsMCKt.toJOML(camera.m_90583_());
         Quaternionfc cameraInverseRot = camera.m_253121_().conjugate(new Quaternionf());
         double fov = ((GameRendererAccessor)mc.f_91063_).create$callGetFov(camera, partialTick, true);
         float aspect = (float)screenWidth / (float)screenHeight;
         float fovRad = (float)Math.toRadians(fov);
         float tanHalfFov = (float)Math.tan((double)fovRad / 2.0);
         IProjector projector = (worldPos, config) -> {
            Vector3dc relative = worldPos.sub(cameraPos, new Vector3d());
            Vector3f viewSpace = new Vector3f((float)relative.x(), (float)relative.y(), (float)relative.z());
            cameraInverseRot.transform(viewSpace);
            viewSpace.setComponent(1, -viewSpace.y());
            IProjectionConfig.Strategy strategy = config.getStrategy();
            if (strategy == IProjectionConfig.Strategy.NEGLECT && viewSpace.z() < 0.1F) {
               return ProjectionResult.NEGLECTED;
            } else {
               if (strategy == IProjectionConfig.Strategy.CLAMP && viewSpace.z() < 0.1F) {
                  viewSpace.setComponent(2, 0.0F);
               }

               float ndcX = viewSpace.x() / (viewSpace.z() * tanHalfFov * aspect);
               float ndcY = viewSpace.y() / (viewSpace.z() * tanHalfFov);
               float screenX = (float)screenWidth / 2.0F - ndcX * (float)screenWidth / 2.0F;
               float screenY = (float)screenHeight / 2.0F + ndcY * (float)screenHeight / 2.0F;
               screenX = strategy == IProjectionConfig.Strategy.CLAMP ? (float)MathUtils.clamp((double)screenX, 0.0, (double)screenWidth) : screenX;
               screenY = strategy == IProjectionConfig.Strategy.CLAMP ? (float)MathUtils.clamp((double)screenY, 0.0, (double)screenHeight) : screenY;
               return new ProjectionResult(new Vector2d((double)screenX, (double)screenY), false);
            }
         };
         this.worldObjects
            .values()
            .forEach(wgo -> wgo.renderObject.renderAt(projector, gui, graphics, screenWidth, screenHeight, partialTick, fov, cameraPos, cameraInverseRot));
      }
   }

   public void activateShipDistObject(long id, int tick) {
      this.activateObject(createShipDistKey(id), new ShipDistanceGuiObject(id), tick);
   }

   public static String createShipDistKey(long id) {
      return "ship_dist_" + id;
   }

   public void tick() {
      this.worldObjects.values().forEach(TaovClientHud.ObjectEntry::tick);
      this.worldObjects.values().removeIf(TaovClientHud.ObjectEntry::expired);
   }

   public static class ObjectEntry {
      long spawn = TimeCache.time();
      final long life;
      final IWorldGuiObject renderObject;

      public ObjectEntry(long life, IWorldGuiObject renderObject) {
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
