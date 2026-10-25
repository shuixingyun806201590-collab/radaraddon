package com.verr1.taov.foundation.ai.context;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import net.shao.shaolib.ShaoLib;

public interface IWorldContext {
   Level world();

   default ServerLevel serverWorld() {
      if (this.world().f_46443_) {
         throw new IllegalArgumentException("can not call serverWorld in client side");
      } else {
         return (ServerLevel)this.world();
      }
   }

   default IWorld cachedWorld() {
      return IWorld.ofActualOrCached(this.serverWorld(), ShaoLib.WORKER);
   }

   default int depthAt(int x, int z) {
      Level level = this.world();
      return level.f_46443_ ? depthAt(x, z, IWorld.ofActual(level)) : depthAt(x, z, IWorld.ofActualOrCached((ServerLevel)this.world(), ShaoLib.WORKER));
   }

   static int depthAt(int x, int z, IWorld level) {
      int surfaceY = level.getHeight(Types.WORLD_SURFACE, x, z);
      int surfaceG = level.getHeight(Types.OCEAN_FLOOR, x, z);
      return surfaceY - surfaceG;
   }
}
