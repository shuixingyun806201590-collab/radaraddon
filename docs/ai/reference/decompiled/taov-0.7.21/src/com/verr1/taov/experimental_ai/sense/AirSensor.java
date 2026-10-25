package com.verr1.taov.experimental_ai.sense;

import com.verr1.taov.experimental_ai.AiAirBlockEntity;
import com.verr1.taov.foundation.ai.context.IWorld;
import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import net.shao.shaolib.ShaoLib;
import org.joml.Quaterniondc;
import org.joml.Vector3dc;

public class AirSensor {
   public AirSenseFrame sample(AiAirBlockEntity entity) {
      long gameTick = entity.level() == null ? 0L : entity.level().m_46467_();
      Vector3dc velocity = entity.velocity();
      Vector3dc angularVelocity = entity.omega();
      Vector3dc position = entity.position();
      Vector3dc front = entity.front();
      Vector3dc left = entity.left();
      Quaterniondc s2w = entity.readSelf().quaternion();
      IWorld world = IWorld.ofActualOrCached(entity.level(), ShaoLib.WORKER);
      double h = (double)world.getHeight(Types.WORLD_SURFACE, (int)position.x(), (int)position.z());
      double idealSpeed = entity.controlParams().map(IAirParamsContext::idealSpeed).orElse(0.0);
      return new AirSenseFrame(gameTick, world, velocity, angularVelocity, position, front, left, s2w, h, idealSpeed);
   }
}
