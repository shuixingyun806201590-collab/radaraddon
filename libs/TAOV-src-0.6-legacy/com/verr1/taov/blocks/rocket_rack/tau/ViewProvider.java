package com.verr1.taov.blocks.rocket_rack.tau;

import com.verr1.controlcraft.content.blocks.camera.CameraBlockEntity;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import net.minecraft.world.entity.Entity;
import org.joml.Vector3dc;

public interface ViewProvider {
   Vector3dc getViewVector();

   static ViewProvider ofEntity(final Entity entity) {
      return new ViewProvider() {
         @Override
         public Vector3dc getViewVector() {
            return ValkyrienSkies.toJOML(entity.m_20252_(1.0F));
         }
      };
   }

   static ViewProvider ofCamera(final CameraBlockEntity cbe) {
      return new ViewProvider() {
         @Override
         public Vector3dc getViewVector() {
            return cbe.getAbsViewForward();
         }
      };
   }
}
