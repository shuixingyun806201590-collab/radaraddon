package com.verr1.taov.unstable.ai.api;

import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public interface IAirContext {
   Level world();

   Long shipId();

   default double height() {
      Vector3dc p = this.getPosition();
      return (double)this.world().m_6924_(Types.WORLD_SURFACE, (int)p.x(), (int)p.z());
   }

   default Vector3dc below() {
      return new Vector3d(this.getPosition()).setComponent(1, this.height());
   }

   double extremeRadius();

   double cruiseVelocity();

   Vector3dc getPosition();

   Vector3dc getVelocity();

   Quaterniondc getRotation();

   IAirController controller();

   Vector3dc getHeading();

   void kill();
}
